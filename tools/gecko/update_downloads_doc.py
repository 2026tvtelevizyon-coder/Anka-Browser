#!/usr/bin/env python3
"""
ANKA Browser — derlemeler/GEKKO-INDIRME.md dosyasını güncel APK bilgileriyle yazar.
Kullanım: python3 tools/gecko/update_downloads_doc.py <apk> <sha256> <boyut>
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def main() -> int:
    apk = Path(sys.argv[1])
    sha = sys.argv[2]
    size = int(sys.argv[3])
    doc = ROOT / "derlemeler" / "GECKO-INDIRME.md"
    doc.write_text(
        "# ANKA Browser 2.0 (GeckoView) — indirilebilir APK\n\n"
        "Bu derleme **Firefox motorunu (GeckoView) APK içinde taşır**; cihazın\n"
        "WebView'ine bağımlı değildir. Uzantılar gerçek WebExtension altyapısıyla\n"
        "çalışır ve **uBlock Origin paketle gelir**.\n\n"
        "| | |\n|---|---|\n"
        f"| Dosya | `{apk.name}` |\n"
        f"| Boyut | {size / (1024 * 1024):.2f} MB ({size} bayt) |\n"
        "| Paket / sürüm | `com.anka.browser` · 2.0.0 (versionCode 3) |\n"
        "| Motor | GeckoView (Mozilla Firefox) · arm64-v8a |\n"
        "| Uzantı kaynağı | addons.mozilla.org (AMO, imzalı .xpi) |\n"
        f"| SHA-256 | `{sha}` |\n\n"
        "Doğrulama: `python3 tools/verify_gecko_apk.py derlemeler/"
        f"{apk.name}`\n\n"
        "## Kurulum\n\n"
        "1. APK dosyasını indirin (depodaki `derlemeler/` klasörü).\n"
        "2. Android'de \"bilinmeyen kaynaklara izin ver\" onayını verin.\n"
        "3. Dosyaya dokunup **Kur**'a basın.\n"
        "4. İlk açılışta uBlock Origin kurulur (Uzantılar ekranından doğrulanabilir).\n\n"
        "> Not: 1.0.x (WebView/Chromium) sürümü farklı bir anahtarla imzalandığı için\n"
        "> önce eski ANKA'yı kaldırmanız gerekir.\n",
        encoding="utf-8",
    )
    print(f"güncellendi: {doc}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
