package com.anka.browser.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.anka.browser.data.AppSettings
import com.anka.browser.data.TabData
import com.anka.browser.data.TrackerDomains
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebRequestError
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
    val isSecure: Boolean get() = url.startsWith("https://")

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
    private val settingsProvider: () -> AppSettings,
    private val amoInstallHandler: (String) -> Unit = {},
    private val sessionActionDelegateRegistrar: (GeckoSession) -> Unit = {}
) {
    // GeckoView 138: ayarlar yalnızca kurucuya verilir (session.settings salt okunur).
    val session: GeckoSession = GeckoSession(buildSettings(settingsProvider()))

    private val mainHandler = Handler(Looper.getMainLooper())
    private var extensionsAppliedFor = ""
    private var jsUnavailableLogged = false

    private fun buildSettings(s: AppSettings): GeckoSessionSettings {
        val builder = GeckoSessionSettings.Builder()
        if (s.desktopMode) {
            builder.userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
        }
        return builder.build()
    }

    init {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                state.canGoBack = canGoBack
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                state.canGoForward = canGoForward
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                if (url != null) {
                    state.url = url
                    state.tab.url = url
                    state.isLoading = true
                    state.error = ""
                }
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val uri = request.uri ?: return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                // AMO'daki "Firefox'a ekle" düğmesi bir XPI indirme başlatır;
                // GeckoView'da indirme embedder'ın işi. Yüklemeyi durdurup
                // WebExtensionController.install() ile onay ekranından geçir.
                if (isAmoFileUrl(uri)) {
                    amoInstallHandler(uri)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                if (uri.startsWith("anka://")) {
                    listener.onInternalNavigation(uri)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                val s = settingsProvider()
                if (s.adBlock && TrackerDomains.any { uri.contains(it, ignoreCase = true) }) {
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                state.isLoading = false
                state.error = "Sayfa yüklenemedi (hata ${error.code})${uri?.let { ": $it" } ?: ""}"
                // null döndür: Gecko yüklemeyi durdurur, kendi hata ekranını gösterir.
                return null
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onProgressChange(session: GeckoSession, progress: Int) {
                state.progress = progress
            }

            override fun onPageStart(session: GeckoSession, url: String) {
                state.isLoading = true
                state.url = url
                state.tab.url = url
                state.error = ""
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                state.isLoading = false
                if (success) {
                    state.progress = 100
                    listener.onPageLoaded(state)
                    applyExtensionsIfNeeded()
                }
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!title.isNullOrBlank()) {
                    state.title = title
                    state.tab.title = title
                    listener.onTitleChanged(state)
                }
            }
        }
        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int>? {
                // DRM'li içerik (Widevine EME) için izin ver; diğer izinler
                // varsayılan akışta (VALUE_PROMPT) kalır. İzin verilmezse
                // requestMediaKeySystemAccess reddedilir ve DRM'li video
                // oynatılamaz.
                return if (perm.permission == GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS) {
                    GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                } else {
                    GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT)
                }
            }
        }
        // Not: GeckoView 138'de GeckoSession.DownloadDelegate / GeckoDownload
        // kaldırıldı (indirmeler WebExtension downloads API'sine taşındı).
        // Bu nedenle indirmeler bu sürümde motor üzerinden yakalanmıyor.
    }

    fun attach(view: GeckoView) {
        if (view.session !== session) {
            view.setSession(session)
        }
        // Eklenti popup'ının "aktif sekme" sorgularında bu sekmeyi
        // bulabilmesi için oturumu aktif işaretle.
        runCatching { session.setActive(true) }
        registerActionDelegates()
    }

    /** Bu oturuma kurulu eklentilerin aksiyon delegelerini kaydeder. */
    fun registerActionDelegates() {
        sessionActionDelegateRegistrar(session)
    }

    /** addons.mozilla.org'un dosya uç noktası mı? (örn. .../firefox/downloads/file/123/name.xpi) */
    private fun isAmoFileUrl(uri: String): Boolean {
        val host = runCatching { java.net.URI(uri).host }.getOrNull() ?: return false
        if (!host.equals("addons.mozilla.org", ignoreCase = true)) return false
        return uri.contains("/downloads/file/") || uri.lowercase().endsWith(".xpi")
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
        if (session.isOpen) {
            runCatching { session.setActive(false) }
            session.close()
        }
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
    fun stop() { session.stop() }

    /**
     * GeckoView 138, evaluateJS API'sini kaldırdı; JS çalıştırma yalnızca
     * WebExtension üzerinden (tabs.executeScript) yapılabilir. Bu nedenle
     * değerlendirme burada zarif şekilde devre dışı bırakılır: bir kez konsola
     * not düşülür ve callback(null) çağrılır.
     */
    fun evaluate(script: String, callback: (Any?) -> Unit) {
        if (!jsUnavailableLogged) {
            jsUnavailableLogged = true
            listener.onConsoleLine(
                "Anka",
                0,
                "GeckoView 138'de doğrudan JS değerlendirmesi yok; WebExtension üzerinden çalıştırılabilir (henüz bağlanmadı).",
                2
            )
        }
        mainHandler.post { callback(null) }
    }

    /** Eşleşen etkin eklentilerin JS'ini sayfaya enjekte eder (evaluateJS yokken no-op). */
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

    /** Okuyucu modu: JS olmadan metin çıkarılamaz; zarifçe başarısız döner. */
    fun openReader(callback: (Boolean) -> Unit) {
        // GeckoView 138'de evaluateJS yok; makale metni WebExtension gerekir.
        evaluate("document.body ? document.body.innerText : ''") {
            callback(false)
        }
    }

    /** Sayfada arama: GeckoView 138'de yerleşik find API'si yok. */
    fun findInPage(query: String, forward: Boolean = true, callback: (found: Boolean, total: Int) -> Unit) {
        callback(false, 0)
    }

    /** HTML içeriğini data: URI üzerinden yükler (okuyucu modu vb. için). */
    fun loadHtml(html: String) {
        session.load(GeckoSession.Loader().data(html, "text/html"))
    }
}

