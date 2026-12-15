#!/usr/bin/env bash
# Build SITH OS APK on ARM Linux without aapt2.
# Needs: jdk17, python-pillow, ~/android-sdk/{android-34/android.jar, android-14/lib/d8.jar, android-14/lib/apksigner.jar}
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
SDK="${SDK:-$HOME/android-sdk}"
ANDROID_JAR="$SDK/android-34/android.jar"
D8="$SDK/android-14/lib/d8.jar"
SIGNER="$SDK/android-14/lib/apksigner.jar"
B="$HERE/build"
KS="$HERE/sithos.keystore"
OUT="$HERE/dist/SITH-OS.apk"

mkdir -p "$B/classes" "$B/stage" "$HERE/dist"
find "$B/classes" -name '*.class' -delete

echo "== javac"
mkdir -p "$B/stubs"
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -Xlint:-options -d "$B/stubs" "$HERE"/tools/stubs/java/lang/invoke/*.java
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR:$B/stubs" -cp "$(ls "$HERE"/vendor/shizuku/*.jar | paste -sd:)" -Xlint:-options -encoding UTF-8 \
  -d "$B/classes" $(find "$HERE/app/java" ${EXTRA:-} -name '*.java')

echo "== d8"
java -cp "$D8" com.android.tools.r8.D8 --release --min-api 26 --lib "$ANDROID_JAR" \
  --output "$B/stage" "$HERE"/vendor/shizuku/*.jar $(find "$B/classes" -name '*.class')

echo "== manifest, resources, icon"
python3 "$HERE/tools/apkres.py" "$B/stage"

echo "== zip"
python3 "$HERE/tools/zipapk.py" "$B/unsigned.apk" "$B/stage" "$HERE/app/assets"

if [ ! -f "$KS" ]; then
  echo "== new signing key"
  keytool -genkeypair -keystore "$KS" -alias sithos -keyalg RSA -keysize 2048 -validity 36500 \
    -storepass sithos1 -keypass sithos1 -dname "CN=SITH OS"
fi

echo "== sign"
java -jar "$SIGNER" sign --ks "$KS" --ks-key-alias sithos --ks-pass pass:sithos1 --key-pass pass:sithos1 \
  --out "$OUT" "$B/unsigned.apk"
java -jar "$SIGNER" verify --verbose "$OUT" | head -6
ls -la "$OUT"
