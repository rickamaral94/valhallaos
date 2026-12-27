# Jogo ja aberto e parado numa cena. Fases: modo da AYN + teto ligado(B)/desligado(A)
. /data/local/tmp/medir.cfg   # J=pacote FASES="1A 1B ..."
O=/data/local/tmp/medir.txt; T=/data/local/tmp/teto.sh; U=/sys/class/power_supply; G=/sys/class/kgsl/kgsl-3d0; : > $O; chmod 666 $O
M0=$(settings get system performance_mode); F0=$(settings get system fan_mode); H0=$(settings get system peak_refresh_rate)
fim() { trap - EXIT; sh $T liga >/dev/null; settings put system performance_mode $M0; sleep 4; settings put system fan_mode $F0; settings put system peak_refresh_rate $H0; settings put system min_refresh_rate $H0; echo "fim modo=$(settings get system performance_mode) fan=$(settings get system fan_mode)" >> $O; exit; }
trap fim EXIT HUP INT TERM
quente() { for z in /sys/class/thermal/thermal_zone*; do case "$(cat $z/type)" in cpu-*) cat $z/temp;; esac; done | sort -n | tail -1; }
xo=$(grep -l '^xo-therm' /sys/class/thermal/thermal_zone*/type | head -1); xo=${xo%/type}
L=$(dumpsys SurfaceFlinger --list | grep "SurfaceView\[$J" | grep BLAST | head -1); echo "camada $L" >> $O
for f in $FASES; do
  m=${f%?}; k=${f#?}
  [ $(settings get system performance_mode) = $m ] || { settings put system performance_mode $m; sleep 4; }
  case $k in E) settings put system fan_mode 1; h=60.0;; *) settings put system fan_mode 4; h=$H0;; esac
  settings put system peak_refresh_rate $h; settings put system min_refresh_rate $h
  [ $k = A ] && sh $T desliga >/dev/null || sh $T liga >/dev/null
  input keyevent KEYCODE_WAKEUP; sleep 6
  for i in 1 2 3; do
    sleep 2.4; tc=$(quente); tg=$(cat $G/temp); tx=$(cat $xo/temp); tb=$(cat $U/battery/temp)
    q=$(dumpsys SurfaceFlinger --latency "$L" | awk 'NR>1 && $2>0 && $2<9e18 {if(p){d=($2-p)/1e6; n++; s+=d; v[n]=d} p=$2} END{for(i=1;i<=n;i++)for(j=i+1;j<=n;j++)if(v[j]<v[i]){t=v[i];v[i]=v[j];v[j]=t} if(n) printf "fps=%.1f p95=%.1f max=%.1f",1000*n/s,v[int(n*.95)],v[n]}')
    set -- $(cat $G/gpu_busy_percentage)
    echo "$f [$(cat /dev/valhalla/modo 2>/dev/null)] $q gpu=$1% $(($(cat $G/gpuclk)/1000000))MHz ddr=$(($(cat /sys/devices/system/cpu/bus_dcvs/DDR/cur_freq)/1000)) cpu=$(cat /sys/devices/system/cpu/cpufreq/policy*/scaling_cur_freq | awk '{printf "%d/",$1/1000}') usb=$(cat $U/usb/current_now)*$(cat $U/usb/voltage_now) bat=$(cat $U/battery/current_now) tc=$tc tg=$tg tx=$tx tb=$tb" >> $O
    [ $tc -le 95000 ] && [ $tg -le 88000 ] && [ $tx -le 70000 ] && [ $tb -le 430 ] || { echo "LIMITE" >> $O; exit; }
  done
done
