#!/bin/bash
# Uso: ./build.sh C:/caminho/saida.apk   (ANDROID_HOME e a chave de debug do PC)
set -e
cd "$(dirname "$0")"; OUT=$1; H=${ANDROID_HOME:-C:/Android/Sdk}; BT=$H/build-tools/35.0.0; J=$H/platforms/android-36/android.jar
W=$(mktemp -d); w() { cygpath -m "$1" 2>/dev/null || echo "$1"; }
"$BT/aapt2" link -o "$(w $W)/a.apk" -I "$J" --manifest AndroidManifest.xml
javac -nowarn -source 8 -target 8 -cp "$J" -d "$(w $W)" src/org/valhallaos/ponte/Bridge.java 2>&1 | grep -E "error" && exit 1
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$J" --output "$(w $W)" "$(w $W)/org/valhallaos/ponte/Bridge.class"
(cd "$W" && jar uf a.apk classes.dex)
"$BT/zipalign" -f 4 "$(w $W)/a.apk" "$(w $W)/b.apk"
java -jar "$BT/lib/apksigner.jar" sign --ks "$(w ~/.android/debug.keystore)" --ks-pass pass:android --out "$OUT" "$(w $W)/b.apk"
rm -rf "$W"
