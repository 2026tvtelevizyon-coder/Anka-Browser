# 🔥 Anka Browser

**Firefox (GeckoView) motorlu, Frida destekli, tamamen yerli Android tarayıcısı.**
Native Kotlin + Jetpack Compose ile sıfırdan yazıldı. Eski web demosu kaldırıldı;
bu repo artık gerçek, kurulabilir bir Android uygulamasıdır.

## Hızlı Kurulum — APK

1. **GitHub Actions** sekmesinde *Build Anka Browser APK* çalıştırmasını açın →
   `Anka-Browser-APK` artifact'ını indirin **veya**
2. Repo'nun **Releases** sayfasından `apk-latest` sürümündeki APK'yı indirin.
3. APK'yı Android 8.0+ (API 26+) cihazınıza yükleyin (bilinmeyen kaynaklara izin verin).

> Derleme sırasında CI, resmi Frida release'inden `frida-server` ve
> `frida-gadget` (arm64, v16.5.7) dosyalarını indirip APK'nın
> `assets/frida/` altına **gömülü** olarak paketler.

## Özellikler

### Tarayıcı çekirdeği (Firefox / GeckoView 138)
- Sekme başına bağımsız `GeckoSession` (Firefox motoru), oturum geri yükleme
- Omnibox: URL / arama, 7 arama motoru (Google, DuckDuckGo, Bing, Yandex, Brave, Wikipedia, GitHub)
- Geri / İleri / Yenile / Durdur, yükleme ilerlemesi, güvenli bağlantı göstergesi
- Sabitli sekmeler, **gizli sekmeler** (geçmişe kaydedilmez), sekme değiştirici (grid)
- Yer imleri: klasörler, arama, ekleme/düzenleme/silme; yer imleri çubuğu
- Geçmiş: arama, tekli / toplu silme
- İndirmeler: GeckoView indirme delegesi → uygulama klasörüne kayıt, açma/silme
- **Okuyucu modu**: makale metnini sade sayfaya çevirir
- **Sayfada bul** (`window.find`), paylaşım, masaüstü görünümü
- Reklam / izleme engelleyici: yaygın izleme alan adları (doubleclick, criteo…)
- Yeni Sekme sayfası: karşılama, saat, düzenlenebilir hızlı erişim kısayolları
- 5 tema (Anka Ateşi, Gece, Açık, Gece Mavisi, Orman), yazı ölçeği
- Açılışta harici linkler (http/https) ve `anka://` derin bağlantıları

### Eklentiler (yerel JS eklenti sistemi)
- Sayfaya JS enjekte eden eklenti altyapısı; eşleşme deseni (`*://*.domain/*`)
- Dahili eklentiler: Sayfa Gece Modu, Görsel Reklam Temizliği, Okuma Tipografisi, Konsol Aynası
- Kendi eklentinizi yazın (kod düzenleyici, etkinleştirme anahtarı)

### Geliştirici Konsolu
- Sayfada JS çalıştırma (`evaluateJS`), canlı `console.log` akışı
- Sayfa bilgileri: başlık, URL, user-agent, çerezler, yükleme süresi

### 🐛 Frida Lab — gömülü Frida, eklenti gibi
APK'ya gömülü **Frida 16.5.7** (`frida-server` + `frida-gadget`, arm64):

| Mod | Gereksinim | Ne yapar? |
|---|---|---|
| **Sunucu modu** | Root | `frida-server`'ı `/data/local/tmp` altına kopyalayıp başlatır; masaüstünden `frida -U` ile bağlanılır |
| **Gadget modu** | Root **gerektirmez** | `libfrida-gadget.so` kendi sürecinize (listen `127.0.0.1:27042`) yüklenir |

- Durum paneli: kurulu / çalışıyor / root / cihaz bilgisi
- `/proc` üzerinden **çalışan süreç listesi** (izin gerektirmez)
- **Script kütüphanesi**: cihaz bilgisi, modül listeleme, `__android_log_print` köprüsü,
  thread listeleme, Java sınıf sayımı — hepsi zararsız tanılama script'leri
- Script düzenleyici, dosyaya kaydetme, `frida -U -p <PID> -l script.js` komutunu kopyalama
- Canlı Frida konsolu, otomatik başlangıç ayarı

> ⚠️ Frida yalnızca **kendi cihazınızda** ve izni olan uygulamalar üzerinde hata
> ayıklama / güvenlik araştırması için kullanılmalıdır. Bu laboratuvarda DRM aşımı,
> oyun hilesi veya yetkisiz erişim script'i **bulunmaz**.

## Teknik yapı

```
app/src/main/java/com/anka/browser/
├── AnkaApplication.kt          Uygulama girişi
├── MainActivity.kt              Compose ana ekran + alt gezinme
├── data/                        Modeller, Store (SharedPreferences+JSON), temalar
├── engine/GeckoEngine.kt        GeckoView sarmalayıcı (TabEngine, BrowserController)
├── frida/                       FridaManager (sunucu/gadget/indir/süreç) + script kütüphanesi
├── state/BrowserViewModel.kt    Durum yönetimi (AndroidViewModel)
└── ui/                          Theme, ortak bileşenler, 10 ekran
```

- `compileSdk 35` · `minSdk 26` · Kotlin 2.0.20 · Compose BOM 2024.09 · AGP 8.7.3 · Gradle 8.10.2
- Kalıcı depolama: Room yerine hafif SharedPreferences + JSON (bağımlılık yok)
- Favori simgeleri harici kütüphane gerektirmez: harf avatarı

## Yerel derleme

```bash
# Java 17 (JDK) gerekli
./gradlew :app:assembleDebug      # veya Android Studio ile açıp Run
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Lisans

GeckoView Mozilla Public License 2.0 ile lisanslıdır. Frida, kendi lisansına
sahiptir. Bu projenin kendi kodu MIT lisansı ile sunulabilir.
