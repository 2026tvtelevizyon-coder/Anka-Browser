#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ANKA Browser — Araç zinciri indirici (Python)

Bu betik, ANKA Browser'ı .apk olarak derlemek için gereken tüm derleyici ve
paketleyici araçlarını `tools/.cache/` dizinine indirir. Böylece Android
Studio / Gradle / Android SDK kurulu olmayan bir makinede bile APK üretilebilir.

İndirilenler (hepsi açık kaynak / resmi kaynaklardan):
  * JDK 21 (Temurin)         -> PyPI paketi `jdk4py`            (java, keytool)
  * Kotlin derleyici 2.4.x   -> npm paketi `kotlin-compiler`    (kotlinc, stdlib)
  * aapt2 (linux x64)        -> npm paketi `aaptjs3`            (kaynak derleyici)
  * android.jar / d8.jar / apksigner.jar / ecj.jar
                             -> npm paketi `@drxiaozhi/minapk`  (platform + dex + imza)
  * zipalign (linux x64)     -> kendi saf-Python uygulamamız (tools/zipalign.py)

Kullanım:
    python3 tools/fetch_tools.py            # eksik araçları indirir
    python3 tools/fetch_tools.py --force    # hepsini yeniden indirir
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
import tarfile
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CACHE = ROOT / "tools" / ".cache"

# Sürümler — derlemelerin tekrarlanabilir olması için sabitlendi.
JDK4PY_VERSION = "21.0.4.0"
KOTLINC_VERSION = "2.4.20"
AAPTJS3_VERSION = "2.0.2"
MINAPK_VERSION = "0.4.0"

UA = {"User-Agent": "anka-build/1.0"}


def log(msg: str) -> None:
    print(f"  \033[36m·\033[0m {msg}", flush=True)


def run(cmd: list[str], cwd: Path | None = None) -> None:
    subprocess.run(cmd, cwd=str(cwd) if cwd else None, check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def download(url: str, dest: Path) -> Path:
    dest.parent.mkdir(parents=True, exist_ok=True)
    if dest.exists() and dest.stat().st_size > 0:
        log(f"zaten var: {dest.name}")
        return dest
    log(f"indiriliyor: {url}")
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=600) as r, open(dest, "wb") as f:
        shutil.copyfileobj(r, f)
    return dest


def npm_tarball(pkg: str, version: str) -> Path:
    """npm registry'den paket tarball'ını indirir (npm kurulu olmasa bile çalışır)."""
    dest = CACHE / "dl" / f"{pkg.replace('/', '_')}-{version}.tgz"
    if dest.exists() and dest.stat().st_size > 0:
        log(f"zaten var: {dest.name}")
        return dest
    meta_url = f"https://registry.npmjs.org/{pkg}/{version}"
    log(f"npm meta: {pkg}@{version}")
    req = urllib.request.Request(meta_url, headers=UA)
    with urllib.request.urlopen(req, timeout=120) as r:
        meta = json.load(r)
    return download(meta["dist"]["tarball"], dest)


def extract_tgz(archive: Path, dest: Path, strip_first: bool = True) -> None:
    tmp = dest.parent / (dest.name + ".tmp")
    if tmp.exists():
        shutil.rmtree(tmp)
    tmp.mkdir(parents=True, exist_ok=True)
    with tarfile.open(archive, "r:gz") as tf:
        members = tf.getmembers()
        base = members[0].name.split("/")[0] + "/" if strip_first else ""
        for m in members:
            if not m.name.startswith(base):
                continue
            m.name = m.name[len(base):]
            if not m.name:
                continue
            tf.extract(m, tmp, filter="data")
    if dest.exists():
        shutil.rmtree(dest)
    tmp.rename(dest)


def extract_npm_package(archive: Path, subdir: str, dest: Path) -> None:
    """npm tarball'ı içinden tek bir alt dizini (örn. package/lib) çıkarır."""
    tmp = dest.parent / (dest.name + ".tmp")
    if tmp.exists():
        shutil.rmtree(tmp)
    tmp.mkdir(parents=True, exist_ok=True)
    with tarfile.open(archive, "r:gz") as tf:
        want = "package/" + subdir.strip("/") + "/"
        for m in tf.getmembers():
            if not m.name.startswith(want) or m.isdir():
                continue
            rel = m.name[len(want):]
            target = tmp / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            src = tf.extractfile(m)
            if src is None:
                continue
            target.write_bytes(src.read())
            os.chmod(target, 0o755 if rel in ("kotlinc", "kotlin") else 0o644)
    if dest.exists():
        shutil.rmtree(dest)
    tmp.rename(dest)


