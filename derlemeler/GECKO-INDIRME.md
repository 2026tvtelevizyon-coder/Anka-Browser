# ANKA Browser 2.0 (GeckoView) — indirilebilir APK

Bu derleme **Firefox motorunu (GeckoView) APK içinde taşır**; cihazın
WebView'ine bağımlı değildir. Uzantılar gerçek WebExtension altyapısıyla
çalışır ve **uBlock Origin paketle gelir**.

| | |
|---|---|
| Dosya | `ANKA-Gecko-2.0.0-arm64.apk` |
| Boyut | 191.14 MB (200423396 bayt) |
| Paket / sürüm | `com.anka.browser` · 2.0.0 (versionCode 3) |
| Motor | GeckoView (Mozilla Firefox) · arm64-v8a |
| Uzantı kaynağı | addons.mozilla.org (AMO, imzalı .xpi) |
| İmza kontrolü | Yayın öncesi CI `apksigner verify` çalıştırır |
| SHA-256 | `b1c6488b1c9088a1e92d125bf81bbf255ab1e50a59beaee63560d2b538f28b1a` |
| İndir | [GitHub Release'ten APK'yı al](https://github.com/2026tvtelevizyon-coder/Anka-Browser/releases/download/v2.0.0/ANKA-Gecko-2.0.0-arm64.apk) |

Doğrulama: `python3 tools/verify_gecko_apk.py ANKA-Gecko-2.0.0-arm64.apk`

## Kurulum

1. Yukarıdaki **APK'yı al** bağlantısına dokunun.
2. Android'de "bilinmeyen kaynaklara izin ver" onayını verin.
3. Dosyaya dokunup **Kur**'a basın.
4. İlk açılışta uBlock Origin kurulur (Uzantılar ekranından doğrulanabilir).

> APK, GitHub'ın kaynak depolarındaki 100 MB dosya sınırını aştığı için
> GitHub Release varlığı olarak sunulur; bu `derlemeler/` sayfası doğrulanmış
> APK'ya kalıcı indirme bağlantısı verir.

> Not: 1.0.x (WebView/Chromium) sürümü farklı bir anahtarla imzalandığı için
> önce eski ANKA'yı kaldırmanız gerekir.
