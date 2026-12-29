#!/bin/zsh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
BUILD_TOOLS="${ANDROID_BUILD_TOOLS:-$(ls -d "$SDK/build-tools/"* | sort -V | tail -n 1)}"
ANDROID_JAR="${ANDROID_JAR:-$(ls -d "$SDK/platforms/android-"*/android.jar | sort -V | tail -n 1)}"
OUT="$ROOT/build"

rm -rf "$OUT"
mkdir -p "$OUT/stub_classes" "$OUT/app_classes" "$OUT/dex" "$OUT/res_flat"

# 1. Compile Xposed API stubs (compile-only, not packaged into DEX)
javac --release 11 -d "$OUT/stub_classes" \
  "$ROOT/stubs/de/robv/android/xposed/IXposedHookLoadPackage.java" \
  "$ROOT/stubs/de/robv/android/xposed/XC_MethodHook.java" \
  "$ROOT/stubs/de/robv/android/xposed/XposedBridge.java" \
  "$ROOT/stubs/de/robv/android/xposed/XposedHelpers.java" \
  "$ROOT/stubs/de/robv/android/xposed/callbacks/XC_LoadPackage.java"

# 2. Compile module sources
javac --release 11 \
  -cp "$ANDROID_JAR:$OUT/stub_classes" \
  -d "$OUT/app_classes" \
  "$ROOT/src/io/github/local/gesturefix/HookMain.java"

# 3. Convert module classes to DEX
"$BUILD_TOOLS/d8" \
  --min-api 30 \
  --lib "$ANDROID_JAR" \
  --output "$OUT/dex" \
  "$OUT/app_classes/io/github/local/gesturefix/"*.class

# 4. Compile resources & package APK with aapt2
"$BUILD_TOOLS/aapt2" compile --dir "$ROOT/res" -o "$OUT/res_flat/res.zip"
"$BUILD_TOOLS/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  -A "$ROOT/assets" \
  -o "$OUT/unsigned.apk" \
  "$OUT/res_flat/res.zip"

# 5. Add classes.dex into APK
(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)

# 6. Zipalign
"$BUILD_TOOLS/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# 7. Sign APK with local keystore (override via KEYSTORE env var for release signing)
KEYSTORE="${KEYSTORE:-$ROOT/debug.keystore}"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android -keypass android \
    -alias oplusgesturefix \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=OplusGestureFix,O=Local,C=US" >/dev/null 2>&1
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --ks-key-alias oplusgesturefix \
  --out "$OUT/OplusGestureFix.apk" \
  "$OUT/aligned.apk"

"$BUILD_TOOLS/apksigner" verify "$OUT/OplusGestureFix.apk"
ls -lh "$OUT/OplusGestureFix.apk"
