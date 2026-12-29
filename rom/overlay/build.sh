#!/usr/bin/env bash
# build.sh <android.jar> <out.apk>: needs aapt2 in PATH; sign the result with apksigner.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
aapt2 compile --dir "$here/res" -o "$2.flat.zip"
aapt2 link -I "$1" --manifest "$here/AndroidManifest.xml" --min-sdk-version 31 --target-sdk-version 35 \
    --version-code 1 --version-name 1 -o "$2" "$2.flat.zip"
rm -f "$2.flat.zip"
