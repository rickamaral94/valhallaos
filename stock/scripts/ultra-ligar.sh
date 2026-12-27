#!/system/bin/sh
# Valhalla: libera 719 MHz e vigia. Volta a 680 sozinho com 78 C, bateria
# abaixo de 40%, sensor ilegivel ou "ultra-desligar.sh".
G=/sys/class/kgsl/kgsl-3d0
RUN=/data/local/tmp/valhalla-ultra
LOG=/sdcard/Download/valhalla-ultra.txt
say() { echo "$(date '+%H:%M:%S') $1" >> $LOG; }
hottest() { # maior temperatura de CPU e GPU, em C; vazio se nenhuma responder
  m=
  for z in /sys/class/thermal/thermal_zone*; do
    case "$(cat $z/type 2>/dev/null)" in
      cpu*|gpu*) t=$(cat $z/temp 2>/dev/null)
        case "$t" in ''|*[!0-9]*) ;; *) t=$((t / 1000)); [ -z "$m" ] || [ $t -gt $m ] && m=$t;; esac;;
    esac
  done
  echo $m
}
battery() { cat /sys/class/power_supply/battery/capacity 2>/dev/null; }
stop() { echo 680 > $G/max_clock_mhz; rm -f $RUN; say "GPU em 680: $1"; exit; }

grep -qw 719 $G/freq_table_mhz || { say "recusado: 719 MHz nao esta instalado"; exit 1; }
T=$(hottest); B=$(battery)
[ -n "$T" ] && [ $T -le 70 ] || { say "recusado: temperatura ${T:-ilegivel}"; exit 1; }
[ -n "$B" ] && [ $B -ge 40 ] || { say "recusado: bateria ${B:-ilegivel}"; exit 1; }
[ -e $RUN ] && [ -d /proc/$(cat $RUN) ] && { say "ja estava ligado"; exit 0; }
(
  trap 'stop encerrado' TERM INT HUP
  sh -c 'echo $PPID' > $RUN
  echo 719 > $G/max_clock_mhz
  [ "$(cat $G/max_clock_mhz)" = 719 ] || stop "o sistema nao aceitou 719"
  say "Ultra ligado a $T C"
  while sleep 2; do
    [ -e $RUN ] || stop "desligado"
    T=$(hottest); B=$(battery)
    [ -n "$T" ] || stop "sensor ilegivel"
    [ $T -lt 78 ] || stop "$T C"
    [ -n "$B" ] && [ $B -ge 40 ] || stop "bateria ${B:-ilegivel}"
  done
) </dev/null >/dev/null 2>&1 &
