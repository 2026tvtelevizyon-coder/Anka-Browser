package com.anka.browser.state

import android.app.Application
import android.content.Intent
import android.webkit.CookieManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anka.browser.data.*
import com.anka.browser.engine.AddonManager
import com.anka.browser.engine.BrowserController
import com.anka.browser.engine.EngineListener
import com.anka.browser.engine.TabState
import com.anka.browser.frida.FridaManager
import java.io.File
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class BrowserViewModel(application: Application) : AndroidViewModel(application),
    EngineListener {

    val context = application

    var tabs by mutableStateOf<MutableList<TabData>>(mutableListOf())
        private set
    var activeTabId by mutableStateOf("")
        private set
    var settings by mutableStateOf(AppSettings())
        private set
    var page by mutableStateOf(Page.NewTab)
    var bookmarks by mutableStateOf<MutableList<Bookmark>>(mutableListOf())
        private set
    var history by mutableStateOf<MutableList<HistoryEntry>>(mutableListOf())
        private set
    var downloads by mutableStateOf<MutableList<DownloadItem>>(mutableListOf())
        private set
    var shortcuts by mutableStateOf<MutableList<ShortcutItem>>(mutableListOf())
        private set
    var extensions by mutableStateOf<MutableList<ExtensionItem>>(mutableListOf())
        private set

    var consoleLines by mutableStateOf<List<String>>(emptyList())
        private set
    var findVisible by mutableStateOf(false)
    var findQuery by mutableStateOf("")
    var findInfo by mutableStateOf("")
        private set

    private val controller: BrowserController = BrowserController(
        context = context,
        listener = this,
        settingsProvider = { settings },
        promptDelegateProvider = { addonManager.promptDelegate },
        amoInstallHandler = { url -> addonManager.installFromAmoFileUrl(url) },
        sessionActionDelegateRegistrar = { session -> addonManager.registerSessionActionDelegate(session) },
        tabActiveHandler = { session, active -> addonManager.setTabActive(session, active) }
    )
    val browserController: BrowserController get() = controller

    /** Mozilla eklenti mağazası (AMO) yöneticisi. */
    val addonManager: AddonManager = AddonManager { controller.runtimeInstance }

    val activeTab: TabData?
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()

    val activeState: TabState?
        get() = activeTab?.let { controller.stateFor(it) }

    init {
        // Eklenti listesi değişince tüm sekme oturumlarına delegeleri yeniden kaydet.
        viewModelScope.launch {
            addonManager.state
                .map { it.installed }
                .distinctUntilChanged()
                .collect { controller.refreshSessionDelegates() }
        }
        // Kurulum başarısında tarama ekranında bildirim göster.
        viewModelScope.launch {
            addonManager.state
                .map { it.statusText }
                .distinctUntilChanged()
                .collect { text ->
                    if (text.startsWith("Eklenti başarıyla yüklendi")) {
                        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
                    }
                }
        }
        // Eklentinin yeni sekme / ayarlar sayfası isteğini sekme açılışına bağla.
        addonManager.newTabSessionProvider = { url ->
            val knownIds = tabs.map { it.id }.toSet()
            newTab(url = url)
            val created = tabs.firstOrNull { it.id !in knownIds } ?: activeTab
            created?.let { tab ->
                val engine = controller.engineFor(tab)
                engine.open()
                engine.session
            }
        }
        AnkaStore.init(context)
        FridaManager.init(context)
        settings = AnkaStore.loadSettings()
        bookmarks = AnkaStore.loadBookmarks()
        history = AnkaStore.loadHistory()
        downloads = AnkaStore.loadDownloads()
        shortcuts = AnkaStore.loadShortcuts()
        extensions = AnkaStore.loadExtensions()

        val saved = AnkaStore.loadTabs()
        if (saved.isNotEmpty()) {
            tabs = saved.toMutableList()
            activeTabId = AnkaStore.loadActiveTabId().takeIf { id -> tabs.any { it.id == id } }
                ?: tabs.first().id
            val first = tabs.firstOrNull()
            page = if (first != null && first.url.startsWith("anka://")) Page.NewTab else Page.Browser
        } else {
            newTab(incognito = false, url = settings.homepage, switchTo = true, persist = false)
            page = if (settings.homepage.startsWith("anka://")) Page.NewTab else Page.Browser
        }
        if (settings.fridaAutoStart) FridaManager.refresh()
    }

    private fun persistTabs() {
        AnkaStore.saveTabs(tabs)
        AnkaStore.saveActiveTabId(activeTabId)
    }

    fun newTab(incognito: Boolean = false, url: String = "anka://newtab", switchTo: Boolean = true, persist: Boolean = true) {
        val tab = TabData(
            id = AnkaStore.newId("tab"),
            title = if (url.startsWith("anka://")) "Yeni Sekme" else url,
            url = url,
            isIncognito = incognito
        )
        tabs = (tabs + tab).toMutableList()
        if (switchTo) activeTabId = tab.id
        if (persist) persistTabs()
        if (switchTo && url.startsWith("anka://")) page = Page.NewTab
        if (switchTo && !url.startsWith("anka://")) page = Page.Browser
    }

    fun closeTab(id: String) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        controller.closeTab(tab)
        tabs = tabs.filterNot { it.id == id }.toMutableList()
        if (tabs.isEmpty()) {
            // Hiç sekme kalmadıysa Anka ana sayfasına (yeni sekme) dön.
            newTab()
        } else if (activeTabId == id) {
            val next = tabs.first()
            activeTabId = next.id
            page = if (next.url.startsWith("anka://")) Page.NewTab else Page.Browser
        }
        persistTabs()
    }

    fun switchTab(id: String) {
        if (tabs.any { it.id == id }) {
            activeTabId = id
            page = if (tabs.first { it.id == id }.url.startsWith("anka://")) Page.NewTab else Page.Browser
            persistTabs()
        }
    }

    fun navigate(input: String) {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return
        val tab = activeTab ?: return
        val url = resolveUrl(trimmed)
        if (url.startsWith("anka://")) {
            tab.url = url
            page = when (url.removePrefix("anka://").substringBefore('/')) {
                "settings" -> Page.Settings
                "bookmarks" -> Page.Bookmarks
                "history" -> Page.History
                "downloads" -> Page.Downloads
                "extensions" -> Page.Extensions
                "frida" -> Page.Frida
                else -> Page.NewTab
            }
            persistTabs()
            return
        }
        page = Page.Browser
        tab.url = url
        controller.engineFor(tab).load(url)
        persistTabs()
    }

    fun resolveUrl(input: String): String {
        val t = input.trim()
        if (t.startsWith("anka://")) return t
        if (t.startsWith("http://") || t.startsWith("https://")) return t
        // Alan adı gibi görünüyorsa URL kabul et
        if (t.contains(".") && !t.contains(" ") && t.substringBefore('.').length >= 2) {
            return "https://$t"
        }
        return SearchEngines.build(settings.searchEngine, t)
    }

    fun goBack() = activeTab?.let { controller.engineFor(it).goBack() }
    fun goForward() = activeTab?.let { controller.engineFor(it).goForward() }
    fun reload() = activeTab?.let { controller.engineFor(it).reload() }
    fun stopLoading() = activeTab?.let { controller.engineFor(it).stop() }

    fun togglePin() {
        val tab = activeTab ?: return
        tab.isPinned = !tab.isPinned
        tabs = tabs.toMutableList()
        persistTabs()
    }

    fun isBookmarked(url: String): Boolean = bookmarks.any { it.url == url }

    fun toggleBookmark() {
        val tab = activeTab ?: return
        val url = tab.url
        if (url.startsWith("anka://")) return
        if (isBookmarked(url)) {
            bookmarks = bookmarks.filterNot { it.url == url }.toMutableList()
        } else {
            bookmarks = (bookmarks + Bookmark(AnkaStore.newId("bm"), tab.title, url, "Genel")).toMutableList()
        }
        AnkaStore.saveBookmarks(bookmarks)
    }

    fun addBookmark(title: String, url: String, folder: String = "Genel") {
        bookmarks = (bookmarks + Bookmark(AnkaStore.newId("bm"), title, url, folder)).toMutableList()
        AnkaStore.saveBookmarks(bookmarks)
    }

    fun deleteBookmark(id: String) {
        bookmarks = bookmarks.filterNot { it.id == id }.toMutableList()
        AnkaStore.saveBookmarks(bookmarks)
    }

    fun updateBookmark(id: String, title: String, url: String, folder: String) {
        bookmarks.find { it.id == id }?.let { it.title = title; it.url = url; it.folder = folder }
        bookmarks = bookmarks.toMutableList()
        AnkaStore.saveBookmarks(bookmarks)
    }

    fun openHistoryEntry(entry: HistoryEntry) {
        navigate(entry.url)
    }

    fun deleteHistoryEntry(id: String) {
        history = history.filterNot { it.id == id }.toMutableList()
        AnkaStore.saveHistory(history)
    }

    fun clearHistory() {
        history = mutableListOf()
        AnkaStore.saveHistory(history)
    }

    fun openDownload(d: DownloadItem) {
        val file = File(context.getExternalFilesDir(null), "Downloads/${d.filename}")
        if (file.exists()) {
            runCatching {
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context, "${context.packageName}.fileprovider", file
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.onFailure { shareText("İndirilen dosya: ${d.filename} (${file.absolutePath})") }
        } else {
            shareText("Dosya henüz hazır değil: ${d.filename}")
        }
    }

    fun deleteDownload(id: String) {
        downloads.find { it.id == id }?.let { d ->
            File(context.getExternalFilesDir(null), "Downloads/${d.filename}").delete()
        }
        downloads = downloads.filterNot { it.id == id }.toMutableList()
        AnkaStore.saveDownloads(downloads)
    }

    fun addShortcut(name: String, url: String) {
        val char = name.firstOrNull()?.uppercase() ?: "?"
        val palette = listOf("#4285F4", "#FF6D00", "#4ADE80", "#38BDF8", "#F472B6", "#A78BFA")
        shortcuts = (shortcuts + ShortcutItem(AnkaStore.newId("sc"), name, url, char, palette[shortcuts.size % palette.size])).toMutableList()
        AnkaStore.saveShortcuts(shortcuts)
    }

    fun deleteShortcut(id: String) {
        shortcuts = shortcuts.filterNot { it.id == id }.toMutableList()
        AnkaStore.saveShortcuts(shortcuts)
    }

    fun toggleExtension(id: String) {
        extensions.find { it.id == id }?.let { it.enabled = !it.enabled }
        extensions = extensions.toMutableList()
        AnkaStore.saveExtensions(extensions)
    }

    fun saveExtension(ext: ExtensionItem) {
        if (extensions.any { it.id == ext.id }) {
            extensions.find { it.id == ext.id }?.let {
                it.name = ext.name; it.description = ext.description
                it.matchPattern = ext.matchPattern; it.code = ext.code; it.enabled = ext.enabled
            }
        } else {
            extensions = (extensions + ext).toMutableList()
        }
        AnkaStore.saveExtensions(extensions)
    }

    fun deleteExtension(id: String) {
        extensions = extensions.filterNot { it.id == id }.toMutableList()
        AnkaStore.saveExtensions(extensions)
    }

    fun updateSettings(new: AppSettings) {
        settings = new
        AnkaStore.saveSettings(new)
    }

    fun clearData() {
        AnkaStore.clearBrowsingData()
        CookieManager.getInstance().removeAllCookies(null)
        history = mutableListOf()
        downloads = mutableListOf()
        tabs = mutableListOf()
        newTab()
        page = Page.NewTab
    }

    fun shareCurrentUrl() {
        activeTab?.let { shareText(it.url) }
    }

    private fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Paylaş"))
    }

    // ---------- EngineListener ----------
    override fun onInternalNavigation(uri: String) {
        navigate(uri)
    }

    override fun onPageLoaded(state: TabState) {
        val tab = state.tab
        if (!tab.isIncognito && !state.url.startsWith("anka://")) {
            val exists = history.any { it.url == state.url }
            if (!exists) {
                history = (history + HistoryEntry(AnkaStore.newId("h"), state.title, state.url)).toMutableList()
                AnkaStore.saveHistory(history)
            }
        }
        persistTabs()
    }

    override fun onTitleChanged(state: TabState) {
        state.tab.title = state.title
        persistTabs()
    }

    override fun onDownloadStarted(filename: String, url: String, dir: File) {
        downloads = (downloads + DownloadItem(AnkaStore.newId("dl"), filename, url, status = "İndiriliyor")).toMutableList()
        AnkaStore.saveDownloads(downloads)
    }

    override fun onConsoleLine(sourceFile: String, line: Int, message: String, level: Int) {
        val lvl = when (level) {
            0 -> "LOG"; 1 -> "INFO"; 2 -> "WARN"; 3 -> "ERROR"; else -> "?"
        }
        appendConsole("$lvl $message  (${sourceFile.substringAfterLast('/').ifBlank { sourceFile }}:$line)")
    }

    fun appendConsole(line: String) {
        consoleLines = (consoleLines + line).takeLast(200)
    }

    fun clearConsole() { consoleLines = emptyList() }

    fun hideFindBar() { findVisible = false; findInfo = "" }
    fun runFind(forward: Boolean = true) {
        val tab = activeTab ?: return
        if (findQuery.isBlank()) return
        controller.engineFor(tab).findInPage(findQuery, forward) { found, total ->
            findInfo = if (total > 0) "$total eşleşme — ${if (found) "bulundu" else "sonraki yok"}" else if (found) "Bulundu" else "Sonuç yok"
        }
    }

    fun openReader() {
        activeTab?.let { controller.engineFor(it).openReader { ok ->
            appendConsole(if (ok) "Okuyucu modu açıldı." else "Bu sayfada okuyucu modu çıkarılamadı.")
        } }
    }

    fun evaluateInPage(script: String) {
        val tab = activeTab ?: return
        controller.engineFor(tab).evaluate(script) { raw ->
            appendConsole("=> ${raw?.toString() ?: "undefined"}")
        }
    }

    fun pageInfo() {
        val tab = activeTab ?: return
        controller.engineFor(tab).evaluate(
            "JSON.stringify({title: document.title, href: location.href, ua: navigator.userAgent, cookies: document.cookie ? document.cookie.slice(0,80) : '', loadMs: Math.round(performance.timing ? performance.timing.domContentLoadedEventEnd - performance.timing.navigationStart : 0)})"
        ) { raw ->
            raw?.toString()?.let {
                runCatching {
                    val o = org.json.JSONObject(it)
                    appendConsole("Sayfa: ${o.optString("title")}")
                    appendConsole("URL: ${o.optString("href")}")
                    appendConsole("Tarayıcı: ${o.optString("ua")}")
                    appendConsole("Çerez: ${o.optString("cookies").ifBlank { "—" }}")
                    appendConsole("Yükleme süresi: ${o.optInt("loadMs")} ms")
                }.onFailure { appendConsole("Bilgi alınamadı: $it") }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        controller.shutdownAll()
    }
}
