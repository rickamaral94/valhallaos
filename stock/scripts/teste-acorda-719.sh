#!/system/bin/sh
# Diagnostico: a GPU aguenta 719 MHz se ja acordar nessa velocidade, em vez de
# trocar com carga? Jogo aberto e parado. Para se o FPS desabar ou esquentar;
# no fim volta a 680 e passa pelo launcher, para a GPU desligar e religar.
# SECO=1 ensaia sem mudar o relogio.
JOGO=com.botwrecomp.android; TELA=$JOGO/com.botwrecompandroid.BOTWRecompAndroidActivity
CASA=org.valhallaos.launcher/.MainActivity; SECO=${SECO:-0}; N=${N:-45}
G=/sys/class/kgsl/kgsl-3d0; D=/sys/kernel/debug/kgsl/kgsl-3d0/bcl; I=/sys/kernel/tracing/instances/valhalla
L=/sdcard/Download/valhalla-acorda.txt; TR=/sdcard/Download/valhalla-acorda-trace.txt; LOCK=/data/local/tmp/valhalla-acorda.lock
mkdir $LOCK 2>/dev/null || exit 1
: > $L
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
[ $SECO = 1 ] || { mkdir $I && for e in kgsl_gmu_pwrlevel kgsl_pwrlevel kgsl_pwr_set_state gmu_event; do echo 1 > $I/events/kgsl/$e/enable; done; } 2>/dev/null
abre $TELA; sleep 4
olha "base 680" $((N/4)) 1 || { M="FPS ja estava baixo em 680"; exit; }
abre $CASA; sleep 6 # o jogo pausa e a GPU dorme
poe max_clock_mhz 719 && poe min_clock_mhz 719 || { M="GPU nao aceitou 719"; exit; }
sleep 3; olha "launcher em 719" 2 0
abre $TELA; sleep 4
olha "acordou em 719" $N 1 || { M="desabou acordando em 719"; exit; }
poe min_clock_mhz $MIN; poe max_clock_mhz 680; olha "680 em movimento" 8 1 || { M="desabou ao descer para 680"; exit; }
poe max_clock_mhz 719; olha "719 em movimento" 12 1 || { M="acordar em 719 funciona; trocar em carga desaba"; exit; }
M="719 funcionou nos dois jeitos"
