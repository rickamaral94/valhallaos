#!/system/bin/sh
# Valhalla 1: so le. Descobre o que "Run script as Root" consegue fazer.
# Unico arquivo gravado: Download/valhalla-diagnostico.txt
OUT=/sdcard/Download/valhalla-diagnostico.txt
{
  echo "valhalla-diagnostico 1"
  id
  echo "contexto=$(cat /proc/self/attr/current | tr -d '\0')"
  echo "selinux=$(cat /sys/fs/selinux/enforce)"
  for d in /data /data/local/tmp /data/media/0/Download; do [ -w $d ] && echo "grava $d" || echo "nao-grava $d"; done
  ls -l /data/boot_start.sh 2>&1
  G=/sys/class/kgsl/kgsl-3d0
  for f in $G/max_clock_mhz $G/min_pwrlevel $G/max_pwrlevel /sys/kernel/mm/lru_gen/enabled \
           /sys/devices/system/cpu/cpu0/cpufreq/scaling_min_freq /sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq \
           /sys/devices/system/cpu/cpu3/cpufreq/scaling_min_freq /sys/devices/system/cpu/cpu3/cpufreq/scaling_max_freq \
           /sys/devices/system/cpu/cpu7/cpufreq/scaling_min_freq /sys/devices/system/cpu/cpu7/cpufreq/scaling_max_freq \
           /proc/sys/vm/swappiness /sys/block/zram0/comp_algorithm; do
    [ -w $f ] && w=grava || w=nao-grava
    echo "$w $f = $(cat $f 2>&1)"
  done
  for z in /sys/class/thermal/thermal_zone*; do
    case "$(cat $z/type)" in cpu*|gpu*) echo "$(cat $z/type)=$(cat $z/temp 2>&1)";; esac
  done
  grep -E 'MemTotal|MemAvailable|SwapTotal|SwapFree' /proc/meminfo
  echo fim
} > $OUT 2>&1
