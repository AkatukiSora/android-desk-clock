#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to the Android API 28 android.jar}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to the Android SDK Build Tools directory}"
: "${APK_KEYSTORE:?Set APK_KEYSTORE to the signing keystore path}"
APK_KEY_ALIAS="${APK_KEY_ALIAS:-deskclock}"

work="$(mktemp -d)"
trap 'rm -r "$work"' EXIT
mkdir -p "$work/classes" "$work/dex" build

"$BUILD_TOOLS/aapt2" compile --dir res -o "$work/resources.zip"
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
    -o "$work/unsigned.apk" "$work/resources.zip"
sources=(src/local/deskclock/*.java)
boot_classpath="$ANDROID_JAR:$BUILD_TOOLS/core-lambda-stubs.jar"
if [[ -n "${ECJ_JAR:-}" ]]; then
    java -jar "$ECJ_JAR" -source 8 -target 8 -encoding UTF-8 -bootclasspath "$boot_classpath" \
        -d "$work/classes" "${sources[@]}"
else
    javac -source 8 -target 8 -encoding UTF-8 -bootclasspath "$boot_classpath" \
        -d "$work/classes" "${sources[@]}"
fi
"$BUILD_TOOLS/d8" --min-api 28 --lib "$ANDROID_JAR" --output "$work/dex" \
    "$work"/classes/local/deskclock/*.class
zip -q -j "$work/unsigned.apk" "$work/dex/classes.dex"
"$BUILD_TOOLS/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
sign_options=(--ks "$APK_KEYSTORE" --ks-key-alias "$APK_KEY_ALIAS" --v4-signing-enabled false)
if [[ -n "${APK_KEYSTORE_PASSWORD:-}" ]]; then
    sign_options+=(--ks-pass env:APK_KEYSTORE_PASSWORD)
fi
"$BUILD_TOOLS/apksigner" sign "${sign_options[@]}" --out build/desk-clock.apk "$work/aligned.apk"
"$BUILD_TOOLS/apksigner" verify build/desk-clock.apk
