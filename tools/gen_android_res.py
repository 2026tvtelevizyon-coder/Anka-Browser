#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ANKA Browser — Android kaynak üreticisi (Python)

Vektör simgeleri ve arka plan çizilebilirlerini üretir.
Böylece XML kaynakları elle yazılmaz, tek bir kaynaktan tutarlı biçimde üretilir.

    python3 tools/gen_android_res.py            # yeniden üret
    python3 tools/gen_android_res.py --check    # yalnızca doğrula (yazmaz)

Not: Ekran düzenleri (res/layout/*.xml) elle yazılmıştır; bu betik yalnızca
vektör simgeleri, arka planları ve uyarlanabilir simgeyi üretir.

SPDX-License-Identifier: GPL-3.0-or-later
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "android" / "app" / "src" / "main" / "res"

# --------------------------------------------------------------------------
# Vektör simgeler (Material Symbols yol verileri, 24x24 viewport)
# --------------------------------------------------------------------------
ICONS: dict[str, str] = {
    "arrow_back": "M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z",
    "arrow_forward": "M12,4l-1.41,1.41L16.17,11H4v2h12.17l-5.58,5.59L12,20l8,-8z",
    "close": "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z",
    "reload": "M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -8,8s3.58,8 8,8c3.73,0 6.84,-2.55 7.73,-6h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78L14,12h6V6l-2.35,2.35z",
    "more_vert": "M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z",
    "tab": "M21,3H3v18h18V3zM19,19H5V7h14v12zM17,9H7v2h10V9z",
    "home": "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z",
    "star": "M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z",
    "star_border": "M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24zM12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z",
    "history": "M13,3c-4.97,0 -9,4.03 -9,9L1,12l3.89,3.89 0.07,0.14L9,12L6,12c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,19.99 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9zM12,8v5l4.28,2.54 0.72,-1.21 -3.5,-2.08L13.5,8L12,8z",
    "download": "M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z",
    "settings": "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z",
    "extension": "M20.5,11H19V7c0,-1.1 -0.9,-2 -2,-2h-4V3.5C13,2.12 11.88,1 10.5,1S8,2.12 8,3.5V5H4C2.9,5 2.01,5.9 2.01,7v3.8H3.5C5.05,10.8 6.3,12.06 6.3,13.6S5.04,16.4 3.5,16.4H2V20c0,1.1 0.9,2 2,2h3.8v-1.5c0,-1.54 1.26,-2.8 2.8,-2.8 1.54,0 2.8,1.26 2.8,2.8V22h4c1.1,0 2,-0.9 2,-2v-4h1.5c1.38,0 2.5,-1.12 2.5,-2.5S21.88,11 20.5,11z",
    "search": "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z",
    "share": "M18,16.08c-0.76,0 -1.44,0.3 -1.96,0.77L8.91,12.7c0.05,-0.23 0.09,-0.46 0.09,-0.7s-0.04,-0.47 -0.09,-0.7l7.05,-4.11c0.54,0.5 1.25,0.81 2.04,0.81 1.66,0 3,-1.34 3,-3s-1.34,-3 -3,-3 -3,1.34 -3,3c0,0.24 0.04,0.47 0.09,0.7L8.04,9.81C7.5,9.31 6.79,9 6,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3c0.79,0 1.5,-0.31 2.04,-0.81l7.12,4.16c-0.05,0.21 -0.08,0.43 -0.08,0.65 0,1.61 1.31,2.92 2.92,2.92s2.92,-1.31 2.92,-2.92 -1.31,-2.92 -2.92,-2.92z",
    "shield": "M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5L12,1zM12,11.99h7c-0.53,4.12 -3.28,7.79 -7,8.94V12H5V6.3l7,-3.11V11.99z",
    "lock": "M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10c0,-1.1 -0.9,-2 -2,-2zM12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2zM15.1,8H8.9V6c0,-1.71 1.39,-3.1 3.1,-3.1 1.71,0 3.1,1.39 3.1,3.1V8z",
    "globe": "M11.99,2C6.47,2 2,6.48 2,12s4.47,10 9.99,10C17.52,22 22,17.52 22,12S17.52,2 11.99,2zM18.92,8h-2.95c-0.32,-1.25 -0.78,-2.45 -1.38,-3.56 1.84,0.63 3.37,1.91 4.33,3.56zM12,4.04c0.83,1.2 1.48,2.53 1.91,3.96h-3.82c0.43,-1.43 1.08,-2.76 1.91,-3.96zM4.26,14C4.1,13.36 4,12.69 4,12s0.1,-1.36 0.26,-2h3.38c-0.08,0.66 -0.14,1.32 -0.14,2 0,0.68 0.06,1.34 0.14,2H4.26zM6.08,16h2.95c0.32,1.25 0.78,2.45 1.38,3.56 -1.84,-0.63 -3.37,-1.9 -4.33,-3.56zM9.03,8H6.08c0.96,-1.66 2.49,-2.93 4.33,-3.56C9.81,5.55 9.35,6.75 9.03,8zM12,19.96c-0.83,-1.2 -1.48,-2.53 -1.91,-3.96h3.82c-0.43,1.43 -1.08,2.76 -1.91,3.96zM14.34,14H9.66c-0.09,-0.66 -0.16,-1.32 -0.16,-2 0,-0.68 0.07,-1.35 0.16,-2h4.68c0.09,0.65 0.16,1.32 0.16,2 0,0.68 -0.07,1.34 -0.16,2zM14.59,19.56c0.6,-1.11 1.06,-2.31 1.38,-3.56h2.95c-0.96,1.65 -2.49,2.93 -4.33 3.56zM16.36,14c0.08,-0.66 0.14,-1.32 0.14,-2 0,-0.68 -0.06,-1.34 -0.14,-2h3.38c0.16,0.64 0.26,1.31 0.26,2s-0.1,1.36 -0.26,2h-3.38z",
    "add": "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z",
    "chevron_up": "M7.41,15.41L12,10.83l4.59,4.58L18,14l-6,-6 -6,6z",
    "chevron_down": "M7.41,8.59L12,13.17l4.59,-4.58L18,10l-6,6 -6,-6 1.41,-1.41z",
    "text_fields": "M2.5,4v3h5v12h3V7h5V4h-13zM21.5,9h-9v3h3v7h3v-7h3V9z",
    "desktop_windows": "M21,2H3c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h7v2H8v2h8v-2h-2v-2h7c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM21,16H3V4h18v12z",
    "visibility_off": "M12,7c2.76,0 5,2.24 5,5 0,0.65 -0.13,1.26 -0.36,1.83l2.92,2.92c1.51,-1.26 2.7,-2.89 3.43,-4.75 -1.73,-4.39 -6,-7.5 -11,-7.5 -1.4,0 -2.74,0.25 -3.98,0.7l2.16,2.16C10.74,7.13 11.35,7 12,7zM2,4.27l2.28,2.28 0.46,0.46C3.08,8.3 1.78,10.02 1,12c1.73,4.39 6,7.5 11,7.5 1.55,0 3.03,-0.3 4.38,-0.84l0.42,0.42L19.73,22 21,20.73 3.27,3 2,4.27zM7.53,9.8l1.55,1.55c-0.05,0.21 -0.08,0.43 -0.08,0.65 0,1.66 1.34,3 3,3 0.22,0 0.44,-0.03 0.65,-0.08l1.55,1.55c-0.67,0.33 -1.41,0.53 -2.2,0.53 -2.76,0 -5,-2.24 -5,-5 0,-0.79 0.2,-1.53 0.53,-2.2z",
    "info": "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM13,17h-2v-6h2v6zM13,9h-2V7h2v2z",
    "error": "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM13,17h-2v-2h2v2zM13,13h-2V7h2v6z",
    "delete": "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z",
    "edit": "M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z",
    "check": "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z",
    "refresh_off": "M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -8,8s3.58,8 8,8c3.73,0 6.84,-2.55 7.73,-6h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78L14,12h6V6l-2.35,2.35z",
    "palette": "M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9c0.83,0 1.5,-0.67 1.5,-1.5 0,-0.39 -0.15,-0.74 -0.39,-1.01 -0.23,-0.26 -0.38,-0.61 -0.38,-0.99 0,-0.83 0.67,-1.5 1.5,-1.5H16c2.76,0 5,-2.24 5,-5 0,-4.42 -4.03,-8 -9,-8zM6.5,13c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,10 6.5,10 8,10.67 8,11.5 7.33,13 6.5,13zM9.5,9C8.67,9 8,8.33 8,7.5S8.67,6 9.5,6 11,6.67 11,7.5 10.33,9 9.5,9zM14.5,9c-0.83,0 -1.5,-0.67 -1.5,-1.5S13.67,6 14.5,6 16,6.67 16,7.5 15.33,9 14.5,9zM17.5,13c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z",
    "power_settings_new": "M13,3h-2v10h2V3zM17.83,5.17l-1.42,1.42C17.99,7.86 19,9.81 19,12c0,3.87 -3.13,7 -7,7s-7,-3.13 -7,-7c0,-2.19 1.01,-4.14 2.58,-5.42L6.17,5.17C4.23,6.82 3,9.26 3,12c0,4.97 4.03,9 9,9s9,-4.03 9,-9c0,-2.74 -1.23,-5.18 -3.17,-6.83z",
}

# ANKA logosu: alevden yükselen anka kuşu (marka kimliği)
LOGO_PATHS = [
    # sol kanat
    ('url(#wing_left)', "M34,50C25,47 16,38 15,26c5,6 11,9 17,9c-6,-5 -11,-13 -9,-20c6,9 12,15 17,19z"),
    # sağ kanat
    ('url(#wing_right)', "M34,50C43,47 52,38 53,26c-5,6 -11,9 -17,9c6,-5 11,-13 9,-20c-6,9 -12,15 -17,19z"),
    # gövde
    ('#FFE082', "M34,26c2,4 2,8 0,12c-2,-4 -2,-8 0,-12z"),
    # baş
    ('#FFD54F', "M34,18m-3.2,0a3.2,3.2 0,1 1,6.4 0a3.2,3.2 0,1 1,-6.4 0"),
    # kuyruk
    ('url(#wing_left)', "M34,50c-2,5 -6,10 -11,13c6,-2 10,-5 11,-8c1,3 5,6 11,8c-5,-3 -9,-8 -11,-13z"),
]

VECTOR_TEMPLATE = """<?xml version="1.0" encoding="utf-8"?>
<!-- ANKA Browser — {label} simgesi (vektör) -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24"
    android:tint="?android:attr/colorControlNormal">
    <path
        android:fillColor="@android:color/white"
        android:pathData="{path}" />
</vector>
"""

LOGO_TEMPLATE = """<?xml version="1.0" encoding="utf-8"?>
<!--
  ANKA Browser — anka kuşu logosu.
  Depodaki React arayüzünde yer alan amblem, vektör çizime dönüştürülmüştür.
-->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="68"
    android:viewportHeight="68">
    <path android:pathData="M0,0h68v68H0z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:startX="0" android:startY="68"
                android:endX="68" android:endY="0"
                android:type="linear">
                <item android:offset="0" android:color="#FF2A0D10" />
                <item android:offset="0.6" android:color="#FF4A1410" />
                <item android:offset="1" android:color="#FF7A2A00" />
            </gradient>
        </aapt:attr>
    </path>
    <path android:pathData="{left}">
        <aapt:attr name="android:fillColor">
            <gradient
                android:startX="15" android:startY="52"
                android:endX="40" android:endY="20"
                android:type="linear">
                <item android:offset="0" android:color="#FFF29900" />
                <item android:offset="1" android:color="#FFEA4335" />
            </gradient>
        </aapt:attr>
    </path>
    <path android:pathData="{right}">
        <aapt:attr name="android:fillColor">
            <gradient
                android:startX="30" android:startY="20"
                android:endX="55" android:endY="52"
                android:type="linear">
                <item android:offset="0" android:color="#FFFBBC04" />
                <item android:offset="1" android:color="#FFFF6D00" />
            </gradient>
        </aapt:attr>
    </path>
    <path android:pathData="{tail}">
        <aapt:attr name="android:fillColor">
            <gradient
                android:startX="22" android:startY="60"
                android:endX="46" android:endY="48"
                android:type="linear">
                <item android:offset="0" android:color="#FFF29900" />
                <item android:offset="1" android:color="#FFEA4335" />
            </gradient>
        </aapt:attr>
    </path>
    <path android:fillColor="#FFFFE082" android:pathData="M34,26c2,4 2,8 0,12c-2,-4 -2,-8 0,-12z" />
    <path android:fillColor="#FFFFD54F" android:pathData="M34,18m-3.2,0a3.2,3.2 0,1 1,6.4 0a3.2,3.2 0,1 1,-6.4 0" />
    <path android:fillColor="#FFFF6D00" android:pathData="M34,8c-1.4,3 -1.4,6 0,9c1.4,-3 1.4,-6 0,-9z" />
</vector>
"""

# --------------------------------------------------------------------------
# Çizilebilir arka planlar
# --------------------------------------------------------------------------
DRAWABLES: dict[str, str] = {
    "bg_omnibox": """<?xml version="1.0" encoding="utf-8"?>
<!-- Adres çubuğu arka planı -->
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="?android:attr/colorBackgroundFloating" />
    <corners android:radius="21dp" />
    <stroke android:width="1dp" android:color="#22000000" />
</shape>
""",
    "bg_card": """<?xml version="1.0" encoding="utf-8"?>
<!-- Sekme değiştirici kartı -->
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="#FFFFFFFF" />
    <corners android:radius="12dp" />
</shape>
""",
    "bg_card_dark": """<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="#FF2D2E30" />
    <corners android:radius="12dp" />
</shape>
""",
    "bg_find_bar": """<?xml version="1.0" encoding="utf-8"?>
<!-- Sayfada ara çubuğu -->
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="#FFFFFFFF" />
    <corners android:radius="24dp" />
    <stroke android:width="1dp" android:color="#22000000" />
</shape>
""",
    "bg_tab_count": """<?xml version="1.0" encoding="utf-8"?>
<!-- Sekme sayısı kutusu -->
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="#22000000" />
    <corners android:radius="6dp" />
    <stroke android:width="2dp" android:color="#FF202124" />
</shape>
""",
    "bg_incognito_banner": """<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="#FF202124" />
    <corners android:radius="16dp" />
</shape>
""",
    "bg_sheet": """<?xml version="1.0" encoding="utf-8"?>
<!-- Alt sayfa (menü) arka planı -->
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="#FFFFFFFF" />
    <corners android:topLeftRadius="18dp" android:topRightRadius="18dp" />
</shape>
""",
}

# --------------------------------------------------------------------------
# Düzenler (layout)
# --------------------------------------------------------------------------
# --------------------------------------------------------------------------
# Uyarlanabilir simge
# --------------------------------------------------------------------------
MIPMAP_ICON = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
"""

IC_LAUNCHER_BACKGROUND = """<?xml version="1.0" encoding="utf-8"?>
<!-- ANKA Browser — simge arka planı (Anka Ateşi degradesi) -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="M0,0h108v108H0z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:startX="0" android:startY="108"
                android:endX="108" android:endY="0"
                android:type="linear">
                <item android:offset="0" android:color="#FF1A0C0E" />
                <item android:offset="0.55" android:color="#FF3A1410" />
                <item android:offset="1" android:color="#FF7A2A00" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
"""


def write(path: Path, content: str, check: bool) -> bool:
    if check:
        if not path.exists():
            print(f"   ✗ eksik: {path.relative_to(ROOT)}")
            return False
        return True
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    return True


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="ANKA Android kaynak üreticisi")
    parser.add_argument("--check", action="store_true", help="yazmadan doğrula")
    args = parser.parse_args(argv)

    written = 0
    missing = 0

    for name, path_data in ICONS.items():
        label = name.replace("_", " ")
        xml = VECTOR_TEMPLATE.format(label=label, path=path_data)
        ok = write(RES / "drawable" / f"ic_{name}.xml", xml, args.check)
        written += 1
        missing += 0 if ok else 1

    logo = LOGO_TEMPLATE.format(left=LOGO_PATHS[0][1], right=LOGO_PATHS[1][1],
                                tail=LOGO_PATHS[4][1])
    for target in ("ic_launcher_foreground.xml", "ic_launcher_phoenix.xml", "logo_anka.xml"):
        ok = write(RES / "drawable" / target, logo, args.check)
        written += 1
        missing += 0 if ok else 1
    ok = write(RES / "drawable" / "ic_launcher_background.xml", IC_LAUNCHER_BACKGROUND, args.check)
    written += 1
    missing += 0 if ok else 1
    for variant in ("ic_launcher.xml", "ic_launcher_round.xml"):
        ok = write(RES / "mipmap-anydpi-v26" / variant, MIPMAP_ICON, args.check)
        written += 1
        missing += 0 if ok else 1

    for name, xml in DRAWABLES.items():
        ok = write(RES / "drawable" / f"{name}.xml", xml, args.check)
        written += 1
        missing += 0 if ok else 1

    if args.check:
        print(f"doğrulama: {written} kaynak, {missing} eksik")
        return 1 if missing else 0
    print(f"✓ {written} Android kaynağı üretildi → {RES.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
