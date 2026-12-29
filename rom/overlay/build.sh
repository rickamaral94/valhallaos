#!/usr/bin/env bash
# build.sh framework|systemui <android.jar> <out.apk>: needs aapt2 in PATH; sign the result with apksigner.
set -eu
here=$(cd "$(dirname "$0")" && pwd)/$1
aapt2 compile --dir "$here/res" -o "$3.flat.zip"
aapt2 link -I "$2" --manifest "$here/AndroidManifest.xml" --min-sdk-version 31 --target-sdk-version 35 \
    --version-code 1 --version-name 1 -o "$3" "$3.flat.zip"
rm -f "$3.flat.zip"