def python_wheel(pkg: str, version: str) -> Path:
    """pip ile bir PyPI tekerleğini (wheel) indirir."""
    dest = CACHE / "dl"
    dest.mkdir(parents=True, exist_ok=True)
    log(f"pip download {pkg}=={version}")
    run([sys.executable, "-m", "pip", "download", f"{pkg}=={version}",
         "--no-deps", "-d", str(dest)])
    wheels = sorted(dest.glob(f"{pkg.replace('-', '_')}-{version}*.whl"))
    if not wheels:
        wheels = sorted(dest.glob(f"{pkg}-{version}*.whl"))
    if not wheels:
        raise SystemExit(f"wheel bulunamadı: {pkg}=={version}")
    return wheels[-1]


def main() -> int:
    ap = argparse.ArgumentParser(description="ANKA derleme araçlarını indirir")
    ap.add_argument("--force", action="store_true", help="var olanları da yenile")
    args = ap.parse_args()

    if args.force and CACHE.exists():
        shutil.rmtree(CACHE)
    CACHE.mkdir(parents=True, exist_ok=True)

    tools = CACHE / "tools"
    tools.mkdir(parents=True, exist_ok=True)
    print("ANKA Browser araç zinciri hazırlanıyor…")

    # 1) JDK (java + keytool)
    jdk_dir = tools / "jdk"
    if not (jdk_dir / "bin" / "java").exists():
        wheel = python_wheel("jdk4py", JDK4PY_VERSION)
        extract_dir = CACHE / "dl" / "jdk4py_extract"
        if extract_dir.exists():
            shutil.rmtree(extract_dir)
        with zipfile.ZipFile(wheel) as z:
            z.extractall(extract_dir)
        runtime = extract_dir / "jdk4py" / "java-runtime"
        if not runtime.exists():
            raise SystemExit("jdk4py beklendiği gibi açılmadı")
        if jdk_dir.exists():
            shutil.rmtree(jdk_dir)
        shutil.move(str(runtime), str(jdk_dir))
        for p in (jdk_dir / "bin").iterdir():
            os.chmod(p, 0o755)
        log(f"JDK hazır: {jdk_dir}")
    else:
        log("JDK hazır (önbellek)")

    # 2) Kotlin derleyicisi + stdlib
    kotlinc_dir = tools / "kotlinc"
    if not (kotlinc_dir / "lib" / "kotlin-compiler.jar").exists():
        tgz = npm_tarball("kotlin-compiler", KOTLINC_VERSION)
        extract_npm_package(tgz, "lib", kotlinc_dir / "lib")
        extract_npm_package(tgz, "bin", kotlinc_dir / "bin")
        extract_npm_package(tgz, "license", kotlinc_dir / "license")
        log(f"Kotlin hazır: {kotlinc_dir}")
    else:
        log("Kotlin hazır (önbellek)")

    # 3) aapt2 (Linux x64)
    aapt2 = tools / "aapt2"
    if not aapt2.exists():
        tgz = npm_tarball("aaptjs3", AAPTJS3_VERSION)
        tmp = CACHE / "dl" / "aaptjs3_extract"
        if tmp.exists():
            shutil.rmtree(tmp)
        tmp.mkdir(parents=True, exist_ok=True)
        with tarfile.open(tgz, "r:gz") as tf:
            for m in tf.getmembers():
                if m.name.endswith("bin/x64/linux/aapt2"):
                    src = tf.extractfile(m)
                    aapt2.write_bytes(src.read())
        os.chmod(aapt2, 0o755)
        log(f"aapt2 hazır: {aapt2}")
    else:
        log("aapt2 hazır (önbellek)")

    # 4) android.jar + d8.jar + apksigner.jar + ecj.jar
    android_jar = tools / "android.jar"
    if not android_jar.exists():
        tgz = npm_tarball("@drxiaozhi/minapk", MINAPK_VERSION)
        with tarfile.open(tgz, "r:gz") as tf:
            for m in tf.getmembers():
                name = m.name.replace("package/tools/", "")
                if m.name.startswith("package/tools/") and name in (
                        "android.jar", "d8.jar", "apksigner.jar", "ecj-3.45.0.jar",
                        "debug.keystore"):
                    src = tf.extractfile(m)
                    (tools / name).write_bytes(src.read())
        log("android.jar / d8.jar / apksigner.jar / ecj hazır")
    else:
        log("android.jar hazır (önbellek)")

    # 5) zipalign — saf Python uygulamamız (tools/zipalign.py) kullanılıyor.
    if not (ROOT / "tools" / "zipalign.py").exists():
        raise SystemExit("tools/zipalign.py bulunamadı")

    java_bin = tools / "jdk" / "bin" / "java"
    run([str(java_bin), "-version"])
    print("\n\033[32m✓\033[0m Araç zinciri hazır:")
    print(f"  java       : {java_bin}")
    print(f"  kotlinc    : {kotlinc_dir / 'lib' / 'kotlin-compiler.jar'}")
    print(f"  aapt2      : {aapt2}")
    print(f"  android.jar: {tools / 'android.jar'}")
    print(f"  d8 (R8)    : {tools / 'd8.jar'}")
    print(f"  apksigner  : {tools / 'apksigner.jar'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
