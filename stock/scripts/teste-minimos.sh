#!/system/bin/sh
# Compara o aparelho parado com os minimos atuais (A) e com os minimos do
# hardware (B), na ordem A B A B, sem cabo. So muda minimos de CPU e GPU;
# os maximos ficam iguais. Devolve tudo no fim, em erro ou se o cabo voltar.
# AVISO (26/12/2026): no firmware da AYN os minimos sao repostos em ate 10 s;
# confira a coluna "min" antes de comparar as fases.
# Precisa rodar como root, chamado por um arquivo de uma linha:
#   sh /data/local/tmp/valhalla-teste-minimos.sh </dev/null >/dev/null 2>&1 &
D=/sdcard/Download; OUT=$D/valhalla-minimos.csv; LOG=$D/valhalla-minimos.txt
C=/sys/devices/system/cpu; G=/sys/class/kgsl/kgsl-3d0; B=/sys/class/power_supply
T=/sys/class/thermal; LOCK=/data/local/tmp/valhalla-minimos.lock
FASE=${FASE:-100}; ESPERA=${ESPERA:-900}
mkdir $LOCK 2>/dev/null || exit 1
le() { cat $1 2>/dev/null; }
log() { echo "$(date +%H:%M:%S) $*" >> $LOG; }
aviso() { cmd notification post -t Valhalla valhalla "$1" >/dev/null 2>&1; }
: > $LOG
A0=$(le $C/cpu0/cpufreq/scaling_min_freq); A3=$(le $C/cpu3/cpufreq/scaling_min_freq); A7=$(le $C/cpu7/cpufreq/scaling_min_freq); AG=$(le $G/min_pwrlevel)
B0=$(le $C/cpu0/cpufreq/cpuinfo_min_freq); B3=$(le $C/cpu3/cpufreq/cpuinfo_min_freq); B7=$(le $C/cpu7/cpufreq/cpuinfo_min_freq); BG=$(( $(le $G/num_pwrlevels) - 1 ))
for v in "$A0" "$A3" "$A7" "$AG" "$B0" "$B3" "$B7" "$BG"; do
  case "$v" in ''|*[!0-9]*) log "leitura invalida: A=$A0,$A3,$A7,$AG B=$B0,$B3,$B7,$BG"; rmdir $LOCK; exit 1;; esac
done
log "atuais cpu=$A0,$A3,$A7 gpu=$AG; baixos cpu=$B0,$B3,$B7 gpu=$BG"
por() { # cpu0 cpu3 cpu7 gpu
  echo $1 > $C/cpu0/cpufreq/scaling_min_freq; echo $2 > $C/cpu3/cpufreq/scaling_min_freq
  echo $3 > $C/cpu7/cpufreq/scaling_min_freq; echo $4 > $G/min_pwrlevel
}
lido() { echo "$(le $C/cpu0/cpufreq/scaling_min_freq),$(le $C/cpu3/cpufreq/scaling_min_freq),$(le $C/cpu7/cpufreq/scaling_min_freq),$(le $G/min_pwrlevel)"; }
fim() {
  trap - EXIT HUP INT TERM
  por $A0 $A3 $A7 $AG; echo valhalla > /sys/power/wake_unlock
  if [ "$(lido)" = "$A0,$A3,$A7,$AG" ]; then log "restaurado $(lido)"; else log "NAO RESTAUROU: $(lido)"; fi
  log "fim: $M"; rmdir $LOCK; aviso "Teste terminado ($M). Pode ligar o cabo."; exit
}
M=interrompido; trap fim EXIT HUP INT TERM
echo valhalla > /sys/power/wake_lock
log "esperando tirar o cabo"; aviso "Tire o cabo USB e nao toque no Odin ate o proximo aviso."
n=0; while [ "$(le $B/usb/online)" != 0 ] || [ "$(le $B/battery/status)" = Charging ]; do
  sleep 2; n=$((n+2)); [ $n -ge $ESPERA ] && { M="cabo nao foi tirado"; exit; }
done
input keyevent KEYCODE_WAKEUP; log "cabo fora"; sleep 30
echo "fase,s,corrente_uA,tensao_uV,bateria_dC,cpu_mC,gpu_mC,cpu0,cpu3,cpu7,gpu_hz,gpu_uso,min" > $OUT
for f in A1 B1 A2 B2; do
  case $f in A*) por $A0 $A3 $A7 $AG; q=$A0,$A3,$A7,$AG;; B*) por $B0 $B3 $B7 $BG; q=$B0,$B3,$B7,$BG;; esac
  log "$f pedido=$q lido=$(lido)"
  i=$(date +%s); s=0; u=-20
  while [ $s -lt $FASE ]; do
    [ $((s-u)) -ge 20 ] && { input keyevent KEYCODE_WAKEUP; u=$s; }
    [ "$(le $B/usb/online)" = 0 ] || { M="cabo voltou"; exit; }
    t=$(le $B/battery/temp); [ "${t:-999}" -lt 430 ] || { M="bateria quente $t"; exit; }
    [ "$(le $B/battery/capacity)" -ge 20 ] || { M="bateria baixa"; exit; }
    echo "$f,$s,$(le $B/battery/current_now),$(le $B/battery/voltage_now),$t,$(le $T/thermal_zone42/temp),$(le $T/thermal_zone63/temp),$(le $C/cpu0/cpufreq/scaling_cur_freq),$(le $C/cpu3/cpufreq/scaling_cur_freq),$(le $C/cpu7/cpufreq/scaling_cur_freq),$(le $G/gpuclk),$(le $G/gpu_busy_percentage),$(lido | tr , /)" >> $OUT
    sleep 2; s=$(( $(date +%s) - i ))
  done
done
M=completo
