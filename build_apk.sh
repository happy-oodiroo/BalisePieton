#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
BUILD_TOOLS_VERSION="${BUILD_TOOLS_VERSION:-35.0.0}"
COMPILE_SDK="${COMPILE_SDK:-35}"
BUILD_TOOLS="${SDK_DIR}/build-tools/${BUILD_TOOLS_VERSION}"
PLATFORM_JAR="${SDK_DIR}/platforms/android-${COMPILE_SDK}/android.jar"

SRC_DIR="${PROJECT_DIR}/app/src/main/java"
RES_DIR="${PROJECT_DIR}/app/src/main/res"
MANIFEST="${PROJECT_DIR}/app/src/main/AndroidManifest.xml"

if [ ! -x "${BUILD_TOOLS}/aapt2" ]; then
    echo "ERROR: aapt2 not found at ${BUILD_TOOLS}/aapt2 (SDK_DIR=${SDK_DIR})" >&2
    exit 1
fi
if [ ! -f "${PLATFORM_JAR}" ]; then
    echo "ERROR: android.jar not found at ${PLATFORM_JAR}" >&2
    exit 1
fi

# Extract defaults from AndroidManifest.xml (single source of truth)
read -r MANIFEST_MIN_SDK MANIFEST_TARGET_SDK MANIFEST_VERSION_CODE MANIFEST_VERSION_NAME < <(
    python3 - "${MANIFEST}" << 'PYEOF'
import sys, xml.etree.ElementTree as ET
NS = "{http://schemas.android.com/apk/res/android}"
root = ET.parse(sys.argv[1]).getroot()
uses_sdk = root.find("uses-sdk")
min_sdk = uses_sdk.attrib.get(NS + "minSdkVersion", "24") if uses_sdk is not None else "24"
target_sdk = uses_sdk.attrib.get(NS + "targetSdkVersion", "35") if uses_sdk is not None else "35"
vcode = root.attrib.get(NS + "versionCode", "1")
vname = root.attrib.get(NS + "versionName", "1.0")
print(min_sdk, target_sdk, vcode, vname)
PYEOF
)

MIN_SDK="${MIN_SDK:-${MANIFEST_MIN_SDK}}"
TARGET_SDK="${TARGET_SDK:-${MANIFEST_TARGET_SDK}}"
VERSION_CODE="${VERSION_CODE:-${MANIFEST_VERSION_CODE}}"
VERSION_NAME="${VERSION_NAME:-${MANIFEST_VERSION_NAME}}"

BUILD_DIR="${PROJECT_DIR}/build"
RES_COMPILED="${BUILD_DIR}/res_compiled"
GEN_DIR="${BUILD_DIR}/gen"
CLASSES_DIR="${BUILD_DIR}/classes"
DEX_DIR="${BUILD_DIR}/dex"

KEYSTORE="${KEYSTORE_PATH:-${BUILD_DIR}/balise-release.jks}"
KEYSTORE_ALIAS="${KEYSTORE_ALIAS:-balisepieton}"
KEYSTORE_PASS="${KEYSTORE_PASS:-balise2026}"
KEY_PASS="${KEY_PASS:-${KEYSTORE_PASS}}"
REQUIRE_EXISTING_KEYSTORE="${REQUIRE_EXISTING_KEYSTORE:-false}"

UNSIGNED_APK="${BUILD_DIR}/BalisePieton-unsigned.apk"
ALIGNED_APK="${BUILD_DIR}/BalisePieton-aligned.apk"
FINAL_APK="${OUTPUT_APK:-${PROJECT_DIR}/BalisePieton.apk}"

mkdir -p "$(dirname "${FINAL_APK}")"
rm -rf "${RES_COMPILED}" "${GEN_DIR}" "${CLASSES_DIR}" "${DEX_DIR}" "${UNSIGNED_APK}" "${ALIGNED_APK}" "${FINAL_APK}"
mkdir -p "${RES_COMPILED}" "${GEN_DIR}" "${CLASSES_DIR}" "${DEX_DIR}"

echo "Building Balise Piéton v${VERSION_NAME} (versionCode=${VERSION_CODE}, minSdk=${MIN_SDK}, targetSdk=${TARGET_SDK})..."

echo "[1/6] Compiling resources with aapt2..."
"${BUILD_TOOLS}/aapt2" compile --dir "${RES_DIR}" -o "${RES_COMPILED}/res.zip"

echo "[2/6] Linking resources and generating R.java..."
"${BUILD_TOOLS}/aapt2" link \
    -o "${UNSIGNED_APK}" \
    -I "${PLATFORM_JAR}" \
    --manifest "${MANIFEST}" \
    --java "${GEN_DIR}" \
    --min-sdk-version "${MIN_SDK}" \
    --target-sdk-version "${TARGET_SDK}" \
    --version-code "${VERSION_CODE}" \
    --version-name "${VERSION_NAME}" \
    --replace-version \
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
    --min-api "${MIN_SDK}" \
    --lib "${PLATFORM_JAR}" \
    --output "${DEX_DIR}" \
    ${CLASS_FILES}

echo "[5/6] Packaging classes.dex and aligning APK..."
(cd "${DEX_DIR}" && zip -u "${UNSIGNED_APK}" classes.dex)
"${BUILD_TOOLS}/zipalign" -f -p 4 "${UNSIGNED_APK}" "${ALIGNED_APK}"

echo "[6/6] Signing APK (v1 + v2 + v3)..."
if [ ! -f "${KEYSTORE}" ]; then
    if [ "${REQUIRE_EXISTING_KEYSTORE}" = "true" ]; then
        echo "ERROR: Required release keystore not found at ${KEYSTORE}" >&2
        exit 1
    fi
    echo "Generating local development keystore at ${KEYSTORE}..."
    keytool -genkeypair -noprompt \
        -keystore "${KEYSTORE}" \
        -alias "${KEYSTORE_ALIAS}" \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -storepass "${KEYSTORE_PASS}" \
        -keypass "${KEY_PASS}" \
        -dname "CN=Balise Pieton, OU=Mobile, O=BalisePieton, L=Tunis, C=TN"
fi

"${BUILD_TOOLS}/apksigner" sign \
    --ks "${KEYSTORE}" \
    --ks-key-alias "${KEYSTORE_ALIAS}" \
    --ks-pass "pass:${KEYSTORE_PASS}" \
    --key-pass "pass:${KEY_PASS}" \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --v3-signing-enabled true \
    --out "${FINAL_APK}" \
    "${ALIGNED_APK}"

echo "Verifying APK signature and metadata..."
"${BUILD_TOOLS}/apksigner" verify --verbose "${FINAL_APK}"
"${BUILD_TOOLS}/aapt2" dump badging "${FINAL_APK}" | grep -E "^(package:|minSdkVersion|targetSdkVersion|application-label|locales:|provides-component)" || true
ls -lh "${FINAL_APK}"
