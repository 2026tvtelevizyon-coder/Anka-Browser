package com.anka.browser.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Hafif, bağımlılıksız kalıcı depolama: SharedPreferences + JSON.
 * Sekmeler, yer imleri, geçmiş, indirmeler, kısayollar, eklentiler ve ayarlar.
 */
object AnkaStore {
    private const val PREFS = "anka_store"
    @Volatile private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    private fun sp() = prefs ?: throw IllegalStateException("AnkaStore.init() çağrılmadı")

    private fun putString(key: String, value: String) = sp().edit().putString(key, value).apply()
    private fun getString(key: String, def: String = ""): String = sp().getString(key, def) ?: def

    // ---------- Ayarlar ----------
    fun loadSettings(): AppSettings {
        val raw = getString("settings", "")
        if (raw.isBlank()) return AppSettings()
        return try {
            val o = JSONObject(raw)
            AppSettings(
                themeId = o.optString("themeId", "anka"),
                searchEngine = o.optString("searchEngine", "google"),
                desktopMode = o.optBoolean("desktopMode", false),
                adBlock = o.optBoolean("adBlock", true),
                showBookmarksBar = o.optBoolean("showBookmarksBar", true),
                homepage = o.optString("homepage", "anka://newtab"),
                fontScale = o.optDouble("fontScale", 1.0).toFloat(),
                fridaAutoStart = o.optBoolean("fridaAutoStart", false)
            )
        } catch (e: Exception) { AppSettings() }
    }

    fun saveSettings(s: AppSettings) = putString("settings", JSONObject().apply {
        put("themeId", s.themeId); put("searchEngine", s.searchEngine)
        put("desktopMode", s.desktopMode); put("adBlock", s.adBlock)
        put("showBookmarksBar", s.showBookmarksBar); put("homepage", s.homepage)
        put("fontScale", s.fontScale.toDouble()); put("fridaAutoStart", s.fridaAutoStart)
    }.toString())

    // ---------- Sekmeler (oturum geri yükleme) ----------
    fun loadTabs(): List<TabData> {
        val arr = JSONArray(getString("tabs", "[]"))
        val out = mutableListOf<TabData>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(TabData(
                id = o.getString("id"),
                title = o.optString("title", "Yeni Sekme"),
                url = o.optString("url", "anka://newtab"),
                isPinned = o.optBoolean("isPinned", false),
                isIncognito = o.optBoolean("isIncognito", false)
            ))
        }
        return out
    }

    fun saveTabs(tabs: List<TabData>) {
        val arr = JSONArray()
        tabs.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id); put("title", t.title); put("url", t.url)
                put("isPinned", t.isPinned); put("isIncognito", t.isIncognito)
            })
        }
        putString("tabs", arr.toString())
    }

    fun loadActiveTabId(): String = getString("activeTabId", "")
    fun saveActiveTabId(id: String) = putString("activeTabId", id)

    // ---------- Yer imleri ----------
    fun loadBookmarks(): MutableList<Bookmark> {
        val arr = JSONArray(getString("bookmarks", "[]"))
        val out = mutableListOf<Bookmark>()
        for (i in 0 until arr.length()) arr.getJSONObject(i).let { o ->
            out.add(Bookmark(o.getString("id"), o.getString("title"), o.getString("url"), o.optString("folder", "Genel")))
        }
        return out
    }

    fun saveBookmarks(list: List<Bookmark>) {
        val arr = JSONArray()
        list.forEach { b -> arr.put(JSONObject().apply { put("id", b.id); put("title", b.title); put("url", b.url); put("folder", b.folder) }) }
        putString("bookmarks", arr.toString())
    }

    // ---------- Geçmiş ----------
    fun loadHistory(): MutableList<HistoryEntry> {
        val arr = JSONArray(getString("history", "[]"))
        val out = mutableListOf<HistoryEntry>()
        for (i in 0 until arr.length()) arr.getJSONObject(i).let { o ->
            out.add(HistoryEntry(o.getString("id"), o.getString("title"), o.getString("url"), o.optLong("time", 0L)))
        }
        return out
    }

    fun saveHistory(list: List<HistoryEntry>) {
        val arr = JSONArray()
        list.take(500).forEach { h -> arr.put(JSONObject().apply { put("id", h.id); put("title", h.title); put("url", h.url); put("time", h.time) }) }
        putString("history", arr.toString())
    }

    // ---------- İndirmeler ----------
    fun loadDownloads(): MutableList<DownloadItem> {
        val arr = JSONArray(getString("downloads", "[]"))
        val out = mutableListOf<DownloadItem>()
        for (i in 0 until arr.length()) arr.getJSONObject(i).let { o ->
            out.add(DownloadItem(o.getString("id"), o.getString("filename"), o.getString("url"), o.optLong("time", 0L), o.optString("status", "İndiriliyor")))
        }
        return out
    }

    fun saveDownloads(list: List<DownloadItem>) {
        val arr = JSONArray()
        list.forEach { d -> arr.put(JSONObject().apply { put("id", d.id); put("filename", d.filename); put("url", d.url); put("time", d.time); put("status", d.status) }) }
        putString("downloads", arr.toString())
    }

    // ---------- Kısayollar ----------
    fun loadShortcuts(): MutableList<ShortcutItem> {
        val raw = getString("shortcuts", "")
        if (raw.isBlank()) return defaultShortcuts().toMutableList()
        val arr = JSONArray(raw)
        val out = mutableListOf<ShortcutItem>()
        for (i in 0 until arr.length()) arr.getJSONObject(i).let { o ->
            out.add(ShortcutItem(o.getString("id"), o.getString("name"), o.getString("url"), o.getString("char"), o.getString("bg")))
        }
        return out
    }

    fun saveShortcuts(list: List<ShortcutItem>) {
        val arr = JSONArray()
        list.forEach { s -> arr.put(JSONObject().apply { put("id", s.id); put("name", s.name); put("url", s.url); put("char", s.char); put("bg", s.bg) }) }
        putString("shortcuts", arr.toString())
    }

    // ---------- Eklentiler (JS) ----------
    fun loadExtensions(): MutableList<ExtensionItem> {
        val raw = getString("extensions", "")
        if (raw.isBlank()) {
            val def = builtInExtensions().toMutableList()
            saveExtensions(def)
            return def
        }
        val arr = JSONArray(raw)
        val out = mutableListOf<ExtensionItem>()
        for (i in 0 until arr.length()) arr.getJSONObject(i).let { o ->
            out.add(ExtensionItem(
                o.getString("id"), o.getString("name"), o.getString("description"),
                o.getString("match"), o.getString("code"), o.optBoolean("enabled", true), o.optBoolean("builtIn", false)
            ))
        }
        return out
    }

    fun saveExtensions(list: List<ExtensionItem>) {
        val arr = JSONArray()
        list.forEach { e -> arr.put(JSONObject().apply {
            put("id", e.id); put("name", e.name); put("description", e.description)
            put("match", e.matchPattern); put("code", e.code); put("enabled", e.enabled); put("builtIn", e.builtIn)
        }) }
        putString("extensions", arr.toString())
    }

    // ---------- Frida sorumluluk reddi ----------
    fun isFridaDisclaimerAccepted(): Boolean = sp().getBoolean("frida_disclaimer_accepted", false)
    fun setFridaDisclaimerAccepted() = sp().edit().putBoolean("frida_disclaimer_accepted", true).apply()

    fun newId(prefix: String = "id") = "$prefix-${UUID.randomUUID().toString().take(8)}"

    fun clearBrowsingData() {
        sp().edit().remove("history").remove("tabs").remove("downloads").apply()
    }
}
