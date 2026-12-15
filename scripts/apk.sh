#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
: "${JAVA_HOME:?Set JAVA_HOME to a JDK}"
: "${SIGN_STORE:?Set SIGN_STORE to an Android signing keystore}"
: "${SIGN_PASS:?Set SIGN_PASS to its password}"
export PATH="$JAVA_HOME/bin:$PATH"
bt="$ANDROID_HOME/build-tools/35.0.0"
platform="$ANDROID_HOME/platforms/android-35/android.jar"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
mkdir -p "$out/assets/licenses" "$out/generated" "$out/classes" "$out/dex" build
cp NOTICE.txt LICENSE licenses/*.txt "$out/assets/licenses/"
code="${VERSION_CODE:-1}"
name="${VERSION_NAME:-1.0.0}"
[[ "$code" =~ ^[1-9][0-9]*$ && "$name" =~ ^[0-9]+[.][0-9]+[.][0-9]+$ ]]
sed -E "s/versionCode=\"[0-9]+\"/versionCode=\"$code\"/; s/versionName=\"[^\"]+\"/versionName=\"$name\"/" android/AndroidManifest.xml > "$out/AndroidManifest.xml"
"$bt/aapt2" compile --dir android/res -o "$out/resources.zip"
"$bt/aapt2" link -I "$platform" --manifest "$out/AndroidManifest.xml" -A "$out/assets" --java "$out/generated" -o "$out/base.apk" "$out/resources.zip"
find android/src "$out/generated" -name '*.java' > "$out/sources"
javac --release 11 -encoding UTF-8 -classpath "$platform" -d "$out/classes" @"$out/sources"
jar cf "$out/classes.jar" -C "$out/classes" .
"$bt/d8" --release --min-api 26 --lib "$platform" --output "$out/dex" "$out/classes.jar"
(cd "$out/dex" && zip -q "$out/base.apk" classes.dex)
for abi in arm64-v8a armeabi-v7a x86_64 x86; do
    (cd build && zip -q "$out/base.apk" "lib/$abi/libvoidcore.so")
done
"$bt/zipalign" -P 16 -f 4 "$out/base.apk" "$out/aligned.apk"
"$bt/apksigner" sign --ks "$SIGN_STORE" --ks-key-alias void --ks-pass env:SIGN_PASS --key-pass env:SIGN_PASS --out build/VOID.apk "$out/aligned.apk"
"$bt/apksigner" verify --verbose build/VOID.apk
