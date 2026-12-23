package com.anka.browser.data

/** Uygulama içindeki sayfalar. */
enum class Page {
    Browser, NewTab, Tabs, Bookmarks, History, Downloads, Extensions, Settings, DevTools, Frida
}

data class TabData(
    val id: String,
    var title: String = "Yeni Sekme",
    var url: String = "anka://newtab",
    var isPinned: Boolean = false,
    var isIncognito: Boolean = false,
    var groupColor: String = ""
) {
    fun letter(): String = if (isIncognito) "◆"
        else (title.firstOrNull()?.toString() ?: url.firstOrNull()?.toString() ?: "A").uppercase()
}

data class Bookmark(
    val id: String,
    var title: String,
    var url: String,
    var folder: String = "Genel"
)

data class HistoryEntry(
    val id: String,
    var title: String,
    var url: String,
    var time: Long = System.currentTimeMillis()
)

data class DownloadItem(
    val id: String,
    var filename: String,
    var url: String,
    var time: Long = System.currentTimeMillis(),
    var status: String = "İndiriliyor"
)

data class ShortcutItem(
    val id: String,
    var name: String,
    var url: String,
    var char: String,
    var bg: String
)

data class ExtensionItem(
    val id: String,
    var name: String,
    var description: String,
    var matchPattern: String,
    var code: String,
    var enabled: Boolean = true,
    var builtIn: Boolean = false
)

data class FridaScript(
    val id: String,
    var name: String,
    var description: String,
    var code: String,
    var builtIn: Boolean = false
)

data class AppSettings(
    var themeId: String = "anka",
    var searchEngine: String = "google",
    var desktopMode: Boolean = false,
    var adBlock: Boolean = true,
    var showBookmarksBar: Boolean = true,
    var homepage: String = "anka://newtab",
    var fontScale: Float = 1.0f,
    var fridaAutoStart: Boolean = false
)

object SearchEngines {
    val all = listOf(
        "google" to ("Google" to "https://www.google.com/search?q={q}"),
        "duckduckgo" to ("DuckDuckGo" to "https://duckduckgo.com/?q={q}"),
        "bing" to ("Bing" to "https://www.bing.com/search?q={q}"),
        "yandex" to ("Yandex" to "https://yandex.com/search/?text={q}"),
        "brave" to ("Brave Search" to "https://search.brave.com/search?q={q}"),
        "wikipedia" to ("Wikipedia" to "https://tr.wikipedia.org/w/index.php?search={q}"),
        "github" to ("GitHub" to "https://github.com/search?q={q}")
    )
    fun name(id: String): String = all.firstOrNull { it.first == id }?.second?.first ?: "Google"
    fun build(id: String, query: String): String =
        (all.firstOrNull { it.first == id }?.second?.second ?: all.first().second.second)
            .replace("{q}", java.net.URLEncoder.encode(query, Charsets.UTF_8))
}

data class AnkaTheme(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val primary: Long,
    val onPrimary: Long,
    val background: Long,
    val surface: Long,
    val onSurface: Long,
    val surfaceVariant: Long,
    val onSurfaceVariant: Long,
    val outline: Long
)

object Themes {
    val all = listOf(
        AnkaTheme("anka", "Anka Ateşi", true, 0xFFFF6D00, 0xFF2B1000, 0xFF1A0C0E, 0xFF291418, 0xFFFFF1F2, 0xFF1B0E11, 0xFFFCA5A5, 0xFF4A1D24),
        AnkaTheme("dark", "Gece", true, 0xFF8AB4F8, 0xFF0B1E3A, 0xFF101418, 0xFF1C222B, 0xFFE8EAED, 0xFF202830, 0xFF9AA0A6, 0xFF3C4043),
        AnkaTheme("light", "Açık", false, 0xFF1A73E8, 0xFFFFFFFF, 0xFFF8F9FA, 0xFFFFFFFF, 0xFF202124, 0xFFF1F3F4, 0xFF5F6368, 0xFFDADCE0),
        AnkaTheme("midnight", "Gece Mavisi", true, 0xFF38BDF8, 0xFF082F49, 0xFF0F172A, 0xFF1E293B, 0xFFE2E8F0, 0xFF172033, 0xFF94A3B8, 0xFF334155),
        AnkaTheme("forest", "Orman", true, 0xFF4ADE80, 0xFF052E16, 0xFF0B1710, 0xFF14261B, 0xFFECFDF3, 0xFF13201A, 0xFF86EFAC, 0xFF24422F)
    )
    fun get(id: String): AnkaTheme = all.firstOrNull { it.id == id } ?: all.first()
}

val TrackerDomains = listOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com", "facebook.net",
    "connect.facebook.net", "analytics.google.com", "scorecardresearch.com", "moatads.com",
    "criteo.com", "taboola.com", "outbrain.com", "adsrvr.org", "adnxs.com", "rubiconproject.com",
    "criteo.net", "static.ads-twitter.com", "ads.twitter.com", "hotjar.io", "clarity.ms"
)

fun defaultShortcuts(): List<ShortcutItem> = listOf(
    ShortcutItem("sc1", "Google", "https://www.google.com", "G", "#4285F4"),
    ShortcutItem("sc2", "YouTube", "https://www.youtube.com", "▶", "#FF0000"),
    ShortcutItem("sc3", "Wikipedia", "https://tr.wikipedia.org", "W", "#202122"),
    ShortcutItem("sc4", "GitHub", "https://github.com", "G", "#181717"),
    ShortcutItem("sc5", "Haberler", "https://news.google.com/home?hl=tr&gl=TR", "H", "#1A73E8"),
    ShortcutItem("sc6", "X", "https://x.com", "𝕏", "#000000")
)

fun builtInExtensions(): List<ExtensionItem> = listOf(
    ExtensionItem(
        "ext-night", "Sayfa Gece Modu",
        "Açılan sayfaları karanlık temaya çevirir.",
        "*://*/*",
        """(function(){var s=document.createElement('style');s.textContent='html{filter:invert(1) hue-rotate(180deg)!important;background:#111}img,video{filter:invert(1) hue-rotate(180deg)}';document.head.appendChild(s);return 'Anka: gece modu aktif';})()""",
        enabled = false, builtIn = true
    ),
    ExtensionItem(
        "ext-ads", "Görsel Reklam Temizliği",
        "Sayfadaki yaygın reklam kutularını gizler.",
        "*://*/*",
        """(function(){var sel='.ad,.ads,.ad-slot,.advertisement,iframe[src*="doubleclick"],iframe[src*="adsbygoogle"]';document.querySelectorAll(sel).forEach(function(e){e.style.display='none'});return 'Anka: reklam öğeleri gizlendi';})()""",
        enabled = false, builtIn = true
    ),
    ExtensionItem(
        "ext-reader-boost", "Okuma Odaklı Yazı Tipi",
        "Metin sayfalarında okunaklı yazı tipini zorlar.",
        "*://*/*",
        """(function(){var s=document.createElement('style');s.textContent='body{font-family:Georgia,serif!important;line-height:1.7!important}';document.head.appendChild(s);return 'Anka: okuma tipografi aktif';})()""",
        enabled = false, builtIn = true
    ),
    ExtensionItem(
        "ext-console", "Sayfa Konsol Aynası",
        "Sayfadaki console.log çıktısını Anka konsoluna da yazar.",
        "*://*/*",
        """(function(){var orig=console.log.bind(console);console.log=function(){orig.apply(console,arguments);try{document.title='[log] '+String(arguments[0]).slice(0,60);}catch(e){}};return 'Anka: konsol aynası aktif';})()""",
        enabled = false, builtIn = true
    )
)
