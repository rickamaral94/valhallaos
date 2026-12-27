# Compara o Turnip que esta no TOTK (velho) com o novo, na mesma cena (save mais novo).
# Pelo adb: sh teste-driver-totk.sh velho novo velho novo
# O jogo carrega o 1o arquivo por ordem de nome. O driver fora de uso so ganha
# .off no nome; nada e apagado, e no fim o velho volta a valer.
# Avisos AHB: linhas do kernel mais as "callbacks suppressed".
# A GPU precisa estar presa abaixo do necessario para 60 FPS (max_clock_mhz, root).
J=com.totkrecompandroid; R=/sdcard/Android/data/$J/files/drivers
G=/sys/class/kgsl/kgsl-3d0; E=/dev/input/event7; D=/data/local/tmp/turnip
V=$R/turnip_amaral_27.0.0-devel_v5.10.20.1.zip; N=$R/turnip_amaral_27.0.0-devel_v5.10.20.2.zip
[ -s "$V" ] && [ -s $D/novo.zip ] || { echo "falta driver: parei"; exit 1; }
velho(){ [ -e "$V.off" ] && mv "$V.off" "$V"; [ -e "$N" ] && mv "$N" "$N.off"; true; }
novo(){ [ -e "$V" ] && mv "$V" "$V.off"; [ -e "$N.off" ] && mv "$N.off" "$N"; [ -e "$N" ] || cat $D/novo.zip > "$N"; cmp -s $D/novo.zip "$N" || { echo "copia falhou"; exit 1; }; }
ahb(){ dmesg 2>/dev/null | tr -d '[]' | awk -v a=$1 '$1>=a { if(/AHB bus error/){n++; match($0,/DETAILS_0:0x[0-9a-f]+/); e[substr($0,RSTART+10,RLENGTH-10)]++} if(/gen7_err_callback.*suppressed/) for(i=1;i<NF;i++) if($(i+1)=="callbacks") n+=$i } END{printf "%d",n; for(k in e) printf " %s",k}'; }
fim(){ trap - EXIT; am force-stop $J; velho; echo "fim: $(ls $R | tr '\n' ' ')"; }
trap fim EXIT; trap 'exit 1' INT TERM HUP
a(){ sendevent $E 1 305 1; sendevent $E 0 0 0; sleep 0.15; sendevent $E 1 305 0; sendevent $E 0 0 0; }
quente(){ for z in /sys/class/thermal/thermal_zone*; do case "$(cat $z/type)" in cpu-*) cat $z/temp;; esac; done | sort -n | tail -1; }
calor(){ tc=$(quente); tg=$(cat $G/temp); [ $tc -le 95000 ] && [ $tg -le 88000 ] || { echo "LIMITE tc=$tc tg=$tg"; exit 1; }; }
k=0
for braco in "$@"; do
  k=$((k+1)); am force-stop $J; sleep 2; $braco; input keyevent KEYCODE_WAKEUP; logcat -c
  monkey -p $J -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 9
  input tap 203 588; sleep 38; input keyevent KEYCODE_WAKEUP
  a; sleep 5; a; sleep 3.5; a; sleep 32
  drv=$(logcat -d | grep -oE "libvulkan_freedreno.so: [0-9]+ bytes, sha256 [0-9a-f]{8}" | tail -1 | tail -c 9)
  dumpsys window | grep mCurrentFocus | grep -q $J || { echo "jogo nao esta na frente"; exit 1; }
  L=$(dumpsys SurfaceFlinger --list | grep "SurfaceView\[$J" | grep BLAST | head -1); f=""; t0=$(cut -d. -f1 /proc/uptime)
  for i in $(seq ${AMOSTRAS:-8}); do sleep 2.6; calor; input keyevent KEYCODE_WAKEUP
    f="$f $(dumpsys SurfaceFlinger --latency "$L" | awk 'NR>1 && $2>0 && $2<9e18 {if(!a)a=$2; b=$2; n++} END{if(n>1) printf "%.1f",(n-1)*1e9/(b-a); else printf "-"}')"; done
  m=$(echo $f | tr " " "\n" | sort -n | awk '{v[NR]=$1; s+=$1} END{printf "media=%.1f mediana=%.1f", s/NR, v[int((NR+1)/2)]}')
  h="ahb=$(ahb $t0) em $(($(cut -d. -f1 /proc/uptime)-t0))s"; calor; screencap -p > $D/t$k.png
  echo "$k $braco [$drv] $m:$f | gpu $(cat $G/gpu_busy_percentage) $(($(cat $G/gpuclk)/1000000))MHz tc=$tc tg=$tg | $h"
done
