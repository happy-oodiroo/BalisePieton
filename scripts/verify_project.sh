#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "Running project integrity and localization checks..."

python3 - "${PROJECT_DIR}" << 'PYEOF'
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

project_dir = sys.argv[1]
res_dir = os.path.join(project_dir, "app", "src", "main", "res")
manifest_path = os.path.join(project_dir, "app", "src", "main", "AndroidManifest.xml")

# 1. Validate all XML files parse cleanly
xml_files = sorted(glob.glob(os.path.join(res_dir, "**", "*.xml"), recursive=True))
xml_files.append(manifest_path)
for path in xml_files:
    try:
        ET.parse(path)
    except ET.ParseError as exc:
        sys.stderr.write(f"ERROR: Invalid XML in {path}: {exc}\n")
        sys.exit(1)
print(f"OK: {len(xml_files)} XML files parsed cleanly.")

# 2. Validate manifest versionName & versionCode
NS = "{http://schemas.android.com/apk/res/android}"
manifest_root = ET.parse(manifest_path).getroot()
vname = manifest_root.attrib.get(NS + "versionName", "")
vcode = manifest_root.attrib.get(NS + "versionCode", "")
pkg = manifest_root.attrib.get("package", "")
if not pkg:
    sys.stderr.write("ERROR: Missing package attribute in AndroidManifest.xml\n")
    sys.exit(1)
if not re.match(r"^[0-9]+(\.[0-9]+){1,2}$", vname):
    sys.stderr.write(f"ERROR: Invalid versionName '{vname}' in AndroidManifest.xml\n")
    sys.exit(1)
if not vcode.isdigit() or int(vcode) < 1:
    sys.stderr.write(f"ERROR: Invalid versionCode '{vcode}' in AndroidManifest.xml\n")
    sys.exit(1)
print(f"OK: Manifest package={pkg}, versionName={vname}, versionCode={vcode}")

# 3. Validate strict string key parity across all locales
base_strings_path = os.path.join(res_dir, "values", "strings.xml")
locale_files = sorted(glob.glob(os.path.join(res_dir, "values*", "strings.xml")))
if base_strings_path not in locale_files:
    sys.stderr.write(f"ERROR: Base strings.xml missing at {base_strings_path}\n")
    sys.exit(1)

def read_string_keys(path):
    root = ET.parse(path).getroot()
    keys = []
    for elem in root.findall("string"):
        name = elem.attrib.get("name")
        if not name:
            sys.stderr.write(f"ERROR: Unnamed <string> in {path}\n")
            sys.exit(1)
        keys.append(name)
    if len(keys) != len(set(keys)):
        dups = sorted({k for k in keys if keys.count(k) > 1})
        sys.stderr.write(f"ERROR: Duplicate string keys in {path}: {dups}\n")
        sys.exit(1)
    return set(keys)

base_keys = read_string_keys(base_strings_path)
errors = 0
for lf in locale_files:
    locale_dir = os.path.basename(os.path.dirname(lf))
    keys = read_string_keys(lf)
    missing = sorted(base_keys - keys)
    extra = sorted(keys - base_keys)
    if missing or extra:
        sys.stderr.write(f"ERROR: Locale {locale_dir} mismatch: missing={missing}, extra={extra}\n")
        errors += 1
    else:
        print(f"OK: {locale_dir} ({len(keys)} strings)")

if errors:
    sys.exit(1)

print(f"ALL CHECKS PASSED ({len(locale_files)} locales, {len(base_keys)} string keys each).")
PYEOF