class BrowserController(
    private val context: Context,
    private val listener: EngineListener,
    private val settingsProvider: () -> AppSettings,
    private val promptDelegateProvider: () -> org.mozilla.geckoview.WebExtensionController.PromptDelegate? = { null },
    private val amoInstallHandler: (String) -> Unit = {},
    private val sessionActionDelegateRegistrar: (GeckoSession) -> Unit = {},
    private val tabActiveHandler: (GeckoSession, Boolean) -> Unit = { _, _ -> }
) {
    private val runtime: GeckoRuntime by lazy {
        GeckoRuntime.create(
            context.applicationContext,
            GeckoRuntimeSettings.Builder().build()
        )
    }

    /** WebExtension (AMO) kurulumu için runtime erişimi. */
    val runtimeInstance: GeckoRuntime get() = runtime

    private val engines = mutableMapOf<String, TabEngine>()
    private var activeEngine: TabEngine? = null

    fun engineFor(tab: com.anka.browser.data.TabData): TabEngine {
        return engines.getOrPut(tab.id) {
            TabEngine(context, runtime, listener, TabState(tab), settingsProvider, amoInstallHandler, sessionActionDelegateRegistrar)
        }
    }

    /** Tüm açık sekme oturumlarına eklenti delegelerini yeniden kaydeder. */
    fun refreshSessionDelegates() {
        engines.values.forEach { it.registerActionDelegates() }
    }

    fun stateFor(tab: com.anka.browser.data.TabData): TabState = engineFor(tab).state

    fun attach(view: GeckoView, tab: com.anka.browser.data.TabData) {
        // Sayfa yüklenmeden önce AMO kurulum onay istemini garanti altına al.
        runCatching {
            promptDelegateProvider()?.let { delegate ->
                runtime.webExtensionController.setPromptDelegate(delegate)
            }
        }
        val engine = engineFor(tab)
        engine.open()
        engine.attach(view)
        // Eklenti tarafında aktif sekmeyi güncelle: eski sekmeyi pasif,
        // bunu aktif işaretle (Firefox Android düzeni).
        if (activeEngine !== engine) {
            activeEngine?.let { runCatching { tabActiveHandler(it.session, false) } }
            activeEngine = engine
            runCatching { tabActiveHandler(engine.session, true) }
        }
    }

    fun closeTab(tab: com.anka.browser.data.TabData) {
        val engine = engines.remove(tab.id) ?: return
        if (activeEngine === engine) {
            runCatching { tabActiveHandler(engine.session, false) }
            activeEngine = null
        }
        engine.close()
    }

    fun shutdownAll() {
        engines.values.forEach { it.close() }
        engines.clear()
    }
}
