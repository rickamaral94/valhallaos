# Modo Performance, cena parada: devolve um piso da AYN por vez com o teto ligado.
. /data/local/tmp/medir.cfg # J N FASES
O=/data/local/tmp/medir.txt; T=/data/local/tmp/teto.sh; W=/dev/valhalla; S=$W/sys; G=class/kgsl/kgsl-3d0; C=devices/system/cpu/cpufreq
R=devices/system/cpu/bus_dcvs/DDR/soc:qcom,memlat:ddr:gold/min_freq
: > $O; chmod 666 $O
nome() { echo "$1" | tr '/:,' '___'; }
fim() { trap - EXIT; solta 2>/dev/null; echo 100 > /sys/class/kgsl/kgsl-3d0/devfreq/mod_percent; kill $P; sendevent /dev/input/event7 3 0 0; sendevent /dev/input/event7 3 1 0; sendevent /dev/input/event7 0 0 0; sh $T liga >/dev/null; settings put system performance_mode 0; sleep 4; settings put system fan_mode 4; echo "fim modo=$(settings get system performance_mode) fan=$(settings get system fan_mode) $(sh $T estado | head -1)" >> $O; exit; }
E=/dev/input/event7; eixo() { sendevent $E 3 0 $1; sendevent $E 3 1 $2; sendevent $E 0 0 0; }
[ "$MOVE" = 0 ] || ( while :; do for d in "0 -32000" "32000 0" "0 32000" "-32000 0"; do eixo $d; sleep 1.5; done; done ) & P=$!
trap fim EXIT HUP INT TERM
quente() { for z in /sys/class/thermal/thermal_zone*; do case "$(cat $z/type)" in cpu-*) cat $z/temp;; esac; done | sort -n | tail -1; }
MP=/sys/$G/devfreq/mod_percent
laco() { pgrep -f 'teto.sh liga' ; }
solta() { for q in $(laco); do kill -CONT $q; done; [ "$FP" ] && kill $FP; FP=; }
base() { echo 100 > $MP; echo 8 > $S/$G/min_pwrlevel; echo 547000 > $S/$R; echo 307200 > $S/$C/policy0/scaling_min_freq; echo 499200 > $S/$C/policy3/scaling_min_freq; echo 595200 > $S/$C/policy7/scaling_min_freq; }
ayn() { cat $W/$(nome $1) > $S/$1; }
L=$(dumpsys SurfaceFlinger --list | grep "SurfaceView\[$J" | grep BLAST | head -1)
settings put system performance_mode 1; sleep 3; settings put system fan_mode 4; sleep 2
for f in $FASES; do solta 2>/dev/null
  if [ $f = A ]; then echo 100 > $MP; sh $T desliga >/dev/null; else sh $T liga >/dev/null; sleep 2; base; fi
  case $f in M) echo 130 > $MP;; N) echo 170 > $MP;; Z) ayn $G/min_pwrlevel; ayn $R; for p in 0 3 7; do ayn $C/policy$p/scaling_min_freq; done;; Y) ayn $G/min_pwrlevel; for p in 0 3 7; do ayn $C/policy$p/scaling_min_freq; done;; X) ayn $R; for p in 0 3 7; do ayn $C/policy$p/scaling_min_freq; done;; W) ayn $G/min_pwrlevel; ayn $R;; P) ayn $G/min_pwrlevel; for q in $(laco); do kill -STOP $q; done;; x|y) ayn $R; for p in 0 3 7; do ayn $C/policy$p/scaling_min_freq; done; [ $f = x ] && echo 4 > $S/$G/min_pwrlevel || echo 3 > $S/$G/min_pwrlevel;; K) echo 5 > $S/$G/min_pwrlevel; echo 1555000 > $S/$R;; F) echo 4 > $S/$G/min_pwrlevel; echo 2092000 > $S/$R;; [3-7]) echo $f > $S/$G/min_pwrlevel;; G) ayn $G/min_pwrlevel;; R) ayn $R;; C) for p in 0 3 7; do ayn $C/policy$p/scaling_min_freq; done;; esac
  [ $f = A ] || echo "  mod=$(cat $MP) piso gpu=$(cat $S/$G/min_pwrlevel) ram=$(cat $S/$R) cpu=$(cat $S/$C/policy0/scaling_min_freq)/$(cat $S/$C/policy3/scaling_min_freq)/$(cat $S/$C/policy7/scaling_min_freq)" >> $O
  [ $f = S ] && { sh $T desliga >/dev/null; ( while :; do settings get system performance_mode >/dev/null; settings get system fan_mode >/dev/null; settings get system peak_refresh_rate >/dev/null; sleep 1; done ) & FP=$!; }
  sleep 3; : > $O.d; i=0; gs=0; rs=0; tm=0; n=0; j0=$(date +%s); dumpsys SurfaceFlinger --latency-clear "$L"
  while [ $i -lt ${N:-4} ]; do i=$((i+1)); for k in 1 2 3 4 5 6; do sleep 0.55; n=$((n+1)); gs=$((gs+$(cat /sys/$G/gpuclk)/1000000)); rs=$((rs+$(cat /sys/devices/system/cpu/bus_dcvs/DDR/cur_freq)/1000)); done
    dumpsys SurfaceFlinger --latency "$L" | awk 'NR>1 && $2>0 && $2<9e18 {if(p) print ($2-p)/1e6; p=$2}' >> $O.d; dumpsys SurfaceFlinger --latency-clear "$L"
    t=$(quente); [ $t -gt $tm ] && tm=$t; [ $tm -le 95000 ] || { echo LIMITE >> $O; exit; }
  done
  echo "$f $(sort -n $O.d | awk '{v[NR]=$1; s+=$1} END{printf "quadros=%d fps=%.1f p95=%.1f p99=%.1f",NR,1000*NR/s,v[int(NR*.95)],v[int(NR*.99)]}') gpu_med=$((gs/n))MHz ram_med=$((rs/n)) cpu_max=$tm" >> $O
done
