#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ANKA Browser — zipalign (saf Python uygulaması)

Android'in `zipalign` aracıyla aynı işi yapar: her ZIP girdisinin veri
başlangıcını 4 bayt (paylaşımlı kütüphanelerde 4096 bayt) sınırına hizalar.
Hizalama, APK'nın mmap ile doğrudan okunabilmesi için gereklidir; Android 11+
cihazlar hizalanmamış APK'ları kurmaz.

Kullanım:
    python3 tools/zipalign.py [-f] [-p 4] [-v] girdi.apk çıktı.apk
    python3 tools/zipalign.py -c [-p 4] girdi.apk

    -f     çıktı varsa üzerine yaz
    -p N   .so dosyaları için sayfa hizası (varsayılan 4096; 0 = kapalı)
    -v     ayrıntılı çıktı
    -c     yalnızca denetle (hizalar, yeniden yazmaz)

SPDX-License-Identifier: GPL-3.0-or-later
"""

from __future__ import annotations

import argparse
import struct
import sys
import time
import zipfile
import zlib
from pathlib import Path

# ZIP yerel başlık: imza, sürüm, bayraklar, yöntem, saat, tarih,
#                  crc, sıkıştırılmış boyut, açık boyut, ad, extra
LOCAL_HEADER = struct.Struct("<IHHHHHIIIHH")

# ZIP merkezî dizin başlığı
CENTRAL_HEADER = struct.Struct("<IHHHHHHIIIHHHHHII")

# Arşiv sonu kaydı
END_OF_CENTRAL = struct.Struct("<IHHHHIIH")

# Hizalama dolgusunda kullanılan özel "extra field" kimliği
PADDING_EXTRA_ID = 0xD935

STORE = 0
DEFLATE = 8

# Doğrudan (mmap ile) okunmak istenen, sıkıştırılmaması gereken dosyalar
UNCOMPRESSED_SUFFIXES = (
    ".so", ".png", ".jpg", ".jpeg", ".webp", ".gif", ".ogg", ".mp3", ".mp4",
    ".wav", ".woff", ".woff2", ".ttf", ".otf",
)


class Entry:
    """ZIP girdisi."""

    __slots__ = ("name", "data", "method", "mtime", "mdate", "external_attr",
                 "internal_attr", "extra", "comment", "offset", "align",
                 "compress_size", "local_extra_len", "crc")

    def __init__(self, name, data, method, mtime, mdate, external_attr,
                 internal_attr, extra, comment, align):
        self.name = name
        self.data = data
        self.method = method
        self.mtime = mtime
        self.mdate = mdate
        self.external_attr = external_attr
        self.internal_attr = internal_attr
        self.extra = extra
        self.comment = comment
        self.align = align
        self.offset = 0
        self.compress_size = 0
        self.local_extra_len = 0
        self.crc = zlib.crc32(data) & 0xFFFFFFFF


def dos_time(tuple_time) -> tuple[int, int]:
    """(yıl, ay, gün, saat, dakika, saniye) → (DOS saat, DOS tarih)."""
    year, month, day, hour, minute, second = tuple_time
    if year < 1980:
        year, month, day, hour, minute, second = 1980, 1, 1, 0, 0, 0
    mtime = (hour << 11) | (minute << 5) | (second // 2)
    mdate = ((year - 1980) << 9) | (month << 5) | day
    return mtime, mdate


def _deflate(data: bytes, level: int = 9) -> bytes:
    """ZIP'in beklediği ham (sarmalamasız) deflate akışı."""
    compressor = zlib.compressobj(level, zlib.DEFLATED, -15)
    return compressor.compress(data) + compressor.flush()


def _needs_store(name: str) -> bool:
    return name.lower().endswith(UNCOMPRESSED_SUFFIXES)


def read_entries(src: Path, page_align: int, verbose: bool = False) -> list[Entry]:
    entries: list[Entry] = []
    with zipfile.ZipFile(src) as archive:
        for info in archive.infolist():
            data = archive.read(info.filename)
            method = info.compress_type
            if _needs_store(info.filename) and method != STORE:
                if verbose:
                    print(f"     · sıkıştırma kaldırıldı: {info.filename}")
                method = STORE
            if method not in (STORE, DEFLATE):
                method = DEFLATE
            align = 4
            if page_align and info.filename.lower().endswith(".so") and method == STORE:
                align = page_align
            mtime, mdate = dos_time(info.date_time)
            entries.append(Entry(
                name=info.filename,
                data=data,
                method=method,
                mtime=mtime,
                mdate=mdate,
                external_attr=info.external_attr,
                internal_attr=info.internal_attr,
                extra=info.extra or b"",
                comment=info.comment or b"",
                align=align,
            ))
    return entries


def _filtered_extra(extra: bytes) -> bytes:
    """Zip64 gibi hizalama dışı extra alanları olduğu gibi korur."""
    if not extra:
        return b""
    out = b""
    pos = 0
    while pos + 4 <= len(extra):
        extra_id, length = struct.unpack_from("<HH", extra, pos)
        if pos + 4 + length > len(extra):
            break
        out += extra[pos:pos + 4 + length]
        pos += 4 + length
    return out


