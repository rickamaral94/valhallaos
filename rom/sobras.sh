#!/usr/bin/env bash
# Depois da instalacao: desliga e religa as sobras de celular, uma por vez, medindo a memoria.
#   sobras.sh ver | desligar <pacote|todas> | religar <pacote|todas> | mapas <valor>
# Nada e apagado: "religar" devolve. Fora da lista ficam o servico de telefone
# (com.android.phone, do qual o Android depende), Wi-Fi, Bluetooth, loja e teclado.
set -u; export MSYS_NO_PATHCONV=1
ADB=${ADB:-adb}; ALVO=${ALVO:--d}
SOBRAS="com.android.mms.service com.android.simappdialog com.android.smspush com.android.emergency
com.android.quickaccesswallet com.android.printspooler com.android.bips com.android.printservice.recommendation
com.android.DeviceAsWebcam com.android.egg com.android.wallpaper.livepicker com.android.wallpaperbackup
com.android.dreams.basic com.android.dreams.phototable com.android.calllogbackup com.android.managedprovisioning
com.android.privatespace com.stevesoltys.seedvault org.lineageos.audiofx org.lineageos.recorder org.lineageos.etar
org.lineageos.twelve org.lineageos.glimpse org.lineageos.jelly com.android.deskclock org.lineageos.exactcalculator"
s() { "$ADB" $ALVO shell "$@" </dev/null | tr -d '\r'; }
livre() { s cat /proc/meminfo | awk '/^MemAvailable/ {print int($2/1024)}'; }
tem() { [ -n "$(s pm path "$1" 2>/dev/null)" ]; }
naLista() { for x in $SOBRAS; do [ "$x" = "$1" ] && return 0; done; echo "fora da lista: $1"; exit 1; }
muda() { # acao pacote
  tem "$2" || { echo "nao existe  $2"; return; }
  a=$(livre)
  if [ "$1" = desligar ]; then r=$(s pm disable-user --user 0 "$2" 2>&1); else r=$(s pm enable "$2" 2>&1); fi
  sleep 1; echo "$(echo "$r" | tail -n 1 | grep -o 'new state.*' || echo "FALHOU: $r") | memoria livre $a -> $(livre) MB | $2"
}
case "${1:-ver}" in
ver) fora=" $(s pm list packages -d | sed 's/package://' | tr '\n' ' ') "; vivos=$(s ps -A -o RSS,NAME)
  for p in $SOBRAS; do tem "$p" || continue
    case "$fora" in *" $p "*) e=desligado;; *) e=ligado;; esac
    echo "$e  $(echo "$vivos" | awk -v p="$p" '$2==p {m+=$1} END {printf "%d MB", m/1024}') em uso  $p"; done
  echo "memoria livre: $(livre) MB; mapas por programa: $(s cat /proc/sys/vm/max_map_count)" ;;
desligar|religar) [ "${2:-}" = todas ] || naLista "${2:-}"
  if [ "$2" = todas ]; then for p in $SOBRAS; do muda "$1" "$p"; done; else muda "$1" "$2"; fi ;;
mapas) # precisa de root; reiniciar devolve o valor do sistema
  v=${2:?valor}
  s "echo $v > /proc/sys/vm/max_map_count; cat /proc/sys/vm/max_map_count" ;;
*) echo "ver | desligar | religar | mapas" ;;
esac
