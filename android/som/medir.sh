#!/bin/bash
# Mede o alto-falante: o Odin toca 16 s de varredura e o microfone do PC grava. Avisar o usuario antes.
#   ANDROID_HOME=... ADB=... bash medir.sh C:/pasta/som.dex [passo de volume, padrao 9]
# A gravacao e apagada no fim; ficam so os numeros. Equalizador desligado durante a medida.
set -e; export MSYS_NO_PATHCONV=1; cd "$(dirname "$0")"; DEX=$1; V=${2:-9}; A=${ADB:-adb}; [[ $V =~ ^([1-9]|1[0-2])$ ]] || { echo "volume de 1 a 12"; exit 1; }
W=$(cygpath -m "$(mktemp -d)"); D=/data/local/tmp; antes=; fim() { rm -rf "$W"; [ "$antes" ] && $A shell "cmd media_session volume --stream 3 --set $antes >/dev/null; rm -f $D/vs.dex $D/vs.wav"; }; trap fim EXIT
$A shell 'ps -A -o ARGS | grep -q "[V]alhallaSom roda"' && { echo "desligue o equalizador antes (som.sh desliga)"; exit 1; }
java MedirSom.java gera "$W/v.wav"; $A push "$DEX" $D/vs.dex >/dev/null; $A push "$W/v.wav" $D/vs.wav >/dev/null
antes=$($A shell 'cmd media_session volume --stream 3 --get' | tr -d '\r' | sed -n 's/.*volume is \([0-9]*\).*/\1/p'); [ "$antes" ] || { echo "nao li o volume atual"; exit 1; }
$A shell "cmd media_session volume --stream 3 --set $V" >/dev/null
java MedirSom.java grava 24 "$W/r.wav" > "$W/g.txt" & g=$!
for i in $(seq 40); do grep -q gravando "$W/g.txt" && break; sleep 0.25; done
$A shell "CLASSPATH=$D/vs.dex app_process / ValhallaSom toca $D/vs.wav" | tail -1; wait $g
java MedirSom.java analisa "$W/r.wav"
