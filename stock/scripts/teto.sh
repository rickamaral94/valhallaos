#!/system/bin/sh
# Valhalla: cada modo define o TETO de velocidade; o piso fica no minimo do chip,
# menos o da GPU em Performance e Ultra: 475 MHz. Sem ele o kernel escolhe pouco
# demais (Mario Odyssey: 348 MHz = 52 FPS, 401 = 56, 475 = 60). Parada, ela dorme.
# No firmware da AYN e o contrario: o teto e igual em todos os modos, os pisos
# sao altos (a RAM fica travada no maximo ate com a tela apagada) e o servico
# dela regrava os pisos a cada ~8 s. Aqui esses controles sao cobertos por
# arquivos comuns: a AYN continua escrevendo neles, sem efeito no chip.
#   teto.sh liga | desliga | estado        (como root; nada sobrevive a reiniciar)
# Nao toca nos limites de calor (cooling devices, thermal_pwrlevel, trips): a
# protecao abaixo so baixa o nosso proprio teto, antes de o chip chegar neles.
# Processador a 90 C usa o teto do Balanceado; se ainda assim passar de 94, o do
# Eco. Quem ja usa o teto do Balanceado desce a 90 C para um meio-termo (2054 MHz).
# A GPU a 84 C cai para 550 MHz. Volta ao modo pedido apos 8 leituras frias.
# No Ultra, com um jogo na frente, a RAM nao desacelera (4224 MHz). Com ela solta
# o Mario Odyssey oscilava: 58-59 FPS e 17% dos quadros fora do ritmo; assim, 60 e
# 7%. No launcher, com a tela apagada ou quente demais (94 C / GPU 84), ela solta.
# Impulso (o kernel usa logo os nucleos rapidos): so no jogo em que a pessoa ligou
# e no Ultra. Com o teto cheio ele passa de 90 C em segundos e a media nao melhora;
# por isso, junto dele o teto e 2842 MHz. No Odyssey, que ja da 60, so gastou mais.
# O mesmo pedido (valhalla_impulso) traz os outros planos de processador do jogo:
# 2 teto do Balanceado (BOTW, limitado pela GPU: mesmos 51 FPS), 3 teto do Eco
# (TOTK na caverna: parado 60 FPS com 12-15% menos, andando 54-56), 4 piso de 2,0 GHz nos nucleos do meio
# (Link's Awakening: de 40-47 para 60 FPS). A GPU segue no Ultra. Os tetos valem
# tambem quando esquenta; impulso e piso saem.
# LC, LX e LG trocam esses limites, para testar sem esquentar.
LC=${LC:-90}; LX=${LX:-94}; LG=${LG:-84}
umask 022 # o servico da AYN chama com 077 e o launcher precisa ler o modo
W=/dev/valhalla; S=$W/sys
CPU=devices/system/cpu/cpufreq; GPU=class/kgsl/kgsl-3d0
RAM=devices/system/cpu/bus_dcvs/DDR/soc:qcom,memlat:ddr:gold/min_freq
NOS="$CPU/policy0/scaling_min_freq $CPU/policy3/scaling_min_freq $CPU/policy7/scaling_min_freq $CPU/policy0/scaling_max_freq $CPU/policy3/scaling_max_freq $CPU/policy7/scaling_max_freq $GPU/min_pwrlevel $GPU/max_pwrlevel $RAM"
nome() { echo "$1" | tr '/:,' '___'; }
real() { for n in $NOS; do echo "$n=$(cat $S/$n)"; done; }
# teto: cpu pequeno, medio, grande (kHz), nivel da GPU (2=550 4=401 MHz), piso dela.
# Com a imagem do gpu692.py o nivel 0 e 692 MHz, so para o Ultra, e 680 e o 1;
# no firmware original o nivel 0 e 680 e o Ultra fica igual ao Performance.
BO=/proc/sys/walt/sched_boost; IM=0; IA=0
teto() {
  P=0; tab="$(cat $S/$GPU/freq_table_mhz 2>/dev/null) "
  case $tab in 6[89][1-9]" 680 "*|7[0-9][0-9]" 680 "*) P=1;; esac
  case $1 in
    eco) set -- 1344000 1651200 1977600 4 8;;
    balanceado) set -- 1785600 2323200 2726400 2 8;;
    ultra) set -- 2016000 2803200 3187200 0 $((P+2));;
    *) set -- 2016000 2803200 3187200 $P $((P+2));;
  esac
  p3=499200
  case $IA in
    1) set -- $1 $(menor $2 2457600) $(menor $3 2841600) $4 $5;;
    2) set -- $(menor $1 1785600) $(menor $2 2323200) $(menor $3 2726400) $4 $5;;
    3) set -- $(menor $1 1344000) $(menor $2 1651200) $(menor $3 1977600) $4 $5;;
    4) [ $QC = 2 ] || p3=1996800;;
  esac
  case $QC in # teto do processador quando esquenta
    1) if [ $2 -gt 2323200 ]; then set -- $(menor $1 1785600) $(menor $2 2323200) $(menor $3 2726400) $4 $5
       else set -- $(menor $1 1555200) $(menor $2 2054400) $(menor $3 2342400) $4 $5; fi;; # ja estava nele: desce meio degrau
    2) set -- $(menor $1 1344000) $(menor $2 1651200) $(menor $3 1977600) $4 $5;;
  esac
  # Tabela ausente ou outra: sem saber que velocidade e cada nivel, nada acima do 2.
  case $tab in "680 "*|??[1-9]" 680 "*) ;; *) [ $4 -lt 2 ] && set -- $1 $2 $3 2 8;; esac
  [ $QG = 1 ] && [ $4 -lt 2 ] && set -- $1 $2 $3 2 $5 # nivel maior = GPU mais lenta
  echo 307200 > $S/$CPU/policy0/scaling_min_freq; echo $1 > $S/$CPU/policy0/scaling_max_freq
  echo 499200 > $S/$CPU/policy3/scaling_min_freq; echo $2 > $S/$CPU/policy3/scaling_max_freq
  [ $p3 = 499200 ] || echo $p3 > $S/$CPU/policy3/scaling_min_freq
  echo 595200 > $S/$CPU/policy7/scaling_min_freq; echo $3 > $S/$CPU/policy7/scaling_max_freq
  echo $4 > $S/$GPU/max_pwrlevel; echo $5 > $S/$GPU/min_pwrlevel
}
RA=; JG=0
jogo() { # JG=1 se ha um app na frente que nao e o launcher nem do sistema
  JG=0
  while read p; do
    c=; read -r c < /proc/$p/cmdline
    case $c in
      ''|/*|system_server*|org.valhallaos.*|com.odin.*|com.ayn.*|com.android.*|com.google.*) ;;
      *.*) JG=1; return;;
    esac
  done < /dev/cpuset/top-app/cgroup.procs
}
ram() { # piso da RAM e plano do processador; so escreve quando muda
  r=547000
  JG=0; [ "$m" = ultra ] && jogo
  [ $JG = 1 ] && [ $QC != 2 ] && [ $QG = 0 ] && r=4224000
  i=0
  case $IM in
    1|4) [ $r = 4224000 ] && i=$IM;;
    2|3) [ $JG = 1 ] && i=$IM;;
  esac
  if [ $i = 1 ]; then # o Android zera isto depois dos impulsos dele: repoe
    read b < $BO; [ "$b" = 0 ] && echo 1 > $BO
  elif [ $IA = 1 ]; then echo 0 > $BO; fi
  [ $i = $IA ] || { IA=$i; teto $m; echo $i > $W/impulso; chmod 644 $W/impulso; }
  [ "$r" = "$RA" ] && return
  RA=$r; echo $r > $S/$RAM; echo $r > $W/ram; chmod 644 $W/ram
}
QC=0; QG=0; FC=0; FG=0; ZC=; ZG=
menor() { [ $1 -lt $2 ] && echo $1 || echo $2; }
sensores() {
  for z in /sys/class/thermal/thermal_zone*; do
    case "$(cat $z/type 2>/dev/null)" in cpu-[0-9]*) ZC="$ZC $z/temp";; gpuss-*) ZG="$ZG $z/temp";; esac
  done
}
SC=0; SG=0; SV=0
quente() { # maior temperatura da lista, em graus, em $T; sem abrir processos. 0 = nenhum sensor respondeu
  T=0; for z; do t=; { read t < $z; } 2>/dev/null && [ "$t" -gt $T ] && T=$t; done; T=$((T/1000))
}
calor() { # 0 = mudou algum degrau e o teto precisa ser refeito
  a=$QC$QG
  # Sem leitura nao e frio: segura o degrau e, na 5a seguida, usa o mais baixo.
  quente $ZC; tc=$T
  if [ $tc -le 0 ]; then FC=0; SC=$((SC+1)); [ $SC -ge 5 ] && QC=2
  elif SC=0; [ $tc -ge $LX ] && [ $QC != 0 ]; then QC=2; FC=0
  elif [ $tc -ge $LC ]; then [ $QC = 0 ] && QC=1; FC=0
  elif [ $QC != 0 ] && [ $tc -le $((LC-10)) ]; then FC=$((FC+1)); [ $FC -ge 8 ] && { QC=$((QC-1)); FC=0; }
  else FC=0; fi
  quente $ZG; tg=$T
  if [ $tg -le 0 ]; then FG=0; SG=$((SG+1)); [ $SG -ge 5 ] && QG=1
  elif SG=0; [ $tg -ge $LG ]; then QG=1; FG=0
  elif [ $QG = 1 ] && [ $tg -le $((LG-10)) ]; then FG=$((FG+1)); [ $FG -ge 8 ] && { QG=0; FG=0; }
  else FG=0; fi
  if [ $SC -ge 5 ] || [ $SG -ge 5 ]; then # procura os sensores de novo, a cada 30 leituras
    SV=$((SV+1)); [ $SV -ge 30 ] && { SV=0; ZC=; ZG=; sensores; }
  else SV=0; fi
  [ $a = $QC$QG ] && return 1
  echo "$QC $QG" > $W/calor
  echo "$(date +%T) processador=$tc gpu=$tg degraus=$QC/$QG" >> $W/calor.log
  chmod 644 $W/calor $W/calor.log
}
qual() { # le o que o launcher ou o menu da AYN pediu
  case "$(settings get system performance_mode)" in
    0) case "$(settings get system fan_mode)/$(settings get system peak_refresh_rate)" in # igual ao launcher
         1/60|1/60.*) echo eco;; *) echo balanceado;; esac;;
    2) echo ultra;;
    *) echo performance;;
  esac
}
libera() { # "numero app app ...", do launcher: encerra so o que esta parado no fundo
  set -f; set -- $1; id=$1; shift
  # Uma lista so: perguntar app por app (pidof) levava 56 ms cada, uns 2 s ao todo.
  vivos=" $(ps -A -o NAME | tr '\n' ' ') "
  for a; do case $a in *[!A-Za-z0-9._]*) ;; *) case "$vivos" in *" $a "*) am kill "$a" >/dev/null 2>&1;; esac;; esac; done
  # O driver de video guarda a memoria do ultimo jogo (4 GB apos o Ocarina).
  # 2 = so reservas do kernel: devolve isso e mantem os arquivos ja lidos.
  echo 2 > /proc/sys/vm/drop_caches 2>/dev/null
  set +f; echo "$id" > $W/liberou; chmod 644 $W/liberou
}
# Perguntar os ajustes abre 4 programas; a cada segundo isso gastava 16% de um
# nucleo. O Android regrava este arquivo quando algum ajuste muda: so entao le
# de novo (e a cada 30 s, por garantia). A comparacao e em segundos inteiros:
# na duvida ela le uma vez a mais, nunca a menos.
AJ=/data/system/users/0/settings_system.xml; LIDO=-99
# Jogo pesado: avisa o equalizador (android/som) para soltar o som. Com ele ligado
# o Android nega o caminho rapido e o som chega de 46 a 90 ms depois.
SD=0; DS=/data/valhalla/som.direto
direto() { # so mexe no arquivo quando muda
  [ "$1" = 1 ] && d=1 || d=0; [ $d = $SD ] && return
  SD=$d; if [ $d = 1 ]; then : > $DS; else rm -f $DS; fi
}
mudou() {
  [ -e $AJ ] && [ $W/lido -nt $AJ ] && [ $((SECONDS-LIDO)) -lt 30 ] && return 1
  : > $W/lido; LIDO=$SECONDS
}
espera() { # 1 s sem abrir programa; se nao esperar de verdade, usa o sleep
  [ "$ESP" ] || { sleep 1; return; }
  read -t 1 -u9 x
}
desmonta() { # o que a AYN pediu por ultimo volta para o chip
  for n in $NOS; do
    grep -q " /sys/$(readlink -f /sys/$n | cut -c6-) " /proc/mounts && umount /sys/$n
    cat $W/$(nome $n) > /sys/$n 2>/dev/null
  done
  # teto e piso podem depender um do outro: segunda passada
  for n in $NOS; do cat $W/$(nome $n) > /sys/$n 2>/dev/null; done
  umount $S; rm -r $W
}
case "$1" in
  estado) [ -d $S/class ] && { echo "ligado $(cat $W/modo)"; real; } || echo desligado;;
  desliga)
    [ -d $S/class ] || { echo desligado; exit; }
    touch $W/parar; i=0; while [ -d $W ] && [ $i -lt 8 ]; do sleep 1; i=$((i+1)); done
    [ -d $W ] && desmonta; [ -d $W ] && echo "NAO desligou" || echo desligado;;
  liga)
    [ -d $S/class ] && { echo "ja ligado"; exit; }
    mkdir -p $S && mount -t sysfs sysfs $S || { echo "sem acesso ao sysfs"; exit 1; }
    for n in $NOS; do f=$W/$(nome $n); cat /sys/$n > $f; chmod 644 $f; mount --bind $f /sys/$n || { echo "nao cobriu $n"; desmonta; exit 1; }; done
    (
      trap '' HUP; sensores; rm -f $DS
      ESP=; mkfifo $W/espera && exec 9<>$W/espera && { i=$SECONDS; read -t 2 -u9 x; [ $((SECONDS-i)) -ge 1 ] && ESP=1; }
      m=; feito=$(settings get system valhalla_liberar)
      while [ ! -e $W/parar ]; do
        calor && [ "$m" ] && teto $m
        if mudou; then
          q=$(qual); [ "$q" = "$m" ] || { m=$q; teto $m; echo $m > $W/modo; chmod 644 $W/modo; }
          IM=$(settings get system valhalla_impulso)
          direto "$(settings get system valhalla_som_direto)"
          l=$(settings get system valhalla_liberar); [ "$l" = "$feito" ] || { feito=$l; libera "$l"; }
        fi
        ram
        espera
      done
      [ $IA = 1 ] && echo 0 > $BO; direto 0
      desmonta
    ) </dev/null >/dev/null 2>&1 &
    sleep 1; echo "ligado";;
esac
