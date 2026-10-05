/*
 * ANKA Browser — uygulama sınıfı (Application)
 *
 * Bildirimde `android:name=".AnkaApp"` olarak tanımlıdır. Süreç ömrü boyunca
 * tek örnek olarak çalışır; WebView hata ayıklaması, çökme günlüğü ve indirme
 * bildirim kanalı gibi süreç geneli kurulumları burada yapar.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import android.webkit.WebView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AnkaApp : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        appContext = applicationContext

        // Hata ayıklanabilir derlemelerde WebView uzak hata ayıklaması (chrome://inspect)
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            try {
                WebView.setWebContentsDebuggingEnabled(true)
            } catch (t: Throwable) {
                Log.w(TAG, "WebView hata ayıklaması açılamadı: ${t.message}")
            }
        }

        installCrashLogger()
        createNotificationChannels()
        Log.i(TAG, "ANKA ${AnkaInfo.versionName(this)} başlatıldı · " +
                "WebView ${AnkaInfo.webViewPackageVersion()}")
    }

    /** Ağ bağlantısı koptuğunda WebView önbelleğini büyütmeye çalışmayı bırak. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            try {
                WebView(applicationContext).clearCache(false)
            } catch (t: Throwable) {
                // önbellek temizliği başarısız olsa da uygulama çalışmaya devam eder
            }
        }
    }

    /** Son çökmeyi dosyaya yazar; Hakkında sayfası bunu gösterebilir. */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        lastCrashFile().parentFile?.mkdirs()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val writer = StringWriter()
                error.printStackTrace(PrintWriter(writer))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
                lastCrashFile().writeText(
                    "# ANKA çökme kaydı\n# $stamp\n# İş parçacığı: ${thread.name}\n\n$writer")
            } catch (t: Throwable) {
                Log.w(TAG, "çökme kaydı yazılamadı: ${t.message}")
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val downloads = NotificationChannel(
            CHANNEL_DOWNLOADS, "İndirmeler", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Tamamlanan indirmeler ve başarısız indirme uyarıları"
            setShowBadge(true)
        }
        manager.createNotificationChannel(downloads)
    }

    companion object {
        const val TAG = "AnkaApp"
        const val CHANNEL_DOWNLOADS = "anka_downloads"

        @Volatile
        private var instance: AnkaApp? = null

        @Volatile
        private var appContext: Context? = null

        fun get(): AnkaApp? = instance

        /** Her yerden güvenle kullanılabilen uygulama bağlamı. */
        fun context(): Context = appContext ?: throw IllegalStateException("AnkaApp hazır değil")

        fun lastCrashFile(): File = File(context().filesDir, "last_crash.txt")

        fun readLastCrash(): String? =
            lastCrashFile().takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

        fun clearLastCrash() {
            runCatching { lastCrashFile().delete() }
        }
    }
}
