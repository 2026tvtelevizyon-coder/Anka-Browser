#!/usr/bin/env python3
"""
ANKA Browser (GeckoView) APK doğrulayıcı — bağımlılıksız.

Denetler: ZIP bütünlüğü, boyut sınırı (350 MB), manifestte paket/sürüm,
classes.dex, GeckoView kütüphaneleri, iç sayfalar, kalkan listesi ve
paketle gelen uBlock Origin (.xpi) varlığı.
"""
from __future__ import annotations

import hashlib
import sys
import zipfile
from pathlib import Path

LIMIT_MB = 350
REQUIRED_ASSETS = [
    "assets/anka/newtab.html",
    "assets/anka/settings.html",
    "assets/anka/extensions.html",
    "assets/anka/store.html",
    "assets/anka/shield.html",
    "assets/anka/about.html",
    "assets/anka/anka.js",
    "assets/anka/app.js",
    "assets/anka/anka.css",
    "assets/adblock/trackers.txt",
]


def fail(message: str) -> None:
    print(f"\033[31m✗\033[0m {message}")
    sys.exit(1)


def ok(message: str) -> None:
    print(f"\033[32m✓\033[0m {message}")


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: verify_gecko_apk.py <apk>", file=sys.stderr)
        return 2
    apk = Path(sys.argv[1])
    if not apk.exists():
        fail(f"APK bulunamadı: {apk}")

    size = apk.stat().st_size
    size_mb = size / (1024 * 1024)
    print(f"\nANKA Gecko APK doğrulaması: {apk}  ({size_mb:.1f} MB)\n")

    if size_mb > LIMIT_MB:
        fail(f"APK boyutu sınırı aştı: {size_mb:.1f} MB > {LIMIT_MB} MB")
    ok(f"boyut sınırı içinde ({size_mb:.1f} MB ≤ {LIMIT_MB} MB)")

    with zipfile.ZipFile(apk) as zf:
        bad = zf.testzip()
        if bad:
            fail(f"bozuk ZIP girdisi: {bad}")
        names = zf.namelist()
        ok(f"ZIP bütünlüğü doğru ({len(names)} giriş)")

        for asset in REQUIRED_ASSETS:
            matches = [n for n in names if n == asset or n.endswith("/" + asset)]
            if not matches:
                fail(f"eksik varlık: {asset}")
        ok(f"gerekli {len(REQUIRED_ASSETS)} varlık yerinde")

        xpi = [n for n in names if n.startswith("assets/extensions/") and n.endswith(".xpi")]
        if not xpi:
            fail("paketli uzantı yok: assets/extensions/*.xpi (uBlock Origin beklenir)")
        ok(f"paketli uzantı: {', '.join(xpi)}")

        libs = [n for n in names if n.startswith("lib/") and n.endswith(".so")]
        gecko = [n for n in libs if "xul" in n or "mozglue" in n or "gkrust" in n]
        if not gecko:
            fail("GeckoView yerel kütüphaneleri yok (libxul.so beklenir)")
        abis = sorted({n.split("/")[1] for n in libs})
        ok(f"yerel kütüphaneler: {len(libs)} dosya · mimariler: {', '.join(abis)}")
        if "arm64-v8a" not in abis:
            fail("arm64-v8a kütüphaneleri yok")

        if not any(n.startswith("classes") and n.endswith(".dex") for n in names):
            fail("classes.dex bulunamadı")
        dex = sum(1 for n in names if n.startswith("classes") and n.endswith(".dex"))
        ok(f"{dex} dex dosyası")

        if "AndroidManifest.xml" not in names:
            fail("AndroidManifest.xml yok")
        ok("AndroidManifest.xml yerinde")

        raw = zf.read("AndroidManifest.xml")
    # Android ikili XML dizeleri UTF-8 veya UTF-16 olarak saklanabilir.
    for text, label in (("com.anka.browser", "paket adı"), ("2.0.0", "sürüm adı")):
        encodings = ("utf-8", "utf-16le", "utf-16be")
        if not any(text.encode(encoding) in raw for encoding in encodings):
            fail(f"manifestte {label} bulunamadı ({text!r})")
    ok("manifest: com.anka.browser 2.0.0")

    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    print(f"\n  SHA-256: {digest}")
    print("\n\033[32m✓ APK doğrulaması başarılı — sorun yok\033[0m\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
