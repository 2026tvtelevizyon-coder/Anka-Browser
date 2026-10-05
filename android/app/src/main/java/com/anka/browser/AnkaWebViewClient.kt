/*
 * ANKA Browser — WebView istemcisi (Kotlin)
 *
 * • ANKA iç sayfalarını ve uzantı kaynaklarını diskten sunar.
 * • ANKA Shield (reklam/izleyici engelleme) kararını uygular.
 * • Yeni pencere isteklerini sekmeye çevirir.
 * • İçerik betiklerini (uzantılar) enjekte eder.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.util.Log
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.util.Locale

class AnkaWebViewClient(private val activity: MainActivity, private val tab: BrowserTab) :
    WebViewClient() {

    companion object {
        private const val TAG = "AnkaWebViewClient"
    }

    private val pageServer: PageAssetServer get() = activity.pageServer
    private val blocker: AdBlocker get() = activity.blocker
    private val extensions: ExtensionManager get() = activity.extensions

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url.toString()
        return handleUrl(view, url, request.hasGesture())
    }

    @Suppress("DEPRECATION")
    override fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean {
        if (url == null) return false
        return handleUrl(view, url, false)
    }

    private fun handleUrl(view: WebView, url: String, hasGesture: Boolean): Boolean {
        if (url.startsWith("anka://")) {
            val resolved = Urls.resolveInternal(url) ?: return true
            activity.loadUrlInTab(tab, resolved, displayOverride = url)
            return true
        }
        // Harici şemalar: başka uygulamalara devret
        for (scheme in listOf("intent:", "market:", "mailto:", "tel:", "sms:", "geo:",
                              "whatsapp:", "tg:", "youtube:", "bitcoin:", "magnet:")) {
            if (url.startsWith(scheme, ignoreCase = true)) {
                activity.openExternal(url)
                return true
            }
        }
        if (url.startsWith("blob:") || url.startsWith("data:") ||
            url.startsWith("about:") || url.startsWith("javascript:")) {
            return false
        }
        return false
    }

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest
    ): WebResourceResponse? {
        val uri = request.url
        val url = uri.toString()

        // 1) ANKA iç kaynakları (iç sayfalar, uzantılar, simgeler)
        if (PageAssetServer.handles(uri)) {
            return pageServer.handle(uri)
        }

        // 2) ANKA Shield: reklam/izleyici engelleme
        if (!activity.prefs.adblockEnabled) return null
        val pageUrl = view.url ?: ""
        if (pageUrl.isEmpty() || PageAssetServer.handles(Uri.parse(pageUrl))) return null
        if (Urls.isInternal(url)) return null
        if (!url.startsWith("http")) return null
        // Kendi iç kaynaklarımızı ve uzantı kaynaklarını denetleme
        if (url.startsWith(PageAssetServer.ORIGIN)) return null

        val type = resourceType(request)
        return try {
            if (blocker.shouldBlock(url, pageUrl, type)) {
                activity.onRequestBlocked(url, pageUrl)
                val body = ByteArrayInputStream(ByteArray(0))
                WebResourceResponse("text/plain", "utf-8", 204, "Blocked by ANKA Shield",
                    mapOf("Cache-Control" to "no-store"), body)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "engelleme değerlendirmesi başarısız: ${e.message}")
            null
        }
    }

    /** İsteğin türünü tahmin eder (Sec-Fetch-Dest → Accept başlıkları). */
    private fun resourceType(request: WebResourceRequest): Int {
        val headers = request.requestHeaders ?: emptyMap()
        val dest = headers.entries.firstOrNull {
            it.key.equals("Sec-Fetch-Dest", ignoreCase = true)
        }?.value?.lowercase(Locale.ROOT) ?: ""
        when (dest) {
            "document" -> return NetRule.T_DOCUMENT
            "iframe", "frame" -> return NetRule.T_SUBDOCUMENT
            "script" -> return NetRule.T_SCRIPT
            "image" -> return NetRule.T_IMAGE
            "style" -> return NetRule.T_STYLESHEET
            "font" -> return NetRule.T_FONT
            "video", "audio", "track" -> return NetRule.T_MEDIA
            "empty" -> return NetRule.T_XHR
        }
        if (request.isForMainFrame) return NetRule.T_DOCUMENT
        val mode = headers.entries.firstOrNull {
            it.key.equals("Sec-Fetch-Mode", ignoreCase = true)
        }?.value?.lowercase(Locale.ROOT) ?: ""
        when (mode) {
            "navigate" -> return NetRule.T_DOCUMENT
            "cors", "same-origin", "no-cors" -> return NetRule.T_XHR
        }
        val accept = headers.entries.firstOrNull {
            it.key.equals("Accept", ignoreCase = true)
        }?.value?.lowercase(Locale.ROOT) ?: ""
        return when {
            accept.contains("text/html") -> NetRule.T_DOCUMENT
            accept.contains("text/css") -> NetRule.T_STYLESHEET
            accept.contains("image/") -> NetRule.T_IMAGE
            accept.contains("javascript") -> NetRule.T_SCRIPT
            accept.contains("font") -> NetRule.T_FONT
            accept.contains("video/") || accept.contains("audio/") -> NetRule.T_MEDIA
            else -> NetRule.T_OTHER
        }
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        tab.isLoading = true
        tab.progress = 5
        if (url != null) {
            tab.url = url
            tab.displayUrl = Urls.toInternalDisplay(url) ?: url
        }
        activity.onTabStarted(tab)
        if (url != null && !Urls.isInternal(url)) {
            extensions.runtime.onPageStarted(view, url)
        }
    }

    override fun onPageFinished(view: WebView, url: String?) {
        super.onPageFinished(view, url)
        tab.isLoading = false
        tab.progress = 100
        if (url != null) {
            tab.url = url
            tab.displayUrl = Urls.toInternalDisplay(url) ?: url
        }
        if (tab.title.isBlank() || tab.title == url) {
            tab.title = view.title ?: ""
        }
        tab.faviconPath = activity.faviconStore.save(view.favicon, url)
        activity.onTabFinished(tab)

        if (url != null && !Urls.isInternal(url)) {
            // Uzantı içerik betikleri (document_idle)
            extensions.runtime.onPageFinished(view, url)
            // ANKA Shield kozmetik filtreleri
            if (activity.prefs.adblockEnabled && activity.prefs.cosmeticFiltering) {
                val host = Urls.host(url)
                val script = blocker.injectionScript(host)
                if (script.isNotEmpty()) {
                    view.evaluateJavascript(script, null)
                }
            }
        }
        if (activity.prefs.saveHistory && !tab.incognito) {
            activity.store.addHistory(tab.title, url ?: tab.url)
            Urls.host(url ?: "").takeIf { it.isNotEmpty() }?.let { activity.store.recordVisit(it) }
        }
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError
    ) {
        super.onReceivedError(view, request, error)
        if (!request.isForMainFrame) return
        val url = request.url.toString()
        if (PageAssetServer.handles(request.url)) {
            Log.w(TAG, "iç sayfa yüklenemedi: $url / ${error.description}")
        } else {
            activity.showLoadError(tab, url, error.errorCode, error.description?.toString() ?: "")
        }
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        activity.showSslWarning(tab, error, handler)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        if (url != null) {
            tab.url = url
            tab.displayUrl = Urls.toInternalDisplay(url) ?: url
        }
        activity.updateNavigationState()
    }

    override fun onLoadResource(view: WebView, url: String?) {
        // Gözlemlenebilirlik için gerekli değil
    }

    /** target="_blank" / window.open → ANKA yeni sekme açar. */
    override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
        activity.handleRendererCrash(tab)
        return true
    }
}

/** Favicon önbelleği — iç sayfalar `favicon/<dosya>` yolundan okur. */
class FaviconStore(private val activity: MainActivity) {

    private val dir = java.io.File(activity.cacheDir, "favicons").apply { mkdirs() }

    fun save(bitmap: Bitmap?, url: String?): String? {
        if (bitmap == null) return null
        return try {
            val name = "fav-" + Integer.toHexString((url ?: "").hashCode()) + ".png"
            java.io.FileOutputStream(java.io.File(dir, name)).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
            name
        } catch (e: Exception) {
            null
        }
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }
}
