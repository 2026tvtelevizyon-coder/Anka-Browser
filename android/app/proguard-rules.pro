# ANKA Browser — R8/ProGuard kuralları
# SPDX-License-Identifier: GPL-3.0-or-later

# Kurulumun kendisi
-dontwarn android.**

# Etkinlik / servis / alıcılar (manifest'ten yansımalı olarak yüklenir)
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.app.Application
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# XML'den başvurulan sınıflar ve öznitelikler
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Yerel (JNI) metotlar — isimleri korunmalı
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.anka.browser.NativeBridge { *; }

# JavaScript köprüleri yansımalı çağrılır
-keep class com.anka.browser.AnkaJsBridge { *; }
-keep class com.anka.browser.ExtensionApiBridge { *; }
-keep class com.anka.browser.ExtensionApiBridge$* { *; }

# Veri modeli sınıfları (JSON ile eşlenir)
-keep class com.anka.browser.SearchEngine { *; }
-keep class com.anka.browser.BrowserTab { *; }
-keep class com.anka.browser.Extension { *; }
-keep class com.anka.browser.ExtensionManifest { *; }

# R sınıfı (kaynak kimlikleri)
-keep class com.anka.browser.R { *; }
-keep class com.anka.browser.R$* { *; }

# Kotlin
-keep class kotlin.Metadata { *; }
-dontwarn kotlin.**

# Kotlin stdlib'in derleme zamanı ek açıklamaları (APK'ya girmez, yalnızca
# derleme sırasında başvurulur) — R8 bunları arar, eksikliği hata saymamalı.
-dontwarn org.jetbrains.annotations.**
-dontwarn org.intellij.lang.annotations.**

# ANKA'nın kendi sınıf adları korunur: R8 üyeleri küçültmeye devam eder ama
# sınıf adları sabit kalır → okunabilir yığın izleri ve APK doğrulaması.
-keepnames class com.anka.browser.** { *; }
-keepattributes SourceFile,LineNumberTable
