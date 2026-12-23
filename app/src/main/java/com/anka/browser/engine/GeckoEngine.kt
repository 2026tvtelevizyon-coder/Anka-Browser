package com.anka.browser.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.anka.browser.data.AppSettings
import com.anka.browser.data.ExtensionItem
import com.anka.browser.data.TabData
import com.anka.browser.data.TrackerDomains
import org.json.JSONObject
import org.mozilla.geckoview.GeckoDownload
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import java.io.File

/** Tek bir sekmenin canlı durumu (Compose state'leri ile UI'ya bağlanır). */
class TabState(val tab: TabData) {
    var url by mutableStateOf(tab.url)
    var title by mutableStateOf(tab.title)
    var isLoading by mutableStateOf(false)
    var progress by mutableStateOf(0)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var faviconUri by mutableStateOf("")
    var error by mutableStateOf("")
    var isSecure: Boolean get() = url.startsWith("https://")

    fun refreshFromTab() {
        url = tab.url; title = tab.title
    }
}

interface EngineListener {
    fun onInternalNavigation(uri: String)
    fun onPageLoaded(state: TabState)
    fun onTitleChanged(state: TabState)
    fun onDownloadStarted(filename: String, url: String, dir: File)
    fun onConsoleLine(sourceFile: String, line: Int, message: String, level: Int)
}

