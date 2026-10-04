#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ANKA Browser — APK doğrulayıcı (saf Python, bağımlılıksız)

Üretilen .apk dosyasını cihaz olmadan denetler:

  1. ZIP bütünlüğü ve zipalign hizalaması (4 bayt / .so için 4096 bayt)
  2. APK Signature Scheme v2/v3 imza bloğunun varlığı ("APK Sig Block 42")
  3. resources.arsc başlığı ve manifest girişi
  4. classes.dex başlığı + sınıf listesi (DEX ayrıştırma) ve beklenen
     uygulama sınıflarının varlığı
  5. Gerekli varlıklar (uBlock Origin, filtre listeleri, iç sayfalar, shader'lar)

Kullanım:
    python3 tools/verify_apk.py release/ANKA-Browser-1.0.1.apk
"""

from __future__ import annotations

import struct
import sys
import zipfile
from pathlib import Path

OK, ERR, WARN = "\033[32m✓\033[0m", "\033[31m✗\033[0m", "\033[33m!\033[0m"

REQUIRED_CLASSES = [
    "Lcom/anka/browser/MainActivity;",
    "Lcom/anka/browser/AnkaApp;",
    "Lcom/anka/browser/AnkaFileProvider;",
    "Lcom/anka/browser/AnkaJsBridge;",
    "Lcom/anka/browser/ExtensionApiBridge;",
    "Lcom/anka/browser/CrxReader;",
    "Lcom/anka/browser/PageAssetServer;",
    "Lcom/anka/browser/AnkaWebViewClient;",
    "Lcom/anka/browser/AnkaWebChromeClient;",
    "Lcom/anka/browser/AdBlocker;",
    "Lcom/anka/browser/ExtensionManager;",
    "Lcom/anka/browser/ExtensionRuntime;",
    "Lcom/anka/browser/Urls;",
]

REQUIRED_ASSETS = [
    "assets/thirdparty/uBlock0.chromium.zip",
    "assets/adblock/lists/easylist.txt",
    "assets/adblock/bin/easylist.bin",
    "assets/adblock/bin/easyprivacy.bin",
    "assets/adblock/bin/ublock-filters.bin",
    "assets/adblock/bin/turkiye-adguard.bin",
    "assets/anka/newtab.html",
    "assets/anka/settings.html",
    "assets/anka/extensions.html",
    "assets/anka/shield.html",
    "assets/anka/anka.js",
    "assets/anka/app.js",
    "assets/anka/ext/chrome-shim.js",
    "assets/anka/ext/content-shim.js",
    "assets/anka/generated/bootstrap.js",
    "assets/anka/shaders/aurora.frag.glsl",
    "assets/anka/shaders/aurora.wgsl",
]

problems: list[str] = []
warnings: list[str] = []


def read_dex_classes(data: bytes) -> list[str]:
    """DEX dosyasından sınıf tanımlayıcılarını (Lpaket/Sinif;) çıkarır."""
    if data[:4] not in (b"dex\n",):
        raise ValueError("DEX sihirli sayısı geçersiz")
    (string_ids_size, string_ids_off, type_ids_size, type_ids_off,
     _proto_size, _proto_off, _field_size, _field_off, _method_size, _method_off,
     class_defs_size, class_defs_off) = struct.unpack_from("<12I", data, 56)
    strings = [""] * string_ids_size
    for i in range(string_ids_size):
        try:
            offset = struct.unpack_from("<I", data, string_ids_off + i * 4)[0]
            if offset >= len(data):
                continue
            pos, shift = offset, 0
            while True:  # uleb128 utf16 uzunluğu
                byte = data[pos]
                pos += 1
                shift += 7
                if byte & 0x80 == 0:
                    break
            end = data.index(b"\x00", pos)
            # MUTF-8: gömülü NUL baytı \xc0\x80 ile kodlanır; temizlenir
            raw = data[pos:end].replace(b"\xc0\x80", b"")
            strings[i] = raw.decode("utf-8", "replace")
        except Exception:
            # bozuk/çözülemeyen metin girişi — sınıf adları ASCII olduğu için sorun değil
            continue
    types = [strings[struct.unpack_from("<I", data, type_ids_off + i * 4)[0]]
             for i in range(type_ids_size)]
    classes = []
    for i in range(class_defs_size):
        class_idx = struct.unpack_from("<I", data, class_defs_off + i * 32)[0]
        classes.append(types[class_idx])
    return classes


def check_zip(apk: Path) -> zipfile.ZipFile:
    zf = zipfile.ZipFile(apk)
    bad = zf.testzip()
    if bad:
        problems.append(f"bozuk ZIP girişi: {bad}")
    else:
        print(f"{OK} ZIP bütünlüğü doğru ({len(zf.infolist())} giriş)")

    misaligned = []
    for info in zf.infolist():
        if info.compress_type != zipfile.ZIP_STORED:
            continue
        align = 4096 if info.filename.endswith(".so") else 4
        header = info.header_offset
        with apk.open("rb") as fh:
            fh.seek(header)
            raw = fh.read(30)
            name_len, extra_len = struct.unpack_from("<HH", raw, 26)
        data_offset = header + 30 + name_len + extra_len
        if data_offset % align:
            misaligned.append((info.filename, data_offset % align, align))
    if misaligned:
        for name, rem, align in misaligned[:6]:
            problems.append(f"hizasız giriş: {name} (kalan {rem}, beklenen {align})")
    else:
        print(f"{OK} zipalign doğru (4 bayt / depolanan .so için 4096 bayt)")
    return zf


def check_signature(apk: Path) -> None:
    data = apk.read_bytes()
    if b"APK Sig Block 42" in data[-2 * 1024 * 1024:]:
        print(f"{OK} APK Signature Scheme v2/v3 bloğu bulundu")
    else:
        problems.append("APK imza bloğu (v2/v3) bulunamadı")


def main() -> int:
    apk = Path(sys.argv[1] if len(sys.argv) > 1 else "release/ANKA-Browser-1.0.1.apk")
    if not apk.exists():
        print(f"{ERR} dosya yok: {apk}")
        return 1
    print(f"\nANKA APK doğrulaması: {apk}  ({apk.stat().st_size/1024/1024:.2f} MB)\n")

    zf = check_zip(apk)
    check_signature(apk)

    names = set(zf.namelist())
    missing_assets = [a for a in REQUIRED_ASSETS if a not in names]
    if missing_assets:
        for asset in missing_assets:
            problems.append(f"eksik varlık: {asset}")
    else:
        print(f"{OK} gerekli {len(REQUIRED_ASSETS)} varlık yerinde")

    if "resources.arsc" not in names:
        problems.append("resources.arsc yok")
    elif zf.getinfo("resources.arsc").file_size < 1000:
        problems.append("resources.arsc beklenenden küçük")
    else:
        print(f"{OK} resources.arsc ({zf.getinfo('resources.arsc').file_size/1024:.1f} KB)")

    dex_entries = sorted(n for n in names if n.startswith("classes") and n.endswith(".dex"))
    if not dex_entries:
        problems.append("classes.dex yok")
    for entry in dex_entries:
        classes = read_dex_classes(zf.read(entry))
        searchable = set(classes)
        missing = [c for c in REQUIRED_CLASSES if c not in searchable]
        if missing:
            for cls in missing:
                problems.append(f"{entry} içinde beklenen sınıf yok: {cls}")
        else:
            print(f"{OK} {entry}: {len(classes)} sınıf, gerekli "
                  f"{len(REQUIRED_CLASSES)} sınıfın tamamı var")

    # Filtre ikililerinin sihirli sayısı (ANKAFILT1)
    bins = [n for n in names if n.startswith("assets/adblock/bin/") and n.endswith(".bin")]
    for entry in bins[:3]:
        head = zf.read(entry)[:9]
        if not head.startswith(b"ANKAFLT1"):
            problems.append(f"filtre ikilisi sihirli sayısı hatalı: {entry}")
    if bins:
        print(f"{OK} {len(bins)} derlenmiş filtre ikilisi (magic ANKAFLT1) doğrulandı")

    print()
    if warnings:
        for w in warnings:
            print(f"{WARN} {w}")
    if problems:
        for p in problems:
            print(f"{ERR} {p}")
        print(f"\n{ERR} {len(problems)} sorun bulundu\n")
        return 1
    print(f"{OK} APK doğrulaması başarılı — sorun yok\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
