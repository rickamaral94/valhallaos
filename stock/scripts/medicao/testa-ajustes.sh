#!/system/bin/sh
# Compara ajustes temporarios com o jogo aberto, no modo Performance com o teto
# ligado. Tudo volta ao original no fim, num erro ou ao bater o limite de calor;
# reiniciar tambem desfaz. Resultado em /data/local/tmp/ajustes.txt.
#   /data/local/tmp/medir.cfg:  J=pacote.do.jogo  FASES="B L B P"  N=4
# B base            L cache L3 no maximo        R RAM no maximo
# P nucleo mais forte sempre acordado
# S quem monta a imagem na tela (SurfaceFlinger) sai dos nucleos pequenos
# G jogo na frente: apps de fundo com menos processador e menos troca de memoria
#   (S e G sao ideias vistas no Thor Tuner; codigo proprio)
# U pede ao escalonador nucleo e clock melhores para o jogo (uclamp)
# F piso da GPU automatico: comeca um passo acima, desce enquanto o FPS aguenta e
#   volta quando ele cai; precisa de N=8 ou mais para se acertar
# T junta L, P, S, G e U
Z=${RAIZ:-}; TMP=$Z/data/local/tmp
. $TMP/medir.cfg
O=$TMP/ajustes.txt; D=$TMP/ajustes.d; V=$TMP/ajustes.antes; T=$TMP/teto.sh
S=$Z/dev/valhalla/sys; K=$Z/sys/class/kgsl/kgsl-3d0; PG=$S/class/kgsl/kgsl-3d0/min_pwrlevel
CPU=$Z/sys/devices/system/cpu; L3=$CPU/bus_dcvs/L3
RAM=$S/devices/system/cpu/bus_dcvs/DDR/soc:qcom,memlat:ddr:gold/min_freq
MUDA="$L3/soc:qcom,memlat:l3:gold/min_freq $L3/soc:qcom,memlat:l3:prime/min_freq $CPU/cpu7/core_ctl/min_cpus $Z/dev/cpuctl/top-app/cpu.uclamp.min $Z/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive $Z/dev/cpuctl/background/cpu.shares $Z/proc/sys/vm/swappiness $PG $RAM"
: > $O; chmod 666 $O; diz() { echo "$*" >> $O; }
poe() { # valor arquivo: grava e confere, para nunca medir um ajuste que nao pegou
  echo "$1" > "$2" 2>/dev/null; v=$(cat "$2" 2>/dev/null)
  [ "$v" = "$1" ] || diz "  AVISO: ${2##*/} ficou em '$v', pedido '$1'"
}
volta() { while read -r arq val; do [ "$(cat "$arq" 2>/dev/null)" = "$val" ] || echo "$val" > "$arq"; done < $V; [ "$SFMEXEU" ] && { sfpoe "$SF0"; SFMEXEU=; }; }
# o grupo de nucleos do SurfaceFlinger: /, /foreground ou /system-background
sfonde() { cat $Z/proc/$SF/cpuset 2>/dev/null; }
sfpoe() { echo $SF > "$Z/dev/cpuset${1%/}/cgroup.procs" 2>/dev/null; [ "$(sfonde)" = "$1" ] || diz "  AVISO: SurfaceFlinger ficou em $(sfonde), pedido $1"; }
fim() {
  trap - EXIT HUP INT TERM; [ -s $V ] && { t0=$SFMEXEU; volta; }
  r=ok; [ -s $V ] && while read -r arq val; do [ "$(cat "$arq" 2>/dev/null)" = "$val" ] || r="NAO VOLTOU: $arq"; done < $V
  [ "$t0" ] && [ "$(sfonde)" != "$SF0" ] && r="NAO VOLTOU: SurfaceFlinger"
  settings put system performance_mode $M0; sleep 4; settings put system fan_mode $F0
  diz "fim restaurado=$r modo=$(settings get system performance_mode) fan=$(settings get system fan_mode)"; rm -f $D $V; exit
}
M0=$(settings get system performance_mode); F0=$(settings get system fan_mode); : > $V
trap fim EXIT HUP INT TERM
[ -e $PG ] || { diz "PAROU: o teto nao esta ligado"; exit; }
calor() { # maiores leituras em milesimos de grau: cpu gpu placa bateria
  c=0; g=0; x=0; b=0
  for z in $Z/sys/class/thermal/thermal_zone*; do
    t=$(cat $z/temp 2>/dev/null); case $t in ''|*[!0-9]*) continue;; esac
    case "$(cat $z/type)" in
      cpu-*) [ $t -gt $c ] && c=$t;; gpuss-*) [ $t -gt $g ] && g=$t;;
      xo-therm) x=$t;; battery) b=$t;; esac
  done
  [ $c -gt 0 ] && [ $g -gt 0 ] && [ $c -lt 95000 ] && [ $g -lt 88000 ] && [ $x -lt 70000 ] && [ $b -lt 43000 ]
}
limite() { diz "PAROU no limite de calor (ou sem leitura): cpu=$c gpu=$g placa=$x bateria=$b"; exit; }
quadros() { # junta em $D os tempos entre quadros desde a ultima leitura; devolve o FPS dela
  dumpsys SurfaceFlinger --latency "$L" | awk -v d=$D 'NR>1 && $2>0 && $2<9e18 {if(p){x=($2-p)/1e6; print x >> d; s+=x; n++} p=$2} END{printf "%d", n&&s ? 10000*n/s : 0}'
  dumpsys SurfaceFlinger --latency-clear "$L"
}
piso() { # fps x10: decide o proximo piso (nivel menor = GPU mais rapida)
  [ $1 -gt $alvo ] && alvo=$1
  if [ $(($1*100)) -lt $((alvo*97)) ]; then bom=0; [ $n -gt $cima ] && { n=$((n-1)); [ $desceu = 1 ] && trava=$n; }; desceu=0
  else bom=$((bom+1)); desceu=0; [ $bom -ge 5 ] && [ $n -lt $trava ] && { n=$((n+1)); bom=0; desceu=1; }; fi
  poe $n $PG
}
L=$(dumpsys SurfaceFlinger --list | grep "SurfaceView\[$J" | grep BLAST | head -1)
[ "$L" ] || { diz "PAROU: $J nao esta na tela"; exit; }
settings put system performance_mode 1; sleep 3; settings put system fan_mode 4; sleep 2
[ "$(cat $Z/dev/valhalla/modo)" = performance ] || { diz "PAROU: o teto nao entrou em performance"; exit; }
for f in $MUDA; do [ -e "$f" ] && echo "$f $(cat "$f")" >> $V || diz "nao existe: $f"; done
base=$(cat $PG); SF=$(pidof surfaceflinger); SF0=$(sfonde); diz "SurfaceFlinger em $SF0"
for f in $FASES; do
  volta
  case $f in L|T) for q in gold prime; do poe $(cat $L3/hw_max_freq) $L3/soc:qcom,memlat:l3:$q/min_freq; done;; esac
  case $f in P|T) poe 1 $CPU/cpu7/core_ctl/min_cpus;; esac
  case $f in S|T) [ "$SF0" ] && { SFMEXEU=1; sfpoe /foreground; };; esac
  case $f in G|T) poe 64 $Z/dev/cpuctl/background/cpu.shares; poe 1 $Z/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive; poe 30 $Z/proc/sys/vm/swappiness;; esac
  case $f in U|T) poe 40.00 $Z/dev/cpuctl/top-app/cpu.uclamp.min;; esac
  case $f in R) poe 4224000 $RAM;; esac
  cima=$((base>1?base-1:base)); n=$base; [ $f = F ] && { n=$cima; poe $n $PG; }
  trava=8; alvo=0; bom=0; desceu=0
  sleep 4; quadros >/dev/null; : > $D; i=0; cm=0; gm=0; gs=0; k=0; pisos=
  while [ $i -lt ${N:-4} ]; do i=$((i+1)); j=0
    while [ $j -lt 2 ]; do j=$((j+1)); sleep 1.9; q=$(quadros); gs=$((gs+$(cat $K/gpuclk)/1000000)); k=$((k+1))
      [ $f = F ] && { piso $q; pisos="$pisos$n"; }; done
    calor || limite; [ $c -gt $cm ] && cm=$c; [ $g -gt $gm ] && gm=$g
  done
  diz "$f $(sort -n $D | awk '{v[NR]=$1; s+=$1; if($1>50.5)a++} END{if(NR) printf "quadros=%d fps=%.1f p95=%.1f p99=%.1f max=%.0f >50ms=%d",NR,1000*NR/s,v[int(NR*.95)],v[int(NR*.99)],v[NR],a; else printf "SEM QUADROS"}') gpu_med=$((gs/k))MHz cpu_max=$((cm/1000)) gpu_max=$((gm/1000))${pisos:+ pisos=$pisos}"
done
