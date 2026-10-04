# ANKA Browser — Derlemeler (indirilebilir APK)

Bu klasör, **kurulmaya hazır imzalı APK** dosyalarını barındırır.

## Son derleme — 1.0.1

| | |
|---|---|
| Dosya | `ANKA-Browser-1.0.1.apk` |
| Boyut | 8.09 MB (8.484.786 bayt) |
| Paket adı | `com.anka.browser` |
| Sürüm | 1.0.1 (versionCode 2) |
| minSdk / targetSdk | 26 (Android 8.0) / 34 (Android 14) |
| İmza | APK Signature Scheme v1 + v2 + v3 (RSA 4096) |
| SHA-256 | `36e2e5382c01f8b7de619f4dac2f5e8d6fa0dcbe9f6a5ea6251f86e2b79e8564` |

Doğrulama: `python3 tools/verify_apk.py derlemeler/ANKA-Browser-1.0.1.apk`

### 1.0.1'de düzeltilen hatalar (1.0.0'a göre)

**Arama**
- Klavyedeki Git/Ara/Tamam/Gönder/Enter tuşlarının **tümü** artık aramayı
  başlatıyor (önce yalnızca `IME_ACTION_GO` çalışıyordu; Enter'a basınca hiçbir
  şey olmuyordu).
- Öneri listesi (PopupWindow) odaklanabilir olduğu için adres çubuğundan odağı
  ve klavyeyi çalıyordu; yazmaya devam edilemiyordu. Artık odaklanamaz pencere.
- Öneri penceresi ekranı kaplıyordu → ekranın en fazla yarısı kadar yükselir.
- Sekme kalmamışsa adres çubuğundan arama yeni sekmede açılır (eskiden hiçbir
  şey olmuyordu).
- Düz metin girdiler ("kedi videoları") adres sanılıp `https://kedi%20videoları`
  olarak yüklenmeye çalışılıyordu → artık arama motoruna gider.
- "Arama önerileri" ayarı kapalıysa öneri istekleri hiç yapılmaz.
- Öneri satırları koyu temada beyaz kutu üzerine beyaz yazı oluyordu → tema
  renkleri kullanılıyor.

**Arayüz**
- Araç çubuğu yeniden tasarlandı: yuvarlak adres çubuğu (güvenlik simgesi +
  yenile/durdur), sekme sayacı, geri/ileri, menü.
- Ana menü, sistem listesi (`AlertDialog.setItems`) yerine gerçek bir **alt
  sayfa**: simgeli, gruplanmış, kaydırılabilir satırlar; kalkan/uzantı durumu,
  masaüstü modu ve yazı boyutu değerleri satır üzerinde gösterilir.
- Alt sayfa ve menü satırları etkin temadan renk alır (koyu temada okunabilirlik).
- Menü yüksekliği ekranın %66'sı ile sınırlı (`android:maxHeight` ScrollView'de
  geçersizdi ve yok sayılıyordu).
- Ayar seçimleri native `<select>` yerine dokunulabilir satır + alt seçim
  penceresi (WebView'de `<select>` kullanılamıyordu).
- İç sayfaların CSS'i baştan yazıldı (tasarım sistemi, koyu/açık tema, kartlar,
  satırlar, düğmeler, boş durumlar, alt sayfa, bildirim balonu).
- Hata sayfasındaki uyarı simgesi ve kalkan sayfasındaki durum metni stilsizdi
  (CSS sınıf adı uyuşmuyordu) → düzeltildi.
- İç sayfalarda çift `openUrl` tetiklenmesi (aynı bağlantının iki kez açılması)
  giderildi.

**Diğer**
- Uzantı penceresi yüklenemediğinde çökme (hata kutusu WebView içinde
  aranıyordu) düzeltildi.
- Ayarlar sayfası bazı anahtarları iki kez yazıyordu; kalkan/tema değişimleri
  artık tek yazımla anında uygulanır.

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
python3 tools/build_apk.py          # release/ANKA-Browser-1.0.1.apk
python3 tools/verify_apk.py release/ANKA-Browser-1.0.1.apk
node tools/js_test/run.mjs          # iç sayfaların tarayıcı testleri (39 denetim)
```

Kaynak koddan yeniden üretilebilir; üçüncü taraf varlıklar `tools/fetch_thirdparty.py`
tarafından resmî kaynaklardan (GitHub) indirilir.

---

## ANKA 2.0 — GeckoView (Firefox motoru) sürümü

Klasörde ayrıca **yeni nesil** derleme bulunur: `ANKA-Gecko-2.0.0-arm64.apk`.

* Motor: **GeckoView (Mozilla Firefox motoru)** — APK'nın içinde gelir, cihazın
  WebView'ine bağımlı değildir.
* Uzantılar: **gerçek WebExtension altyapısı**, kurulum **addons.mozilla.org (AMO)**
  üzerinden imzalı `.xpi` paketleriyle yapılır.
* **uBlock Origin paketle gelir** (açılışta kurulur) ve tam gücüyle çalışır.
* Ayrıntılar: `gecko/README.md` · indirme notları: `derlemeler/GECKO-INDIRME.md`

> 1.0.x (WebView/Chromium) hattı farklı bir imzalama anahtarı kullandığı için
> 2.0 kurulmadan önce eski ANKA kaldırılmalıdır.
