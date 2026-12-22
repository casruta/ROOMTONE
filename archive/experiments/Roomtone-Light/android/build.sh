#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Point ANDROID_HOME to the Android SDK}"
BT="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/35.0.0}"
API="${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}"
mkdir -p out
OUT="$(mktemp -d "$PWD/out/build.XXXXXXXX")"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/assets"
cp ../Roomtone-Light.html "$OUT/assets/"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link -I "$API" -A "$OUT/assets" --manifest AndroidManifest.xml -o "$OUT/base.apk" "$OUT/res.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -encoding UTF-8 -Xlint:-options \
  -bootclasspath "$BT/core-lambda-stubs.jar:$API" -g:none -d "$OUT/classes" java/roomtone/light/*.java
"$BT/d8" --min-api 26 --release --lib "$API" --output "$OUT/dex" "$OUT"/classes/roomtone/light/*.class
(cd "$OUT/dex" && zip -q -0 ../base.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"
# A local test certificate. Keep the key outside any source archive. Do not use for store releases.
KEY="${ROOMTONE_KEY:-$PWD/out/test.p12}"
if [ ! -f "$KEY" ]; then
    umask 077
    keytool -genkeypair -noprompt -alias roomtone -keyalg RSA -keysize 3072 -validity 3650 \
      -dname "CN=Roomtone Light local prototype" -keystore "$KEY" -storepass android -keypass android
fi
"$BT/apksigner" sign --ks "$KEY" --ks-key-alias roomtone --ks-pass pass:android \
    --v4-signing-enabled false --out out/Roomtone-Light.apk "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose out/Roomtone-Light.apk
"$BT/zipalign" -c -p 4 out/Roomtone-Light.apk
"$BT/aapt" dump permissions out/Roomtone-Light.apk
ls -lh out/Roomtone-Light.apk
