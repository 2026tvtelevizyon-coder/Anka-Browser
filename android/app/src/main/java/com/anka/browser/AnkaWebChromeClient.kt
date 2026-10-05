/*
 * ANKA Browser — WebChromeClient (Kotlin)
 *
 * İlerleme, başlık, simge, JavaScript iletişim kutuları, dosya seçici,
 * tam ekran video ve izin istekleri burada yönetilir.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.app.AlertDialog
import android.content.DialogInterface
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout

class AnkaWebChromeClient(private val activity: MainActivity, private val tab: BrowserTab) :
    WebChromeClient() {

    companion object {
        private const val TAG = "AnkaChromeClient"
    }

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        tab.progress = newProgress
        tab.isLoading = newProgress < 100
        activity.onTabProgress(tab, newProgress)
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
        if (!title.isNullOrBlank()) {
            // anka:// sayfalarında başlık uygulamadan gelir
            tab.title = if (Urls.isInternal(view.url ?: "")) {
                activity.internalPageTitle(view.url ?: "")
            } else title
            activity.updateToolbarState()
        }
    }

    override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
        tab.faviconPath = activity.faviconStore.save(icon, view.url)
        activity.updateToolbarState()
    }

    // ------------------------------------------------------- JavaScript kutuları

    override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult?):
            Boolean {
        if (result == null) return false
        AlertDialog.Builder(activity)
            .setTitle(Urls.host(url ?: "").ifEmpty { "ANKA" })
            .setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
            .setOnCancelListener { result.cancel() }
            .show()
        return true
    }

    override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult?):
            Boolean {
        if (result == null) return false
        AlertDialog.Builder(activity)
            .setTitle(Urls.host(url ?: "").ifEmpty { "ANKA" })
            .setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
            .setOnCancelListener { result.cancel() }
            .show()
        return true
    }

    override fun onJsPrompt(
        view: WebView, url: String?, message: String?, defaultValue: String?,
        result: JsPromptResult?
    ): Boolean {
        if (result == null) return false
        val input = EditText(activity).apply {
            setText(defaultValue ?: "")
            setSelection(text.length)
        }
        val container = FrameLayout(activity).apply {
            val padding = (activity.resources.displayMetrics.density * 20).toInt()
            setPadding(padding, padding / 2, padding, 0)
            addView(input, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(activity)
            .setTitle(Urls.host(url ?: "").ifEmpty { "ANKA" })
            .setMessage(message)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm(input.text.toString()) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
            .setOnCancelListener { result.cancel() }
            .show()
        return true
    }

    // -------------------------------------------------------------- dosya seçici

    override fun onShowFileChooser(
        webView: WebView,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        return activity.startFileChooser(filePathCallback, fileChooserParams)
    }

    // ---------------------------------------------------------------- izinler

    override fun onPermissionRequest(request: PermissionRequest?) {
        if (request == null) return
        val origin = request.origin?.toString() ?: ""
        val resources = request.resources
        val label = when {
            resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE) -> "kamera"
            resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) -> "mikrofon"
            resources.contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID) -> "korunmuş medya"
            else -> "bilinmeyen kaynak"
        }
        Log.i(TAG, "izin isteği: $origin → $label")
        if (resources.contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)) {
            // Widevine/drm Android WebView'de desteklenmiyor
            request.deny()
            activity.showToast("Korunmuş medya (DRM) WebView tarafından desteklenmiyor")
            return
        }
        activity.runOnUiThread {
            AlertDialog.Builder(activity)
                .setTitle("İzin isteği")
                .setMessage("${Urls.host(origin)}\n\n$label kullanılmak isteniyor.")
                .setPositiveButton("İzin ver") { _, _ -> activity.grantWebPermission(request) }
                .setNegativeButton("Reddet") { _, _ -> request.deny() }
                .setOnCancelListener { request.deny() }
                .show()
        }
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) {
        if (callback == null || origin == null) return
        activity.runOnUiThread {
            AlertDialog.Builder(activity)
                .setTitle("Konum isteği")
                .setMessage("${Urls.host(origin)} konumunuza erişmek istiyor.")
                .setPositiveButton("İzin ver") { _: DialogInterface, _: Int ->
                    callback.invoke(origin, true, false)
                }
                .setNegativeButton("Reddet") { _: DialogInterface, _: Int ->
                    callback.invoke(origin, false, false)
                }
                .setOnCancelListener { callback.invoke(origin, false, false) }
                .show()
        }
    }

    // ------------------------------------------------------------ tam ekran video

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        activity.enterFullscreen(view, callback)
    }

    override fun onHideCustomView() {
        activity.exitFullscreen()
    }

    // ------------------------------------------------------------ yeni pencere

    override fun onCreateWindow(
        view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?
    ): Boolean {
        // window.open / target=_blank → yeni ANKA sekmesi
        return activity.openWindowRequest(tab, resultMsg)
    }

    override fun onCloseWindow(window: WebView?) {
        activity.runOnUiThread { activity.closeTabByWebView(window) }
    }

    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
        val level = consoleMessage.messageLevel()
        if (level == ConsoleMessage.MessageLevel.ERROR) {
            Log.w(TAG, "[${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}] " +
                consoleMessage.message())
        }
        return true
    }
}
