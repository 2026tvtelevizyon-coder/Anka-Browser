#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ANKA Browser — üçüncü taraf varlıkları hazırlar.

  * uBlock Origin (GPLv3)  : resmî kaynak deposundan derlenir (make chromium)
                             → android/app/src/main/assets/thirdparty/uBlock0.chromium.zip
  * ANKA Shield filtreleri : uBlock Origin uAssets (GPLv3) + AdGuard Türkçe filtre
                             → android/app/src/main/assets/adblock/lists/*.txt

Bu dosyalar telif hakları nedeniyle depoda tutulmaz; derleme sırasında indirilir.
UBlock Origin GPLv3, filtre listeleri kendi lisanslarına (GPLv3/CC BY-SA 3.0)
tabidir — ayrıntılar için README ve android/app/src/main/assets/licenses/.
"""

from __future__ import annotations

import json
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WORK = ROOT / "build" / "thirdparty"
ASSETS = ROOT / "android" / "app" / "src" / "main" / "assets"

UBO_REPO = "https://github.com/gorhill/uBlock"
UASSETS_REPO = "https://github.com/uBlockOrigin/uAssets"
ADGUARD_REPO = "https://github.com/AdguardTeam/AdguardFilters"


def log(msg: str) -> None:
    print(f"   \033[36m·\033[0m {msg}", flush=True)


def ok(msg: str) -> None:
    print(f"   \033[32m✓\033[0m {msg}", flush=True)


def warn(msg: str) -> None:
    print(f"   \033[33m!\033[0m {msg}", flush=True)


def sh(cmd: list[str], cwd: Path | None = None, quiet: bool = True) -> subprocess.CompletedProcess:
    res = subprocess.run(cmd, cwd=str(cwd) if cwd else None,
                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if res.returncode != 0:
        print(res.stdout[-4000:])
        raise SystemExit(f"komut başarısız: {' '.join(cmd[:3])} …")
    if not quiet:
        print(res.stdout[-2000:])
    return res


def clone(url: str, dest: Path, sparse: list[str] | None = None) -> None:
    if dest.exists():
        shutil.rmtree(dest)
    dest.parent.mkdir(parents=True, exist_ok=True)
    cmd = ["git", "clone", "--depth", "1"]
    if sparse:
        cmd += ["--filter=blob:none", "--sparse"]
    sh(cmd + [url, str(dest)])
    if sparse:
        sh(["git", "sparse-checkout", "set"] + sparse, cwd=dest)


def fetch_ublock_origin() -> None:
    """uBlock Origin'i resmî kaynaktan derler ve APK varlıklarına paketler."""
    target = ASSETS / "thirdparty" / "uBlock0.chromium.zip"
    if target.exists() and target.stat().st_size > 1_000_000:
        ok(f"uBlock Origin hazır: {target.name} ({target.stat().st_size/1024/1024:.1f} MB)")
        return
    log("uBlock Origin kaynağı indiriliyor (gorhill/uBlock)…")
    src = WORK / "uBlock"
    clone(UBO_REPO, src)
    version = (src / "dist" / "version").read_text().strip()
    log(f"uBlock Origin sürüm {version} derleniyor…")
    sh(["bash", "tools/pull-assets.sh"], cwd=src)
    sh(["bash", "tools/make-chromium.sh", "all"], cwd=src)
    built = src / "dist" / "build" / "uBlock0.chromium"
    if not built.exists():
        raise SystemExit("uBlock Origin derlemesi başarısız (dist/build/uBlock0.chromium yok)")

    # Listeleri filtre klasörüne de kopyala (ANKA Shield motoru bunları doğrudan okur)
    lists_dir = ASSETS / "adblock" / "lists"
    lists_dir.mkdir(parents=True, exist_ok=True)
    copied = 0
    uassets = src / "dist" / "build" / "uAssets"
    for src_file, name in [
        (uassets / "prod" / "thirdparties" / "easylist.txt", "easylist.txt"),
        (uassets / "prod" / "thirdparties" / "easyprivacy.txt", "easyprivacy.txt"),
        (uassets / "prod" / "filters" / "filters.txt", "ublock-filters.txt"),
        (uassets / "prod" / "filters" / "badware.txt", "ublock-badware.txt"),
        (uassets / "prod" / "filters" / "privacy.txt", "ublock-privacy.txt"),
        (uassets / "prod" / "filters" / "quick-fixes.txt", "ublock-quick-fixes.txt"),
        (uassets / "prod" / "filters" / "filters-mobile.txt", "ublock-mobile.txt"),
        (uassets / "prod" / "filters" / "unbreak.txt", "ublock-unbreak.txt"),
        (uassets / "prod" / "filters" / "annoyances-cookies.txt", "annoyances-cookies.txt"),
        (uassets / "prod" / "filters" / "annoyances-others.txt", "annoyances-others.txt"),
    ]:
        if src_file.exists():
            shutil.copy2(src_file, lists_dir / name)
            copied += 1
    log(f"{copied} filtre listesi kopyalandı")

    target.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as z:
        for path in sorted(built.rglob("*")):
            if path.is_file():
                z.write(path, str(path.relative_to(built)))
    ok(f"uBlock Origin paketlendi: {target.name} ({target.stat().st_size/1024/1024:.1f} MB)")


def fetch_turkish_list() -> None:
    """AdGuard Türkçe filtre bölümlerini tek listede birleştirir (Python ile)."""
    target = ASSETS / "adblock" / "lists" / "turkiye-adguard.txt"
    if target.exists() and target.stat().st_size > 10_000:
        ok(f"Türkçe filtre listesi hazır ({target.stat().st_size//1024} KB)")
        return
    log("AdGuard Türkçe filtre listesi indiriliyor…")
    src = WORK / "adguard"
    try:
        clone(ADGUARD_REPO, src, sparse=["TurkishFilter"])
    except SystemExit:
        warn("Türkçe liste indirilemedi — Türkçe filtreler atlanacak")
        return
    sections = src / "TurkishFilter" / "sections"
    order = ["adservers.txt", "adservers_firstparty.txt", "general_extensions.txt",
             "general_url.txt", "general_elemhide.txt", "specific.txt",
             "antiadblock.txt", "allowlist.txt"]
    parts: list[str] = [
        "[Adblock Plus 2.0]",
        "! Başlık: AdGuard Türkçe Filtresi (ANKA Shield için birleştirildi)",
        "! Kaynak: https://github.com/AdguardTeam/AdguardFilters (GPLv3)",
        "! Derleme: tools/fetch_thirdparty.py",
    ]
    count = 0
    for name in order:
        path = sections / name
        if not path.exists():
            continue
        text = path.read_text(encoding="utf-8", errors="replace")
        parts.append(f"\n! ==== {name} ====")
        parts.append(text)
        count += 1
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text("\n".join(parts), encoding="utf-8")
    ok(f"Türkçe filtre listesi oluşturuldu ({count} bölüm, {target.stat().st_size//1024} KB)")


def write_manifest() -> None:
    """Varlık sürüm bilgisi — uygulama ilk açılışta bunu kontrol eder."""
    lists_dir = ASSETS / "adblock" / "lists"
    info = {
        "uboLists": sorted(p.name for p in lists_dir.glob("*.txt")) if lists_dir.exists() else [],
        "builtWith": "tools/fetch_thirdparty.py",
    }
    (ASSETS / "thirdparty").mkdir(parents=True, exist_ok=True)
    (ASSETS / "thirdparty" / "manifest.json").write_text(
        json.dumps(info, indent=2, ensure_ascii=False), encoding="utf-8")


def main() -> int:
    WORK.mkdir(parents=True, exist_ok=True)
    print("Üçüncü taraf varlıklar hazırlanıyor…")
    fetch_ublock_origin()
    fetch_turkish_list()
    write_manifest()
    # hazır işareti (hızlı derleme --fast bunu kullanır)
    (ASSETS / "thirdparty" / ".prepared").write_text("ok\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
