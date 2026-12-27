#!/system/bin/sh
# Valhalla: volta ao teto original de 680 MHz.
rm -f /data/local/tmp/valhalla-ultra
grep -qw 719 /sys/class/kgsl/kgsl-3d0/freq_table_mhz && echo 680 > /sys/class/kgsl/kgsl-3d0/max_clock_mhz
echo "$(date '+%H:%M:%S') GPU em $(cat /sys/class/kgsl/kgsl-3d0/max_clock_mhz)" >> /sdcard/Download/valhalla-ultra.txt
