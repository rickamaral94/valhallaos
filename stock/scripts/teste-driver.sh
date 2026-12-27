# Compara VERSOES do Turnip no BOTW, sempre na mesma cena (salvamento mais novo).
# Roda pelo adb: sh teste-driver.sh velho novo both velho novo ...
#   velho = driver em uso no jogo (o primeiro da pasta por ordem de nome); novo = $D/novo.zip; both = novo com TU_A7XX_CCU_CNTL=both
# Troca so esse arquivo na pasta drivers do jogo e devolve o velho no fim.
# Avisos AHB: linhas do kernel mais as "callbacks suppressed", por segundo.
# So troca a linha driver_env do jogo e a devolve no fim. Limites: CPU 95, GPU 88 C.
J=com.botwrecomp.android
V=/sdcard/Android/data/$J/files/v182
I=$V/botwrecompandroid.ini
G=/sys/class/kgsl/kgsl-3d0
E=/dev/input/event7
D=/data/local/tmp/turnip
R=$V/../drivers
mkdir -p $D
grep -q '^driver_env = *$' $I || { echo "driver_env ja tem valor: parei"; exit 1; }
cp $I $D/original.ini
VN=$(ls $R | head -1); NN=turnip_amaral_27.0.0-devel_v5.10.20.2.zip
[ "$VN" ] && [ "$VN" != $NN ] || { echo "driver em uso inesperado: $VN"; exit 1; }
 mkdir -p $D/velho; cp -p "$R/$VN" "$D/velho/$VN"; cmp "$R/$VN" "$D/velho/$VN" || exit 1
[ -s $D/novo.zip ] || exit 1
troca(){ case $1 in velho) o="$D/velho/$VN"; d="$VN";; *) o=$D/novo.zip; d=$NN;; esac
  [ -e "$R/$d" ] && cmp -s "$o" "$R/$d" && return
  cat "$o" > "$R/$d.tmp" && cmp -s "$o" "$R/$d.tmp" || { echo "copia falhou"; rm -f "$R/$d.tmp"; exit 1; }
  mv "$R/$d.tmp" "$R/$d"; [ $1 = velho ] && x=$NN || x="$VN"; rm -f "$R/$x"; }
ahb(){ dmesg 2>/dev/null | tr -d '[]' | awk -v a=$1 '$1>=a { if(/AHB bus error/){n++; match($0,/DETAILS_0:0x[0-9a-f]+/); e[substr($0,RSTART+10,RLENGTH-10)]++} if(/gen7_err_callback.*suppressed/) for(i=1;i<NF;i++) if($(i+1)=="callbacks") n+=$i } END{printf "%d",n; for(k in e) printf " %s",k}'; }
poe(){ sed "s/^driver_env = .*/driver_env = $1/" $I > $D/n.ini && [ $(wc -l < $D/n.ini) = $(wc -l < $I) ] && cat $D/n.ini > $I; }
fim(){ trap - EXIT; am force-stop $J; sleep 1; poe ""; troca velho; echo "devolvido: $(ls $R) [$(grep '^driver_env' $I)]"; }
trap fim EXIT; trap 'exit 1' INT TERM HUP
a(){ sendevent $E 1 305 1; sendevent $E 0 0 0; sleep 0.1; sendevent $E 1 305 0; sendevent $E 0 0 0; }
uso(){ set -- $(cat $G/gpu_busy_percentage); echo $1; }
quente(){ for z in /sys/class/thermal/thermal_zone*; do case "$(cat $z/type)" in cpu-*|cpuss*) cat $z/temp;; esac; done | sort -n | tail -1; }
calor(){ tc=$(quente); tg=$(cat $G/temp); [ $tc -le 95000 ] && [ $tg -le 88000 ] || { echo "LIMITE cpu=$tc gpu=$tg"; exit 1; }; }
fps(){ dumpsys SurfaceFlinger --latency "$L" | awk 'NR>1 && $2>0 && $2<9e18 {if(!a)a=$2; b=$2; n++} END{if(n>1) printf "%.1f",(n-1)*1e9/(b-a); else printf "-"}'; }
salvos(){ ls -l $V/save/save_0/*/game_data.sav | md5sum | cut -c1-8; }
S0=$(salvos); k=0
for braco in "$@"; do
  k=$((k+1)); am force-stop $J; sleep 2
  troca $braco; case $braco in both) poe "TU_A7XX_CCU_CNTL=both";; *) poe "";; esac
  input keyevent KEYCODE_WAKEUP
  monkey -p $J -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 7
  input tap 318 687; sleep 22
  dumpsys window | grep mCurrentFocus | grep -q $J || { echo "jogo nao esta na frente"; exit 1; }
  a; sleep 3; a; sleep 3; a
  n=0; i=0; while [ $n -lt 3 ]; do sleep 2; i=$((i+1)); [ $i -gt 25 ] && { screencap -p > $D/$k.png; echo "$k $braco: cena nao carregou"; exit 1; }; [ $(uso) -gt 50 ] && n=$((n+1)) || n=0; done
  L=$(dumpsys SurfaceFlinger --list | grep "SurfaceView\[$J" | grep BLAST | head -1)
  for i in 1 2 3 4 5 6; do sleep 6; calor; done; t0=$(cut -d. -f1 /proc/uptime)
  f=""; for i in 1 2 3 4 5 6; do sleep 2.7; f="$f $(fps)"; done; calor
  screencap -p > $D/$k.png
  echo "$k $braco:$f | gpu $(uso)% $(($(cat $G/gpuclk)/1000000))MHz cpu=$tc gpu=$tg | ahb=$(ahb $t0) em $(($(cut -d. -f1 /proc/uptime)-t0))s | $(ls $R) $(grep '^driver_env' $I) | salvos $([ "$(salvos)" = "$S0" ] && echo iguais || echo MUDARAM)"
done
