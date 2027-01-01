#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to the Android API 28 android.jar}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to the Android SDK Build Tools directory}"
APK_KEY_ALIAS="${APK_KEY_ALIAS:-deskclock}"
if [[ "${APK_UNSIGNED:-0}" != 1 ]]; then
    : "${APK_KEYSTORE:?Set APK_KEYSTORE to the signing keystore path}"
fi

work="$(mktemp -d)"
trap 'rm -r "$work"' EXIT
mkdir -p "$work/classes" "$work/dex" build

version="${APK_VERSION_NAME:-0.0.0-dev}"
code="${APK_VERSION_CODE:-1}"
package="$(sed -n 's/.*package="\([^"]*\)".*/\1/p' AndroidManifest.xml)"
if commit="$(git rev-parse --short=12 HEAD 2>/dev/null)"; then
    version="$version+$commit"
    if ! git diff-index --quiet HEAD --; then
        version="$version.dirty"
    fi
fi
link_options=(--version-name "$version" --version-code "$code")
if [[ -n "${APK_PACKAGE_SUFFIX:-}" ]]; then
    if [[ ! "$APK_PACKAGE_SUFFIX" =~ ^\.(rc|pr[1-9][0-9]*)$ ]]; then
        printf 'Invalid APK_PACKAGE_SUFFIX: %s\n' "$APK_PACKAGE_SUFFIX" >&2
        exit 1
    fi
    package="$package$APK_PACKAGE_SUFFIX"
    link_options+=(--rename-manifest-package "$package")
fi
cp -R res "$work/res"
case "${APK_PACKAGE_SUFFIX:-}" in
    .rc) label="置き時計 RC" ;;
    .pr*) label="置き時計 PR #${APK_PACKAGE_SUFFIX#.pr}" ;;
    *) label="置き時計" ;;
esac
mkdir -p "$work/res/values"
printf '<resources><string name="app_name">%s</string></resources>\n' "$label" > "$work/res/values/app_name.xml"
"$BUILD_TOOLS/aapt2" compile --dir "$work/res" -o "$work/resources.zip"
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
    "${link_options[@]}" -o "$work/unsigned.apk" "$work/resources.zip"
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
if [[ "${APK_UNSIGNED:-0}" == 1 ]]; then
    apk=build/desk-clock-unsigned.apk
    cp "$work/aligned.apk" "$apk"
else
    apk=build/desk-clock.apk
    sign_options=(--ks "$APK_KEYSTORE" --ks-key-alias "$APK_KEY_ALIAS" --v4-signing-enabled false)
    if [[ -n "${APK_KEYSTORE_PASSWORD:-}" ]]; then
        sign_options+=(--ks-pass env:APK_KEYSTORE_PASSWORD)
    fi
    "$BUILD_TOOLS/apksigner" sign "${sign_options[@]}" --out "$apk" "$work/aligned.apk"
    "$BUILD_TOOLS/apksigner" verify "$apk"
fi
badging="$("$BUILD_TOOLS/aapt2" dump badging "$apk")"
expected="package: name='$package' versionCode='$code' versionName='$version'"
if [[ "$badging" != "$expected "* ]]; then
    printf 'APK package or version did not match: expected %s\n' "$expected" >&2
    exit 1
fi
