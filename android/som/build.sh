#!/bin/bash
# Uso: ./build.sh C:/caminho/som.dex     (ANDROID_HOME do PC)
set -e
cd "$(dirname "$0")"; OUT=$1; H=${ANDROID_HOME:-C:/Android/Sdk}; J=$H/platforms/android-36/android.jar
W=$(mktemp -d); w() { cygpath -m "$1" 2>/dev/null || echo "$1"; }
javac -nowarn -source 8 -target 8 -cp "$J" -d "$(w $W)" ValhallaSom.java 2>&1 | grep -A3 "error" && exit 1
java -cp "$(w $W);$J" ValhallaSom teste som-*.cfg
java -cp "$H/build-tools/35.0.0/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$J" --output "$(w $W)" $(cd $W; for f in *.class; do echo "$(w $W)/$f"; done)
cp "$W/classes.dex" "$OUT"; rm -rf "$W"
