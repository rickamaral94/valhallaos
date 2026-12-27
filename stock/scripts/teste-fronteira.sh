#!/system/bin/sh
# Imagem "fronteira" (gpu-fronteira.py): onde a GPU desaba, e o que o gerador (PLL) mostra?
# Jogo aberto e parado. Sai de um degrau se o FPS desabar; para tudo se esquentar;
# no fim volta a 680 e passa pelo launcher, para a GPU desligar e religar.
# SECO=1 ensaia sem mudar o relogio.
JOGO=com.botwrecomp.android; TELA=$JOGO/com.botwrecompandroid.BOTWRecompAndroidActivity
CASA=org.valhallaos.launcher/.MainActivity; SECO=${SECO:-0}; N=${N:-12}; ORDEM=${ORDEM:-680 700 706 719 680}
G=/sys/class/kgsl/kgsl-3d0; D=/sys/kernel/debug/kgsl/kgsl-3d0/bcl; I=/sys/kernel/tracing/instances/valhalla
L=/sdcard/Download/valhalla-fronteira.txt; TR=/sdcard/Download/valhalla-fronteira-trace.txt; LOCK=/data/local/tmp/valhalla-fronteira.lock
mkdir $LOCK 2>/dev/null || exit 1
: > $L
K=/sys/kernel/debug/clk/gpu_cc_pll0/clk_print_regs
pll() { for x in 1 2 3 4 5 6 7 8; do sed -nE 's/ *(PLL_)?(MODE|OPMODE|STATUS|L_VAL|ALPHA_VAL|USER_CTL|USER_CTL_U): */\2=/p' $K | tr '\n' ' '; echo; sleep 0.05; done | sort | uniq -c | sed "s/^/  $1 pll /" >> $L; }
le() { cat $1 2>/dev/null; }
anota() { echo "$(date +%H:%M:%S) $*" >> $L; }
poe() { [ $SECO = 1 ] && return 0; echo $2 > $G/$1; [ "$(le $G/$1)" = "$2" ]; }
abre() { am start -n $1 >/dev/null 2>&1; }
maior() { x=-1; for v in $(cat $* 2>/dev/null); do [ "$v" -gt $x ] && x=$v; done; echo $x; }
ZC=; ZG=; ZP=
for z in /sys/class/thermal/thermal_zone*; do
  case "$(le $z/type)" in cpu*) ZC="$ZC $z/temp";; gpuss*) ZG="$ZG $z/temp";; xo-therm) ZP=$z/temp;; esac
done
MIN=$(le $G/min_clock_mhz)
case "$MIN" in ''|*[!0-9]*) anota "minimo ilegivel"; rmdir $LOCK; exit 1;; esac
fim() {
  trap - EXIT; trap '' HUP INT TERM
  poe min_clock_mhz $MIN; poe max_clock_mhz 680
  abre $CASA; sleep 8
  [ -n "$(pidof $JOGO)" ] && { abre $TELA; sleep 4; olha "de volta em 680" 6 0; abre $CASA; }
  [ -d $I ] && { echo 0 > $I/events/kgsl/enable; cat $I/trace > $TR; rmdir $I; } 2>/dev/null
  anota "devolvido max=$(le $G/max_clock_mhz) min=$(le $G/min_clock_mhz)"; anota "fim: $M"; rmdir $LOCK; exit
}
olha() { # nome, segundos, 1 = sair se o FPS desabar. Devolve 1 se desabou.
  k=0; ruim=0
  while [ $k -lt $2 ]; do
    f=0; for y in $(cat /sys/class/drm/sde-crtc-*/measured_fps 2>/dev/null); do case "$y" in [1-9]*.*) f=$y; break;; esac; done
    tc=$(maior $ZC); tg=$(maior $ZG); tp=$(maior $ZP); tb=$(le /sys/class/power_supply/battery/temp)
    anota "$1 | fps=$f clk=$(le $G/gpuclk) max=$(le $G/max_clock_mhz) min=$(le $G/min_clock_mhz) uso=$(le $G/gpu_busy_percentage) cpu=$tc gpu=$tg placa=$tp freio_us=$(le $D/bcl_throttle_time_us) reset=$(le $G/reset_count)"
    [ $3 = 1 ] && {
      { [ $tc -lt 0 ] || [ $tg -lt 0 ] || [ $tp -lt 0 ]; } && { M="sensor sem leitura"; exit; }
      { [ $tc -ge 95000 ] || [ $tg -ge 88000 ] || [ $tp -ge 70000 ] || [ "${tb:-999}" -ge 430 ]; } && { M="quente em $1"; exit; }
      [ -n "$(pidof $JOGO)" ] || { M="jogo fechou em $1"; exit; }
      [ ${f%%.*} -lt 10 ] && ruim=$((ruim+1)) || ruim=0
      [ $ruim -ge 3 ] && return 1
    }
    sleep 1; k=$((k+1))
  done
  return 0
}
M=interrompido; trap fim EXIT HUP INT TERM
[ -n "$(pidof $JOGO)" ] || { M="jogo nao esta aberto"; exit; }
passa() { # MHz: troca com a GPU dormindo, volta ao jogo e mede
  abre $CASA; sleep 5
  if [ $1 = 680 ]; then poe min_clock_mhz $MIN; poe max_clock_mhz 680; else poe max_clock_mhz $1 && poe min_clock_mhz $1; fi || { M="GPU nao aceitou $1"; exit; }
  sleep 2; abre $TELA; sleep 5; pll $1; olha "$1" $N 1; r=$?; pll $1; return $r
}
poe max_clock_mhz 680
R=
for q in $ORDEM; do
  if passa $q; then R="$R $q:ok"; else R="$R $q:desabou"; [ $q = 680 ] && { M="$R (680 ruim, parei)"; exit; }; fi
done
M="$R"