class TabEngine(
    private val context: Context,
    private val runtime: GeckoRuntime,
    private val listener: EngineListener,
    val state: TabState,
    private val settingsProvider: () -> AppSettings
) {
    val session = GeckoSession()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var extensionsAppliedFor = ""
    private var lastHistoryRecord = ""

    init {
        val settings = settingsProvider()
        session.settings = GeckoSessionSettings.Builder().apply {
            if (settings.desktopMode) {
                setUserAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
            }
        }.build()

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                state.canGoBack = canGoBack
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                state.canGoForward = canGoForward
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationRequest
            ): GeckoResult<GeckoSession.NavigationRequestResult> {
                val uri = request.uri ?: return GeckoResult.fromValue(GeckoSession.NavigationRequestResult.ALLOW)
                if (uri.startsWith("anka://")) {
                    listener.onInternalNavigation(uri)
                    return GeckoResult.fromValue(GeckoSession.NavigationRequestResult.BLOCK)
                }
                val s = settingsProvider()
                if (s.adBlock && TrackerDomains.any { uri.contains(it, ignoreCase = true) }) {
                    return GeckoResult.fromValue(GeckoSession.NavigationRequestResult.BLOCK)
                }
                return GeckoResult.fromValue(GeckoSession.NavigationRequestResult.ALLOW)
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onProgress(session: GeckoSession, progress: Int) {
                state.progress = progress
                if (progress == 100) {
                    state.isLoading = false
                    listener.onPageLoaded(state)
                    applyExtensionsIfNeeded()
                }
            }

            override fun onUpdateURI(session: GeckoSession, uri: String, lastUri: String) {
                state.url = uri
                state.tab.url = uri
                state.isLoading = true
                state.error = ""
                if (uri != lastHistoryRecord) {
                    lastHistoryRecord = uri
                }
            }

            override fun onLoadError(session: GeckoSession, uri: String, error: String) {
                state.isLoading = false
                state.error = error
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onUpdateTitle(session: GeckoSession, title: String) {
                state.title = title.ifBlank { state.url }
                state.tab.title = state.title
                listener.onTitleChanged(state)
            }

            override fun onUpdateFavicon(session: GeckoSession, uri: String) {
                state.faviconUri = uri
            }

            override fun onConsoleMessage(
                session: GeckoSession,
                sourceFile: String,
                line: Int,
                message: String,
                level: Int
            ) {
                listener.onConsoleLine(sourceFile, line, message, level)
            }
        }

        session.downloadDelegate = object : GeckoSession.DownloadDelegate {
            override fun onShouldDownload(
                session: GeckoSession,
                download: GeckoDownload
            ): GeckoResult<DownloadDelegate.Response> {
                val filename = download.contentDisposition.filename ?: "indirilen-dosyam"
                val dir = File(context.getExternalFilesDir(null), "Downloads").apply { mkdirs() }
                listener.onDownloadStarted(filename, download.source.uri, dir)
                return GeckoResult.fromValue(DownloadDelegate.Response(dir, filename))
            }
        }
    }

    fun attach(view: GeckoView) {
        if (view.session !== session) {
            view.setSession(session)
        }
    }

    fun open() {
        if (!session.isOpen) {
            session.open(runtime)
            if (!state.tab.url.startsWith("anka://")) {
                session.loadUri(state.tab.url)
            }
        }
    }

    fun close() {
        if (session.isOpen) session.close()
    }

    fun load(url: String) {
        if (url.isBlank()) return
        if (url.startsWith("anka://")) {
            listener.onInternalNavigation(url)
            return
        }
        state.url = url
        state.isLoading = true
        session.loadUri(url)
    }

    fun goBack() { if (state.canGoBack) session.goBack() }
    fun goForward() { if (state.canGoForward) session.goForward() }
    fun reload() { session.reload() }
    fun stop() { session.stopLoading() }

    fun evaluate(script: String, callback: (Any?) -> Unit) {
        session.evaluateJS(script, null, object : GeckoSession.EvaluateJSCallback {
            override fun onResult(result: GeckoSession.EvaluateJSCallback.Result) {
                mainHandler.post { callback(result.`value`) }
            }
        })
    }

    /** Eşleşen etkin eklentilerin JS'ini sayfaya enjekte eder. */
    private fun applyExtensionsIfNeeded() {
        val target = state.url
        if (target == extensionsAppliedFor) return
        extensionsAppliedFor = target
        val exts = runCatching {
            com.anka.browser.data.AnkaStore.loadExtensions()
        }.getOrDefault(emptyList())
        exts.filter { it.enabled && matches(it.matchPattern, target) }.forEach { ext ->
            evaluate(ext.code) {}
        }
    }

    fun matches(pattern: String, url: String): Boolean {
        if (pattern.isBlank() || pattern == "*://*/*") return true
        // Basit glob: *://*.domain/* ve domain/* eşleşmeleri
        val p = pattern.trim()
        if (p.startsWith("*://*.")) {
            val domain = p.removePrefix("*://*.").substringBefore('/')
            return url.contains(domain, ignoreCase = true)
        }
        if (p.startsWith("*://")) {
            val host = p.removePrefix("*://").substringBefore('/')
            return url.contains(host, ignoreCase = true)
        }
        return url.contains(p, ignoreCase = true)
    }

    /** Okuyucu modu: sayfadan makale metnini çıkarır, sade bir sayfa olarak yükler. */
    fun openReader(callback: (Boolean) -> Unit) {
        val js = """
            (function(){
              var article = document.querySelector('article') || document.querySelector('main');
              var title = document.title || 'Okuyucu';
              var paras = [];
              var scope = article || document.body;
              scope.querySelectorAll('p, h1, h2, h3, blockquote, li').forEach(function(el){
                var t = (el.innerText || '').trim();
                if (t.length > 40) paras.push('<p>' + t.replace(/</g,'&lt;') + '</p>');
              });
              if (paras.length < 3) return 'null';
              return JSON.stringify({ title: title, html: paras.slice(0, 120).join('') });
            })()
        """.trimIndent()
        evaluate(js) { raw ->
            val text = raw?.toString().orEmpty()
            if (text.isBlank() || text == "null" || text == "undefined") {
                callback(false); return@evaluate
            }
            try {
                val obj = JSONObject(text)
                val html = """
                    <!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
                    <style>body{font-family:Georgia,serif;max-width:720px;margin:0 auto;padding:24px;line-height:1.8;font-size:18px;background:#fff;color:#222}h1{font-size:26px;line-height:1.3}p{margin:0 0 18px}</style>
                    </head><body><h1>${obj.optString("title")}</h1>${obj.optString("html")}</body></html>
                """.trimIndent()
                session.loadData(html, "text/html", "UTF-8")
                callback(true)
            } catch (e: Exception) {
                callback(false)
            }
        }
    }

    /** Sayfada arama (window.find) + toplam eşleşme sayacı. */
    fun findInPage(query: String, forward: Boolean = true, callback: (found: Boolean, total: Int) -> Unit) {
        if (query.isBlank()) { callback(false, 0); return }
        val safe = query.replace("'", "\\'")
        evaluate("(function(){ var body = document.body ? document.body.innerText : ''; var count = body ? body.split('$safe'.toLowerCase()).length - 1 : 0; return JSON.stringify({ count: count }); })()") { raw ->
            val total = runCatching { JSONObject(raw?.toString().orEmpty()).optInt("count", 0) }.getOrDefault(0)
            evaluate("window.find('$safe', false, false, false, false, $forward, true)") { foundRaw ->
                callback(foundRaw == true || foundRaw.toString() == "true", total)
            }
        }
    }
}

class BrowserController(
    private val context: Context,
    private val listener: EngineListener,
    private val settingsProvider: () -> AppSettings
) {
    private val runtime: GeckoRuntime by lazy {
        GeckoRuntime.create(
            context.applicationContext,
            GeckoRuntimeSettings.Builder().build()
        )
    }

    private val engines = mutableMapOf<String, TabEngine>()

    fun engineFor(tab: com.anka.browser.data.TabData): TabEngine {
        return engines.getOrPut(tab.id) {
            TabEngine(context, runtime, listener, TabState(tab), settingsProvider)
        }
    }

    fun stateFor(tab: com.anka.browser.data.TabData): TabState = engineFor(tab).state

    fun attach(view: GeckoView, tab: com.anka.browser.data.TabData) {
        val engine = engineFor(tab)
        engine.open()
        engine.attach(view)
    }

    fun closeTab(tab: com.anka.browser.data.TabData) {
        engines.remove(tab.id)?.close()
    }

    fun shutdownAll() {
        engines.values.forEach { it.close() }
        engines.clear()
    }
}
