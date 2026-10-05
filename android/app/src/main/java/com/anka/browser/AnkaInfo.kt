/*
 * ANKA Browser — sürüm bilgisi ve küçük yardımcılar (Kotlin)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.content.Context

object AnkaInfo {
    const val PACKAGE_NAME = "com.anka.browser"
    const val BUILD_DATE = "2026-10-04"
    const val DEFAULT_VERSION_NAME = "1.0.1"

    fun versionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
            ?: DEFAULT_VERSION_NAME
    } catch (e: Exception) {
        DEFAULT_VERSION_NAME
    }

    /** Cihazdaki WebView (Chromium) sürümü — Hakkında sayfasında gösterilir. */
    fun webViewPackageVersion(): String = try {
        android.webkit.WebView.getCurrentWebViewPackage()?.versionName ?: "bilinmiyor"
    } catch (t: Throwable) {
        "bilinmiyor"
    }

    fun versionCode(context: Context): Int = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        info.versionCode
    } catch (e: Exception) {
        1
    }
}

/**
 * Arayüz ↔ iç sayfalar arasında küçük değişiklik bildirimleri.
 * (Örn. yer imi eklendiğinde yıldız simgesi güncellenir.)
 */
object SyncBus {
    private val bookmarkListeners = mutableListOf<() -> Unit>()
    private val tabListeners = mutableListOf<() -> Unit>()

    fun addBookmarkListener(listener: () -> Unit) { bookmarkListeners.add(listener) }
    fun addTabListener(listener: () -> Unit) { tabListeners.add(listener) }

    fun notifyBookmarks() { bookmarkListeners.toList().forEach { it() } }
    fun notifyTabs() { tabListeners.toList().forEach { it() } }
}
