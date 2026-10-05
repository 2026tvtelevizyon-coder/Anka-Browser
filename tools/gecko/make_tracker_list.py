#!/usr/bin/env python3
"""
ANKA Browser (GeckoView) — izleyici alan adı listesi üreticisi

Elde bulunan filtre listelerinden (EasyList, EasyPrivacy, uBlock, AdGuard TR)
`||alanadi^` biçimindeki kuralları toplayıp Gecko sürümünün kalkan listesini
üretir: gecko/app/src/main/assets/adblock/trackers.txt

Bu liste, GeckoView'in üst düzey gezinti denetiminde (NavigationDelegate)
kullanılır; alt kaynakların engellenmesi ise paketle gelen uBlock Origin'in
gerçek WebExtension altyapısıyla yapılır.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LIST_DIR = ROOT / "android" / "app" / "src" / "main" / "assets" / "adblock" / "lists"
OUT = ROOT / "gecko" / "app" / "src" / "main" / "assets" / "adblock" / "trackers.txt"
LIMIT = 40_000

RULE = re.compile(r"^\|\|([a-z0-9][a-z0-9.-]*\.[a-z]{2,})\^")
SKIP = ("cdn.", "static.", "fonts.", "img.")


def collect() -> list[str]:
    hosts: set[str] = set()
    for path in sorted(LIST_DIR.glob("*.txt")):
        with path.open("r", encoding="utf-8", errors="ignore") as handle:
            for line in handle:
                line = line.strip()
                if not line or line.startswith(("!", "[", "#")):
                    continue
                match = RULE.match(line)
                if not match:
                    continue
                host = match.group(1).lower()
                if len(host) < 5 or host.startswith(SKIP):
                    continue
                hosts.add(host)
    return sorted(hosts)


def main() -> int:
    if not LIST_DIR.exists():
        print(f"filtre listeleri yok: {LIST_DIR}", file=sys.stderr)
        return 1
    hosts = collect()[:LIMIT]
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with OUT.open("w", encoding="utf-8") as out:
        out.write("# ANKA Kalkanı — üst düzey gezinti engelleme listesi (otomatik üretilir)\n")
        out.write("# Kaynaklar: EasyList, EasyPrivacy, uBlock filtreleri, AdGuard Türkçe\n")
        out.write(f"# Kural sayısı: {len(hosts)}\n")
        out.write("\n".join(hosts))
        out.write("\n")
    print(f"trackers.txt üretildi: {len(hosts)} alan adı · {OUT.stat().st_size / 1024:.0f} KB")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
