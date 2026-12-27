#!/system/bin/sh
# Valhalla: libera 719 MHz e vigia. Volta a 680 sozinho com CPU em 95 C, GPU
# em 88, placa em 70 ou bateria em 43 (limites combinados em 26/12/2026),
# carga abaixo de 40%, sensor ilegivel ou "ultra-desligar.sh".
G=/sys/class/kgsl/kgsl-3d0
RUN=/data/local/tmp/valhalla-ultra
LOG=/sdcard/Download/valhalla-ultra.txt
say() { echo "$(date '+%H:%M:%S') $1" >> $LOG; }
maior() { # maior temperatura dos sensores do tipo $1, em C; vazio se nenhum
  m=
  for z in /sys/class/thermal/thermal_zone*; do
    case "$(cat $z/type 2>/dev/null)" in
      $1) t=$(cat $z/temp 2>/dev/null)
        case "$t" in ''|*[!0-9]*) ;; *) t=$((t / 1000)); [ -z "$m" ] || [ $t -gt $m ] && m=$t;; esac;;
    esac
  done
  echo $m
}
calor() { # diz o que impede o Ultra; vazio se tudo esta dentro do limite
  c=$(maior 'cpu*'); g=$(maior 'gpuss*'); p=$(maior xo-therm); b=$(cat /sys/class/power_supply/battery/temp 2>/dev/null)
  for v in "$c" "$g" "$p" "$b"; do case "$v" in ''|*[!0-9]*) echo "sensor ilegivel"; return;; esac; done
  [ $c -lt 95 ] && [ $g -lt 88 ] && [ $p -lt 70 ] && [ $b -lt 430 ] || echo "quente: CPU $c GPU $g placa $p bateria $((b / 10))"
}
battery() { cat /sys/class/power_supply/battery/capacity 2>/dev/null; }
stop() { echo 680 > $G/max_clock_mhz; rm -f $RUN; say "GPU em 680: $1"; exit; }

grep -qw 719 $G/freq_table_mhz || { say "recusado: 719 MHz nao esta instalado"; exit 1; }
T=$(calor); B=$(battery)
[ -z "$T" ] || { say "recusado: $T"; exit 1; }
[ -n "$B" ] && [ $B -ge 40 ] || { say "recusado: bateria ${B:-ilegivel}"; exit 1; }
[ -e $RUN ] && [ -d /proc/$(cat $RUN) ] && { say "ja estava ligado"; exit 0; }
(
  trap 'stop encerrado' TERM INT HUP
  sh -c 'echo $PPID' > $RUN
  echo 719 > $G/max_clock_mhz
  [ "$(cat $G/max_clock_mhz)" = 719 ] || stop "o sistema nao aceitou 719"
  say "Ultra ligado"
  while sleep 2; do
    [ -e $RUN ] || stop "desligado"
    T=$(calor); B=$(battery)
    [ -z "$T" ] || stop "$T"
    [ -n "$B" ] && [ $B -ge 40 ] || stop "bateria ${B:-ilegivel}"
  done
) </dev/null >/dev/null 2>&1 &
