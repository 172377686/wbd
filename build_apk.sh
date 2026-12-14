#!/usr/bin/env bash
# 不依赖 Android Studio，直接产出可安装的已签名 APK。
# 依赖：java(JRE 11+)、curl、unzip、python3、keytool。
# 若本机已有 Android SDK，可用：TOOLS=/path/to/android-sdk bash build_apk.sh
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
SRC="$HERE/app/src/main"
OUT="$HERE/build"
TOOLS="${TOOLS:-$HERE/.tools}"
MIRROR="https://mirrors.cloud.tencent.com/AndroidSDK"
MAVEN="https://mirrors.cloud.tencent.com/nexus/repository/maven-public"

mkdir -p "$OUT" "$TOOLS"

pick() { find "$TOOLS" -type f -name "$1" 2>/dev/null | head -1; }

AAPT2="$(pick aapt2)"
ANDROID_JAR="$(pick android.jar)"
D8JAR="$(pick d8.jar)"
APKJAR="$(pick apksigner.jar)"
ZIPALIGN="$(pick zipalign)"
ECJ="$(pick 'ecj*.jar')"

if [ -z "$AAPT2" ] || [ -z "$ANDROID_JAR" ] || [ -z "$D8JAR" ]; then
  echo "[1/7] 下载 Android build-tools / platform ..."
  curl -fL --retry 2 -o "$TOOLS/bt.zip" "$MIRROR/build-tools_r34-linux.zip"
  curl -fL --retry 2 -o "$TOOLS/plat.zip" "$MIRROR/platform-35_r02.zip"
  unzip -q -o "$TOOLS/bt.zip" -d "$TOOLS/bt"
  mkdir -p "$TOOLS/android"
  unzip -p "$TOOLS/plat.zip" "android-35/android.jar" > "$TOOLS/android/android.jar"
  AAPT2="$(pick aapt2)"
  ANDROID_JAR="$(pick android.jar)"
  D8JAR="$(pick d8.jar)"
  APKJAR="$(pick apksigner.jar)"
  ZIPALIGN="$(pick zipalign)"
fi
if [ -z "$ECJ" ]; then
  echo "[2/7] 下载 Java 编译器 ..."
  curl -fL --retry 2 -o "$TOOLS/ecj.jar" \
    "$MAVEN/org/eclipse/jdt/ecj/3.26.0/ecj-3.26.0.jar"
  ECJ="$TOOLS/ecj.jar"
fi
chmod +x "$AAPT2" "$ZIPALIGN"

# build-tools 里的 native 工具依赖同包 lib64 中的 libc++.so
LIBCXX="$(find "$TOOLS" -type f -name 'libc++.so' 2>/dev/null | head -1)"
if [ -n "$LIBCXX" ]; then
  export LD_LIBRARY_PATH="$(dirname "$LIBCXX"):${LD_LIBRARY_PATH:-}"
fi

rm -rf "$OUT/classes" "$OUT/dex" "$OUT/gen" "$OUT/res.zip" \
       "$OUT/base.apk" "$OUT/aligned.apk"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen"

# 资源必须先链接：--java 生成的 R.java 是 Java 源码的一部分
echo "[3/7] 编译资源并链接 APK 骨架（生成 R.java）..."
"$AAPT2" compile --dir "$SRC/res" -o "$OUT/res.zip"
"$AAPT2" link \
  --manifest "$SRC/AndroidManifest.xml" \
  -I "$ANDROID_JAR" \
  --min-sdk-version 21 --target-sdk-version 30 \
  --version-code 14 --version-name 2.12 \
  --java "$OUT/gen" \
  -o "$OUT/base.apk" \
  "$OUT/res.zip"
test -f "$OUT/gen/com/yuanbao/weiboimg/R.java" || {
  echo "错误：aapt2 未生成 R.java"; exit 1; }

echo "[4/7] 编译 Java 源码（含 R.java）..."
java -jar "$ECJ" -source 1.8 -target 1.8 -encoding UTF-8 -nowarn -proc:none \
  -classpath "$ANDROID_JAR" -d "$OUT/classes" \
  $(find "$SRC/java" "$OUT/gen" -name '*.java' -type f)

echo "[5/7] class -> classes.dex ..."
java -cp "$D8JAR" com.android.tools.r8.D8 \
  --lib "$ANDROID_JAR" --min-api 21 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class' -type f)

echo "[6/7] 合并 dex 并对齐 ..."
python3 - "$OUT/base.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
PY
"$ZIPALIGN" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "[7/7] 生成调试密钥并签名 ..."
KS="$OUT/debug.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storetype PKCS12 \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=WeiboImageDownloader, OU=Yuanbao, O=Yuanbao, L=Shenzhen, ST=Guangdong, C=CN"
fi
java -jar "$APKJAR" sign \
  --ks "$KS" --ks-type PKCS12 --ks-key-alias androiddebugkey \
  --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true \
  --min-sdk-version 21 \
  --out "$HERE/WeiboImageDownloader.apk" "$OUT/aligned.apk"
java -jar "$APKJAR" verify --verbose "$HERE/WeiboImageDownloader.apk"

# 未启用 v4 签名，删除 apksigner 顺带生成的 sidecar
rm -f "$HERE/WeiboImageDownloader.apk.idsig"
echo "完成：$HERE/WeiboImageDownloader.apk"
