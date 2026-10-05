/*
 * ANKA Browser — ayarlar (Kotlin)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Arama motoru tanımı. */
data class SearchEngine(
    val id: String,
    val name: String,
    val searchUrl: String,   // %s → sorgu
    val suggestUrl: String = "",
    val keyword: String = ""
)

/** Hazır arama motorları — varsayılan DuckDuckGo. */
object SearchEngines {
    val ALL: List<SearchEngine> = listOf(
        SearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s",
            "https://duckduckgo.com/ac/?q=%s&type=list", "ddg"),
        SearchEngine("google", "Google", "https://www.google.com/search?q=%s",
            "https://suggestqueries.google.com/complete/search?client=firefox&q=%s", "g"),
        SearchEngine("bing", "Bing", "https://www.bing.com/search?q=%s",
            "https://api.bing.com/osjson.aspx?query=%s", "b"),
        SearchEngine("yandex", "Yandex", "https://yandex.com/search/?text=%s",
            "https://suggest.yandex.com/suggest-ff.cgi?part=%s", "y"),
        SearchEngine("brave", "Brave Search", "https://search.brave.com/search?q=%s",
            "https://search.brave.com/api/suggest?q=%s", "br"),
        SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s",
            "", "sp"),
        SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search?q=%s", "", "ec"),
        SearchEngine("qwant", "Qwant", "https://www.qwant.com/?q=%s&t=web", "", "q"),
        SearchEngine("wikipedia_tr", "Vikipedi (TR)", "https://tr.wikipedia.org/w/index.php?search=%s", "", "wiki"),
        SearchEngine("youtube", "YouTube", "https://www.youtube.com/results?search_query=%s",
            "https://suggestqueries.google.com/complete/search?client=youtube&ds=yt&q=%s", "yt")
    )

    fun byId(id: String): SearchEngine = ALL.firstOrNull { it.id == id } ?: ALL[0]

    fun custom(url: String) = SearchEngine("custom", "Özel", url)
}

