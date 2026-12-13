#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mode=${1:-}
if [[ $# -gt 1 || ( -n "$mode" && "$mode" != --unsigned ) ]]; then echo 'Usage: ./build.sh [--unsigned]' >&2; exit 2; fi
export LC_ALL=C TZ=UTC
: "${ANDROID_SDK_ROOT:=${ANDROID_HOME:-}}"
: "${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to an Android SDK with Platform 35 and Build Tools 35.0.0}"
bt="$ANDROID_SDK_ROOT/build-tools/35.0.0"
plat="$ANDROID_SDK_ROOT/platforms/android-35/android.jar"
test -f "$plat"
mkdir -p build/{classes,dex,generated}
"$bt/aapt2" compile --dir app/src/main/res -o build/res.zip
"$bt/aapt2" link -I "$plat" --manifest app/src/main/AndroidManifest.xml --java build/generated -A app/src/main/assets -o build/resources.apk build/res.zip
find app/src/main/java build/generated -name '*.java' -print | sort > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$plat" -d build/classes @build/sources.txt
jar --create --file build/classes.jar --date=1980-01-01T00:00:02Z -C build/classes .
"$bt/d8" --min-api 26 --lib "$plat" --output build/dex build/classes.jar
cp build/resources.apk build/unsigned.apk
touch -t 198001010000.02 build/dex/classes.dex
(cd build/dex && zip -Xq ../unsigned.apk classes.dex)
"$bt/zipalign" -f 4 build/unsigned.apk build/aligned.apk
if [[ "$mode" == --unsigned ]]; then echo "Aligned unsigned candidate: build/aligned.apk"; exit 0; fi
if [[ ! -f build/local-test.p12 ]]; then
 keytool -genkeypair -storetype PKCS12 -keystore build/local-test.p12 -storepass android -alias controlhud-debug -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=Control HUD Development'
fi
"$bt/apksigner" sign --ks build/local-test.p12 --ks-pass pass:android --out build/control-hud-debug.apk build/aligned.apk
"$bt/apksigner" verify --verbose build/control-hud-debug.apk
