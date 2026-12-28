#!/system/bin/sh
# Valhalla: cada modo define o TETO de velocidade; o piso fica no minimo do chip,
# menos o da GPU em Performance e Ultra: 475 MHz. Sem ele o kernel escolhe pouco
# demais (Mario Odyssey: 348 MHz = 52 FPS, 401 = 56, 475 = 60). Parada, ela dorme.
# No firmware da AYN e o contrario: o teto e igual em todos os modos, os pisos
# sao altos (a RAM fica travada no maximo ate com a tela apagada) e o servico
# dela regrava os pisos a cada ~8 s. Aqui esses controles sao cobertos por
# arquivos comuns: a AYN continua escrevendo neles, sem efeito no chip.
#   teto.sh liga | desliga | estado        (como root; nada sobrevive a reiniciar)
# Nao toca nos limites de calor (cooling devices, thermal_pwrlevel, trips).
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
teto() {
  P=0; case "$(cat $S/$GPU/freq_table_mhz)" in 6[89][1-9]" 680 "*|7[0-9][0-9]" 680 "*) P=1;; esac
  case $1 in
    eco) set -- 1344000 1651200 1977600 4 8;;
    balanceado) set -- 1785600 2323200 2726400 2 8;;
    ultra) set -- 2016000 2803200 3187200 0 $((P+2));;
    *) set -- 2016000 2803200 3187200 $P $((P+2));;
  esac
  echo 307200 > $S/$CPU/policy0/scaling_min_freq; echo $1 > $S/$CPU/policy0/scaling_max_freq
  echo 499200 > $S/$CPU/policy3/scaling_min_freq; echo $2 > $S/$CPU/policy3/scaling_max_freq
  echo 595200 > $S/$CPU/policy7/scaling_min_freq; echo $3 > $S/$CPU/policy7/scaling_max_freq
  echo $4 > $S/$GPU/max_pwrlevel; echo $5 > $S/$GPU/min_pwrlevel
  echo 547000 > $S/$RAM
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
  for a; do case $a in *[!A-Za-z0-9._]*) ;; *) pidof "$a" >/dev/null && am kill "$a" >/dev/null 2>&1;; esac; done
  # O driver de video guarda a memoria do ultimo jogo (4 GB apos o Ocarina).
  # 2 = so reservas do kernel: devolve isso e mantem os arquivos ja lidos.
  echo 2 > /proc/sys/vm/drop_caches 2>/dev/null
  set +f; echo "$id" > $W/liberou; chmod 644 $W/liberou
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
      trap '' HUP; m=; feito=$(settings get system valhalla_liberar)
      while [ ! -e $W/parar ]; do
        q=$(qual); [ "$q" = "$m" ] || { m=$q; teto $m; echo $m > $W/modo; chmod 644 $W/modo; }
        l=$(settings get system valhalla_liberar); [ "$l" = "$feito" ] || { feito=$l; libera "$l"; }
        sleep 1
      done
      desmonta
    ) </dev/null >/dev/null 2>&1 &
    sleep 1; echo "ligado";;
esac