/**
 * ANKA ayarları. Tüm değerler SharedPreferences üzerinde tutulur; iç sayfalar
 * (Ayarlar) JavaScript köprüsü üzerinden burayı okur/yazar.
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences("anka_settings", Context.MODE_PRIVATE)

    // --- Arama ---
    var searchEngineId: String
        get() = sp.getString("search_engine_id", "duckduckgo") ?: "duckduckgo"
        set(v) = sp.edit().putString("search_engine_id", v).apply()

    var customSearchUrl: String
        get() = sp.getString("custom_search_url", "https://duckduckgo.com/?q=%s") ?: ""
        set(v) = sp.edit().putString("custom_search_url", v).apply()

    val searchEngine: SearchEngine
        get() = if (searchEngineId == "custom") SearchEngines.custom(customSearchUrl)
        else SearchEngines.byId(searchEngineId)

    // --- Genel ---
    var homepage: String
        get() = sp.getString("homepage", Urls.NEW_TAB) ?: Urls.NEW_TAB
        set(v) = sp.edit().putString("homepage", v).apply()

    var theme: String
        get() = sp.getString("theme", "system") ?: "system"
        set(v) = sp.edit().putString("theme", v).apply()

    var toolbarPosition: String
        get() = sp.getString("toolbar_position", "top") ?: "top"
        set(v) = sp.edit().putString("toolbar_position", v).apply()

    var restoreTabs: Boolean
        get() = sp.getBoolean("restore_tabs", true)
        set(v) = sp.edit().putBoolean("restore_tabs", v).apply()

    var saveHistory: Boolean
        get() = sp.getBoolean("save_history", true)
        set(v) = sp.edit().putBoolean("save_history", v).apply()

    var searchSuggestions: Boolean
        get() = sp.getBoolean("search_suggestions", true)
        set(v) = sp.edit().putBoolean("search_suggestions", v).apply()

    var closeTabOnBack: Boolean
        get() = sp.getBoolean("close_tab_on_back", false)
        set(v) = sp.edit().putBoolean("close_tab_on_back", v).apply()

    // --- Gizlilik / içerik ---
    var javaScriptEnabled: Boolean
        get() = sp.getBoolean("js_enabled", true)
        set(v) = sp.edit().putBoolean("js_enabled", v).apply()

    var imagesEnabled: Boolean
        get() = sp.getBoolean("images_enabled", true)
        set(v) = sp.edit().putBoolean("images_enabled", v).apply()

    var cookiesEnabled: Boolean
        get() = sp.getBoolean("cookies_enabled", true)
        set(v) = sp.edit().putBoolean("cookies_enabled", v).apply()

    var thirdPartyCookies: Boolean
        get() = sp.getBoolean("third_party_cookies", false)
        set(v) = sp.edit().putBoolean("third_party_cookies", v).apply()

    var doNotTrack: Boolean
        get() = sp.getBoolean("do_not_track", true)
        set(v) = sp.edit().putBoolean("do_not_track", v).apply()

    var mediaAutoPlay: Boolean
        get() = sp.getBoolean("media_autoplay", false)
        set(v) = sp.edit().putBoolean("media_autoplay", v).apply()

    // --- ANKA Shield (reklam engelleme) ---
    var adblockEnabled: Boolean
        get() = sp.getBoolean("adblock_enabled", true)
        set(v) = sp.edit().putBoolean("adblock_enabled", v).apply()

    var cosmeticFiltering: Boolean
        get() = sp.getBoolean("cosmetic_filtering", true)
        set(v) = sp.edit().putBoolean("cosmetic_filtering", v).apply()

    var blockTrackersOnly: Boolean
        get() = sp.getBoolean("block_trackers_only", false)
        set(v) = sp.edit().putBoolean("block_trackers_only", v).apply()

    /** Site bazlı istisnalar (virgülle ayrılmış alan adları). */
    var adblockAllowlist: String
        get() = sp.getString("adblock_allowlist", "") ?: ""
        set(v) = sp.edit().putString("adblock_allowlist", v).apply()

    /** Kullanıcının eklediği filtre kuralları (her satır bir kural). */
    var userFilters: String
        get() = sp.getString("user_filters", "") ?: ""
        set(v) = sp.edit().putString("user_filters", v).apply()

    /** Açık olan liste kimlikleri (JSON dizi). */
    var enabledLists: MutableSet<String>
        get() = sp.getStringSet("enabled_lists", DEFAULT_LISTS)?.toMutableSet() ?: DEFAULT_LISTS.toMutableSet()
        set(v) = sp.edit().putStringSet("enabled_lists", v).apply()

    /** Engellenen istek sayacı (Shield sayfasında gösterilir). */
    var blockedCounter: Long
        get() = sp.getLong("blocked_counter", 0L)
        set(v) = sp.edit().putLong("blocked_counter", v).apply()

    // --- Uzantılar ---
    var extensionDevMode: Boolean
        get() = sp.getBoolean("extension_dev_mode", false)
        set(v) = sp.edit().putBoolean("extension_dev_mode", v).apply()

    var extensionsEnabled: Boolean
        get() = sp.getBoolean("extensions_enabled", true)
        set(v) = sp.edit().putBoolean("extensions_enabled", v).apply()

    // --- İndirilenler ---
    var downloadPath: String
        get() = sp.getString("download_path", "Download/ANKA") ?: "Download/ANKA"
        set(v) = sp.edit().putString("download_path", v).apply()

    // --- Oturum (son açık sekmeler) ---
    fun saveSession(json: String) = sp.edit().putString("session", json).apply()
    fun loadSession(): String? = sp.getString("session", null)

    // --- İç sayfalara JSON aktarımı ---
    fun toJson(): JSONObject = JSONObject().apply {
        put("searchEngineId", searchEngineId)
        put("searchEngineName", searchEngine.name)
        put("customSearchUrl", customSearchUrl)
        put("homepage", homepage)
        put("theme", theme)
        put("toolbarPosition", toolbarPosition)
        put("restoreTabs", restoreTabs)
        put("saveHistory", saveHistory)
        put("searchSuggestions", searchSuggestions)
        put("closeTabOnBack", closeTabOnBack)
        put("javaScriptEnabled", javaScriptEnabled)
        put("imagesEnabled", imagesEnabled)
        put("cookiesEnabled", cookiesEnabled)
        put("thirdPartyCookies", thirdPartyCookies)
        put("doNotTrack", doNotTrack)
        put("mediaAutoPlay", mediaAutoPlay)
        put("adblockEnabled", adblockEnabled)
        put("cosmeticFiltering", cosmeticFiltering)
        put("blockTrackersOnly", blockTrackersOnly)
        put("adblockAllowlist", adblockAllowlist)
        put("enabledLists", JSONArray(enabledLists.toList()))
        put("extensionDevMode", extensionDevMode)
        put("extensionsEnabled", extensionsEnabled)
        put("downloadPath", downloadPath)
        put("engines", JSONArray(SearchEngines.ALL.map { e ->
            JSONObject().put("id", e.id).put("name", e.name).put("url", e.searchUrl)
        }))
    }

    fun updateFromJson(json: JSONObject): Boolean {
        var changed = false
        if (json.has("searchEngineId")) { searchEngineId = json.getString("searchEngineId"); changed = true }
        if (json.has("customSearchUrl")) { customSearchUrl = json.getString("customSearchUrl"); changed = true }
        if (json.has("homepage")) { homepage = json.getString("homepage"); changed = true }
        if (json.has("theme")) { theme = json.getString("theme"); changed = true }
        if (json.has("toolbarPosition")) { toolbarPosition = json.getString("toolbarPosition"); changed = true }
        if (json.has("restoreTabs")) { restoreTabs = json.getBoolean("restoreTabs"); changed = true }
        if (json.has("saveHistory")) { saveHistory = json.getBoolean("saveHistory"); changed = true }
        if (json.has("searchSuggestions")) { searchSuggestions = json.getBoolean("searchSuggestions"); changed = true }
        if (json.has("closeTabOnBack")) { closeTabOnBack = json.getBoolean("closeTabOnBack"); changed = true }
        if (json.has("javaScriptEnabled")) { javaScriptEnabled = json.getBoolean("javaScriptEnabled"); changed = true }
        if (json.has("imagesEnabled")) { imagesEnabled = json.getBoolean("imagesEnabled"); changed = true }
        if (json.has("cookiesEnabled")) { cookiesEnabled = json.getBoolean("cookiesEnabled"); changed = true }
        if (json.has("thirdPartyCookies")) { thirdPartyCookies = json.getBoolean("thirdPartyCookies"); changed = true }
        if (json.has("doNotTrack")) { doNotTrack = json.getBoolean("doNotTrack"); changed = true }
        if (json.has("mediaAutoPlay")) { mediaAutoPlay = json.getBoolean("mediaAutoPlay"); changed = true }
        if (json.has("adblockEnabled")) { adblockEnabled = json.getBoolean("adblockEnabled"); changed = true }
        if (json.has("cosmeticFiltering")) { cosmeticFiltering = json.getBoolean("cosmeticFiltering"); changed = true }
        if (json.has("blockTrackersOnly")) { blockTrackersOnly = json.getBoolean("blockTrackersOnly"); changed = true }
        if (json.has("adblockAllowlist")) { adblockAllowlist = json.getString("adblockAllowlist"); changed = true }
        if (json.has("userFilters")) { userFilters = json.getString("userFilters"); changed = true }
        if (json.has("extensionDevMode")) { extensionDevMode = json.getBoolean("extensionDevMode"); changed = true }
        if (json.has("extensionsEnabled")) { extensionsEnabled = json.getBoolean("extensionsEnabled"); changed = true }
        if (json.has("downloadPath")) { downloadPath = json.getString("downloadPath"); changed = true }
        if (json.has("enabledLists")) {
            val arr = json.getJSONArray("enabledLists")
            val set = mutableSetOf<String>()
            for (i in 0 until arr.length()) set.add(arr.getString(i))
            enabledLists = set
            changed = true
        }
        if (changed) SettingsBus.notifySettingsChanged()
        return changed
    }

    companion object {
        val DEFAULT_LISTS = setOf(
            "easylist", "easyprivacy", "ublock-filters", "ublock-badware",
            "ublock-privacy", "ublock-quick-fixes", "ublock-mobile",
            "ublock-unbreak", "turkiye-adguard"
        )
    }
}

/** Ayar değişikliklerini dinleyen bileşenler burada toplanır (Kotlin nesnesi). */
object SettingsBus {
    private val listeners = mutableListOf<() -> Unit>()
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun notifySettingsChanged() { listeners.toList().forEach { it() } }
}
