#!/usr/bin/env python3
"""Offline structural consistency check for MinaFlix Plus ZIP exports.

Only checks bytes and declared signing metadata. No Android code is run.
Requires Python 3.10+ and morluto/rea 7.0.0.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import stat
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib

MIB = 1024 * 1024
MAX_APKS = 128
MAX_TOTAL = 1024 * MIB
MAX_FILE = 512 * MIB
HEX = re.compile(r"[0-9a-f]{64}")
META = {"manifest.json", "SHA256SUMS"}


class CheckFailure(ValueError):
    """Safe diagnostic with no archive-provided strings or local paths."""


def require(condition, message):
    if not condition:
        raise CheckFailure(message)


def rea_command(chosen):
    bin_path = chosen or shutil.which("rea")
    require(bin_path, "Install rea-agents 7.0.0 first, or pass --rea PATH.")
    exe = Path(bin_path).resolve(strict=True)
    require(exe.is_file(), "REA must be a file.")
    # Call Node directly on Windows. Never feed file paths to a batch shell.
    if exe.suffix.lower() in (".bat", ".cmd", ".ps1"):
        candidates = (exe.parent / "node_modules", exe.parent.parent)
        exe = next((p / "rea-agents/scripts/rea.mjs" for p in candidates
                    if (p / "rea-agents/scripts/rea.mjs").is_file()), None)
        require(exe, "Pass --rea with the full path to scripts/rea.mjs.")
    if exe.suffix.lower() == ".mjs":
        node = shutil.which("node")
        require(node, "Node.js was not found.")
        return [str(Path(node).resolve()), str(exe)]
    require(os.name != "nt" or exe.suffix.lower() == ".exe", "Unsupported launcher.")
    return [str(exe)]


def call_rea(cmd, workdir, *args):
    # All parameters except the explicitly chosen executable are fixed or generated.
    r = subprocess.run([*cmd, *args], shell=False, cwd=workdir, timeout=120,
                       stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                       stderr=subprocess.DEVNULL, check=False)
    require(r.returncode == 0, "REA could not inspect the file. Check REA and Node.js versions.")
    return r.stdout


def inspect_signers(document, digest):
    """Return signer identities declared by each supported signing scheme."""
    result = document["normalized_result"]
    require(result["artifact"]["sha256"] == digest, "REA analyzed different bytes.")
    require(result["posture"]["self_consistent"] is True, "Signing metadata is inconsistent.")
    declared = {}
    for scheme in ("v2", "v3", "v3.1"):
        info = result["schemes"].get(scheme)
        if not info or not info["present"]:
            continue
        fingerprints = []
        for signer in info["signers"]:
            fingerprint = signer["certificate"]["sha256_fingerprint"]
            require(HEX.fullmatch(fingerprint), "No readable certificate fingerprint.")
            checked = [d["matches_apk"] for d in signer["digests"] if d["matches_apk"] is not None]
            require(checked and all(x is True for x in checked), "Unsupported or conflicting APK digest.")
            fingerprints.append(fingerprint)
        require(fingerprints and len(fingerprints) == len(set(fingerprints)),
                "Missing or duplicated certificate metadata.")
        declared[scheme] = tuple(sorted(fingerprints))
    require(declared, "No supported v2/v3 signing block found.")
    require(len(set(declared.values())) == 1,
            "Signers differ between schemes. Key rotation requires a separate review.")
    return declared


def preflight(stream):
    # Android ZipOutputStream format used here has no comment or ZIP64.
    # Bound central-directory memory before zipfile creates its entry objects.
    size = os.fstat(stream.fileno()).st_size
    require(22 <= size <= MAX_TOTAL + 8 * MIB, "Unsupported ZIP size.")
    stream.seek(-22, os.SEEK_END)
    tag, disk, start, local, total, index_size, offset, comment = struct.unpack(
        "<4s4H2IH", stream.read(22))
    require(tag == b"PK\x05\x06" and disk == start == comment == 0
            and local == total and 3 <= total <= MAX_APKS + 2
            and 0 < index_size <= 65536 and offset + index_size == size - 22,
            "Unexpected or incomplete ZIP directory.")
    return total


def inventory(zf, expected):
    infos = zf.infolist()
    require(len(infos) == expected, "Wrong number of entries.")
    names = ["base.apk"] + [f"split-{n}.apk" for n in range(1, expected - 2)]
    require({i.orig_filename for i in infos} == META | set(names),
            "Unexpected, missing or repeated ZIP entry.")
    require(sum(i.file_size for i in infos) <= MAX_TOTAL, "Archive expands beyond 1 GiB.")
    for i in infos:
        require(i.orig_filename == i.filename and not stat.S_ISLNK(i.external_attr >> 16)
                and not (i.flag_bits & 1) and i.compress_type in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED)
                and 0 < i.file_size <= (65536 if i.filename in META else MAX_FILE)
                and i.file_size <= 20 * i.compress_size, "Unsupported ZIP entry.")
    manifest = json.loads(zf.read("manifest.json"))
    require(manifest["package"] == "com.netflix.mediaclient"
            and type(manifest["apkCount"]) is int and manifest["apkCount"] == len(names),
            "The export manifest does not match the expected format.")
    rows = zf.read("SHA256SUMS").decode("ascii").splitlines()
    require(len(rows) == len(names), "Wrong number of hash records.")
    records = {}
    for name, row in zip(names, rows):
        require(HEX.fullmatch(row[:64]) and row[64:] == "  " + name, "Malformed SHA256SUMS.")
        records[name] = row[:64]
    return records


def check_archive(path, cli):
    with path.open("rb") as stream, tempfile.TemporaryDirectory(prefix="plus-") as scratch:
        entries = preflight(stream)
        target = Path(scratch).resolve() / "part.apk"
        signer_set = None
        with zipfile.ZipFile(stream) as archive:
            inventory_hashes = inventory(archive, entries)
            require(call_rea(cli, scratch, "--version").strip() == b"7.0.0",
                    "This checker expects REA 7.0.0.")
            for name, expected in inventory_hashes.items():
                hasher = hashlib.sha256()
                total = 0
                # Use one fixed generated filename. No ZIP name becomes a filesystem path.
                with archive.open(name) as source, target.open("xb") as out:
                    while data := source.read(128 * 1024):
                        total += len(data)
                        require(total <= MAX_FILE, "APK size over limit.")
                        out.write(data)
                        hasher.update(data)
                require(total == archive.getinfo(name).file_size
                        and hasher.hexdigest() == expected, f"SHA-256 mismatch in {name}.")
                evidence = call_rea(cli, scratch, "inspect-apk-signature", str(target),
                                    "--detail", "complete", "--json", "--no-retain")
                found = inspect_signers(json.loads(evidence), expected)
                target.unlink()
                require(signer_set is None or signer_set == found,
                        f"Declared signing schemes or signers differ in {name}.")
                signer_set = found
                print(f"{name}  SHA-256 {expected}  {', '.join(found)}")
    print("Declared certificate SHA-256:", ", ".join(next(iter(signer_set.values()))))
    print(f"Consistent hashes and declared signers for {len(inventory_hashes)} APK file(s).")
    print("Publisher identity and cryptographic signature validity were not verified.")


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("archive", type=Path, help="ZIP exported by MinaFlix Plus")
    p.add_argument("--rea", help="Trusted REA executable or scripts/rea.mjs")
    args = p.parse_args()
    try:
        check_archive(args.archive, rea_command(args.rea))
    except CheckFailure as exc:
        print("Check incomplete.", str(exc), file=sys.stderr)
        return 1
    except (OSError, KeyError, TypeError, ValueError, AttributeError, IndexError, RuntimeError,
            EOFError, zlib.error, struct.error, zipfile.BadZipFile, subprocess.SubprocessError):
        print("Check incomplete. Check the export, disk space and REA installation.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
