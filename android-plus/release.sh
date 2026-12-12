#!/usr/bin/env bash
# Run from a trusted checkout. This stages a release locally and never pushes to GitHub.
set -euo pipefail
cd "$(dirname "$0")"
: "${1:?Provide a short one-line description of the release}"
export BUILD_TOOLS_DIR="${BUILD_TOOLS_DIR:-${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0}"
export OUT_DIR="${OUT_DIR:-$PWD/out}"
export ROBO_LIBS="${ROBO_LIBS:-$PWD/qa/libs}"
python3 - <<'PY'
import json, xml.etree.ElementTree as xml
new = int(xml.parse("AndroidManifest.xml").getroot().get("{http://schemas.android.com/apk/res/android}versionCode"))
with open("updates/latest.json") as f:
    if json.load(f)["versionCode"] >= new:
        raise SystemExit("Set a higher versionCode and a new versionName before building a release.")
PY
python3 qa/deps.py
./build.sh
./qa/run.sh
python3 tools/prepare_release.py --apk "$OUT_DIR/MinaFlix-Plus.apk" --notes "$1"
./qa/run.sh --release
echo "Staged locally. Review the changes before committing the source, versioned APK and signed feed together."
