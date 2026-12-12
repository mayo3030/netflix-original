#!/usr/bin/env python3
"""Stage one verified APK and a signed release feed. No uploads or Git writes."""
import argparse
import base64
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import padding, rsa
from cryptography.hazmat.primitives.serialization import pkcs12

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "updates"
LATEST = OUT / "latest.json"
PACKAGE = "com.minaflix.updatable"
FIELDS = ("package", "versionCode", "versionName", "size", "sha256", "certSha256", "notes")
MAX_BYTES = 64 * 1024 * 1024


def require(check, message):
    if not check:
        raise ValueError(message)


def private_input(name):
    path = Path(os.environ[name])
    require(path.is_absolute() and path.is_file() and ROOT not in path.resolve().parents,
            name + " must point to an external file via an absolute path")
    return path.read_bytes()


def payload(entry):
    require(entry["package"] == PACKAGE, "Unexpected application ID")
    code = entry["versionCode"]
    require(type(code) is int and 0 < code <= 2100000000, "Invalid version code")
    require(re.fullmatch(r"[0-9]{1,9}(?:\.[0-9]{1,9}){2}", entry["versionName"]), "Invalid version name")
    require(type(entry["size"]) is int and 0 < entry["size"] <= MAX_BYTES, "Unexpected APK size")
    for field in ("sha256", "certSha256"):
        require(re.fullmatch(r"[0-9a-f]{64}", entry[field]), "Invalid digest")
    note = entry["notes"]
    require(isinstance(note, str) and note.strip() and len(note.encode("utf-16-le")) <= 600
            and note.isprintable(), "Notes must fit a single printable line of 1–300 characters")
    return ("MinaFlixPlus/v1\n" + "\n".join(str(entry[k]) for k in FIELDS)).encode("utf-8")


def apkname(code):
    return OUT / f"MinaFlix-Plus-{code}.apk"


def one_of_each(pairs):
    result = dict(pairs)
    require(len(result) == len(pairs), "Duplicate metadata keys")
    return result


def check_previous(entry, public_key):
    require(not LATEST.is_symlink(), "Unexpected feed symlink")
    artifacts = set()
    for path in OUT.glob("MinaFlix-Plus-*.apk"):
        match = re.fullmatch(r"MinaFlix-Plus-([1-9][0-9]*)\.apk", path.name)
        require(match and path.is_file() and not path.is_symlink(), "Unexpected release artifact")
        artifacts.add(int(match[1]))
    if not LATEST.exists():
        require(not artifacts, "Existing APKs with missing feed, restore it before updating")
        return
    require(LATEST.stat().st_size <= 16384, "Previous feed too large")
    old = json.loads(LATEST.read_text(encoding="utf-8"), object_pairs_hook=one_of_each)
    require(set(old) == {*FIELDS, "signature"}, "Unexpected feed schema")
    require(old["certSha256"] == entry["certSha256"], "Publisher certificate changed")
    public_key.verify(base64.b64decode(old["signature"], validate=True), payload(old),
                      padding.PKCS1v15(), hashes.SHA256())
    code = old["versionCode"]
    require(artifacts and max(artifacts) == code, "Missing or out-of-order release artifact")
    prev = apkname(code)
    require(prev.stat().st_size == old["size"]
            and hashlib.sha256(prev.read_bytes()).hexdigest() == old["sha256"],
            "Previous APK does not match the signed feed")
    require(entry["versionCode"] > code or
            (entry["versionCode"] == code and entry["sha256"] == old["sha256"]),
            "Version codes can only be reused for the exact same APK")


def android_tool(tool, *args):
    sdk = Path(os.environ["BUILD_TOOLS_DIR"])
    return subprocess.check_output([str(sdk / tool), *args], text=True,
                                   stdin=subprocess.DEVNULL, timeout=120)


def stage(apk, notes):
    secret = private_input("MINA_KEYPASS_FILE").rstrip(b"\r\n")
    require(secret and b"\r" not in secret and b"\n" not in secret, "Expected one key password")
    key, cert, _ = pkcs12.load_key_and_certificates(private_input("MINA_KEYSTORE"), secret)
    require(isinstance(key, rsa.RSAPrivateKey) and key.key_size >= 2048 and cert,
            "Expected a signed RSA identity")
    fingerprint = cert.fingerprint(hashes.SHA256()).hex()
    require(apk.is_file() and 0 < apk.stat().st_size <= MAX_BYTES, "Invalid APK")
    raw = apk.read_bytes()
    require(not OUT.is_symlink(), "Unexpected output symlink")
    OUT.mkdir(exist_ok=True)
    # Stage a frozen copy before invoking the Android tools, in the same filesystem.
    with tempfile.TemporaryDirectory(dir=OUT) as folder:
        draft = Path(folder) / "check.apk"
        draft.write_bytes(raw)
        result = android_tool("apksigner", "verify", "--verbose", "--print-certs", str(draft))
        signers = re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-fA-F]+)$",
                             result, re.MULTILINE)
        require(len(signers) == 1 and signers[0].lower() == fingerprint, "APK signer mismatch")
        require("Verified using v2 scheme (APK Signature Scheme v2): true" in result,
                "The APK must verify with the v2 signing scheme")
        header = android_tool("aapt2", "dump", "badging", str(draft))
        info = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'",
                         header, re.MULTILINE)
        require(info, "Cannot read Android package version")
        entry = dict(package=info[1], versionCode=int(info[2]), versionName=info[3],
                     size=len(raw), sha256=hashlib.sha256(raw).hexdigest(),
                     certSha256=fingerprint, notes=notes)
        data = payload(entry)
        signature = key.sign(data, padding.PKCS1v15(), hashes.SHA256())
        cert.public_key().verify(signature, data, padding.PKCS1v15(), hashes.SHA256())
        entry["signature"] = base64.b64encode(signature).decode("ascii")
        manifest = Path(folder) / "latest.json"
        manifest.write_text(json.dumps(entry, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        fd = os.open(OUT, os.O_RDONLY | os.O_DIRECTORY)
        try:
            fcntl.flock(fd, fcntl.LOCK_EX)
            check_previous(entry, cert.public_key())
            final = apkname(entry["versionCode"])
            added = not final.exists()
            if added:
                os.link(draft, final)
            else:
                require(final.read_bytes() == raw, "Refusing to replace a published APK")
            try:
                os.replace(manifest, LATEST)
            except OSError:
                if added:
                    final.unlink()
                raise
        finally:
            os.close(fd)
    print(f"Staged {final.name} and latest.json. SHA-256 {entry['sha256']}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--notes", required=True)
    args = parser.parse_args()
    try:
        stage(args.apk, args.notes)
    except Exception as error:
        raise SystemExit(f"Release stopped ({type(error).__name__}): {error}") from None
