#!/usr/bin/env bash
set -euo pipefail

# Resolves the next release version, git tag, and monotonically increasing versionCode.
# Reads base versionName and versionCode from AndroidManifest.xml and inspects existing git v* tags.
#
# Optional env vars (useful for testing):
#   MANIFEST_PATH   - path to AndroidManifest.xml
#   EXISTING_TAGS   - newline-separated list of existing tags (overrides `git tag -l`)
#   GITHUB_OUTPUT   - if set, appends version, tag, version_code, base_version, auto_incremented

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MANIFEST="${MANIFEST_PATH:-${PROJECT_DIR}/app/src/main/AndroidManifest.xml}"

if [ -n "${EXISTING_TAGS+x}" ]; then
    TAGS_INPUT="${EXISTING_TAGS}"
else
    TAGS_INPUT="$(git -C "${PROJECT_DIR}" tag -l 'v*' || true)"
fi

RESULT=$(
    TAGS_INPUT="${TAGS_INPUT}" python3 - "${MANIFEST}" << 'PYEOF'
import os
import re
import sys
import xml.etree.ElementTree as ET

NS = "{http://schemas.android.com/apk/res/android}"
manifest_path = sys.argv[1]
root = ET.parse(manifest_path).getroot()

base_version = root.attrib.get(NS + "versionName", "").strip()
manifest_code_str = root.attrib.get(NS + "versionCode", "").strip()

if not base_version or not re.match(r"^[0-9]+(\.[0-9]+){1,2}$", base_version):
    sys.stderr.write(f"ERROR: Invalid android:versionName '{base_version}' in {manifest_path}\n")
    sys.exit(1)

if not manifest_code_str.isdigit() or int(manifest_code_str) < 1:
    sys.stderr.write(f"ERROR: Invalid android:versionCode '{manifest_code_str}' in {manifest_path}\n")
    sys.exit(1)

manifest_code = int(manifest_code_str)

raw_tags = [line.strip() for line in os.environ.get("TAGS_INPUT", "").splitlines() if line.strip()]
v_tags = [t for t in raw_tags if re.match(r"^v[0-9]+(\.[0-9]+)*$", t)]
tag_set = set(v_tags)
base_tag = f"v{base_version}"

if base_tag not in tag_set:
    resolved_version = base_version
    resolved_tag = base_tag
    patch_offset = 0
    auto_incremented = "false"
else:
    prefix_re = re.compile(r"^" + re.escape(base_tag) + r"\.([0-9]+)$")
    max_patch = 0
    for t in v_tags:
        m = prefix_re.match(t)
        if m:
            max_patch = max(max_patch, int(m.group(1)))
    patch_offset = max_patch + 1
    resolved_version = f"{base_version}.{patch_offset}"
    resolved_tag = f"v{resolved_version}"
    auto_incremented = "true"

# Guarantee strictly increasing versionCode across both auto-incremented suffixes and manual bumps.
# Historical baseline: v1.7 was built with versionCode 8 when 0 git tags existed.
BASELINE_CODE = 8
effective_code = max(manifest_code + patch_offset, BASELINE_CODE + len(v_tags))

print(f"version={resolved_version}")
print(f"tag={resolved_tag}")
print(f"version_code={effective_code}")
print(f"base_version={base_version}")
print(f"auto_incremented={auto_incremented}")
PYEOF
)

echo "${RESULT}"

if [ -n "${GITHUB_OUTPUT:-}" ]; then
    printf "%s\n" "${RESULT}" >> "${GITHUB_OUTPUT}"
fi
