# Igual ao medir.sh, mas com o personagem andando em circulo. Conta engasgos (>50 e >100 ms).
. /data/local/tmp/medir.cfg # J FASES N(amostras de 4 s)
O=/data/local/tmp/medir.txt; T=/data/local/tmp/teto.sh; G=/sys/class/kgsl/kgsl-3d0; E=/dev/input/event7; : > $O; chmod 666 $O
M0=0; F0=4; H0=$(settings get system peak_refresh_rate)
eixo() { sendevent $E 3 0 $1; sendevent $E 3 1 $2; sendevent $E 0 0 0; }
fim() { trap - EXIT; kill $P 2>/dev/null; eixo 0 0; for q in $BOTAO $RE; do sendevent $E 1 $q 0; sendevent $E 0 0 0; done; sh $T liga >/dev/null; settings put system performance_mode $M0; sleep 4; settings put system fan_mode $F0; settings put system peak_refresh_rate $H0; settings put system min_refresh_rate $H0; echo "fim modo=$(settings get system performance_mode) fan=$(settings get system fan_mode) $(sh $T estado | head -1)" >> $O; exit; }
P=; trap fim EXIT HUP INT TERM
quente() { for z in /sys/class/thermal/thermal_zone*; do case "$(cat $z/type)" in cpu-*) cat $z/temp;; esac; done | sort -n | tail -1; }
L=$(dumpsys SurfaceFlinger --list | grep "SurfaceView\[$J" | grep BLAST | head -1)
bt() { sendevent $E 1 $1 $2; sendevent $E 0 0 0; }
if [ "$LUTA" ]; then ( while :; do for d in "0 -30000" "30000 0" "0 30000" "-30000 0"; do eixo $d; sleep 0.8; for q in $LUTA; do bt $q 1; sleep 0.12; bt $q 0; sleep 0.25; done; done; done ) & P=$!
elif [ "$RE" ]; then ( while :; do eixo -14000 0; bt $BOTAO 1; sleep 1.2; eixo 0 0; sleep 3.5; bt $BOTAO 0; eixo 15000 0; bt $RE 1; sleep 2.6; bt $RE 0; done ) & P=$!
else [ "$MOVE" = 0 ] || { ( while :; do for d in ${DIR:-0_-32000 32000_0 0_32000 -32000_0}; do d="${d%_*} ${d#*_}"; eixo $d; [ "$BOTAO" ] && { sendevent $E 1 $BOTAO 1; sendevent $E 0 0 0; }; sleep ${PASSO:-3}; done; done ) & P=$!; }; fi
for f in $FASES; do
  m=${f%?}; k=${f#?}
  settings put system performance_mode $m; sleep 3
  case $k in E) settings put system fan_mode 1; h=60.0;; *) settings put system fan_mode 4; h=$H0;; esac
  settings put system peak_refresh_rate $h; settings put system min_refresh_rate $h
  [ $k = A ] && sh $T desliga >/dev/null || sh $T liga >/dev/null
  sleep 5; : > $O.d; g=0; tm=0; b=0; i=0
  dumpsys SurfaceFlinger --latency-clear "$L"
  while [ $i -lt ${N:-6} ]; do i=$((i+1)); sleep 3.8
    dumpsys SurfaceFlinger --latency "$L" | awk 'NR>1 && $2>0 && $2<9e18 {if(p) print ($2-p)/1e6; p=$2}' >> $O.d
    dumpsys SurfaceFlinger --latency-clear "$L"
    set -- $(cat $G/gpu_busy_percentage); [ $1 -gt $b ] && b=$1; c=$(($(cat $G/gpuclk)/1000000)); [ $c -gt $g ] && g=$c; t=$(quente); [ $t -gt $tm ] && tm=$t
  done
  echo "$f [$(cat /dev/valhalla/modo 2>/dev/null)] $(sort -n $O.d | awk '{v[NR]=$1; s+=$1; if($1>50.5)a++; if($1>100.5)b++} END{printf "quadros=%d fps=%.1f p95=%.1f p99=%.1f max=%.0f >50ms=%d >100ms=%d",NR,1000*NR/s,v[int(NR*.95)],v[int(NR*.99)],v[NR],a,b}') gpu_max=$b% ${g}MHz cpu_max=$tm" >> $O; nf=$((nf+1)); screencap -p > /data/local/tmp/turnip/f$nf.png; chmod 644 /data/local/tmp/turnip/f$nf.png
  [ $tm -le 95000 ] || { echo LIMITE >> $O; exit; }
done
