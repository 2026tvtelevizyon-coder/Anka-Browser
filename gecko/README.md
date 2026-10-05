# ANKA Browser 2.0 — GeckoView (Firefox motoru) sürümü

Bu klasör, ANKA'nın **gerçek tarayıcı motoru APK içinde gelen** sürümüdür.
Önceki hat (`android/`, sürüm 1.0.x) sistemin **Android System WebView**'ini
(Chromium/Blink) kullanıyordu; bu sürüm Mozilla'nın **GeckoView** motorunu
kullanır — Firefox for Android'in motoru.

| | 1.0.x (WebView/Chromium) | **2.0 (GeckoView/Gecko)** |
|---|---|---|
| Motor | Cihazdaki WebView | **APK içinde GeckoView** |
| Sürüm sabitliği | Cihaz güncellemesine bağlı | **Sabit (paketle gelir)** |
| Uzantılar | Taklit katmanı (shim) | **Gerçek WebExtension API'leri** |
| uBlock Origin | Sınırlı çalışma | **Tam çalışır (MV2, arka plan + kozmetik filtreler)** |
| Eklenti kaynağı | Chrome Web Store hattı | **addons.mozilla.org (AMO, imzalı .xpi)** |
| Boyut | ~8 MB | **~191 MB (arm64, CI derlemesi)** |

## Mimari

```
gecko/
├── app/src/main/java/com/anka/gecko/
│   ├── MainActivity.java        arayüz: adres çubuğu, sekmeler, alt sayfa menüsü,
│   │                            uzantı pencereleri, indirmeler, izinler, dosya seçici
│   ├── TabManager.java          sekmeler (her sekme bir GeckoSession + GeckoView)
│   ├── GeckoEngine.java         GeckoRuntime, oturum ayarları, izleme koruması
│   ├── GeckoCompat.java         sürümler arası uyum için yansıma yardımcıları
│   ├── Extensions.java          XPI kurulumu, aç/kapat, kaldırma, popup/ayar adresleri
│   ├── AmClient.java            AMO API: arama, öne çıkanlar, imzalı .xpi indirme
│   ├── XpiReader.java           .xpi (ZIP) manifest okuyucu: ad, sürüm, ikon, popup
│   ├── AnkaApi.java             iç sayfa API'si (/api/state, /api/op) + ANKA Kalkanı
│   ├── PageServer.java          iç sayfaları 127.0.0.1 üzerinden sunan küçük HTTP sunucusu
│   ├── Prefs/Store/ThemeManager/Urls/SearchEngines/AnkaInfo/NativeAnka …
│   └── cpp/                     C/C++ yerel katman (adres sınıflandırma, JNI)
├── app/src/main/assets/anka/    iç sayfalar (yeni sekme, ayarlar, kalkancı, mağaza…)
├── app/src/main/assets/adblock/trackers.txt   ANKA Kalkanı listesi (40.000 alan adı)
├── app/src/main/assets/extensions/ublock_origin.xpi   paketle gelen uzantı (CI indirir)
└── keystore/                    proje imzalama anahtarı (kendi kendine imzalı)
```

### İç sayfalar nasıl konuşuyor?
WebView sürümü `addJavascriptInterface` köprüsünü kullanıyordu; GeckoView bunu
desteklemez. Bu yüzden iç sayfalar **127.0.0.1:47821** üzerindeki ANKA sunucusundan
sunulur ve köprü de aynı sunucunun uçlarıdır:

* `GET /api/state` → tüm durum (ayarlar, geçmiş, yer imleri, uzantılar, kalkan…)
* `POST /api/op?op=<işlem>` → ayar yazma, yer imi ekleme, uzantı kurma, gezinme…

`anka.js` içindeki `installHttpBridge()` bu köprüyü kurar; sayfa çizilmeden önce
tek bir eşzamanlı istekle durum alınır, yazma işlemleri arka planda gönderilir ve
arayüz iyimser biçimde güncellenir.

### Reklam/izleyici engelleme (iki katman)
1. **uBlock Origin** — paketle gelir, `Extensions.installBundled()` ilk açılışta
   kurar. Gerçek WebExtension olduğu için alt kaynak engelleme, kozmetik filtreler
   ve scriptlet'ler Firefox'taki gibi çalışır.
2. **ANKA Kalkanı** — `tools/gecko/make_tracker_list.py` ile EasyList, EasyPrivacy,
   uBlock filtreleri ve AdGuard Türkçe listelerinden üretilen 40.000 alan adı,
   üst düzey gezintide engellenir. Engellenen sayfa yerine ANKA bilgi sayfası
   gelir; "Devam et" derse alan adı muaf listesine eklenir.

## Derleme

Bu ortamda Maven depolarına erişim kapalı olduğu için APK **GitHub Actions** ile
derlenir (`.github/workflows/android-gecko.yml`):

```bash
# CI'ın yaptığı işin özeti (yerelde çalıştırmak isterseniz)
# AGP 9.4.0 / Gradle 9.6.0 / compileSdk 37.1 / GeckoView 157
sdkmanager --install "platforms;android-37.1" "build-tools;36.0.0" "ndk;26.1.10909125" "cmake;3.22.1"
python3 tools/gecko/make_tracker_list.py
curl -fsSL https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi \
  -o gecko/app/src/main/assets/extensions/ublock_origin.xpi
cd gecko && gradle assembleRelease
python3 ../tools/verify_gecko_apk.py app/build/outputs/apk/release/*.apk
```

CI, doğrulanmış APK'yı `v2.0.0` GitHub Release'ine **Release varlığı** olarak
yükler. APK yaklaşık 191 MB olduğundan GitHub'ın normal kaynak deposundaki 100 MB
tek dosya sınırına sığmaz; `derlemeler/GECKO-INDIRME.md` ve
`derlemeler/SHA256SUMS-gecko.txt` kalıcı indirme bağlantısını ve SHA-256'yı taşır.

[ANKA-Gecko-2.0.0-arm64.apk dosyasını indir](https://github.com/2026tvtelevizyon-coder/Anka-Browser/releases/download/v2.0.0/ANKA-Gecko-2.0.0-arm64.apk).

## Dürüst notlar

* GeckoView API'si sürümden sürüme değişir; uyum için `GeckoCompat` yansıma
  kullanır. Desteklenmeyen bir çağrı sessizce atlanır, uygulama çalışmaya devam eder.
* `setTextZoom`/“sayfada bul” gibi bazı arayüz öğeleri bu sürümde yok; sonraki
  adımda eklenecek.
* Bu ortamda emülatör/cihaz bulunmadığı için doğrulama; derleme + `verify_gecko_apk.py`
  + iç sayfaların jsdom testleriyle sınırlıdır.
