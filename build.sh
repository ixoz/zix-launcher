#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"

: "${ANDROID_JAR:?Set ANDROID_JAR to the Android SDK platform android.jar}"
: "${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the Android SDK build-tools directory}"
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 17 directory}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

out="$PWD/build"
mkdir -p "$out/generated" "$out/classes" "$out/dex"
"$ANDROID_BUILD_TOOLS/aapt2" compile --dir res -o "$out/resources.zip"
"$ANDROID_BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
    --java "$out/generated" -o "$out/unsigned.apk" "$out/resources.zip"
mapfile -t sources < <(find src "$out/generated" -name '*.java')
javac --release 8 -classpath "$ANDROID_JAR" -d "$out/classes" "${sources[@]}"
jar cf "$out/classes.jar" -C "$out/classes" .
"$ANDROID_BUILD_TOOLS/d8" --min-api 28 --lib "$ANDROID_JAR" \
    --output "$out/dex" "$out/classes.jar"
jar uf "$out/unsigned.apk" -C "$out/dex" classes.dex
"$ANDROID_BUILD_TOOLS/zipalign" -f 4 "$out/unsigned.apk" "$out/aligned.apk"

key="${PLAIN_HOME_KEYSTORE:-$out/debug.keystore}"
if [[ ! -f "$key" ]]; then
    keytool -genkeypair -keystore "$key" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname 'CN=Android Debug,O=Android,C=US'
fi
"$ANDROID_BUILD_TOOLS/apksigner" sign --ks "$key" --ks-pass pass:android \
    --out "$out/ZIXLauncher.apk" "$out/aligned.apk"
"$ANDROID_BUILD_TOOLS/apksigner" verify "$out/ZIXLauncher.apk"
