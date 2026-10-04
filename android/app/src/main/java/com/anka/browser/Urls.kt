/*
 * ANKA Browser — adres çözümleyici (Kotlin)
 *
 * • Kullanıcının adres çubuğuna yazdığını adrese ya da arama sorgusuna çevirir
 *   (varsayılan arama motoru DuckDuckGo, ayarlardan değiştirilebilir).
 * • İç sayfaları (anka://newtab, anka://settings …) yerel kaynak sunucusunun
 *   adreslerine eşler.
 * • Alan adı çözümlemesi C çekirdeği (libanka.so) varsa oradan, yoksa Kotlin
 *   tarafından yapılır.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.net.Uri
import java.util.Locale

object Urls {

    /**
     * İç sayfalar sanal bir http kaynağından yüklenir: gerçek bir soket
     * dinlenmez, istekler AnkaWebViewClient.shouldInterceptRequest içinde
     * karşılanır. Böylece göreli yollar, fetch() ve depolama API'leri geçerli
     * bir kaynak (origin) altında çalışır.
     */
    const val LOCAL_ORIGIN = "http://127.0.0.1:47821"

    const val NEW_TAB = "anka://newtab"
    const val SETTINGS = "anka://settings"
    const val EXTENSIONS = "anka://extensions"
    const val HISTORY = "anka://history"
    const val BOOKMARKS = "anka://bookmarks"
    const val DOWNLOADS = "anka://downloads"
    const val SHIELD = "anka://shield"
    const val ABOUT = "anka://about"

    val INTERNAL_PAGES = mapOf(
        "newtab" to "newtab.html",
        "settings" to "settings.html",
        "extensions" to "extensions.html",
        "history" to "history.html",
        "bookmarks" to "bookmarks.html",
        "downloads" to "downloads.html",
        "shield" to "shield.html",
        "about" to "about.html",
        "error" to "error.html"
    )

    /** "anka://settings" → gerçek yerel adres. */
    fun resolveInternal(raw: String): String? {
        if (!raw.startsWith("anka://")) return null
        val path = raw.removePrefix("anka://").trimStart('/')
        val name = path.ifEmpty { "newtab" }
        val file = INTERNAL_PAGES[name] ?: return null
        return "$LOCAL_ORIGIN/anka/$file"
    }

    /** Gerçek yerel adres → görüntülenecek "anka://" adresi. */
    fun toInternalDisplay(url: String): String? {
        if (!url.startsWith(LOCAL_ORIGIN)) return null
        val tail = url.removePrefix("$LOCAL_ORIGIN/anka/").substringBefore('?')
        val key = INTERNAL_PAGES.entries.firstOrNull { it.value == tail }?.key ?: return null
        return "anka://$key"
    }

    fun isInternal(url: String): Boolean =
        url.startsWith("anka://") || url.startsWith("$LOCAL_ORIGIN/anka/")

    fun isLocalOrigin(url: String): Boolean = url.startsWith(LOCAL_ORIGIN)

    /** İç sayfa adı ("settings" gibi). */
    fun internalName(url: String): String? {
        if (url.startsWith("$LOCAL_ORIGIN/anka/")) {
            val tail = url.removePrefix("$LOCAL_ORIGIN/anka/").substringBefore('?')
            return INTERNAL_PAGES.entries.firstOrNull { it.value == tail }?.key
        }
        if (url.startsWith("anka://")) {
            return url.removePrefix("anka://").substringBefore('?').ifEmpty { "newtab" }
        }
        return null
    }

    /** Hata sayfası adresi (yükleme hatası görünümü). */
    fun errorPageUrl(url: String, description: String, code: Int): String =
        "$LOCAL_ORIGIN/anka/error.html?u=" + Uri.encode(url) +
            "&m=" + Uri.encode(description) + "&c=" + code

    /** Kullanıcının yazdığı metni yüklenecek adrese çevirir. */
    fun fromUserInput(input: String, engine: SearchEngine): String {
        val text = input.trim()
        if (text.isEmpty()) return NEW_TAB
        if (text.startsWith("anka://")) return text
        for (scheme in listOf("http://", "https://", "file://", "content://", "about:", "data:",
                              "chrome://", "ftp://", "javascript:", "mailto:", "tel:", "sms:")) {
            if (text.startsWith(scheme, ignoreCase = true)) return normalize(text)
        }
        // alan adı benzeri mi? (boşluk yok + nokta var veya localhost/ip)
        val looksLikeHost = !text.contains(' ') && (
            text.contains('.') || text.equals("localhost", true) ||
            Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?$").matches(text) ||
            Regex("^[a-zA-Z0-9-]+:(\\d+)?$").matches(text)
        )
        if (looksLikeHost) return normalize("https://$text")
        return buildSearchUrl(text, engine)
    }

    fun buildSearchUrl(query: String, engine: SearchEngine): String {
        val encoded = Uri.encode(query)
        return if (engine.searchUrl.contains("%s")) engine.searchUrl.replace("%s", encoded)
        else engine.searchUrl + encoded
    }

    fun suggestionUrl(query: String, engine: SearchEngine): String? {
        if (engine.suggestUrl.isEmpty()) return null
        return engine.suggestUrl.replace("%s", Uri.encode(query))
    }

    /** Şema eksikse https ekler, boşlukları temizler. */
    fun normalize(url: String): String {
        val trimmed = url.trim().replace(" ", "%20")
        if (trimmed.isEmpty()) return NEW_TAB
        if (trimmed.startsWith("anka://") || trimmed.startsWith("about:") ||
            trimmed.startsWith("data:") || trimmed.startsWith("javascript:") ||
            trimmed.contains("://") || trimmed.startsWith("file:") ||
            trimmed.startsWith("content:") || trimmed.startsWith("mailto:") ||
            trimmed.startsWith("tel:")) {
            return trimmed
        }
        return "https://$trimmed"
    }

    /** Adres çubuğunda gösterilecek kısa biçim. */
    fun forDisplay(url: String): String {
        toInternalDisplay(url)?.let { return it }
        if (url == NEW_TAB) return ""
        var u = url
        u = u.removePrefix("https://")
        u = u.removePrefix("http://")
        u = u.removePrefix("www.")
        if (u.length > 1 && u.endsWith("/")) u = u.dropLast(1)
        return u
    }

    fun host(url: String): String = try {
        Uri.parse(url).host ?: ""
    } catch (e: Exception) {
        ""
    }

    fun siteDomain(urlOrHost: String): String {
        val h = if (urlOrHost.contains("://")) host(urlOrHost) else urlOrHost
        return NativeBridge.siteDomain(h.lowercase(Locale.ROOT))
    }

    fun isThirdParty(requestUrl: String, pageUrl: String): Boolean {
        val a = siteDomain(requestUrl)
        val b = siteDomain(pageUrl)
        if (a.isEmpty() || b.isEmpty()) return false
        return a != b
    }

    fun isHttps(url: String): Boolean = url.startsWith("https://") || url.startsWith("wss://")

    fun isSearchUrl(url: String): Boolean {
        val engines = SearchEngines.ALL.map { it.searchUrl.substringBefore("?") }
        return engines.any { it.isNotEmpty() && url.startsWith(it.substringBefore("#")) }
    }

    /** İndirilenler için güvenli dosya adı. */
    fun sanitizeFileName(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return if (cleaned.isEmpty()) "anka_dosya" else cleaned.take(120)
    }

    fun guessFileName(url: String, contentDisposition: String?, mimeType: String?): String {
        if (contentDisposition != null) {
            val match = Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            val raw = match?.groupValues?.getOrNull(1)
            if (!raw.isNullOrBlank()) return sanitizeFileName(Uri.decode(raw.trim().trim('"')))
        }
        val last = Uri.parse(url).lastPathSegment
        if (!last.isNullOrBlank() && last.length <= 120 && last.contains('.')) {
            return sanitizeFileName(Uri.decode(last))
        }
        val extension = when {
            mimeType == null -> "bin"
            mimeType.contains("html") -> "html"
            mimeType.contains("pdf") -> "pdf"
            mimeType.contains("zip") -> "zip"
            mimeType.contains("image/png") -> "png"
            mimeType.contains("image/jpeg") -> "jpg"
            mimeType.contains("image") -> "img"
            mimeType.contains("video") -> "mp4"
            mimeType.contains("audio") -> "mp3"
            mimeType.contains("text") -> "txt"
            else -> "bin"
        }
        return "anka_indirme_${System.currentTimeMillis()}.$extension"
    }
}
