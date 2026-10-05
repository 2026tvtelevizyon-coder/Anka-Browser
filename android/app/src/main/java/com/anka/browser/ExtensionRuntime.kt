/*
 * ANKA Browser — uzantı çalışma zamanı (Kotlin)
 *
 * • Arka plan sayfalarını (MV2 background.page / MV3 service_worker) gizli bir
 *   WebView içinde barındırır; bu WebView'e chrome.* API köprüsü bağlanır.
 * • Her sayfa yüklemesinde eşleşen içerik betiklerini (content scripts) enjekte
 *   eder, CSS kurallarını uygular.
 * • İçerik betiği ↔ arka plan mesajlaşmasını yönlendirir.
 * • Uzantı açılır pencerelerini (popup) ve seçenekler sayfasını açar.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class ExtensionRuntime(private val context: Context, private val manager: ExtensionManager) {

    companion object {
        private const val TAG = "AnkaExtRuntime"
    }

    private val main = Handler(Looper.getMainLooper())
    private val backgrounds = HashMap<String, WebView>()
    private var container: FrameLayout? = null
    private val callbackIds = AtomicInteger(1)

    /** WebView → (geri çağrı kimliği → JS yanıt işleyicisi) */
    private val pending = ConcurrentHashMap<WebView, MutableMap<Int, (String, String) -> Unit>>()

    /** Uzantı başına son hatalar (Ayarlar/Uzantılar sayfasında gösterilir). */
    private val errors = HashMap<String, MutableList<String>>()

    /** İçerik betiği enjeksiyonunun sayfa başına tekrarını önlemek için imza. */
    private val injected = ConcurrentHashMap<WebView, MutableSet<String>>()

    /** En son etkin sekmenin WebView'i (chrome.tabs mesajları için). */
    private var activeWebView: WebView? = null

    /**
     * Geri çağrı kimliği → yanıtın iletileceği WebView.
     *
     * İçerik betiği → arka plan mesajında yanıt içerik betiğinin sayfasına,
     * arka plan → sekme mesajında yanıt arka plan sayfasına gitmelidir; bu
     * eşleme olmadan yanıt yanlış sayfaya enjekte edilir.
     */
    private val callbackTargets = ConcurrentHashMap<Int, WebView>()

    fun attachContainer(host: FrameLayout) {
        container = host
    }

    fun setActiveWebView(view: WebView?) {
        activeWebView = view
    }

    // ------------------------------------------------------------- arka plan

    @SuppressLint("SetJavaScriptEnabled")
    fun ensureBackground(extId: String) {
        val ext = manager.byId(extId) ?: return
        if (!ext.enabled) return
        if (backgrounds.containsKey(extId)) return
        val path = ext.backgroundPath ?: return
        val host = container ?: run {
            Log.w(TAG, "arka plan kapsayıcısı atanmadı")
            return
        }
        val url = extensionUrl(ext, path)
        main.post {
            val view = WebView(context)
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.databaseEnabled = true
            view.settings.userAgentString = WebView(context).settings.userAgentString
            view.setBackgroundColor(0x00000000)
            view.addJavascriptInterface(
                ExtensionApiBridge(this, view, extId, true), "AnkaExtBg")
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    // Arka plan sayfası hazır: uzantıya runtime.onStartup haberi
                    dispatchEvent(extId, "runtime.onStartup", JSONObject())
                }
                override fun onReceivedError(
                    view: WebView, request: android.webkit.WebResourceRequest,
                    error: android.webkit.WebResourceError
                ) {
                    recordError(extId, "arka plan hatası: ${error.description}")
                }
            }
            view.webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                    val text = message.message()
                    if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        recordError(extId, "konsol: $text")
                    }
                    return true
                }
            }
            val params = FrameLayout.LayoutParams(2, 2)
            host.addView(view, params)
            view.loadUrl(url)
            backgrounds[extId] = view
            Log.i(TAG, "arka plan başlatıldı: ${ext.name} ($extId)")
        }
    }

    fun stopExtension(extId: String) {
        main.post {
            backgrounds.remove(extId)?.let { view ->
                try {
                    (view.parent as? FrameLayout)?.removeView(view)
                    view.destroy()
                } catch (e: Exception) {
                    Log.w(TAG, "arka plan kapatılamadı: ${e.message}")
                }
            }
        }
    }

    fun stopAll() = backgrounds.keys.toList().forEach { stopExtension(it) }

    fun isBackgroundRunning(extId: String): Boolean = backgrounds.containsKey(extId)

    fun status(extId: String): JSONObject = JSONObject().apply {
        put("running", backgrounds.containsKey(extId))
        put("errors", JSONArray(errors[extId] ?: emptyList<String>()))
    }

    fun recordError(extId: String, message: String) {
        val list = errors.getOrPut(extId) { ArrayList() }
        if (list.size > 40) list.removeAt(0)
        list.add("${System.currentTimeMillis()}: $message")
    }

    // --------------------------------------------------------------- adresler

    fun extensionUrl(ext: Extension, path: String): String {
        val token = manager.tokenFor(ext.id)
        val clean = path.trimStart('/')
        return "${Urls.LOCAL_ORIGIN}/ext/${ext.id}/$token/$clean"
    }

    fun popupUrl(ext: Extension): String? =
        ext.manifest.actionPopup?.let { extensionUrl(ext, it) }

    fun optionsUrl(ext: Extension): String? =
        ext.manifest.optionsPage?.let { extensionUrl(ext, it) }

    // -------------------------------------------------------- içerik betikleri

    fun onPageStarted(view: WebView, url: String) {
        injected[view] = ConcurrentHashMap.newKeySet()
        if (isExtensionUrl(url) || Urls.isInternal(url)) return
        injectFor(view, url, setOf("document_start"))
    }

    fun onPageFinished(view: WebView, url: String) {
        if (isExtensionUrl(url) || Urls.isInternal(url)) return
        injectFor(view, url, setOf("document_end", "document_idle"))
    }

    private fun injectFor(view: WebView, url: String, runAt: Set<String>) {
        if (!manager.enabled().isEmpty()) {
            // uzantı var
        } else {
            return
        }
        for (ext in manager.enabled()) {
            for (spec in ext.manifest.contentScripts) {
                if (!runAt.contains(spec.runAt.lowercase())) continue
                if (!MatchPatterns.anyMatches(spec.matches, url)) continue
                if (spec.excludeMatches.isNotEmpty() &&
                    MatchPatterns.anyMatches(spec.excludeMatches, url)) continue

                val signature = "${ext.id}:${spec.js.joinToString(",")}:${spec.css.joinToString(",")}"
                val set = injected.getOrPut(view) { ConcurrentHashMap.newKeySet() }
                if (!set.add(signature)) continue

                if (spec.js.isNotEmpty()) {
                    val script = buildContentScript(ext, spec)
                    evaluate(view, script)
                }
                if (spec.css.isNotEmpty()) {
                    val css = readFiles(ext, spec.css)
                    if (css.isNotEmpty()) evaluate(view, cssInjector(css))
                }
            }
        }
    }

    private fun buildContentScript(ext: Extension, spec: ContentScriptSpec): String {
        val shim = readAsset("anka/ext/content-shim.js")
        val userJs = StringBuilder()
        for (path in spec.js) {
            val code = readExtensionFile(ext, path)
            if (code.isNullOrBlank()) continue
            userJs.append("\n/* ==== ").append(path).append(" ==== */\n")
            userJs.append("try {\n").append(code).append("\n} catch (e) { ")
            userJs.append("window.AnkaExtPage && window.AnkaExtPage.log('hata: ")
            userJs.append(path.replace("'", "")).append(" → ' + e); }\n")
        }
        val config = JSONObject().apply {
            put("id", ext.id)
            put("name", ext.name)
            put("version", ext.version)
            put("manifest", manifestJson(ext.manifest))
        }
        return "window.__ANKA_EXT_ID__='${ext.id}';window.__ANKA_EXT_INFO__=$config;\n" +
            shim + "\n" + userJs
    }

    private fun cssInjector(css: String): String {
        val escaped = css.replace("\\", "\\\\").replace("`", "\\`").replace("${'$'}", "\\${'$'}")
        return """
            (function(){try{
              var s=document.createElement('style');
              s.setAttribute('data-anka-ext','1');
              s.textContent=`$escaped`;
              (document.head||document.documentElement).appendChild(s);
            }catch(e){}})();
        """.trimIndent()
    }

    private fun manifestJson(manifest: ExtensionManifest): JSONObject = JSONObject().apply {
        put("manifest_version", manifest.manifestVersion)
        put("name", manifest.name)
        put("version", manifest.version)
        put("description", manifest.description)
        put("permissions", JSONArray(manifest.permissions))
        put("host_permissions", JSONArray(manifest.hostPermissions))
    }

    private fun readAsset(path: String): String = try {
        context.assets.open(path).use { String(it.readBytes()) }
    } catch (e: Exception) {
        Log.w(TAG, "varlık okunamadı: $path")
        ""
    }

    private fun readExtensionFile(ext: Extension, path: String): String? {
        val file = File(ext.dir, path.trimStart('/'))
        if (!file.exists()) return null
        return try {
            file.readText()
        } catch (e: Exception) {
            null
        }
    }

    private fun readFiles(ext: Extension, paths: List<String>): String =
        paths.mapNotNull { readExtensionFile(ext, it) }.joinToString("\n")

    private fun evaluate(view: WebView, script: String) {
        main.post {
            try {
                view.evaluateJavascript(script, null)
            } catch (e: Exception) {
                Log.w(TAG, "betik çalıştırılamadı: ${e.message}")
            }
        }
    }

    private fun isExtensionUrl(url: String): Boolean = url.startsWith("${Urls.LOCAL_ORIGIN}/ext/")

    // ------------------------------------------------------------ mesajlaşma

    /** İçerik betiğinden arka plana mesaj. */
    fun messageFromContentScript(view: WebView, extId: String, messageJson: String, callbackId: Int) {
        val ext = manager.byId(extId)
        if (ext == null || !ext.enabled) {
            respond(view, callbackId, "uzantı etkin değil", null, true)
            return
        }
        val background = backgrounds[extId]
        if (background == null) {
            respond(view, callbackId, "arka plan çalışmıyor", null, true)
            return
        }
        val sender = JSONObject().apply {
            put("tab", BrowserHost.impl?.currentTabJson() ?: JSONObject())
            put("url", view.url ?: "")
            put("id", extId)
            put("origin", originOf(view.url ?: ""))
        }
        if (callbackId > 0) {
            registerCallback(view, callbackId)
        }
        val script = "window.__ankaExtMessage && window.__ankaExtMessage(" +
            "${JSONObject.quote(messageJson)}, ${JSONObject.quote(sender.toString())}, " +
            "$callbackId, 'content');"
        evaluate(background, script)
    }

    /** Arka plandan bir sekmeye mesaj (chrome.tabs.sendMessage). */
    fun messageToTab(targetWebView: WebView?, messageJson: String, cbId: Int, sourceView: WebView) {
        if (targetWebView == null) {
            respond(sourceView, cbId, "sekme bulunamadı", null, true)
            return
        }
        if (cbId > 0) registerCallback(sourceView, cbId)
        val script = "window.__ankaExtMessage && window.__ankaExtMessage(" +
            "${JSONObject.quote(messageJson)}, {}, $cbId, 'background');"
        evaluate(targetWebView, script)
    }

    fun registerCallback(view: WebView, callbackId: Int) {
        pending.getOrPut(view) { ConcurrentHashMap() }
        callbackTargets[callbackId] = view
    }

    fun consumeCallback(requestingView: WebView, callbackId: Int): Boolean {
        val map = pending[requestingView] ?: return false
        return map.remove(callbackId) != null || true
    }

    /** Yanıtı istek sahibi WebView'e iletir. */
    fun respond(view: WebView, callbackId: Int, error: String?, result: String?, isLast: Boolean) {
        if (callbackId <= 0) return
        val errJson = if (error.isNullOrEmpty()) "null" else JSONObject.quote(error)
        val resJson = result ?: "null"
        val target = if (isLast) callbackTargets.remove(callbackId) ?: view
        else callbackTargets[callbackId] ?: view
        evaluate(target, "window.__ankaExtCallback && window.__ankaExtCallback($callbackId, " +
            "$errJson, $resJson, ${if (isLast) "true" else "false"});")
    }

    /**
     * chrome.runtime.sendMessage (arka plan bağlamından): mesaj etkin sekmedeki
     * içerik betiklerine iletilir; yanıt arka plan sayfasına geri döner.
     */
    fun messageToActiveTab(messageJson: String, cbId: Int, sourceView: WebView) {
        val target = activeWebView
        if (target == null) {
            respond(sourceView, cbId, "etkin sekme yok", null, true)
            return
        }
        messageToTab(target, messageJson, cbId, sourceView)
    }

    fun nextCallbackId(): Int = callbackIds.getAndIncrement()

    // ------------------------------------------------- uzantı olayları

    fun dispatchEvent(extId: String, event: String, payload: JSONObject) {
        val view = backgrounds[extId] ?: return
        val script = "window.__ankaExtEvent && window.__ankaExtEvent(" +
            "${JSONObject.quote(event)}, ${payload.toString()});"
        evaluate(view, script)
    }

    fun notifyTabsChanged() {
        for (extId in backgrounds.keys.toList()) {
            val tabs = BrowserHost.impl?.tabsJson() ?: JSONArray()
            dispatchEvent(extId, "tabs.onUpdated", JSONObject().put("tabs", tabs))
        }
    }

    // ---------------------------------------------------- köprü yardımcıları

    /** Depolama: uzantı başına JSON dosyası. */
    private val storageCache = HashMap<String, JSONObject>()

    fun storageFile(extId: String): File {
        val dir = File(context.filesDir, "extension_data/$extId").apply { mkdirs() }
        return File(dir, "storage.json")
    }

    @Synchronized
    fun storage(extId: String): JSONObject {
        storageCache[extId]?.let { return it }
        val file = storageFile(extId)
        val json = try {
            if (file.exists()) JSONObject(file.readText()) else JSONObject()
        } catch (e: Exception) {
            JSONObject()
        }
        storageCache[extId] = json
        return json
    }

    @Synchronized
    fun persistStorage(extId: String) {
        val json = storageCache[extId] ?: return
        try {
            storageFile(extId).writeText(json.toString())
        } catch (e: Exception) {
            Log.w(TAG, "depolama yazılamadı ($extId): ${e.message}")
        }
    }

    fun cookiesFor(url: String): String =
        try { CookieManager.getInstance().getCookie(url) ?: "" } catch (e: Exception) { "" }

    fun toast(message: String) {
        main.post { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }

    fun originOf(url: String): String = try {
        val uri = android.net.Uri.parse(url)
        if (uri.host != null) "${uri.scheme}://${uri.host}" else ""
    } catch (e: Exception) { "" }

    /** Uzantı seçenekler sayfasını yeni sekmede açar. */
    fun openOptions(extId: String) {
        val ext = manager.byId(extId) ?: return
        optionsUrl(ext)?.let { url ->
            BrowserHost.impl?.createTab(url, foreground = true)
        }
    }

    /** Uzantı açılır penceresini açar. */
    fun openPopup(extId: String) {
        BrowserHost.impl?.openExtensionPopup(extId)
    }
}
