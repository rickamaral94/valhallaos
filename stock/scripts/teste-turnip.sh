# Compara opcoes do Turnip no BOTW, sempre na mesma cena (salvamento mais novo).
# Roda pelo adb: sh teste-turnip.sh base profiled base profiled ...
# So troca a linha driver_env do jogo e a devolve no fim. Limites: CPU 95, GPU 88 C.
J=com.botwrecomp.android
V=/sdcard/Android/data/$J/files/v182
I=$V/botwrecompandroid.ini
G=/sys/class/kgsl/kgsl-3d0
E=/dev/input/event7
D=/data/local/tmp/turnip
mkdir -p $D
grep -q '^driver_env = *$' $I || { echo "driver_env ja tem valor: parei"; exit 1; }
cp $I $D/original.ini
poe(){ sed "s/^driver_env = .*/driver_env = $1/" $I > $D/n.ini && [ $(wc -l < $D/n.ini) = $(wc -l < $I) ] && cat $D/n.ini > $I; }
fim(){ trap - EXIT; am force-stop $J; sleep 1; poe ""; echo "devolvido: [$(grep '^driver_env' $I)]"; }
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
  case $braco in base) poe "";; *) poe "TU_AUTOTUNE_ALGO=$braco";; esac
  input keyevent KEYCODE_WAKEUP
  monkey -p $J -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 7
  input tap 318 687; sleep 22
  dumpsys window | grep mCurrentFocus | grep -q $J || { echo "jogo nao esta na frente"; exit 1; }
  a; sleep 3; a; sleep 3; a
  n=0; i=0; while [ $n -lt 3 ]; do sleep 2; i=$((i+1)); [ $i -gt 25 ] && { screencap -p > $D/$k.png; echo "$k $braco: cena nao carregou"; exit 1; }; [ $(uso) -gt 50 ] && n=$((n+1)) || n=0; done
  L=$(dumpsys SurfaceFlinger --list | grep "SurfaceView\[$J" | grep BLAST | head -1)
  for i in 1 2 3 4 5 6; do sleep 6; calor; done
  f=""; for i in 1 2 3 4 5 6; do sleep 2.7; f="$f $(fps)"; done; calor
  screencap -p > $D/$k.png
  echo "$k $braco:$f | gpu $(uso)% $(($(cat $G/gpuclk)/1000000))MHz cpu=$tc gpu=$tg | $(grep '^driver_env' $I) | salvos $([ "$(salvos)" = "$S0" ] && echo iguais || echo MUDARAM)"
done
