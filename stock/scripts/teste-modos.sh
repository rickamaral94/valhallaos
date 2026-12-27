#!/system/bin/sh
# Compara os modos da AYN (2 High Performance, 1 Performance, 0 Normal) com um
# jogo aberto e o personagem parado, na ordem de ORDEM, com ventoinha fixa.
# Limites combinados em 26/12/2026: CPU 95, GPU 88, placa (xo-therm) 70 e
# bateria 43 C. O sistema so freia em 108+ (CPU), 95 (GPU) e 78 (placa).
# Com GPU=1, ORDEM traz o maximo da GPU em MHz (ex.: "680 719 719 680"), o modo
# da AYN nao muda e no fim a GPU volta a 680.
# Comeca quando o cabo sai com o jogo na frente. Para no limite de calor.
# Como root, por um arquivo de uma linha:
#   sh /data/local/tmp/valhalla-teste-modos.sh </dev/null >/dev/null 2>&1 &
JOGO=${JOGO:-com.botwrecomp.android}; FASE=${FASE:-100}; ASSENTA=${ASSENTA:-60}; ESPERA=${ESPERA:-1200}; ESFRIA=${ESFRIA:-180}
ORDEM=${ORDEM:-2 1 0 0 1 2}; LCPU=${LCPU:-95000}; LGPU=${LGPU:-88000}; LPLACA=${LPLACA:-70000}; SECO=${SECO:-0}; GPU=${GPU:-0}
D=/sdcard/Download; OUT=$D/valhalla-modos.csv; LOG=$D/valhalla-modos.txt; LOCK=/data/local/tmp/valhalla-modos.lock
C=/sys/devices/system/cpu; G=/sys/class/kgsl/kgsl-3d0; B=/sys/class/power_supply
mkdir $LOCK 2>/dev/null || exit 1
le() { cat $1 2>/dev/null; }
anota() { echo "$(date +%H:%M:%S) $*" >> $LOG; }
: > $LOG
M0=$(settings get system performance_mode); V0=$(settings get system fan_mode)
case "$M0$V0" in ''|*[!0-9]*) anota "leitura invalida: modo=$M0 ventoinha=$V0"; rmdir $LOCK; exit 1;; esac
VT=${VENT:-$V0} # ventoinha durante o teste; no fim volta a V0
ZC=; ZG=; ZP=
for z in /sys/class/thermal/thermal_zone*; do
  case "$(le $z/type)" in cpu*) ZC="$ZC $z/temp";; gpuss*) ZG="$ZG $z/temp";; xo-therm) ZP=$z/temp;; esac
done
[ -n "$ZC" ] && [ -n "$ZG" ] && [ -n "$ZP" ] || { anota "sem sensores"; rmdir $LOCK; exit 1; }
maior() { x=-1; for v in $(cat $* 2>/dev/null); do [ "$v" -gt $x ] && x=$v; done; echo $x; }
modo() { settings put system performance_mode $1; sleep 1; settings put system fan_mode $VT; }
gpu() { echo $1 > $G/max_clock_mhz; [ "$(le $G/max_clock_mhz)" = $1 ]; } 2>/dev/null
aplica() { # um item de ORDEM: modo da AYN ou, com GPU=1, MHz
  [ $GPU = 1 ] || { modo $1; return; }
  settings put system fan_mode $VT; gpu $1 || { M="GPU nao aceitou $1"; exit; }
}
frente() { [ $SECO = 1 ] && return 0; case "$(dumpsys window | grep -m1 mCurrentFocus)" in *$JOGO*) return 0;; esac; return 1; }
semcabo() { [ $SECO = 1 ] || [ "$(le $B/usb/online)" = 0 ]; }
fim() {
  trap - EXIT; trap '' HUP INT TERM # nada interrompe a devolucao
  [ $GPU = 1 ] && gpu 680
  case "$M" in quente*) # esfria em Normal antes de devolver o modo
    modo 0; n=0; while [ $n -lt $ESFRIA ] && [ "$(maior $ZC $ZG)" -gt 60000 ]; do sleep 3; n=$((n+3)); done;; esac
  VT=$V0; modo $M0; sleep 3
  anota "devolvido gpu=$(le $G/max_clock_mhz) modo=$(settings get system performance_mode) ventoinha=$(settings get system fan_mode) (era $M0/$V0)"
  anota "fim: $M"; rmdir $LOCK
  cmd notification post -t Valhalla valhalla "Teste terminou: $M" >/dev/null 2>&1
  exit
}
vigia() { # sai se algo passar do limite; deixa tc, tg, tp e tb lidos
  semcabo || { M="cabo voltou"; exit; }
  [ $SECO = 1 ] || [ -n "$(pidof $JOGO)" ] || { M="jogo fechou em $onde"; exit; }
  tc=$(maior $ZC); tg=$(maior $ZG); tp=$(maior $ZP)
  { [ $tc -lt 0 ] || [ $tg -lt 0 ] || [ $tp -lt 0 ]; } && { M="sensor sem leitura"; exit; }
  { [ $tc -ge $LCPU ] || [ $tg -ge $LGPU ] || [ $tp -ge $LPLACA ]; } && { M="quente cpu=$tc gpu=$tg placa=$tp em $onde"; exit; }
  tb=$(le $B/battery/temp); [ "${tb:-999}" -lt 430 ] || { M="quente bateria=$tb"; exit; }
  [ "$(le $B/battery/capacity)" -ge 30 ] || { M="bateria baixa"; exit; }
}
M=interrompido; trap fim EXIT HUP INT TERM
anota "era modo=$M0 ventoinha=$V0; esperando o jogo na frente e o cabo fora"
n=0; until semcabo && frente; do sleep 3; n=$((n+3)); [ $n -ge $ESPERA ] && { M="nao comecou: cabo ou jogo"; exit; }; done
anota "comecou; assentando $ASSENTA s no primeiro modo"; onde=assentamento; aplica ${ORDEM%% *}
t0=$(date +%s); while [ $(( $(date +%s) - t0 )) -lt $ASSENTA ]; do vigia; sleep 2; done
echo "fase,modo,s,corrente_uA,tensao_uV,bateria_dC,cpu_mC,gpu_mC,cpu0,cpu3,cpu7,gpu_hz,gpu_uso,gpu_min,fps,placa_mC,gpu_max" > $OUT
i=0
for m in $ORDEM; do
  i=$((i+1)); aplica $m; frente || { M="jogo saiu da frente"; exit; }
  anota "fase $i gpu=$(le $G/max_clock_mhz) modo=$(settings get system performance_mode) ventoinha=$(settings get system fan_mode)"
  t0=$(date +%s); s=0
  while [ $s -lt $FASE ]; do
    onde="fase $i modo $m, $s s"; vigia
    f=0; for x in $(cat /sys/class/drm/sde-crtc-*/measured_fps 2>/dev/null); do case "$x" in [1-9]*.*) f=$x; break;; esac; done
    echo "$i,$m,$s,$(le $B/battery/current_now),$(le $B/battery/voltage_now),$tb,$tc,$tg,$(le $C/cpu0/cpufreq/scaling_cur_freq),$(le $C/cpu3/cpufreq/scaling_cur_freq),$(le $C/cpu7/cpufreq/scaling_cur_freq),$(le $G/gpuclk),$(le $G/gpu_busy_percentage),$(le $G/min_pwrlevel),$f,$tp,$(le $G/max_clock_mhz)" >> $OUT
    sleep 2; s=$(( $(date +%s) - t0 ))
  done
done
M=completo
