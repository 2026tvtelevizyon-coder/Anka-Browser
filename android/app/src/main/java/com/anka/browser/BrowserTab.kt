/*
 * ANKA Browser — sekme modeli (Kotlin)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.webkit.WebView

class BrowserTab(
    val id: String,
    val incognito: Boolean,
    val webView: WebView
) {
    var title: String = ""
    var url: String = ""
    /** Adres çubuğunda gösterilecek değer (anka://… sayfaları için). */
    var displayUrl: String = ""
    var faviconPath: String? = null
    var desktopMode: Boolean = false
    var isLoading: Boolean = false
    var progress: Int = 0
    var lastFindQuery: String = ""
    /** Ölçek yüzdesi (100 = normal). */
    var textZoom: Int = 100
    /** Sayfa içi bul sonucu: (aktif, toplam) */
    var findResult: Pair<Int, Int>? = null

    val isInternalPage: Boolean get() = Urls.isInternal(url)

    fun toJson(): org.json.JSONObject = org.json.JSONObject().apply {
        put("id", id)
        put("title", title.ifBlank { if (url.isEmpty()) "Yeni sekme" else Urls.forDisplay(url) })
        put("url", displayUrl.ifEmpty { url })
        put("realUrl", url)
        put("incognito", incognito)
        put("favicon", faviconPath ?: "")
        put("loading", isLoading)
        put("progress", progress)
        put("desktop", desktopMode)
    }
}
