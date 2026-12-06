#!/usr/bin/env bash
# ============================================================
#  HTML转APK · 手机端转换器 —— 无 Gradle 构建脚本
#  依赖：JDK 17、Android build-tools(aapt2/d8/zipalign/apksigner)、android.jar
# ============================================================
set -e

# ---- 可用环境变量覆盖 ----
: "${JDK:=/usr/lib/jvm/java-17-openjdk-amd64}"       # JDK 目录
: "${SDK:=/opt/android-sdk}"                          # Android SDK 根目录
: "${BT:=build-tools/34.0.0}"                         # build-tools 相对路径
: "${PLATFORM:=platforms/android-34/android.jar}"     # android.jar 相对路径

export PATH="$JDK/bin:$PATH"
AAPT2="$SDK/$BT/aapt2"
D8="$SDK/$BT/d8"
ZIPALIGN="$SDK/$BT/zipalign"
APKSIGNER="$SDK/$BT/apksigner"
ANDROID_JAR="$SDK/$PLATFORM"

for f in "$AAPT2" "$D8" "$ZIPALIGN" "$APKSIGNER" "$ANDROID_JAR" "$JDK/bin/javac" libs/apksigner.jar; do
  [ -e "$f" ] || { echo "缺少依赖：$f"; exit 1; }
done

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
rm -rf build && mkdir -p build/{classes,dex,res,flat}

echo "[1/6] 编译 Java"
javac -source 8 -target 8 -nowarn -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" -cp libs/apksigner.jar \
  -d build/classes \
  src/com/doubao/html2apk/ConverterActivity.java \
  src/com/doubao/html2apk/ApkFileProvider.java \
  src/com/doubao/html2apk/core/MiniApkBuilder.java \
  src/com/doubao/html2apk/core/OnDeviceKeys.java

echo "[2/6] d8 生成 dex（内嵌 apksig 签名库）"
"$D8" --release --min-api 26 --lib "$ANDROID_JAR" --output build/dex \
  $(find build/classes -name '*.class') libs/apksigner.jar

echo "[3/6] aapt2 编译资源"
"$AAPT2" compile --dir app/res -o build/flat
FLATS=$(find build/flat -name '*.flat' | tr '\n' ' ')

echo "[4/6] aapt2 link"
"$AAPT2" link -o build/base.apk \
  -I "$ANDROID_JAR" \
  --manifest app/AndroidManifest.xml \
  -A app/assets \
  $FLATS

echo "[5/6] 并入 classes.dex"
cd build
cp base.apk unsigned.apk
zip -q -X -j unsigned.apk dex/classes.dex
cd "$ROOT"

echo "[6/6] 对齐 + 签名"
"$ZIPALIGN" -f -p 4 build/unsigned.apk build/aligned.apk
"$APKSIGNER" sign \
  --ks keys/app.p12 --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias appkey --v4-signing-enabled false \
  --out build/HTML2APK.apk build/aligned.apk

echo
echo "构建完成：$ROOT/build/HTML2APK.apk"
"$APKSIGNER" verify -v build/HTML2APK.apk | grep -E "Verified using"
"$AAPT2" dump badging build/HTML2APK.apk | head -3
