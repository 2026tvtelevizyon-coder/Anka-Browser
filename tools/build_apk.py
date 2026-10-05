#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ANKA Browser — APK derleme hattı (Python)

Android Studio / Gradle olmadan, doğrudan android.jar + kotlinc + aapt2 + D8/R8
araçlarıyla gerçek bir .apk üretir. Gradle projesi (android/) ayrıca mevcuttur;
bu betik CI/sandbox ortamlarında tek komutla APK çıkarmak için yazılmıştır.

Akış:
  1) araç zinciri kontrolü            (tools/fetch_tools.py)
  2) üçüncü taraf varlıklar          (tools/fetch_thirdparty.py → uBlock Origin + filtre listeleri)
  3) web arayüzleri (TypeScript/JS)  (web/build.mjs → esbuild)
  4) C/C++ yardımcı araçlar          (tools/native/*) → filtre ikili dosyası (filters.bin)
  5) aapt2 compile + link            (kaynaklar, XML, varlıklar, R.java üretimi)
  6) Kotlin + Java derleme           (kotlinc + ecj)
  7) dexleme                         (R8/D8)
  8) paketleme → zipalign → imzalama → doğrulama

Kullanım:
    python3 tools/build_apk.py                # tam derleme
    python3 tools/build_apk.py --fast         # önbellekleri kullan (hızlı deneme)
    python3 tools/build_apk.py --no-sign      # imzasız çıktı (test)
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import time
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TOOLS = ROOT / "tools"
CACHE = TOOLS / ".cache" / "tools"
BUILD = ROOT / "build"
RELEASE = ROOT / "release"

APP = ROOT / "android" / "app" / "src" / "main"
MANIFEST = APP / "AndroidManifest.xml"
RES = APP / "res"
ASSETS_SRC = APP / "assets"
KOTLIN_SRC = APP / "java"
NATIVE_SRC = APP / "cpp"
WEB = ROOT / "web"
NATIVE_TOOLS = TOOLS / "native"

PACKAGE = "com.anka.browser"
APP_NAME = "ANKA"
VERSION_NAME = "1.0.1"
VERSION_CODE = 2

C_OK, C_WARN, C_ERR, C_DIM = "\033[32m", "\033[33m", "\033[31m", "\033[2m"
C_B, C_R = "\033[1m", "\033[0m"


def step(n: int, text: str) -> None:
    print(f"\n{C_B}[{n}/8]{C_R} {C_B}{text}{C_R}", flush=True)


def ok(msg: str) -> None:
    print(f"   {C_OK}✓{C_R} {msg}", flush=True)


def warn(msg: str) -> None:
    print(f"   {C_WARN}!{C_R} {msg}", flush=True)


def die(msg: str) -> None:
    print(f"\n   {C_ERR}✗ {msg}{C_R}\n", flush=True)
    sys.exit(1)


def run(cmd: list[str], cwd: Path | None = None, quiet: bool = False,
        env: dict | None = None) -> subprocess.CompletedProcess:
    """Komutu çalıştırır; hata olursa çıktıyı gösterip durdurur."""
    res = subprocess.run(cmd, cwd=str(cwd) if cwd else None, env=env,
                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if res.returncode != 0:
        print(res.stdout[-8000:], flush=True)
        die(f"komut başarısız ({res.returncode}): {' '.join(str(c) for c in cmd[:4])} …")
    if not quiet and res.stdout.strip():
        tail = [ln for ln in res.stdout.strip().splitlines() if ln.strip()]
        for ln in tail[-12:]:
            print(f"   {C_DIM}{ln}{C_R}")
    return res


def java_env() -> dict:
    env = os.environ.copy()
    env["JAVA_HOME"] = str(CACHE / "jdk")
    env["PATH"] = f"{CACHE / 'jdk' / 'bin'}:{env.get('PATH', '')}"
    return env


def java() -> str:
    return str(CACHE / "jdk" / "bin" / "java")


# --------------------------------------------------------------------------
# 1) araç zinciri
# --------------------------------------------------------------------------
def ensure_toolchain(force: bool = False) -> None:
    step(1, "Araç zinciri kontrol ediliyor (JDK, kotlinc, aapt2, android.jar, R8, apksigner)")
    needed = [
        CACHE / "jdk" / "bin" / "java",
        CACHE / "kotlinc" / "lib" / "kotlin-compiler.jar",
        CACHE / "kotlinc" / "lib" / "kotlin-stdlib.jar",
        CACHE / "aapt2",
        CACHE / "android.jar",
        CACHE / "d8.jar",
        CACHE / "apksigner.jar",
        CACHE / "ecj-3.45.0.jar",
    ]
    missing = [p for p in needed if not p.exists()]
    if missing or force:
        if missing:
            warn(f"eksik araç: {', '.join(p.name for p in missing)} → indiriliyor")
        run([sys.executable, str(TOOLS / "fetch_tools.py")] + (["--force"] if force else []))
    ok("araç zinciri hazır (JDK 21 · Kotlin 2.4 · aapt2 · android.jar API 34 · R8 · apksigner)")


# --------------------------------------------------------------------------
# 2) üçüncü taraf varlıklar
# --------------------------------------------------------------------------
def ensure_thirdparty(fast: bool) -> None:
    step(2, "Üçüncü taraf varlıklar (uBlock Origin + filtre listeleri)")
    marker = ASSETS_SRC / "thirdparty" / ".prepared"
    if marker.exists() and fast:
        ok("önbellekten kullanılıyor")
        return
    run([sys.executable, str(TOOLS / "fetch_thirdparty.py")])
    ok("uBlock Origin paketi ve filtre listeleri hazır")


# --------------------------------------------------------------------------
# 3) web arayüzleri (TypeScript / JavaScript)
# --------------------------------------------------------------------------
def build_web(fast: bool) -> None:
    step(3, "İç sayfalar derleniyor (TypeScript → JavaScript, WebGL/WGSL gölgelendiriciler)")
    out = ASSETS_SRC / "anka"
    marker = out / ".built"
    if marker.exists() and fast:
        ok("önbellekten kullanılıyor")
        return
    if not (WEB / "node_modules").exists():
        print(f"   {C_DIM}npm bağımlılıkları kuruluyor…{C_R}", flush=True)
        run(["npm", "install", "--no-audit", "--no-fund", "--loglevel=error"], cwd=WEB)
    run(["node", "build.mjs"], cwd=WEB)
    ok(f"iç sayfalar hazır: {out.relative_to(ROOT)}")


# --------------------------------------------------------------------------
# 4) C / C++ yardımcı araçları  (filtre listesi derleyicisi)
# --------------------------------------------------------------------------
def build_native_tools(fast: bool) -> None:
    step(4, "C/C++ derleme araçları (filtre listesi derleyicisi)")
    out_dir = BUILD / "native"
    out_dir.mkdir(parents=True, exist_ok=True)
    filtergen = out_dir / "filtergen"
    urlgen = out_dir / "urlgen"
    if not filtergen.exists() or not fast:
        run(["g++", "-O2", "-std=c++17", "-I", str(NATIVE_SRC), "-o", str(filtergen),
             str(NATIVE_TOOLS / "filtergen" / "main.cpp"),
             str(NATIVE_SRC / "anka_filter_engine.cpp"),
             str(NATIVE_SRC / "anka_url.c")])
        ok("filtergen (C++17) derlendi")
    if not urlgen.exists() or not fast:
        run(["gcc", "-O2", "-std=c11", "-I", str(NATIVE_SRC), "-o", str(urlgen),
             str(NATIVE_TOOLS / "urlgen" / "main.c"),
             str(NATIVE_SRC / "anka_url.c")])
        ok("urlgen (C11) derlendi")

    # C++ aracı ile her filtre listesini ayrı ikili dosyaya çevir
    # (uygulama yalnızca kullanıcının açtığı listeleri yükler)
    lists_dir = ASSETS_SRC / "adblock" / "lists"
    bin_dir = ASSETS_SRC / "adblock" / "bin"
    bin_dir.mkdir(parents=True, exist_ok=True)
    lists = sorted(lists_dir.glob("*.txt")) if lists_dir.exists() else []
    if not lists:
        warn("filtre listesi bulunamadı — ANKA Shield boş liste ile çalışacak")
        return
    total_rules = 0
    total_bytes = 0
    for txt in lists:
        out_bin = bin_dir / (txt.stem + ".bin")
        res = subprocess.run([str(filtergen), "-o", str(out_bin), str(txt)],
                             stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        if res.returncode != 0:
            print(res.stdout[-2000:])
            die(f"filtre listesi derlenemedi: {txt.name}")
        for line in res.stdout.splitlines():
            if "ağ kuralı" in line:
                try:
                    total_rules += int(line.split(":")[1].strip())
                except ValueError:
                    pass
        total_bytes += out_bin.stat().st_size
    ok(f"{len(lists)} filtre listesi derlendi → {total_rules} ağ kuralı "
       f"({total_bytes/1024/1024:.2f} MB ikili veri)")

    # C aracı ile adblock motorunun URL ayrıştırma testi (regresyon kontrolü)
    test_out = BUILD / "urltest.txt"
    res = subprocess.run([str(urlgen), "--selftest"], stdout=subprocess.PIPE,
                         stderr=subprocess.STDOUT, text=True)
    test_out.write_text(res.stdout)
    if res.returncode != 0:
        die("C URL ayrıştırıcı öz-testi başarısız:\n" + res.stdout[-2000:])
    ok("C URL ayrıştırıcı öz-testi geçti")


# --------------------------------------------------------------------------
# 5) aapt2 — kaynaklar, R.java, varlıklar
# --------------------------------------------------------------------------
def compile_resources() -> tuple[Path, Path]:
    step(5, "Kaynaklar derleniyor (aapt2 compile + link, R.java üretimi)")
    aapt2 = str(CACHE / "aapt2")
    gen = BUILD / "gen"
    if gen.exists():
        shutil.rmtree(gen)
    gen.mkdir(parents=True, exist_ok=True)
    (BUILD / "apk").mkdir(parents=True, exist_ok=True)

    flat = BUILD / "res.zip"
    run([aapt2, "compile", "--dir", str(RES), "-o", str(flat)], quiet=True)

    resources_apk = BUILD / "apk" / "resources.apk"
    assets_dir = BUILD / "assets"
    if assets_dir.exists():
        shutil.rmtree(assets_dir)
    shutil.copytree(ASSETS_SRC, assets_dir,
                    ignore=shutil.ignore_patterns(".built", ".prepared", "*.map"))

    cmd = [aapt2, "link", "-o", str(resources_apk), "-I", str(CACHE / "android.jar"),
           "--manifest", str(MANIFEST), "-A", str(assets_dir),
           "--java", str(gen), "--auto-add-overlay",
           "--min-sdk-version", "26", "--target-sdk-version", "34",
           "--version-code", str(VERSION_CODE), "--version-name", VERSION_NAME,
           str(flat)]
    run(cmd, quiet=True)

    r_java = gen / PACKAGE.replace(".", "/") / "R.java"
    if not r_java.exists():
        die("R.java üretilemedi — aapt2 link çıktısını kontrol edin")
    asset_count = sum(1 for _ in assets_dir.rglob("*") if _.is_file())
    ok(f"resources.apk + R.java hazır ({asset_count} varlık dosyası)")
    return resources_apk, r_java


# --------------------------------------------------------------------------
# 6) Kotlin + Java derleme
# --------------------------------------------------------------------------
def compile_sources(r_java: Path) -> Path:
    step(6, "Kotlin + Java kaynakları derleniyor (kotlinc + Eclipse JDT)")
    classes = BUILD / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True, exist_ok=True)
    rjava_classes = BUILD / "rjava"
    rjava_classes.mkdir(parents=True, exist_ok=True)

    # R.java → sınıf
    run([java(), "-jar", str(CACHE / "ecj-3.45.0.jar"), "-source", "8", "-target", "8",
         "-encoding", "UTF-8", "-nowarn",
         "-bootclasspath", str(CACHE / "android.jar"),
         "-classpath", str(CACHE / "android.jar"),
         "-d", str(rjava_classes), str(r_java)], quiet=True)
    ok("R.java derlendi")

    # Java 8 lambda metası: android.jar'da LambdaMetafactory yok; derleme için
    # sahte (stub) sürüm üretilir. Yalnızca sınıf yolunda kullanılır, DEX'e girmez.
    stub_root = BUILD / "stubs"
    stub_root.mkdir(parents=True, exist_ok=True)
    stub_src = TOOLS / "stubs" / "java" / "lang" / "invoke" / "LambdaMetafactory.java"
    stubs_jar = stub_root / "java8-stubs.jar"
    if not stubs_jar.exists() or stubs_jar.stat().st_mtime < stub_src.stat().st_mtime:
        run([java(), "-jar", str(CACHE / "ecj-3.45.0.jar"), "-source", "8", "-target", "8",
             "-nowarn", "-proc:none", "-d", str(stub_root), str(stub_src)], quiet=True)
        with zipfile.ZipFile(stubs_jar, "w", zipfile.ZIP_DEFLATED) as z:
            z.write(stub_root / "java" / "lang" / "invoke" / "LambdaMetafactory.class",
                    "java/lang/invoke/LambdaMetafactory.class")
    ok("Java 8 lambda stub hazir (derleme sinif yolu)")

    kotlin_files = sorted(str(p) for p in KOTLIN_SRC.rglob("*.kt"))
    java_files = sorted(str(p) for p in KOTLIN_SRC.rglob("*.java"))
    if not kotlin_files and not java_files:
        die("kaynak dosya bulunamadı")

    kotlin_classes = BUILD / "kotlin-classes"
    kotlin_classes.mkdir(parents=True, exist_ok=True)
    if kotlin_files:
        cp = os.pathsep.join([
            str(CACHE / "android.jar"),
            str(rjava_classes),
            str(CACHE / "kotlinc" / "lib" / "kotlin-stdlib.jar"),
        ])
        # Kotlin derleyicisi büyük projelerde yavaştır; çıktıyı saklıyoruz.
        run([java(), "-Xmx1500m", "-cp", str(CACHE / "kotlinc" / "lib" / "kotlin-compiler.jar"),
             "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
             "-no-jdk", "-no-stdlib", "-nowarn",
             "-jvm-target", "1.8",
             # Java kaynakları da verilir: Kotlin derleyicisi bunları çözümler
             # (Java tarafı ayrıca ecj ile derlenir).
             "-classpath", cp, "-d", str(kotlin_classes)] + kotlin_files + java_files,
            quiet=True)
        count = sum(1 for _ in kotlin_classes.rglob("*.class"))
        ok(f"Kotlin derlendi ({len(kotlin_files)} dosya → {count} sınıf)")

    if java_files:
        cp = os.pathsep.join([str(CACHE / "android.jar"), str(rjava_classes),
                              str(kotlin_classes), str(stubs_jar),
                              str(CACHE / "kotlinc" / "lib" / "kotlin-stdlib.jar")])
        run([java(), "-jar", str(CACHE / "ecj-3.45.0.jar"), "-source", "8", "-target", "8",
             "-encoding", "UTF-8", "-nowarn", "-proc:none",
             "-bootclasspath", str(CACHE / "android.jar"),
             "-classpath", cp, "-d", str(kotlin_classes)] + java_files, quiet=True)
        ok(f"Java derlendi ({len(java_files)} dosya)")

    # tüm sınıfları tek dizinde topla
    shutil.copytree(rjava_classes, classes, dirs_exist_ok=True)
    shutil.copytree(kotlin_classes, classes, dirs_exist_ok=True)
    return classes


# --------------------------------------------------------------------------
# 7) dexleme (R8)
# --------------------------------------------------------------------------
def dex_classes(classes: Path, use_r8: bool = True) -> Path:
    step(7, "DEX üretiliyor (R8 " + ("küçültme + optimizasyon" if use_r8 else "D8") + ")")
    out = BUILD / "dex"
    if out.exists():
        shutil.rmtree(out)
    out.mkdir(parents=True, exist_ok=True)

    class_files = [str(p) for p in classes.rglob("*.class")]
    if not class_files:
        die("derlenmiş sınıf yok")

    inputs: list[str] = []
    # kendi sınıflarımız
    own = [c for c in class_files if "/kotlin/" not in c]
    inputs.extend(own)
    # kotlin stdlib'i de programa dahil et (APK içinde gelmeli)
    stdlib = CACHE / "kotlinc" / "lib" / "kotlin-stdlib.jar"
    inputs.append(str(stdlib))

    base = [java(), "-Xmx1500m", "-cp", str(CACHE / "d8.jar"),
            "com.android.tools.r8.R8" if use_r8 else "com.android.tools.r8.D8"]
    # Hem R8 hem D8 çıktıyı doğrudan DEX olarak üretir; '--dex' eski dx
    # aracının seçeneğidir ve burada kullanılmaz.
    cmd = base + ["--release", "--min-api", "26", "--lib", str(CACHE / "android.jar")]
    if use_r8:
        cmd += ["--pg-conf", str(ROOT / "android" / "app" / "proguard-rules.pro")]
    cmd += ["--output", str(out)] + inputs
    run(cmd, quiet=True)
    dex_files = sorted(out.glob("*.dex"))
    if not dex_files:
        die("dex üretilemedi")
    total = sum(f.stat().st_size for f in dex_files)
    ok(f"{len(dex_files)} dex dosyası ({total/1024/1024:.2f} MB)")
    return out


# --------------------------------------------------------------------------
# 8) paketleme + imzalama
# --------------------------------------------------------------------------
def package_apk(resources_apk: Path, dex_dir: Path, sign: bool = True) -> Path:
    step(8, "APK paketleniyor, hizalanıyor ve imzalanıyor")
    work = BUILD / "apk"
    unsigned = work / "anka-unsigned.apk"
    shutil.copy2(resources_apk, unsigned)

    with zipfile.ZipFile(unsigned, "a") as z:
        for dex in sorted(dex_dir.glob("*.dex")):
            z.write(dex, dex.name, compress_type=zipfile.ZIP_DEFLATED)
    ok("classes.dex eklendi")

    aligned = work / "anka-aligned.apk"
    run([sys.executable, str(TOOLS / "zipalign.py"), "-f", "-p", "4", str(unsigned), str(aligned)],
        quiet=True)
    ok("zipalign uygulandı (4 bayt / 4096 bayt .so hizalaması)")

    RELEASE.mkdir(parents=True, exist_ok=True)
    final = RELEASE / f"ANKA-Browser-{VERSION_NAME}.apk"
    if not sign:
        shutil.copy2(aligned, final)
        ok(f"imzasız APK: {final}")
        return final

    keystore = CACHE / "anka-release.keystore"
    if not keystore.exists():
        print(f"   {C_DIM}imza anahtarı oluşturuluyor (anka-release.keystore)…{C_R}", flush=True)
        run([str(CACHE / "jdk" / "bin" / "keytool"), "-genkeypair", "-alias", "anka",
             "-keyalg", "RSA", "-keysize", "4096", "-sigalg", "SHA256withRSA",
             "-validity", "10950", "-keystore", str(keystore), "-storetype", "PKCS12",
             "-storepass", "anka-release", "-keypass", "anka-release",
             "-dname", "CN=ANKA Browser, O=ANKA, OU=Mobile, C=TR"], quiet=True)
    run([java(), "-jar", str(CACHE / "apksigner.jar"), "sign",
         "--ks", str(keystore), "--ks-key-alias", "anka",
         "--ks-pass", "pass:anka-release", "--key-pass", "pass:anka-release",
         "--v1-signing-enabled", "true", "--v2-signing-enabled", "true",
         "--v3-signing-enabled", "true", "--v4-signing-enabled", "false",
         "--out", str(final), str(aligned)], quiet=True)
    ok("APK imzalandı (v1 + v2 + v3 APK Signature Scheme)")

    v = subprocess.run([java(), "-jar", str(CACHE / "apksigner.jar"), "verify", "--verbose",
                        str(final)], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if v.returncode != 0:
        print(v.stdout[-3000:])
        die("imza doğrulaması başarısız")
    ok("imza doğrulandı")

    aapt2_out = subprocess.run([str(CACHE / "aapt2"), "dump", "badging", str(final)],
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    badging = aapt2_out.stdout
    if "package: name='com.anka.browser'" not in badging:
        print(badging[:2000])
        die("APK badging doğrulaması başarısız")
    min_sdk = re.search(r"minSdkVersion:'(\d+)'", badging)
    target = re.search(r"targetSdkVersion:'(\d+)'", badging)
    ok(f"manifest doğrulandı (minSdk={min_sdk.group(1) if min_sdk else '?'}, "
       f"targetSdk={target.group(1) if target else '?'})")
    return final


# --------------------------------------------------------------------------
def main() -> int:
    ap = argparse.ArgumentParser(description="ANKA Browser APK derleyici")
    ap.add_argument("--fast", action="store_true", help="önbellekleri kullan, R8 yerine D8")
    ap.add_argument("--no-sign", action="store_true", help="imzasız APK üret")
    ap.add_argument("--refresh-tools", action="store_true", help="araç zincirini yeniden indir")
    args = ap.parse_args()

    t0 = time.time()
    print(f"\n{C_B}╔══════════════════════════════════════════════════════╗{C_R}")
    print(f"{C_B}║      ANKA Browser — Android APK derleme hattı        ║{C_R}")
    print(f"{C_B}╚══════════════════════════════════════════════════════╝{C_R}")

    ensure_toolchain(args.refresh_tools)
    ensure_thirdparty(args.fast)
    build_web(args.fast)
    build_native_tools(args.fast)
    resources_apk, r_java = compile_resources()
    classes = compile_sources(r_java)
    dex_dir = dex_classes(classes, use_r8=not args.fast)
    apk = package_apk(resources_apk, dex_dir, sign=not args.no_sign)

    size = apk.stat().st_size
    sha = hashlib.sha256(apk.read_bytes()).hexdigest()
    print(f"\n{C_B}══ Sonuç ══{C_R}")
    print(f"  APK      : {apk.relative_to(ROOT)}  ({size/1024/1024:.2f} MB)")
    print(f"  Paket    : {PACKAGE}")
    print(f"  Sürüm    : {VERSION_NAME} ({VERSION_CODE})")
    print(f"  SHA-256  : {sha}")
    print(f"  Süre     : {time.time()-t0:.1f} sn\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
