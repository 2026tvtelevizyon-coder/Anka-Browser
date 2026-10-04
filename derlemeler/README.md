# ANKA Browser — Derlemeler (indirilebilir APK)

Bu klasör, **kurulmaya hazır imzalı APK** dosyalarını barındırır.

## Son derleme

| | |
|---|---|
| Dosya | `ANKA-Browser-1.0.0.apk` |
| Boyut | 8.08 MB (8.471.986 bayt) |
| Paket adı | `com.anka.browser` |
| Sürüm | 1.0.0 (versionCode 1) |
| minSdk / targetSdk | 26 (Android 8.0) / 34 (Android 14) |
| İmza | APK Signature Scheme v1 + v2 + v3 (RSA 4096) |
| SHA-256 | `a98e1fee68950a9af8197958e701ddcf9204fd96a739ac2d48f82b88791f991d` |

Doğrulama: `python3 tools/verify_apk.py derlemeler/ANKA-Browser-1.0.0.apk`

## Telefona kurulum

1. APK dosyasını indirin (aşağıdaki bağlantıya dokunun).
2. Android "Bilinmeyen kaynaklardan yüklemeye izin ver" onayını verin
   (Ayarlar → Uygulamalar → Özel uygulama erişimi → Bilinmeyen uygulamalar).
3. Dosyaya dokunup **Kur**'a basın.
4. İlk açılışta ANKA Shield filtreleri ve uBlock Origin arka planda hazırlanır
   (birkaç saniye sürebilir).

## Bu derlemenin içeriği

- Chromium tabanlı Android WebView motoru (gerçek ağ trafiği — simülasyon yok)
- **uBlock Origin 1.75.1.3** paketle birlikte gelir ve açılışta kurulur
- **ANKA Shield**: 11 filtre listesi (EasyList, EasyPrivacy, uBlock filtreleri,
  Türkiye AdGuard listesi dâhil) → 120.949 ağ kuralı, C++ ile derlenmiş ikili biçim
- Chrome Web Mağazası'ndan uzantı kurulumu (CRX indirme + kurma hattı)
- Eklentiler ve Ayarlar ekranları, DuckDuckGo varsayılan arama motoru
  (ayarlardan değiştirilebilir)
- İç sayfalar: yeni sekme, geçmiş, yer imleri, indirmeler, kalkan, eklentiler,
  ayarlar, hakkında + WebGL shader'lı Anka kuşu aurorası

## Kendi derlemenizi üretmek

```bash
python3 tools/fetch_tools.py        # araç zincirini indirir (JDK, kotlinc, aapt2, R8)
python3 tools/fetch_thirdparty.py   # uBlock Origin + filtre listeleri
python3 tools/build_apk.py          # release/ANKA-Browser-1.0.0.apk
python3 tools/verify_apk.py release/ANKA-Browser-1.0.0.apk
```

Kaynak koddan yeniden üretilebilir; üçüncü taraf varlıklar `tools/fetch_thirdparty.py`
tarafından resmî kaynaklardan (GitHub) indirilir.
