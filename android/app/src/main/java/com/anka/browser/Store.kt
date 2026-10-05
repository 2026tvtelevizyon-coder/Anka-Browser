/*
 * ANKA Browser — yer imleri / geçmiş / indirilenler deposu (Kotlin)
 *
 * Veriler uygulamanın kendi dizininde JSON olarak tutulur; iç sayfalar
 * (anka://bookmarks, anka://history, anka://downloads) bu depoyu JavaScript
 * köprüsü üzerinden okur.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Store(private val context: Context) {

    companion object {
        private const val TAG = "AnkaStore"
        private const val MAX_HISTORY = 5000
    }

    private val dir: File = File(context.filesDir, "anka").apply { mkdirs() }
    private val bookmarksFile = File(dir, "bookmarks.json")
    private val historyFile = File(dir, "history.json")
    private val downloadsFile = File(dir, "downloads.json")
    private val sessionFile = File(dir, "session.json")
    private val topSitesFile = File(dir, "topsites.json")

    private val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

    // ------------------------------------------------------------- genel yardım

    private fun readArray(file: File): JSONArray = try {
        if (file.exists()) JSONArray(file.readText()) else JSONArray()
    } catch (e: Exception) {
        Log.w(TAG, "okuma hatası ${file.name}: ${e.message}")
        JSONArray()
    }

    private fun writeArray(file: File, array: JSONArray) {
        try {
            file.writeText(array.toString())
        } catch (e: Exception) {
            Log.w(TAG, "yazma hatası ${file.name}: ${e.message}")
        }
    }

    private fun now(): String = iso.format(Date())

    // --------------------------------------------------------------- yer imleri

    fun bookmarks(): JSONArray = readArray(bookmarksFile)

    @JvmOverloads
    fun addBookmark(title: String, url: String, folder: String = "Yer imleri çubuğu"): Boolean {
        val arr = bookmarks()
        for (i in 0 until arr.length()) {
            if (arr.optJSONObject(i)?.optString("url") == url) return false
        }
        arr.put(JSONObject().apply {
            put("id", "bm-${System.currentTimeMillis()}")
            put("title", title.ifBlank { Urls.forDisplay(url) })
            put("url", url)
            put("folder", folder)
            put("added", now())
        })
        writeArray(bookmarksFile, arr)
        return true
    }

    fun removeBookmark(url: String) {
        val arr = bookmarks()
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("url") != url) out.put(o)
        }
        writeArray(bookmarksFile, out)
    }

    fun removeBookmarkById(id: String) {
        val arr = bookmarks()
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") != id) out.put(o)
        }
        writeArray(bookmarksFile, out)
    }

    fun updateBookmark(id: String, title: String, url: String) {
        val arr = bookmarks()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == id) {
                o.put("title", title)
                o.put("url", url)
            }
        }
        writeArray(bookmarksFile, arr)
    }

    fun isBookmarked(url: String): Boolean {
        val arr = bookmarks()
        for (i in 0 until arr.length()) {
            if (arr.optJSONObject(i)?.optString("url") == url) return true
        }
        return false
    }

    // ------------------------------------------------------------------ geçmiş

    fun history(): JSONArray = readArray(historyFile)

    fun addHistory(title: String, url: String) {
        if (Urls.isInternal(url)) return
        if (url.startsWith("data:") || url.startsWith("javascript:")) return
        val arr = history()
        // aynı URL en üstte ise tekrar eklemeyelim
        if (arr.length() > 0) {
            val last = arr.optJSONObject(arr.length() - 1)
            if (last?.optString("url") == url) {
                last.put("time", now())
                writeArray(historyFile, arr)
                return
            }
        }
        arr.put(JSONObject().apply {
            put("title", title.ifBlank { Urls.forDisplay(url) })
            put("url", url)
            put("time", now())
            put("date", SimpleDateFormat("dd MMM yyyy", Locale("tr")).format(Date()))
        })
        val trimmed = if (arr.length() > MAX_HISTORY) {
            JSONArray().also { out ->
                for (i in (arr.length() - MAX_HISTORY) until arr.length()) out.put(arr.get(i))
            }
        } else arr
        writeArray(historyFile, trimmed)
    }

    fun clearHistory() = writeArray(historyFile, JSONArray())

    fun deleteHistoryEntry(url: String, time: String) {
        val arr = history()
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("url") == url && o.optString("time") == time) continue
            out.put(o)
        }
        writeArray(historyFile, out)
    }

    /** Adres çubuğu önerileri için geçmiş araması. */
    @JvmOverloads
    fun searchHistory(query: String, limit: Int = 8): List<Pair<String, String>> {
        if (query.isBlank()) return emptyList()
        val q = query.lowercase(Locale.ROOT)
        val result = LinkedHashMap<String, String>()
        val arr = history()
        for (i in arr.length() - 1 downTo 0) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            val title = o.optString("title")
            if (url.lowercase(Locale.ROOT).contains(q) || title.lowercase(Locale.ROOT).contains(q)) {
                if (!result.containsKey(url)) result[url] = title
                if (result.size >= limit) break
            }
        }
        // yer imleri de önerilsin
        val bm = bookmarks()
        for (i in 0 until bm.length()) {
            val o = bm.optJSONObject(i) ?: continue
            val url = o.optString("url")
            val title = o.optString("title")
            if (url.lowercase(Locale.ROOT).contains(q) || title.lowercase(Locale.ROOT).contains(q)) {
                result.putIfAbsent(url, title)
                if (result.size >= limit * 2) break
            }
        }
        return result.entries.take(limit * 2).map { it.key to it.value }
    }

    // -------------------------------------------------------- çok ziyaret edilen

    fun recordVisit(host: String) {
        if (host.isEmpty()) return
        val arr = readArray(topSitesFile)
        var found = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("host") == host) {
                o.put("count", o.optInt("count", 0) + 1)
                o.put("last", now())
                found = true
                break
            }
        }
        if (!found) {
            arr.put(JSONObject().apply {
                put("host", host)
                put("url", "https://$host")
                put("count", 1)
                put("last", now())
            })
        }
        writeArray(topSitesFile, arr)
    }

    fun topSites(limit: Int = 8): JSONArray {
        val arr = readArray(topSitesFile)
        val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .sortedByDescending { it.optInt("count", 0) }
            .take(limit)
        return JSONArray().also { out -> list.forEach { out.put(it) } }
    }

    // ------------------------------------------------------------ indirilenler

    fun downloads(): JSONArray = readArray(downloadsFile)

    fun addDownload(id: Long, fileName: String, url: String, path: String, mime: String) {
        val arr = downloads()
        arr.put(JSONObject().apply {
            put("id", id)
            put("fileName", fileName)
            put("url", url)
            put("path", path)
            put("mime", mime)
            put("status", "downloading")
            put("time", now())
        })
        writeArray(downloadsFile, arr)
    }

    fun updateDownload(id: Long, status: String, sizeBytes: Long = -1L) {
        val arr = downloads()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optLong("id") == id) {
                o.put("status", status)
                if (sizeBytes >= 0) o.put("size", sizeBytes)
            }
        }
        writeArray(downloadsFile, arr)
    }

    fun removeDownload(id: Long) {
        val arr = downloads()
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optLong("id") != id) out.put(o)
        }
        writeArray(downloadsFile, out)
    }

    fun clearDownloads() = writeArray(downloadsFile, JSONArray())

    // ------------------------------------------------------------------ oturum

    fun saveSession(json: JSONArray) {
        try {
            sessionFile.writeText(json.toString())
        } catch (e: Exception) {
            Log.w(TAG, "oturum kaydedilemedi: ${e.message}")
        }
    }

    fun loadSession(): JSONArray = readArray(sessionFile)

    // --------------------------------------------------- tüm verileri temizleme

    fun clearBrowsingData(bookmarks: Boolean = false, history: Boolean = true,
                          downloads: Boolean = true, cookies: Boolean = false) {
        if (bookmarks) writeArray(bookmarksFile, JSONArray())
        if (history) writeArray(historyFile, JSONArray())
        if (downloads) writeArray(downloadsFile, JSONArray())
        if (cookies) writeArray(topSitesFile, JSONArray())
    }
}
