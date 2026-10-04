/*
 * ANKA Browser — ana aktivite (Kotlin)
 *
 * Gerçek bir tarayıcı arayüzü: sekmeler, adres çubuğu (öneriler), menü,
 * indirmeler, sayfada bul, tam ekran video, uzantı pencereleri ve iç sayfalar.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : Activity(), BrowserHost.HostImpl, InternalHost {

    companion object {
        private const val TAG = "AnkaMain"
        private const val REQ_FILE_CHOOSER = 1001
        private const val REQ_EXTENSION_FILE = 1002
        private const val REQ_PERM_STORAGE = 2001
        private const val REQ_PERM_MEDIA = 2002
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0.6099.109 Safari/537.36"
    }

    lateinit var prefs: Prefs
        private set
    lateinit var store: Store
        private set
    lateinit var extensions: ExtensionManager
        private set
    lateinit var blocker: AdBlocker
        private set
    lateinit var pageServer: PageAssetServer
        private set
    lateinit var faviconStore: FaviconStore
        private set

    private val tabs = ArrayList<BrowserTab>()
    private var activeId = ""
    private var counter = 0
    private var theme: AnkaTheme = ThemeManager.ALL[0]

    private lateinit var rootView: FrameLayout
    private lateinit var chromeColumn: LinearLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var backgroundContainer: FrameLayout
    private lateinit var topSlot: LinearLayout
    private lateinit var bottomSlot: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var omnibox: EditText
    private lateinit var securityIcon: ImageView
    private lateinit var omniboxAction: ImageButton
    private lateinit var tabsBadge: TextView
    private lateinit var btnBack: ImageButton
    private lateinit var btnForward: ImageButton
    private lateinit var toolbarView: View
    private lateinit var tabSwitcherView: View
    private lateinit var tabList: LinearLayout
    private lateinit var tabSwitcherCount: TextView
    private lateinit var findBarView: View
    private lateinit var findInput: EditText
    private lateinit var findResult: TextView
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var incognitoIndicator: View

    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var pendingWebPermission: PermissionRequest? = null
    private var pendingDownload: Triple<String, String, String>? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private val bridges = HashMap<String, AnkaJsBridge>()
    private var downloadReceiver: BroadcastReceiver? = null
    private var suggestionsWindow: PopupWindow? = null
    private var suggestionsAdapter: ArrayAdapter<String>? = null
    private val suggestionUrls = ArrayList<String>()
    private var suggestRunnable: Runnable? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastBlockedUpdate = 0L

    // ------------------------------------------------------------------ yaşam döngüsü

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(applicationContext)
        store = Store(applicationContext)
        extensions = ExtensionManager(applicationContext, prefs)
        ExtensionManagerHolder.manager = extensions
        blocker = AdBlocker.get(applicationContext, prefs)
        pageServer = PageAssetServer(applicationContext, extensions)
        faviconStore = FaviconStore(this)
        theme = ThemeManager.resolve(this, prefs)

        setContentView(R.layout.activity_main)
        bindViews()
        inflateToolbar()
        wireToolbar()
        wireTabSwitcher()
        wireFindBar()

        BrowserHost.impl = this
        InternalHostHolder.impl = this
        extensions.runtime.attachContainer(backgroundContainer)
        extensions.runtime.setActiveWebView(null)

        applyTheme()
        registerDownloadReceiver()

        // Uzantıların chrome.webRequest kayıtları ANKA Shield kurallarına dönüştürülür.
        RuntimeRegistry.onChange = Runnable {
            try {
                blocker.setExtensionRules(RuntimeRegistry.toNetRules())
            } catch (e: Exception) {
                Log.w(TAG, "uzantı kuralları uygulanamadı: ${e.message}")
            }
        }
        SettingsBus.addListener { applyTheme() }
        SyncBus.addTabListener { updateToolbarState() }

        // Uzantılar ve filtre motoru arka planda hazırlanır (arayüzü bekletmez)
        Thread({
            try {
                extensions.load()
                val installed = extensions.installBundledExtensions()
                if (installed > 0) Log.i(TAG, "paketle gelen uzantılar kuruldu: $installed")
                extensions.applyDeclarativeRules()
                for (ext in extensions.enabled()) {
                    if (ext.backgroundPath != null) {
                        mainHandler.post { extensions.runtime.ensureBackground(ext.id) }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "uzantı başlatma hatası: ${e.message}")
            }
        }, "anka-ext-init").start()

        Thread({
            try {
                blocker.loadAll()
                mainHandler.post { updateShieldIndicators() }
            } catch (e: Exception) {
                Log.w(TAG, "filtre yükleme hatası: ${e.message}")
            }
        }, "anka-shield-init").start()

        // Oturumu geri yükle ya da yeni sekme aç
        val restored = restoreSessionIfAny()
        if (!restored) {
            openTab(prefs.homepage, foreground = true)
        }
        handleIntent(intent, coldStart = true)
    }

    private fun bindViews() {
        rootView = findViewById(R.id.root)
        chromeColumn = findViewById(R.id.chrome_column)
        webContainer = findViewById(R.id.web_container)
        backgroundContainer = findViewById(R.id.background_container)
        topSlot = findViewById(R.id.toolbar_slot_top)
        bottomSlot = findViewById(R.id.toolbar_slot_bottom)
        progressBar = findViewById(R.id.page_progress)
        tabSwitcherView = findViewById(R.id.tab_switcher_root)
        tabList = findViewById(R.id.tab_list)
        tabSwitcherCount = findViewById(R.id.tab_switcher_count)
        findBarView = findViewById(R.id.find_bar_root)
        findInput = findViewById(R.id.find_input)
        findResult = findViewById(R.id.find_result)
        fullscreenContainer = findViewById(R.id.fullscreen_container)
        incognitoIndicator = findViewById(R.id.incognito_indicator)
    }

    private fun inflateToolbar() {
        toolbarView = LayoutInflater.from(this).inflate(R.layout.toolbar, null, false)
        omnibox = toolbarView.findViewById(R.id.omnibox_input)
        securityIcon = toolbarView.findViewById(R.id.omnibox_security)
        omniboxAction = toolbarView.findViewById(R.id.btn_omnibox_action)
        tabsBadge = toolbarView.findViewById(R.id.tabs_badge)
        btnBack = toolbarView.findViewById(R.id.btn_back)
        btnForward = toolbarView.findViewById(R.id.btn_forward)
        placeToolbar()
    }

    private fun placeToolbar() {
        topSlot.removeAllViews()
        bottomSlot.removeAllViews()
        val parent = toolbarView.parent as? ViewGroup
        parent?.removeView(toolbarView)
        if (prefs.toolbarPosition == "bottom") {
            bottomSlot.addView(toolbarView)
        } else {
            topSlot.addView(toolbarView)
        }
    }

    // ------------------------------------------------------------------- araç çubuğu

    @SuppressLint("ClickableViewAccessibility")
    private fun wireToolbar() {
        btnBack.setOnClickListener { activeTab()?.let { tab -> if (tab.webView.canGoBack()) tab.webView.goBack() } }
        btnForward.setOnClickListener { activeTab()?.let { tab -> if (tab.webView.canGoForward()) tab.webView.goForward() } }
        omniboxAction.setOnClickListener {
            val tab = activeTab() ?: return@setOnClickListener
            if (tab.isLoading) tab.webView.stopLoading() else tab.webView.reload()
        }
        securityIcon.setOnClickListener { showSiteInfo() }
        toolbarView.findViewById<View>(R.id.btn_tabs).setOnClickListener { toggleTabSwitcher() }
        toolbarView.findViewById<View>(R.id.btn_menu).setOnClickListener { showMainMenu(it) }
        toolbarView.findViewById<View>(R.id.omnibox_box).setOnLongClickListener {
            val clip = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val text = clip.primaryClip?.getItemAt(0)?.text?.toString()
            if (!text.isNullOrBlank()) {
                omnibox.setText(text)
                omnibox.setSelection(text.length)
                showToast(getString(R.string.paste_and_go))
            }
            true
        }

        // Klavyedeki Git/Ara/Enter tuşlarının tümü aramayı başlatır. Bazı
        // klavyeler eylem kimliği yerine Enter olayı gönderir; ikisi de
        // karşılanır (ACTION_UP dahil).
        omnibox.setOnEditorActionListener { _, actionId, event ->
            val goActions = setOf(
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_SEARCH,
                EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_SEND,
                EditorInfo.IME_ACTION_UNSPECIFIED, EditorInfo.IME_ACTION_NEXT)
            val fromAction = actionId in goActions
            val fromKey = event != null &&
                (event.keyCode == KeyEvent.KEYCODE_ENTER ||
                    event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
            if (fromAction || fromKey) {
                navigateFromOmnibox(omnibox.text.toString())
                true
            } else false
        }
        // Donanım klavyesi / bazı yazılım klavyeleri için ek güvence
        omnibox.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_UP &&
                (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                navigateFromOmnibox(omnibox.text.toString())
                true
            } else false
        }
        omnibox.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                if (omnibox.text.isNotEmpty()) omnibox.selectAll()
            } else {
                hideSuggestions()
            }
        }
        omnibox.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString() ?: return
                scheduleSuggestions(query)
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }

    private fun navigateFromOmnibox(input: String) {
        hideSuggestions()
        val url = Urls.fromUserInput(input, prefs.searchEngine)
        omnibox.clearFocus()
        hideKeyboard()
        val tab = activeTab()
        if (tab == null) {
            // Sekme kalmamışsa (nadiren) yeni sekmede aç — arama kaybolmasın.
            openTab(url, foreground = true)
        } else {
            loadUrlInTab(tab, url)
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(omnibox.windowToken, 0)
    }

    // ------------------------------------------------------------------ öneriler

    private fun scheduleSuggestions(query: String) {
        suggestRunnable?.let { mainHandler.removeCallbacks(it) }
        if (query.isBlank()) {
            hideSuggestions()
            return
        }
        val runnable = Runnable { buildSuggestions(query) }
        suggestRunnable = runnable
        mainHandler.postDelayed(runnable, 150)
    }

    private fun buildSuggestions(query: String) {
        val items = ArrayList<String>()
        suggestionUrls.clear()
        val engine = prefs.searchEngine

        if (!prefs.searchSuggestions) {
            hideSuggestions()
            return
        }
        items.add("${getString(R.string.search_or_type)}: “$query” (${engine.name})")
        suggestionUrls.add("search")

        val looksLikeUrl = query.contains('.') || query.startsWith("http")
        if (looksLikeUrl) {
            val url = if (query.startsWith("http")) query else "https://$query"
            items.add("Git: $url")
            suggestionUrls.add(url)
        }

        for ((url, title) in store.searchHistory(query, 6)) {
            items.add(if (title.isBlank()) url else title)
            suggestionUrls.add(url)
        }

        showSuggestions(items)
        if (prefs.searchSuggestions && engine.suggestUrl.isNotEmpty()) {
            fetchSuggestions(query, engine)
        }
    }

    private fun fetchSuggestions(query: String, engine: SearchEngine) {
        Thread({
            try {
                val url = URL(engine.suggestUrl.replace("%s", Uri.encode(query)))
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                    setRequestProperty("User-Agent", prefs.let { buildUserAgent(false) })
                }
                val text = connection.inputStream.use { it.readBytes().decodeToString() }
                connection.disconnect()
                val parsed = parseSuggestions(text)
                if (parsed.isNotEmpty() && omnibox.hasFocus()) {
                    mainHandler.post({
                        val items = ArrayList<String>()
                        suggestionUrls.clear()
                        items.add("${engine.name} önerisi: “$query”")
                        suggestionUrls.add("search")
                        for (s in parsed.take(6)) {
                            items.add(s)
                            suggestionUrls.add(Urls.buildSearchUrl(s, engine))
                        }
                        showSuggestions(items)
                    })
                }
            } catch (e: Exception) {
                Log.d(TAG, "öneri alınamadı: ${e.message}")
            }
        }, "anka-suggest").start()
    }

    /** DDG ve Bing JSON dizisi, Google ["sorgu",["öneri"...]] biçiminde yanıt verir. */
    private fun parseSuggestions(text: String): List<String> {
        val trimmed = text.trim()
        return try {
            if (trimmed.startsWith("[")) {
                if (trimmed.contains("[\"")) {
                    val array = JSONArray(trimmed)
                    if (array.length() > 1 && array.opt(1) is JSONArray) {
                        val inner = array.optJSONArray(1)!!
                        (0 until inner.length()).map { inner.optString(it) }
                    } else {
                        (0 until array.length()).mapNotNull { i ->
                            val value = array.opt(i)
                            if (value is String) value else null
                        }
                    }
                } else {
                    val array = JSONArray(trimmed)
                    (0 until array.length()).map { array.optString(it) }
                }
            } else if (trimmed.contains("window.google")) {
                val start = trimmed.indexOf('[')
                val end = trimmed.lastIndexOf(']')
                if (start in 0 until end) parseSuggestions(trimmed.substring(start, end + 1)) else emptyList()
            } else emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun showSuggestions(items: List<String>) {
        if (items.isEmpty() || !omnibox.hasFocus()) {
            hideSuggestions()
            return
        }
        if (suggestionsWindow == null) {
            val list = ListView(this).apply {
                divider = ColorDrawable(Color.TRANSPARENT)
                setPadding(0, 8, 0, 8)
            }
            // Satır renkleri etkin temadan gelir; koyu temada beyaz kutu
            // üzerine beyaz yazı görünmesini engeller.
            val adapter = object : ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1, ArrayList<String>()) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = super.getView(position, convertView, parent)
                    if (view is TextView) {
                        view.setTextColor(theme.textPrimary)
                        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                        view.setPadding(view.paddingLeft, (10 * resources.displayMetrics.density).toInt(),
                            view.paddingRight, (10 * resources.displayMetrics.density).toInt())
                    }
                    return view
                }
            }
            list.adapter = adapter
            list.setOnItemClickListener { _, _, position, _ ->
                if (position < suggestionUrls.size) {
                    val target = suggestionUrls[position]
                    val url = if (target == "search")
                        Urls.buildSearchUrl(omnibox.text.toString(), prefs.searchEngine)
                    else target
                    val tab = activeTab()
                    if (tab != null) loadUrlInTab(tab, url) else openTab(url, foreground = true)
                }
                hideSuggestions()
                omnibox.clearFocus()
                hideKeyboard()
            }
            // ÖNEMLİ: pencere odaklanabilir (focusable) olursa adres çubuğundan
            // odağı ve klavyeyi çalar; kullanıcı yazmaya devam edemez. Bu yüzden
            // odaklanamaz pencere kullanılır ve klavye açık kalır.
            list.isFocusable = false
            list.itemsCanFocus = false
            list.isClickable = true
            val window = PopupWindow(list, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, false).apply {
                isOutsideTouchable = true
                isFocusable = false
                inputMethodMode = PopupWindow.INPUT_METHOD_NEEDED
                setBackgroundDrawable(ColorDrawable(Color.WHITE))
                elevation = 8f
            }
            window.setOnDismissListener {
                suggestionsWindow = null
                suggestionsAdapter = null
                suggestionUrls.clear()
            }
            suggestionsAdapter = adapter
            suggestionsWindow = window
        }
        suggestionsAdapter?.clear()
        suggestionsAdapter?.addAll(items)
        suggestionsAdapter?.notifyDataSetChanged()
        suggestionsWindow?.setBackgroundDrawable(ColorDrawable(theme.toolbarBg))
        // Pencere ekranı kaplamasın: en çok ekranın yarısı kadar yükseklik.
        val density = resources.displayMetrics.density
        val rowHeight = (46 * density).toInt()
        val maxRows = ((resources.displayMetrics.heightPixels * 0.5f) / rowHeight).toInt()
            .coerceIn(3, 8)
        suggestionsWindow?.height =
            minOf(items.size, maxRows) * rowHeight + (16 * density).toInt()
        try {
            suggestionsWindow?.showAsDropDown(omnibox, -8, 6)
        } catch (e: Exception) {
            Log.d(TAG, "öneri penceresi gösterilemedi: ${e.message}")
        }
    }

    private fun hideSuggestions() {
        try {
            suggestionsWindow?.dismiss()
        } catch (e: Exception) { /* yok say */ }
        suggestionsWindow = null
        suggestionsAdapter = null
        suggestionUrls.clear()
    }

    // ------------------------------------------------------------------ sekmeler

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(incognito: Boolean): WebView {
        val view = WebView(this)
        view.settings.apply {
            javaScriptEnabled = prefs.javaScriptEnabled
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            mediaPlaybackRequiresUserGesture = !prefs.mediaAutoPlay
            loadsImagesAutomatically = prefs.imagesEnabled
            blockNetworkImage = !prefs.imagesEnabled
            setGeolocationEnabled(true)
            @Suppress("DEPRECATION")
            setSaveFormData(true)
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            allowContentAccess = true
            textZoom = 100
            userAgentString = buildUserAgent(false)
        }
        view.setBackgroundColor(if (incognito) Color.parseColor("#FF3C4043") else theme.pageBg)
        view.isScrollbarFadingEnabled = true
        @Suppress("DEPRECATION")
        WebView.setWebContentsDebuggingEnabled(true)
        return view
    }

    fun buildUserAgent(desktop: Boolean): String {
        if (desktop) return "$DESKTOP_UA Anka/${AnkaInfo.versionName(this)}"
        val base = try {
            WebSettings.getDefaultUserAgent(this)
        } catch (e: Exception) {
            DESKTOP_UA
        }
        return "$base Anka/${AnkaInfo.versionName(this)}"
    }

    fun openTab(url: String, foreground: Boolean, incognito: Boolean = false): String {
        // Adres biçimlendirilmeden yüklenirse "example.com" gibi girdiler
        // WebView hatasına düşer; burada güvence altına alınır.
        val target = if (Urls.isInternal(url)) url else Urls.normalize(url)
        val webView = createWebView(incognito)
        val id = "tab-${++counter}"
        val tab = BrowserTab(id, incognito, webView)
        tab.displayUrl = Urls.toInternalDisplay(target) ?: target
        webView.addJavascriptInterface(ExtensionApiBridge(extensions.runtime, webView, "", false),
            "AnkaExtPage")
        val bridge = AnkaJsBridge(this, this, prefs, store, extensions, blocker)
        bridge.setWebView(webView)
        webView.addJavascriptInterface(bridge, "AnkaInternal")
        bridges[id] = bridge
        webView.webViewClient = AnkaWebViewClient(this, tab)
        webView.webChromeClient = AnkaWebChromeClient(this, tab)
        webView.setDownloadListener { downloadUrl, userAgent, contentDisposition, mimeType, _ ->
            startDownload(downloadUrl, userAgent, contentDisposition, mimeType)
        }
        webView.setOnLongClickListener { handleLongPress(tab) }
        webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            if (scrollY > 0 && progressBar.visibility == View.VISIBLE) {
                progressBar.visibility = View.GONE
            }
        }

        tabs.add(tab)
        webContainer.addView(webView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        if (foreground) {
            selectTab(id)
        } else {
            webView.visibility = View.GONE
        }
        loadUrlInTab(tab, target)
        updateToolbarState()
        SyncBus.notifyTabs()
        extensions.runtime.notifyTabsChanged()
        return id
    }

    fun selectTab(id: String) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        activeId = tab.id
        for (other in tabs) {
            other.webView.visibility = if (other.id == id) View.VISIBLE else View.GONE
        }
        omnibox.setText(Urls.forDisplay(tab.displayUrl))
        extensions.runtime.setActiveWebView(tab.webView)
        updateToolbarState()
        updateNavigationState()
        incognitoIndicator.visibility = if (tab.incognito) View.VISIBLE else View.GONE
    }

    override fun closeTab(id: String) {
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return
        val tab = tabs.removeAt(index)
        bridges.remove(id)
        try {
            webContainer.removeView(tab.webView)
            tab.webView.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "sekme kapatılamadı: ${e.message}")
        }
        if (tabs.isEmpty()) {
            openTab(prefs.homepage, foreground = true)
        } else if (activeId == id) {
            val next = tabs[minOf(index, tabs.size - 1)]
            selectTab(next.id)
        } else {
            updateToolbarState()
        }
        SyncBus.notifyTabs()
        extensions.runtime.notifyTabsChanged()
    }

    fun closeTabByWebView(view: WebView?) {
        if (view == null) return
        tabs.firstOrNull { it.webView === view }?.let { closeTab(it.id) }
    }

    fun activeTab(): BrowserTab? = tabs.firstOrNull { it.id == activeId } ?: tabs.firstOrNull()

    fun loadUrlInTab(tab: BrowserTab, url: String, displayOverride: String? = null) {
        val resolved = Urls.resolveInternal(url) ?: url
        tab.url = resolved
        tab.displayUrl = displayOverride ?: Urls.toInternalDisplay(resolved) ?: resolved
        if (tab.id == activeId) {
            omnibox.setText(Urls.forDisplay(tab.displayUrl))
        }
        try {
            if (resolved.startsWith("http://") || resolved.startsWith("https://")) {
                val headers = HashMap<String, String>()
                if (prefs.doNotTrack) headers["DNT"] = "1"
                tab.webView.loadUrl(resolved, headers)
            } else {
                tab.webView.loadUrl(resolved)
            }
        } catch (e: Exception) {
            Log.w(TAG, "yükleme hatası ($resolved): ${e.message}")
        }
    }

    // ------------------------------------------------------------ WebView olayları

    fun onTabStarted(tab: BrowserTab) {
        if (tab.id == activeId) {
            progressBar.visibility = View.VISIBLE
            progressBar.progress = 5
            omniboxAction.setImageResource(R.drawable.ic_close)
        }
        updateToolbarState()
    }

    fun onTabFinished(tab: BrowserTab) {
        if (tab.id == activeId) {
            progressBar.visibility = View.GONE
            omniboxAction.setImageResource(R.drawable.ic_refresh)
        }
        updateToolbarState()
        updateNavigationState()
    }

    fun onTabProgress(tab: BrowserTab, value: Int) {
        if (tab.id != activeId) return
        progressBar.visibility = if (value >= 100) View.GONE else View.VISIBLE
        progressBar.progress = value
        if (value >= 100) omniboxAction.setImageResource(R.drawable.ic_refresh)
    }

    fun onRequestBlocked(url: String, pageUrl: String) {
        val now = System.currentTimeMillis()
        if (now - lastBlockedUpdate > 1200) {
            lastBlockedUpdate = now
            mainHandler.post { updateShieldIndicators() }
        }
    }

    private fun updateShieldIndicators() {
        val tab = activeTab() ?: return
        if (Urls.isInternal(tab.url)) {
            securityIcon.setImageResource(R.drawable.ic_globe)
            return
        }
        val blocked = blocker.statsJson().optLong("blocked", 0)
        securityIcon.setImageResource(
            if (prefs.adblockEnabled && blocked > 0) R.drawable.ic_shield else R.drawable.ic_lock)
        securityIcon.alpha = if (Urls.isHttps(tab.url)) 0.9f else 0.5f
    }

    fun updateToolbarState() {
        val tab = activeTab() ?: return
        if (!omnibox.hasFocus()) {
            val text = Urls.forDisplay(tab.displayUrl)
            if (omnibox.text.toString() != text) omnibox.setText(text)
        }
        tabsBadge.text = tabs.size.toString()
        if (tab.title.isNotBlank() && !Urls.isInternal(tab.url)) {
            // Başlık sekme değiştiricide gösterilir
        }
        updateNavigationState()
        securityIcon.setImageResource(
            if (Urls.isHttps(tab.url)) R.drawable.ic_lock else R.drawable.ic_globe)
    }

    fun updateNavigationState() {
        val tab = activeTab() ?: return
        btnBack.isEnabled = tab.webView.canGoBack()
        btnBack.alpha = if (btnBack.isEnabled) 1f else 0.35f
        btnForward.isEnabled = tab.webView.canGoForward()
        btnForward.alpha = if (btnForward.isEnabled) 1f else 0.35f
        if (!omnibox.hasFocus()) {
            val text = Urls.forDisplay(tab.displayUrl)
            if (omnibox.text.toString() != text) omnibox.setText(text)
        }
    }

    fun internalPageTitle(url: String): String {
        val display = Urls.toInternalDisplay(url) ?: return ""
        return when (display) {
            Urls.SETTINGS -> getString(R.string.settings)
            Urls.EXTENSIONS -> getString(R.string.extensions)
            Urls.HISTORY -> getString(R.string.history)
            Urls.BOOKMARKS -> getString(R.string.bookmarks)
            Urls.DOWNLOADS -> getString(R.string.downloads)
            Urls.SHIELD -> getString(R.string.shield)
            Urls.ABOUT -> getString(R.string.about)
            else -> getString(R.string.new_tab)
        }
    }

    fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    fun openExternal(url: String) {
        try {
            val intent = when {
                url.startsWith("intent:") -> Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                else -> Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }
            startActivity(intent)
        } catch (e: Exception) {
            showToast("Bu bağlantı açılamadı")
        }
    }

    fun showSslWarning(tab: BrowserTab, error: SslError, handler: SslErrorHandler) {
        AlertDialog.Builder(this)
            .setTitle(R.string.certificate_warning)
            .setMessage(getString(R.string.certificate_warning_message) + "\n\n" + error.url)
            .setPositiveButton(R.string.continue_anyway) { _, _ -> handler.proceed() }
            .setNegativeButton(R.string.cancel) { _, _ -> handler.cancel() }
            .setOnCancelListener { handler.cancel() }
            .show()
    }

    fun showLoadError(tab: BrowserTab, url: String, code: Int, description: String) {
        val html = """
            <!doctype html><html lang="tr"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
              body { font-family: -apple-system, 'Roboto', sans-serif; background:{{BG}};
                     color:{{FG}}; display:flex; align-items:center; justify-content:center;
                     height:100vh; margin:0; text-align:center; padding:24px; }
              .box { max-width:420px; }
              h1 { font-size:20px; margin:0 0 8px; }
              p { color:{{DIM}}; font-size:14px; word-break:break-all; }
              button { margin-top:16px; padding:10px 20px; border:0; border-radius:20px;
                       background:{{ACCENT}}; color:#fff; font-size:14px; }
              code { background:rgba(128,128,128,.15); padding:2px 6px; border-radius:4px; }
            </style></head><body><div class="box">
              <h1>${getString(R.string.page_not_found)}</h1>
              <p>${description.ifBlank { "ERR_$code" }}</p>
              <p><code>${url.replace("<", "&lt;")}</code></p>
              <button onclick="AnkaInternal && AnkaInternal.openUrl('${url.replace("'", "\\'")}')">
                ${getString(R.string.retry)}</button>
            </div></body></html>
        """.trimIndent()
            .replace("{{BG}}", if (theme.isDark) "#202124" else "#FFFFFF")
            .replace("{{FG}}", if (theme.isDark) "#E8EAED" else "#202124")
            .replace("{{DIM}}", if (theme.isDark) "#9AA0A6" else "#5F6368")
            .replace("{{ACCENT}}", String.format("#%06X", theme.accent and 0xFFFFFF))
        tab.url = url
        tab.displayUrl = url
        tab.webView.loadDataWithBaseURL(url, html, "text/html", "utf-8", null)
        updateToolbarState()
    }

    fun handleRendererCrash(tab: BrowserTab) {
        showToast("Sayfa işlemi çöktü, sekme yenileniyor")
        val url = tab.url
        val index = tabs.indexOf(tab)
        if (index >= 0) {
            closeTab(tab.id)
            openTab(if (url.isBlank()) prefs.homepage else url, foreground = true, incognito = tab.incognito)
        }
    }

    // ------------------------------------------------------------- uzun basma menüsü

    private fun handleLongPress(tab: BrowserTab): Boolean {
        val result = tab.webView.hitTestResult ?: return false
        val url = result.extra ?: return false
        when (result.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE,
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                showLinkMenu(url)
                return true
            }
            WebView.HitTestResult.IMAGE_TYPE -> {
                showImageMenu(url)
                return true
            }
        }
        return false
    }

    private fun showLinkMenu(url: String) {
        val options = arrayOf(
            getString(R.string.open_in_new_tab),
            getString(R.string.copy_link_address),
            getString(R.string.download_link),
            getString(R.string.share))
        AlertDialog.Builder(this)
            .setTitle(Urls.forDisplay(url))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openTab(url, foreground = true)
                    1 -> copyToClipboard(url)
                    2 -> startDownload(url, buildUserAgent(false), "", "application/octet-stream")
                    3 -> shareText(url)
                }
            }
            .show()
    }

    private fun showImageMenu(url: String) {
        val options = arrayOf(
            getString(R.string.download_link),
            getString(R.string.open_in_new_tab),
            getString(R.string.copy_link_address))
        AlertDialog.Builder(this).setItems(options) { _, which ->
            when (which) {
                0 -> startDownload(url, buildUserAgent(false), "", "image/*")
                1 -> openTab(url, foreground = true)
                2 -> copyToClipboard(url)
            }
        }.show()
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("ANKA", text))
        showToast("Kopyalandı")
    }

    private fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }

    // ------------------------------------------------------------------ ana menü

    /**
     * Ana menü — sistem listesi yerine gerçek bir alt sayfa (bottom sheet):
     * simgeli, gruplanmış, kaydırılabilir satırlar.
     */
    private fun showMainMenu(anchor: View) {
        val tab = activeTab() ?: return
        val sheet = LayoutInflater.from(this).inflate(R.layout.menu_sheet, null, false)
        val dialog = android.app.Dialog(this).apply {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            setContentView(sheet)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            window?.setGravity(android.view.Gravity.BOTTOM)
            window?.attributes = (window?.attributes ?: WindowManager.LayoutParams()).apply {
                dimAmount = 0.45f
                flags = flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            }
            setCanceledOnTouchOutside(true)
        }
        val list = sheet.findViewById<LinearLayout>(R.id.menu_sheet_list)
        val title = sheet.findViewById<TextView>(R.id.menu_sheet_title)
        val sub = sheet.findViewById<TextView>(R.id.menu_sheet_sub)
        val scroller = sheet.findViewById<ScrollView>(R.id.menu_sheet_scroll)
        title.text = tab.title.ifBlank {
            Urls.forDisplay(tab.displayUrl).ifBlank { getString(R.string.app_name) }
        }
        sub.text = Urls.forDisplay(tab.displayUrl).ifBlank { getString(R.string.new_tab) }

        // Renkler sabit kaynak değil, etkin temadan gelir; koyu temada
        // okunmayan (koyu üstüne koyu) satırların önüne geçilir.
        val density = resources.displayMetrics.density
        val corner = 20f * density
        sheet.background = GradientDrawable().apply {
            cornerRadii = floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f)
            setColor(theme.toolbarBg)
        }
        sheet.findViewById<View>(R.id.menu_sheet_handle).setBackgroundColor(theme.border)
        title.setTextColor(theme.textPrimary)
        sub.setTextColor(theme.textSecondary)
        // Menü uzun; ekran yüksekliğinin en fazla %66'sını kaplasın.
        scroller.layoutParams = scroller.layoutParams.apply {
            height = minOf((resources.displayMetrics.heightPixels * 0.66f).toInt(),
                (560 * density).toInt())
        }

        val blocked = blocker.statsJson().optLong("blocked", 0)
        val rows = listOf(
            MenuEntry("Yeni sekme", R.drawable.ic_add) { openTab(Urls.NEW_TAB, foreground = true) },
            MenuEntry("Yeni gizli sekme", R.drawable.ic_incognito) {
                openTab(Urls.NEW_TAB, foreground = true, incognito = true)
            },
            MenuEntry(if (store.isBookmarked(tab.url)) "Yer iminden çıkar" else "Yer imlerine ekle",
                R.drawable.ic_star) { addBookmarkForCurrent(tab) },
            MenuEntry("Sayfayı paylaş", R.drawable.ic_share) { shareText(tab.displayUrl) },
            MenuEntry("Bağlantıyı kopyala", R.drawable.ic_copy) { copyToClipboard(tab.displayUrl) },
            null,
            MenuEntry("ANKA Kalkanı", R.drawable.ic_shield,
                sub = if (blocked > 0) "$blocked istek engellendi" else "Reklam ve izleyici engelleme"
            ) { openTab(Urls.SHIELD, foreground = true) },
            MenuEntry("Uzantılar", R.drawable.ic_extension,
                sub = "${extensions.all().size} kurulu uzantı") {
                openTab(Urls.EXTENSIONS, foreground = true)
            },
            MenuEntry("Geçmiş", R.drawable.ic_history) { openTab(Urls.HISTORY, foreground = true) },
            MenuEntry("Yer imleri", R.drawable.ic_star_border) {
                openTab(Urls.BOOKMARKS, foreground = true)
            },
            MenuEntry("İndirilenler", R.drawable.ic_download) { openTab(Urls.DOWNLOADS, foreground = true) },
            null,
            MenuEntry(getString(R.string.find_in_page), R.drawable.ic_find) { showFindBar() },
            MenuEntry("Masaüstü sitesi", R.drawable.ic_desktop,
                value = if (tab.desktopMode) "Açık" else "Kapalı") { toggleDesktopMode(tab) },
            MenuEntry("Yazı boyutu", R.drawable.ic_text_size, value = "%${tab.textZoom}") {
                cycleTextZoom(tab)
            },
            MenuEntry("Sayfayı yenile", R.drawable.ic_refresh) { tab.webView.reload() },
            null,
            MenuEntry("Ayarlar", R.drawable.ic_settings) { openTab(Urls.SETTINGS, foreground = true) },
            MenuEntry("Hakkında", R.drawable.ic_info) { openTab(Urls.ABOUT, foreground = true) },
            MenuEntry("Sekmeyi kapat", R.drawable.ic_close) { closeTab(tab.id) }
        )

        for (entry in rows) {
            if (entry == null) {
                list.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (0.5f * resources.displayMetrics.density).toInt())
                    setBackgroundColor(theme.border)
                })
                continue
            }
            val row = LayoutInflater.from(this).inflate(R.layout.item_menu_row, list, false)
            val icon = row.findViewById<ImageView>(R.id.menu_row_icon)
            icon.setImageResource(entry.icon)
            icon.setColorFilter(if (entry.icon == R.drawable.ic_shield) theme.accent else theme.textSecondary)
            row.findViewById<TextView>(R.id.menu_row_title).apply {
                text = entry.title
                setTextColor(theme.textPrimary)
            }
            val rowSub = row.findViewById<TextView>(R.id.menu_row_sub)
            if (entry.sub != null) {
                rowSub.text = entry.sub
                rowSub.setTextColor(theme.textSecondary)
                rowSub.visibility = View.VISIBLE
            }
            val value = row.findViewById<TextView>(R.id.menu_row_value)
            if (entry.value != null) {
                value.text = entry.value
                value.setTextColor(theme.textSecondary)
                value.visibility = View.VISIBLE
            }
            row.setOnClickListener {
                dialog.dismiss()
                entry.action()
            }
            list.addView(row)
        }
        dialog.show()
    }

    /** Ana menü satırı. */
    private data class MenuEntry(
        val title: String,
        val icon: Int,
        val sub: String? = null,
        val value: String? = null,
        val action: () -> Unit
    )

    private fun addBookmarkForCurrent(tab: BrowserTab) {
        if (store.isBookmarked(tab.displayUrl)) {
            store.removeBookmark(tab.displayUrl)
            showToast("Yer imlerinden çıkarıldı")
        } else {
            val title = tab.title.ifBlank { Urls.forDisplay(tab.displayUrl) }
            store.addBookmark(title, tab.displayUrl)
            showToast("Yer imlerine eklendi")
        }
        SyncBus.notifyBookmarks()
    }

    private fun toggleDesktopMode(tab: BrowserTab) {
        tab.desktopMode = !tab.desktopMode
        tab.webView.settings.userAgentString = buildUserAgent(tab.desktopMode)
        tab.webView.settings.useWideViewPort = true
        tab.webView.settings.loadWithOverviewMode = !tab.desktopMode
        tab.webView.reload()
        showToast(if (tab.desktopMode) "Masaüstü sitesi açık" else "Masaüstü sitesi kapalı")
    }

    private fun cycleTextZoom(tab: BrowserTab) {
        tab.textZoom = when {
            tab.textZoom < 100 -> 100
            tab.textZoom < 125 -> 125
            tab.textZoom < 150 -> 150
            else -> 85
        }
        tab.webView.settings.textZoom = tab.textZoom
    }

    private fun showSiteInfo() {
        val tab = activeTab() ?: return
        val host = Urls.host(tab.displayUrl)
        val shield = blocker.statsJson()
        val message = buildString {
            append("Adres: ").append(tab.displayUrl).append("\n\n")
            append("Bağlantı: ").append(if (Urls.isHttps(tab.displayUrl)) "Güvenli (HTTPS)"
                else "Güvenli değil").append("\n")
            append("Kalkan: ").append(if (prefs.adblockEnabled) "etkin" else "kapalı")
            append(" · engellenen: ").append(shield.optLong("blocked")).append("\n")
            append("Motor: ").append(shield.optString("backend")).append("\n")
            append("Kural: ").append(shield.optInt("networkRules")).append(" ağ / ")
            append(shield.optInt("cosmeticDomains")).append(" alan kozmetik\n")
            append("Uzantı: ").append(extensions.enabled().size).append(" etkin\n")
            if (host.isNotEmpty()) {
                val blocked = prefs.adblockAllowlist.split(',').map { it.trim() }
                append("Bu site: ").append(if (blocked.contains(host)) "kalkandan muaf" else "kalkan korumalı")
            }
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.site_info)
            .setMessage(message)
            .setPositiveButton(R.string.close, null)
            .setNeutralButton(if (host.isNotEmpty() && blocker.allowlist().contains(host))
                "Kalkanı bu sitede aç" else "Kalkanı bu sitede kapat") { _, _ ->
                if (host.isNotEmpty()) {
                    if (blocker.allowlist().contains(host)) blocker.removeAllowlistEntry(host)
                    else blocker.addAllowlistEntry(host)
                    activeTab()?.webView?.reload()
                }
            }
            .show()
    }

    // ------------------------------------------------------------- sekme değiştirici

    private fun wireTabSwitcher() {
        tabSwitcherView.findViewById<View>(R.id.btn_new_tab).setOnClickListener {
            openTab(Urls.NEW_TAB, foreground = true)
            toggleTabSwitcher()
        }
        tabSwitcherView.findViewById<View>(R.id.btn_new_incognito).setOnClickListener {
            openTab(Urls.NEW_TAB, foreground = true, incognito = true)
            toggleTabSwitcher()
        }
        tabSwitcherView.findViewById<View>(R.id.btn_close_switcher).setOnClickListener {
            toggleTabSwitcher()
        }
        tabSwitcherView.findViewById<View>(R.id.tab_switcher_title).setOnClickListener {
            showTabSwitcherMenu()
        }
    }

    private fun showTabSwitcherMenu() {
        val options = arrayOf("Tümünü kapat", "Diğer sekmeleri kapat", "Gizli sekmeleri kapat")
        AlertDialog.Builder(this).setItems(options) { _, which ->
            when (which) {
                0 -> tabs.map { it.id }.forEach { closeTab(it) }
                1 -> tabs.filter { it.id != activeId }.map { it.id }.forEach { closeTab(it) }
                2 -> tabs.filter { it.incognito }.map { it.id }.forEach { closeTab(it) }
            }
            rebuildTabSwitcher()
        }.show()
    }

    private fun toggleTabSwitcher() {
        if (tabSwitcherView.visibility == View.VISIBLE) {
            tabSwitcherView.visibility = View.GONE
        } else {
            rebuildTabSwitcher()
            tabSwitcherView.visibility = View.VISIBLE
        }
    }

    private fun rebuildTabSwitcher() {
        tabList.removeAllViews()
        tabSwitcherCount.text = "${tabs.size} sekme açık" +
            if (tabs.any { it.incognito }) " · ${tabs.count { it.incognito }} gizli" else ""
        for (tab in tabs) {
            val item = LayoutInflater.from(this).inflate(R.layout.tab_item, tabList, false)
            val title = item.findViewById<TextView>(R.id.tab_item_title)
            val urlView = item.findViewById<TextView>(R.id.tab_item_url)
            val favicon = item.findViewById<ImageView>(R.id.tab_item_favicon)
            val letter = item.findViewById<TextView>(R.id.tab_item_letter)
            val close = item.findViewById<ImageButton>(R.id.tab_item_close)
            val container = item as LinearLayout
            container.background = getDrawable(R.drawable.bg_card)
            container.alpha = if (tab.id == activeId) 1f else 0.85f
            title.text = tab.title.ifBlank {
                if (tab.url.isBlank()) "Yeni sekme" else Urls.forDisplay(tab.displayUrl)
            }
            urlView.text = Urls.forDisplay(tab.displayUrl)
            if (tab.incognito) {
                favicon.setImageResource(R.drawable.ic_incognito)
                favicon.setColorFilter(theme.textSecondary)
                letter.visibility = View.GONE
                title.setTextColor(theme.textSecondary)
            } else if (tab.faviconPath != null) {
                favicon.setImageDrawable(getDrawable(R.drawable.ic_globe))
                favicon.setColorFilter(theme.textSecondary)
                letter.visibility = View.GONE
            } else {
                favicon.visibility = View.GONE
                letter.visibility = View.VISIBLE
                val host = Urls.host(tab.displayUrl)
                letter.text = host.take(1).uppercase(Locale.getDefault()).ifEmpty { "A" }
                letter.background = getDrawable(R.drawable.bg_tab_badge)
                letter.background.setTint(colorForString(host))
            }
            title.setTextColor(theme.textPrimary)
            urlView.setTextColor(theme.textSecondary)
            item.setOnClickListener {
                selectTab(tab.id)
                tabSwitcherView.visibility = View.GONE
            }
            close.setOnClickListener {
                closeTab(tab.id)
                if (tabs.isEmpty()) tabSwitcherView.visibility = View.GONE else rebuildTabSwitcher()
            }
            tabList.addView(item)
        }
    }

    private fun colorForString(value: String): Int {
        val palette = intArrayOf(
            Color.parseColor("#FF4285F4"), Color.parseColor("#FFEA4335"),
            Color.parseColor("#FFFBBC04"), Color.parseColor("#FF34A853"),
            Color.parseColor("#FF9C27B0"), Color.parseColor("#FF00ACC1"),
            Color.parseColor("#FFFF6D00"))
        if (value.isEmpty()) return palette[0]
        return palette[Math.abs(value.hashCode()) % palette.size]
    }

    // ---------------------------------------------------------------- sayfada bul

    private fun wireFindBar() {
        findBarView.findViewById<View>(R.id.btn_find_close).setOnClickListener {
            closeFindBar()
        }
        findBarView.findViewById<View>(R.id.btn_find_next).setOnClickListener {
            activeTab()?.webView?.findNext(true)
        }
        findBarView.findViewById<View>(R.id.btn_find_prev).setOnClickListener {
            activeTab()?.webView?.findNext(false)
        }
        findInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString() ?: return
                val tab = activeTab() ?: return
                tab.lastFindQuery = query
                if (query.isEmpty()) {
                    tab.webView.clearMatches()
                    findResult.text = ""
                } else {
                    tab.webView.findAllAsync(query)
                }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        findInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                activeTab()?.webView?.findNext(true)
                true
            } else false
        }
    }

    private fun showFindBar() {
        val tab = activeTab() ?: return
        findBarView.visibility = View.VISIBLE
        tab.webView.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            tab.findResult = activeMatchOrdinal to numberOfMatches
            findResult.text = if (numberOfMatches == 0) "0/0" else "$activeMatchOrdinal/$numberOfMatches"
        }
        findInput.requestFocus()
        if (tab.lastFindQuery.isNotEmpty()) {
            findInput.setText(tab.lastFindQuery)
            tab.webView.findAllAsync(tab.lastFindQuery)
        }
    }

    private fun closeFindBar() {
        findBarView.visibility = View.GONE
        activeTab()?.webView?.clearMatches()
        hideKeyboard()
    }

    // ----------------------------------------------------------------- indirmeler

    private fun registerDownloadReceiver() {
        downloadReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
                val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
                if (id < 0) return
                val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                var status = "completed"
                try {
                    manager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val state = cursor.getInt(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                            status = if (state == DownloadManager.STATUS_SUCCESSFUL) "completed" else "failed"
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "indirme sorgulanamadı: ${e.message}")
                }
                store.updateDownload(id, status)
                showToast(if (status == "completed") "İndirme tamamlandı" else "İndirme başarısız")
            }
        }
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(downloadReceiver, filter)
        }
    }

    fun startDownload(url: String, userAgent: String, contentDisposition: String, mimeType: String) {
        if (!url.startsWith("http") && !url.startsWith("blob") && !url.startsWith("data:")) {
            showToast("Bu bağlantı indirilemiyor")
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED) {
            pendingDownload = Triple(url, userAgent, mimeType)
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
                REQ_PERM_STORAGE)
            return
        }
        enqueueDownload(url, userAgent, contentDisposition, mimeType)
    }

    private fun enqueueDownload(url: String, userAgent: String, contentDisposition: String,
                                mimeType: String) {
        try {
            val fileName = guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType.ifEmpty { "application/octet-stream" })
                addRequestHeader("User-Agent", userAgent)
                setTitle(fileName)
                setDescription(getString(R.string.app_full_name))
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(false)
                val path = "${prefs.downloadPath.removePrefix("/")}/$fileName"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, path)
                } else {
                    @Suppress("DEPRECATION")
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, path)
                }
            }
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = manager.enqueue(request)
            store.addDownload(id, fileName, url, "${prefs.downloadPath}/$fileName", mimeType)
            showToast(getString(R.string.download_started))
        } catch (e: Exception) {
            Log.w(TAG, "indirme başlatılamadı: ${e.message}")
            showToast(getString(R.string.download_failed) + ": ${e.message}")
        }
    }

    private fun guessFileName(url: String, contentDisposition: String, mimeType: String): String {
        val fromDisposition = Regex("filename\\*?=(?:UTF-8''|\")?([^\";]+)")
            .find(contentDisposition)?.groupValues?.get(1)
        if (!fromDisposition.isNullOrBlank()) return fromDisposition.trim('"')
        val last = Uri.parse(url).lastPathSegment
        if (!last.isNullOrBlank()) return last
        val ext = when {
            mimeType.contains("image") -> "jpg"
            mimeType.contains("pdf") -> "pdf"
            mimeType.contains("zip") -> "zip"
            else -> "bin"
        }
        return "anka-indirme-${System.currentTimeMillis()}.$ext"
    }

    // ------------------------------------------------------------------- izinler

    fun startFileChooser(callback: ValueCallback<Array<Uri>>?,
                         params: WebChromeClient.FileChooserParams?): Boolean {
        fileChooserCallback?.onReceiveValue(null)
        fileChooserCallback = callback
        return try {
            val intent = params?.createIntent()
                ?: Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*" }
            startActivityForResult(intent, REQ_FILE_CHOOSER)
            true
        } catch (e: Exception) {
            fileChooserCallback = null
            showToast("Dosya seçici açılamadı")
            false
        }
    }

    fun grantWebPermission(request: PermissionRequest) {
        val needed = ArrayList<String>()
        if (request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
            needed.add(android.Manifest.permission.CAMERA)
        }
        if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
            needed.add(android.Manifest.permission.RECORD_AUDIO)
        }
        val missing = needed.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            request.grant(request.resources)
        } else {
            pendingWebPermission = request
            requestPermissions(missing.toTypedArray(), REQ_PERM_MEDIA)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        when (requestCode) {
            REQ_PERM_STORAGE -> {
                val download = pendingDownload
                pendingDownload = null
                if (granted && download != null) {
                    enqueueDownload(download.first, download.second, "", download.third)
                } else {
                    showToast(getString(R.string.permission_storage))
                }
            }
            REQ_PERM_MEDIA -> {
                val request = pendingWebPermission
                pendingWebPermission = null
                if (request == null) return
                if (granted) request.grant(request.resources) else request.deny()
            }
        }
    }

    // ------------------------------------------------------------------ tam ekran

    fun enterFullscreen(view: View?, callback: WebChromeClient.CustomViewCallback?) {
        if (view == null) return
        if (fullscreenContainer.childCount > 0) {
            callback?.onCustomViewHidden()
            return
        }
        fullscreenCallback = callback
        fullscreenContainer.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        fullscreenContainer.visibility = View.VISIBLE
        chromeColumn.visibility = View.GONE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
    }

    fun exitFullscreen() {
        if (fullscreenContainer.childCount == 0) return
        fullscreenContainer.removeAllViews()
        fullscreenContainer.visibility = View.GONE
        chromeColumn.visibility = View.VISIBLE
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
    }

    fun openWindowRequest(tab: BrowserTab, resultMsg: Message?): Boolean {
        if (resultMsg == null) return false
        // window.open → yeni sekme; URL WebView tarafından atanır
        val id = openTab("about:blank", foreground = true)
        val newTab = tabs.firstOrNull { it.id == id } ?: return false
        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
        transport.webView = newTab.webView
        resultMsg.sendToTarget()
        return true
    }

    // ------------------------------------------------------------------ yaşam döngüsü

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent, coldStart = false)
    }

    private fun handleIntent(intent: Intent?, coldStart: Boolean) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data?.toString() ?: return
                if (Urls.isInternal(data)) {
                    loadUrlInTab(activeTab() ?: return, data)
                } else {
                    if (coldStart) loadUrlInTab(activeTab() ?: return, data)
                    else openTab(data, foreground = true)
                }
            }
            Intent.ACTION_WEB_SEARCH -> {
                val query = intent.getStringExtra(android.app.SearchManager.QUERY) ?: return
                openSearch(query)
            }
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                val url = Regex("https?://\\S+").find(text)?.value
                if (url != null) {
                    if (coldStart) loadUrlInTab(activeTab() ?: return, url)
                    else openTab(url, foreground = true)
                } else {
                    openSearch(text)
                }
            }
            Intent.ACTION_MAIN -> {
                // soğuk başlangıçta ana sayfa zaten açıldı
            }
        }
    }

    private fun openSearch(query: String) {
        val url = Urls.buildSearchUrl(query, prefs.searchEngine)
        if (::prefs.isInitialized && tabs.isNotEmpty()) openTab(url, foreground = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        saveSession()
    }

    override fun onPause() {
        super.onPause()
        blocker.persistCounters()
        saveSession()
    }

    override fun onDestroy() {
        super.onDestroy()
        saveSession()
        blocker.persistCounters()
        downloadReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (e: Exception) { /* yok say */ }
        }
        extensions.runtime.stopAll()
        if (InternalHostHolder.impl === this) InternalHostHolder.impl = null
        if (BrowserHost.impl === this) BrowserHost.impl = null
        if (isFinishing) {
            tabs.forEach { runCatching { it.webView.destroy() } }
            tabs.clear()
        }
    }

    override fun onBackPressed() {
        when {
            fullscreenContainer.visibility == View.VISIBLE -> exitFullscreen()
            tabSwitcherView.visibility == View.VISIBLE -> toggleTabSwitcher()
            findBarView.visibility == View.VISIBLE -> closeFindBar()
            else -> {
                val tab = activeTab()
                if (tab != null && tab.webView.canGoBack()) {
                    tab.webView.goBack()
                } else if (tab != null) {
                    val initial = Urls.resolveInternal(prefs.homepage) ?: prefs.homepage
                    if (tab.url != initial && tab.url != prefs.homepage) {
                        loadUrlInTab(tab, prefs.homepage)
                    } else if (tabs.size > 1) {
                        closeTab(tab.id)
                    } else {
                        finish()
                    }
                } else {
                    finish()
                }
            }
        }
    }

    private fun saveSession() {
        if (!prefs.restoreTabs || tabs.isEmpty()) return
        val array = JSONArray()
        for (tab in tabs) {
            if (tab.incognito) continue
            if (tab.url.isBlank() || tab.url == "about:blank") continue
            array.put(JSONObject().apply {
                put("url", tab.displayUrl.ifEmpty { tab.url })
                put("title", tab.title)
            })
        }
        if (activeTab() != null) {
            array.put(JSONObject().put("active", activeId))
        }
        store.saveSession(array)
    }

    private fun restoreSessionIfAny(): Boolean {
        if (!prefs.restoreTabs) return false
        val array = store.loadSession()
        if (array.length() == 0) return false
        var activeToSelect = ""
        var restored = 0
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.has("active")) {
                activeToSelect = obj.optString("active")
                continue
            }
            val url = obj.optString("url")
            if (url.isBlank()) continue
            val id = openTab(url, foreground = restored == 0)
            if (restored == 0 && array.length() == 1) activeToSelect = id
            restored++
        }
        if (restored == 0) return false
        if (activeToSelect.isNotEmpty() && tabs.any { it.id == activeToSelect }) {
            selectTab(activeToSelect)
        }
        return true
    }

    // -------------------------------------------------- BrowserHost (uzantı API'si)

    override fun tabsJson(): JSONArray {
        val array = JSONArray()
        tabs.forEachIndexed { index, tab ->
            array.put(tab.toJson().apply {
                put("active", tab.id == activeId)
                put("index", index)
                put("windowId", 1)
                put("status", if (tab.isLoading) "loading" else "complete")
            })
        }
        return array
    }

    override fun currentTabJson(): JSONObject =
        activeTab()?.toJson()?.apply {
            put("active", true)
            put("windowId", 1)
        } ?: JSONObject()

    override fun currentTabId(): String = activeId

    override fun updateTab(id: String, url: String?) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        if (url != null && url.isNotEmpty()) {
            loadUrlInTab(tab, url)
        }
    }

    override fun reloadTab(id: String) {
        tabs.firstOrNull { it.id == id }?.webView?.reload()
    }

    override fun webViewForTab(id: String): WebView? = tabs.firstOrNull { it.id == id }?.webView

    override fun createTab(url: String, foreground: Boolean): String = openTab(url, foreground)

    override fun evaluateInTab(id: String, script: String) {
        val view = webViewForTab(id) ?: return
        mainHandler.post { view.evaluateJavascript(script, null) }
    }

    override fun openExtensionPopup(extId: String) = showExtensionPopup(extId)

    override fun openUrl(url: String) {
        openTab(url, foreground = true)
    }

    override fun notifyTabsChanged() {
        extensions.runtime.notifyTabsChanged()
        SyncBus.notifyTabs()
    }

    // ------------------------------------------------ InternalHost (iç sayfalar)

    override fun openUrlInNewTab(url: String) {
        // Düz metin ("kedi videoları") adres sanılmaz; arama motoruna gider.
        val target = when {
            Urls.isInternal(url) -> url
            url.startsWith("http://") || url.startsWith("https://") || url.contains("://") ->
                Urls.normalize(url)
            else -> Urls.fromUserInput(url, prefs.searchEngine)
        }
        openTab(target, foreground = true)
    }

    override fun navigateCurrentTab(url: String) {
        val tab = activeTab() ?: return
        val target = if (url.startsWith("anka://") || url.contains("://")) url
        else Urls.fromUserInput(url, prefs.searchEngine)
        loadUrlInTab(tab, target)
    }

    override fun refreshChrome() {
        applyTheme()
        updateToolbarState()
        rebuildTabSwitcherIfVisible()
    }

    private fun rebuildTabSwitcherIfVisible() {
        if (tabSwitcherView.visibility == View.VISIBLE) rebuildTabSwitcher()
    }

    override fun showExtensionPopup(extensionId: String) {
        val ext = extensions.byId(extensionId)
        if (ext == null) {
            showToast("Uzantı bulunamadı")
            return
        }
        val popup = extensions.runtime.popupUrl(ext)
        if (popup == null) {
            showToast("${ext.name} penceresi yok")
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.extension_popup, null, false)
        val dialog = AlertDialog.Builder(this).setView(view).create()
        view.findViewById<TextView>(R.id.ext_popup_title).text = ext.name
        view.findViewById<View>(R.id.ext_popup_close).setOnClickListener { dialog.dismiss() }
        view.findViewById<View>(R.id.ext_popup_options).setOnClickListener {
            dialog.dismiss()
            extensions.runtime.optionsUrl(ext)?.let { openTab(it, foreground = true) }
        }
        val container = view.findViewById<FrameLayout>(R.id.ext_popup_web_container)
        val webView = createWebView(incognito = false)
        webView.settings.javaScriptEnabled = true
        webView.addJavascriptInterface(
            ExtensionApiBridge(extensions.runtime, webView, extensionId, true), "AnkaExtBg")
        webView.addJavascriptInterface(AnkaJsBridge(this, this, prefs, store, extensions, blocker),
            "AnkaInternal")
        // HATA DÜZELTMESİ: eskiden hata kutusu WebView'in kendi içinde
        // aranıyordu (view = WebView), bu yüzden hiç bulunamıyor ve hata
        // durumunda çöküyordu. Kutular popup kökünden bir kez alınır.
        val errorBox = view.findViewById<View>(R.id.ext_popup_error_box)
        val errorText = view.findViewById<TextView>(R.id.ext_popup_error)
        webView.webViewClient = object : android.webkit.WebViewClient() {
            override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest,
                                         error: android.webkit.WebResourceError) {
                errorBox.visibility = View.VISIBLE
                errorText.text = "Pencere yüklenemedi: ${error.description}"
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                if (message.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                    extensions.runtime.recordError(extensionId, "popup: ${message.message()}")
                }
                return true
            }
        }
        container.addView(webView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        webView.loadUrl(popup)
        dialog.setOnDismissListener {
            runCatching {
                container.removeView(webView)
                webView.destroy()
            }
        }
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun didChangeExtensions() {
        Thread({
            extensions.load()
            extensions.applyDeclarativeRules()
            for (ext in extensions.enabled()) {
                if (ext.backgroundPath != null) {
                    mainHandler.post { extensions.runtime.ensureBackground(ext.id) }
                }
            }
        }, "anka-ext-reload").start()
    }

    override fun pickExtensionFile() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            startActivityForResult(Intent.createChooser(intent, "Uzantı paketini seç"),
                REQ_EXTENSION_FILE)
        } catch (e: ActivityNotFoundException) {
            showToast("Dosya seçici bulunamadı")
        }
    }

    override fun reloadFilterEngine() {
        Thread({
            blocker.loadAll()
            mainHandler.post {
                showToast("ANKA Kalkanı güncellendi: ${blocker.statsJson().optInt("networkRules")} kural")
                updateShieldIndicators()
            }
        }, "anka-shield-reload").start()
    }

    override fun openDownloadedFile(path: String, mime: String) {
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        // Kayıtlı indirmelerden eşleşen kimliği bul, DownloadManager içerik URI'sini kullan
        var uri: Uri? = null
        val downloads = store.downloads()
        for (i in 0 until downloads.length()) {
            val entry = downloads.optJSONObject(i) ?: continue
            val entryPath = entry.optString("path")
            val entryName = entry.optString("fileName")
            if (entryPath == path || path.endsWith(entryName) || entryPath.endsWith(path)) {
                uri = try {
                    manager.getUriForDownloadedFile(entry.optLong("id"))
                } catch (e: Exception) {
                    null
                }
                if (uri != null) break
            }
        }
        if (uri == null) {
            // Dosya yöneticisinden gelindiyse doğrudan dosya sisteminde ara;
            // Android 7+ file:// URI yasakladığı için ANKA'nın kendi
            // sağlayıcısı üzerinden güvenli içerik URI'si üretilir.
            val candidates = listOf(
                java.io.File(Environment.getExternalStorageDirectory(), path),
                java.io.File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), path.substringAfterLast('/')),
                java.io.File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), path),
                java.io.File(filesDir, path),
                java.io.File(cacheDir, path)
            )
            for (candidate in candidates) {
                if (candidate.isFile) {
                    uri = AnkaFileProvider.uriFor(this, candidate)
                    if (uri != null) break
                }
            }
        }
        if (uri == null) {
            showToast("Dosya bulunamadı: $path")
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime.ifEmpty { "application/octet-stream" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (e: Exception) {
            showToast("Dosya açılamadı. Konum: $path")
        }
    }

    override fun openTabsJson(): String = tabsJson().toString()

    override fun closeCurrentTab() {
        activeTab()?.let { closeTab(it.id) }
    }

    override fun shareCurrentUrl() {
        activeTab()?.let { shareText(it.displayUrl) }
    }

    // ---------------------------------------------------------------- aktivite sonucu

    @Deprecated("Android 11+ için ActivityResult API'si önerilir; uyumluluk korunuyor")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_FILE_CHOOSER -> {
                val callback = fileChooserCallback
                fileChooserCallback = null
                if (callback == null) return
                if (resultCode != RESULT_OK || data?.data == null) {
                    callback.onReceiveValue(null)
                    return
                }
                val uris = arrayOf(data.data!!)
                callback.onReceiveValue(uris)
            }
            REQ_EXTENSION_FILE -> {
                if (resultCode != RESULT_OK || data?.data == null) return
                val uri = data.data!!
                Thread({
                    try {
                        val target = java.io.File(cacheDir, "anka-uzanti-yukleme")
                        if (target.exists()) target.deleteRecursively()
                        target.mkdirs()
                        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "uzanti.zip"
                        val file = java.io.File(target, name)
                        contentResolver.openInputStream(uri)?.use { input ->
                            file.outputStream().use { output -> input.copyTo(output) }
                        }
                        val result = extensions.installFromFile(file)
                        mainHandler.post {
                            if (result.isSuccess) {
                                val ext = result.getOrNull()
                                showToast("${ext?.name ?: "Uzantı"} yüklendi")
                                bridges[activeId]?.emitEvent("extensionInstall", JSONObject().apply {
                                    put("ok", true)
                                    put("name", ext?.name ?: "")
                                    put("items", extensions.toJsonArray())
                                })
                            } else {
                                showToast("Uzantı yüklenemedi: ${result.exceptionOrNull()?.message}")
                            }
                        }
                    } catch (e: Exception) {
                        mainHandler.post { showToast("Yükleme hatası: ${e.message}") }
                    }
                }, "anka-ext-file").start()
            }
        }
    }

    // ------------------------------------------------------------------ tema

    private fun applyTheme() {
        theme = ThemeManager.resolve(this, prefs)
        rootView.setBackgroundColor(theme.pageBg)
        toolbarView.setBackgroundColor(theme.toolbarBg)
        topSlot.setBackgroundColor(theme.toolbarBg)
        bottomSlot.setBackgroundColor(theme.toolbarBg)
        tabSwitcherView.setBackgroundColor(theme.pageBg)
        omnibox.setTextColor(theme.textPrimary)
        omnibox.setHintTextColor(theme.textSecondary)
        tabsBadge.setTextColor(theme.textPrimary)
        tabSwitcherCount.setTextColor(theme.textSecondary)
        findInput.setTextColor(theme.textPrimary)
        findResult.setTextColor(theme.textSecondary)
        listOf(btnBack, btnForward, omniboxAction,
            toolbarView.findViewById(R.id.btn_tabs),
            toolbarView.findViewById(R.id.btn_menu)).forEach { view ->
            (view as? ImageButton)?.setColorFilter(theme.textPrimary)
        }
        securityIcon.setColorFilter(theme.textSecondary)
        window.statusBarColor = theme.tabStripBg
        window.navigationBarColor = theme.toolbarBg
        val lightStatusBar = !theme.isDark
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (lightStatusBar) {
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else 0
        }
        webContainer.setBackgroundColor(theme.pageBg)
        for (tab in tabs) {
            tab.webView.setBackgroundColor(theme.pageBg)
        }
        placeToolbar()
    }
}
