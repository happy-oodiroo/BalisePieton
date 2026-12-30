#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="${SDK_DIR}/build-tools/35.0.0"
PLATFORM_JAR="${SDK_DIR}/platforms/android-35/android.jar"

SRC_DIR="${PROJECT_DIR}/app/src/main/java"
RES_DIR="${PROJECT_DIR}/app/src/main/res"
MANIFEST="${PROJECT_DIR}/app/src/main/AndroidManifest.xml"

BUILD_DIR="${PROJECT_DIR}/build"
RES_COMPILED="${BUILD_DIR}/res_compiled"
GEN_DIR="${BUILD_DIR}/gen"
CLASSES_DIR="${BUILD_DIR}/classes"
DEX_DIR="${BUILD_DIR}/dex"
KEYSTORE="${BUILD_DIR}/balise-release.jks"
UNSIGNED_APK="${BUILD_DIR}/BalisePieton-unsigned.apk"
ALIGNED_APK="${BUILD_DIR}/BalisePieton-aligned.apk"
FINAL_APK="${PROJECT_DIR}/BalisePieton.apk"

rm -rf "${RES_COMPILED}" "${GEN_DIR}" "${CLASSES_DIR}" "${DEX_DIR}" "${UNSIGNED_APK}" "${ALIGNED_APK}" "${FINAL_APK}"
mkdir -p "${RES_COMPILED}" "${GEN_DIR}" "${CLASSES_DIR}" "${DEX_DIR}"

echo "[1/6] Compiling resources with aapt2..."
"${BUILD_TOOLS}/aapt2" compile --dir "${RES_DIR}" -o "${RES_COMPILED}/res.zip"

echo "[2/6] Linking resources and generating R.java..."
"${BUILD_TOOLS}/aapt2" link \
    -o "${UNSIGNED_APK}" \
    -I "${PLATFORM_JAR}" \
    --manifest "${MANIFEST}" \
    --java "${GEN_DIR}" \
    --min-sdk-version 24 \
    --target-sdk-version 35 \
    --version-code 8 \
    --version-name "1.7" \
    "${RES_COMPILED}/res.zip"

echo "[3/6] Compiling Java sources..."
find "${SRC_DIR}" "${GEN_DIR}" -name "*.java" > "${BUILD_DIR}/sources.txt"
javac --release 11 \
    -classpath "${PLATFORM_JAR}" \
    -d "${CLASSES_DIR}" \
    @"${BUILD_DIR}/sources.txt"

echo "[4/6] Converting bytecode to DEX with d8..."
CLASS_FILES=$(find "${CLASSES_DIR}" -name "*.class")
"${BUILD_TOOLS}/d8" \
    --min-api 24 \
    --lib "${PLATFORM_JAR}" \
    --output "${DEX_DIR}" \
    ${CLASS_FILES}

echo "[5/6] Packaging classes.dex and aligning APK..."
(cd "${DEX_DIR}" && zip -u "${UNSIGNED_APK}" classes.dex)
"${BUILD_TOOLS}/zipalign" -f -p 4 "${UNSIGNED_APK}" "${ALIGNED_APK}"

echo "[6/6] Signing APK (v1 + v2 + v3)..."
if [ ! -f "${KEYSTORE}" ]; then
    keytool -genkeypair -v \
        -keystore "${KEYSTORE}" \
        -alias balisepieton \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -storepass balise2026 \
        -keypass balise2026 \
        -dname "CN=Balise Pieton, OU=Mobile, O=BalisePieton, L=Tunis, C=TN"
fi

"${BUILD_TOOLS}/apksigner" sign \
    --ks "${KEYSTORE}" \
    --ks-key-alias balisepieton \
    --ks-pass pass:balise2026 \
    --key-pass pass:balise2026 \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --v3-signing-enabled true \
    --out "${FINAL_APK}" \
    "${ALIGNED_APK}"

echo "Verifying APK signature and metadata..."
"${BUILD_TOOLS}/apksigner" verify --verbose "${FINAL_APK}"
"${BUILD_TOOLS}/aapt2" dump badging "${FINAL_APK}" | grep -E "^(package:|minSdkVersion|targetSdkVersion|application-label|locales:|provides-component)" || true
ls -lh "${FINAL_APK}"
