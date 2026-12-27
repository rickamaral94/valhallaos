#!/system/bin/sh
# Valhalla: o pservice da AYN roda /data/boot_start.sh ao ligar, se existir.
# Com a tabela do Ultra instalada, segura a GPU em 680 MHz ate alguem pedir
# 719. Sem ela, nao muda nada.
G=/sys/class/kgsl/kgsl-3d0
grep -qw 719 $G/freq_table_mhz && echo 680 > $G/max_clock_mhz
