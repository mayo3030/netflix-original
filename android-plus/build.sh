#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
ROOT="$PWD"
: "${MINA_KEYSTORE:?Set an absolute path to the private PKCS12 file}"
: "${MINA_KEYPASS_FILE:?Set an absolute path to its password file}"
for key_input in "$MINA_KEYSTORE" "$MINA_KEYPASS_FILE"; do
  if [[ "$key_input" != /* || ! -f "$key_input" || ! -r "$key_input" || ! -s "$key_input" || "$(realpath -- "$key_input")" == "$ROOT"/* ]]; then
    echo "Signing inputs must be readable, non-empty files outside this project." >&2
    exit 1
  fi
done
BT="${BUILD_TOOLS_DIR:-${ANDROID_HOME:?Set ANDROID_HOME or BUILD_TOOLS_DIR}/build-tools/35.0.0}"
ANDROID="${ANDROID_JAR:-${ANDROID_HOME:?Set ANDROID_HOME or ANDROID_JAR}/platforms/android-35/android.jar}"
OUT="${OUT_DIR:-$ROOT/out}"
mkdir -p "$OUT"
OUT=$(realpath -- "$OUT")
WORK=$(mktemp -d "$OUT/.build.XXXXXXXX")
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK"/{classes,gen,dex,assets}
cd "$WORK"

# Use only the committed ZIP for artwork, even when an old extracted tree exists locally.
cp -R "$ROOT/assets/fonts" assets/
cp "$ROOT/assets/"{titles.tsv,collections.tsv,report.tsv} assets/
python3 - "$ROOT/artwork.zip" <<'PY'
from pathlib import Path
import hashlib, re, stat, sys, zipfile
with open(sys.argv[1], "rb") as src:
    if hashlib.sha256(src.read()).hexdigest() != "000d7ba72de302aa6ca4f0408845fe516c0d49720a894f9e744efba4253837ba":
        raise SystemExit("Artwork checksum mismatch")
    src.seek(0)
    with zipfile.ZipFile(src) as z:
        for item in z.infolist():
            if item.filename in ("img/", "banners/"):
                continue
            if (not re.fullmatch(r"(img|banners)/[0-9]{6,11}\.webp", item.orig_filename)
                    or stat.S_ISLNK(item.external_attr >> 16)):
                raise SystemExit("Unexpected entry in artwork.zip")
            dest = Path("assets") / item.filename
            dest.parent.mkdir(exist_ok=True)
            with dest.open("xb") as out:
                out.write(z.read(item))
PY

"$BT/aapt2" compile --dir "$ROOT/res" -o res.zip
"$BT/aapt2" link --manifest "$ROOT/AndroidManifest.xml" -I "$ANDROID" --java gen -A assets -0 webp -o base.apk res.zip
mapfile -t javaFiles < <(find "$ROOT/src" "$WORK/gen" -type f -name '*.java' | sort)
if [[ -n "${ECJ_JAR:-}" ]]; then
  java -jar "$ECJ_JAR" -8 -proc:none -encoding UTF-8 -classpath "$ANDROID" -d classes "${javaFiles[@]}"
else
  javac -source 8 -target 8 -proc:none -encoding UTF-8 -bootclasspath "$ANDROID" -d classes "${javaFiles[@]}"
fi
(cd classes && zip -qr ../app.jar .)
"$BT/d8" --lib "$ANDROID" --min-api 26 --release --output dex app.jar
(cd dex && zip -q ../base.apk classes*.dex)
"$BT/zipalign" -f -p 4 base.apk ready.apk
# The minaflix key and its PKCS12 store share the same password.
"$BT/apksigner" sign --ks "$MINA_KEYSTORE" --ks-type PKCS12 --ks-key-alias minaflix \
  --ks-pass "file:$MINA_KEYPASS_FILE" --v4-signing-enabled false --out signed.apk ready.apk </dev/null
"$BT/apksigner" verify --verbose --print-certs signed.apk
"$BT/zipalign" -c -p 4 signed.apk
"$BT/aapt2" dump permissions signed.apk
mv app.jar "$OUT/app.jar"
mv signed.apk "$OUT/MinaFlix-Plus.apk"
