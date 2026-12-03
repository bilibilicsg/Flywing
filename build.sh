#!/bin/bash
# 用法: ./build.sh <versionCode> <versionName>
set -e
VC=${1:-1}; VN=${2:-1.0}
PKG=com.flywing.CSG

JDK=${JDK:-$JAVA_HOME}
AAPT2=${AAPT2:-aapt2}
ANDROID_JAR=${ANDROID_JAR:-android.jar}
R8=${R8:-tools/r8.jar}
APKSIG=${APKSIG:-tools/apksig.jar}
KEYSTORE=${KEYSTORE:-release.p12}
PASS=${PASS:-changeit}

rm -rf b out dex && mkdir -p b/gen out dex

# 1) 资源与清单
"$AAPT2" compile --dir res -o b/res.zip
"$AAPT2" link -o b/base.apk -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml --java b/gen \
  --rename-manifest-package $PKG \
  --min-sdk-version 26 --target-sdk-version 33 \
  --version-code "$VC" --version-name "$VN" b/res.zip

# 2) Java -> dex
"$JDK/bin/javac" -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -nowarn \
  -d out $(find src b/gen -name '*.java')
"$JDK/bin/java" -cp "$R8" com.android.tools.r8.D8 --release --min-api 26 \
  --lib "$ANDROID_JAR" --output dex $(find out -name '*.class')

# 3) 打包（含 native 库，4 字节对齐）
python3 tools/pack.py b/base.apk libs/arm64-v8a dex/classes.dex app-unsigned.apk

# 4) 签名
"$JDK/bin/javac" -cp "$APKSIG" -d out tools/Sign.java
"$JDK/bin/java" -cp "$APKSIG:out" Sign app-unsigned.apk Feiyi.apk "$KEYSTORE" "$PASS" feiyi
echo "OK -> Feiyi.apk"
