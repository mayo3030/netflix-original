#!/usr/bin/env python3
"""Fetch and verify only the dependencies used to run the Android QA suite."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import hashlib, os, shutil, tempfile, urllib.request, zipfile

here = Path(__file__).resolve().parent
target = Path(os.environ.get("ROBO_LIBS", here / "libs"))
target.mkdir(parents=True, exist_ok=True)


def digest(path):
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 128), b""):
            h.update(chunk)
    return h.hexdigest()


def fetch(row):
    coords, extension, sha = row.split("\t")
    group, artifact, version = coords.split(":")
    server = ("https://dl.google.com/dl/android/maven2/" if group.startswith("androidx.")
              else "https://repo.maven.apache.org/maven2/")
    filename = f"{artifact}-{version}.{extension}"
    url = f"{server}{group.replace('.', '/')}/{artifact}/{version}/{filename}"
    package = target / filename
    with tempfile.TemporaryDirectory(dir=target) as tmp:
        if not package.exists():
            incoming = Path(tmp) / filename
            with urllib.request.urlopen(url, timeout=180) as src, incoming.open("xb") as out:
                shutil.copyfileobj(src, out)
            if digest(incoming) != sha:
                raise ValueError("Incorrect digest for " + filename)
            incoming.replace(package)
        if digest(package) != sha:
            raise ValueError("Check the local copy of " + filename)
        if extension == "aar":
            jar = Path(tmp) / "classes.jar"
            with zipfile.ZipFile(package) as z:
                jar.write_bytes(z.read("classes.jar"))
            installed = package.with_suffix(".jar")
            if not installed.exists() or digest(jar) != digest(installed):
                jar.replace(installed)


if __name__ == "__main__":
    packages = (here / "deps.tsv").read_text().splitlines()
    with ThreadPoolExecutor(4) as workers:
        list(workers.map(fetch, packages))
    print(f"Verified {len(packages)} test dependencies in {target}")