def write_entry(out, entry: Entry, offset: int, verbose: bool = False) -> int:
    payload = entry.data
    if entry.method == DEFLATE:
        payload = _deflate(payload)
    entry.compress_size = len(payload)

    name_bytes = entry.name.encode("utf-8")
    base_extra = _filtered_extra(entry.extra)

    entry.offset = offset
    header_len = LOCAL_HEADER.size + len(name_bytes) + len(base_extra)
    data_offset = offset + header_len
    pad = (-data_offset) % entry.align if entry.align else 0
    if pad and pad < 4:
        pad += max(entry.align, 4)
    extra = base_extra
    if pad:
        extra += struct.pack("<HH", PADDING_EXTRA_ID, pad - 4) + b"\x00" * (pad - 4)
        if verbose:
            print(f"     · {entry.name}: {pad} bayt dolgu (hiza {entry.align})")
    entry.local_extra_len = len(extra)

    out.write(LOCAL_HEADER.pack(
        0x04034B50, 20, 0x0800, entry.method, entry.mtime, entry.mdate,
        entry.crc, entry.compress_size, len(entry.data),
        len(name_bytes), len(extra)))
    out.write(name_bytes)
    out.write(extra)
    if payload:
        out.write(payload)
    # Dosya konumu gerçekte yazılan bayt kadar ilerler (dolgu dahil)
    return offset + LOCAL_HEADER.size + len(name_bytes) + len(extra) + len(payload)


def build(src: Path, dst: Path, page_align: int = 4096, verbose: bool = False) -> None:
    entries = read_entries(src, page_align, verbose)
    with open(dst, "wb") as out:
        offset = 0
        for entry in entries:
            offset = write_entry(out, entry, offset, verbose)

        central_start = offset
        central_size = 0
        for entry in entries:
            name_bytes = entry.name.encode("utf-8")
            out.write(CENTRAL_HEADER.pack(
                0x02014B50, 20, 20, 0x0800, entry.method,
                entry.mtime, entry.mdate, entry.crc, entry.compress_size,
                len(entry.data), len(name_bytes), 0,
                len(entry.comment), 0, entry.internal_attr,
                entry.external_attr, entry.offset))
            out.write(name_bytes)
            out.write(entry.comment)
            central_size += (CENTRAL_HEADER.size + len(name_bytes)
                             + len(entry.comment))

        out.write(END_OF_CENTRAL.pack(
            0x06054B50, 0, 0, len(entries), len(entries),
            central_size, central_start, 0))

    if verbose:
        print(f"   ✓ {len(entries)} girdi hizalandı → {dst}")


def check(src: Path, page_align: int = 4096) -> int:
    """Hizalamayı denetler (zipalign -c)."""
    problems = 0
    with open(src, "rb") as handle, zipfile.ZipFile(src) as archive:
        for info in archive.infolist():
            align = page_align if (info.filename.lower().endswith(".so")
                                   and info.compress_type == STORE) else 4
            handle.seek(info.header_offset)
            raw = handle.read(LOCAL_HEADER.size)
            if len(raw) < LOCAL_HEADER.size:
                print(f"   ✗ {info.filename}: yerel başlık okunamadı")
                problems += 1
                continue
            fields = LOCAL_HEADER.unpack(raw)
            name_len, extra_len = fields[9], fields[10]
            data_offset = info.header_offset + LOCAL_HEADER.size + name_len + extra_len
            if data_offset % align != 0:
                print(f"   ✗ {info.filename}: veri ofseti {data_offset} "
                      f"({align} bayt hizasına uymuyor)")
                problems += 1
    if problems == 0:
        print(f"   ✓ hizalama doğru: {src} ({len(archive.infolist())} girdi)")
    return 1 if problems else 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="ANKA zipalign (Python)")
    parser.add_argument("-f", action="store_true", help="çıktının üzerine yaz")
    parser.add_argument("-p", type=int, default=4096, metavar="N",
                        help=".so hizası (varsayılan 4096, 0 = kapalı)")
    parser.add_argument("-v", action="store_true", help="ayrıntılı çıktı")
    parser.add_argument("-c", action="store_true", help="yalnızca denetle")
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path, nargs="?")
    args = parser.parse_args(argv)

    if not args.input.exists():
        print(f"girdi bulunamadı: {args.input}", file=sys.stderr)
        return 2
    if args.c:
        return check(args.input, args.p)
    if args.output is None:
        print("çıktı belirtilmedi (denetlemek için -c kullanın)", file=sys.stderr)
        return 2
    if args.output.exists() and not args.f:
        print(f"çıktı var: {args.output} (üzerine yazmak için -f)", file=sys.stderr)
        return 2

    started = time.time()
    build(args.input, args.output, args.p, args.v)
    print(f"   ✓ zipalign tamam ({args.input.name} → {args.output.name}, "
          f"{time.time() - started:.2f} sn)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
