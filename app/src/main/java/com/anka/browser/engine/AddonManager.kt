package com.anka.browser.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.gecko.EventDispatcher
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Kurulu WebExtension (Mozilla eklentisi). */
data class InstalledAddon(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val isBuiltIn: Boolean,
    val isEnabled: Boolean = false,
    val optionsPageUrl: String? = null,
    val ref: WebExtension
)

/** AMO'dan "Yükle"ye basınca gelen bekleyen kurulum onayı. */
data class PendingInstallPrompt(
    val name: String,
    val version: String,
    val description: String,
    val permissions: List<String>,
    val origins: List<String>,
    val result: GeckoResult<WebExtension.PermissionPromptResponse>
)

/** Kurulu eklentinin yeni sürümü için bekleyen güncelleme onayı. */
data class PendingUpdatePrompt(
    val name: String,
    val version: String,
    val newPermissions: List<String>,
    val newOrigins: List<String>,
    val result: GeckoResult<AllowOrDeny>
)

/** Eklentinin kendi arayüzü (popup) açıkken gösterilen durum. */
data class ActivePopup(
    val extensionName: String,
    val session: org.mozilla.geckoview.GeckoSession
)

data class AddonUiState(
    val installed: List<InstalledAddon> = emptyList(),
    val busy: Boolean = false,
    val statusText: String = "Eklentiler hazır.",
    val logLines: List<String> = emptyList(),
    val pendingInstall: PendingInstallPrompt? = null,
    val pendingUpdate: PendingUpdatePrompt? = null,
    val promptDelegateRegistered: Boolean = false,
    val activePopup: ActivePopup? = null
)

/**
 * Mozilla eklenti mağazası (addons.mozilla.org) üzerinden WebExtension
 * kurulumu/yönetimi. Eklentiler yalnızca AMO sitesinden kurulur:
 * GeckoView, sayfadaki "Yükle" bağlantısını yakalar, PromptDelegate
 * ile onay ekranı ister ve kullanıcı "Ekle" dediyse kurulumu tamamlar.
 */
class AddonManager(private val runtimeProvider: () -> GeckoRuntime) {
    private val scope = CoroutineScope(Dispatchers.Main)
    private val _state = MutableStateFlow(AddonUiState())
    val state: StateFlow<AddonUiState> get() = _state
    private var promptDelegateSet = false
    private val installingUrls = mutableSetOf<String>()
    private data class CachedAction(
        val action: WebExtension.Action,
        val isBrowserAction: Boolean
    )

    private val actions = mutableMapOf<String, CachedAction>()
    private var popupShown = false

    /** Eklenti yeni sekme isterse VM'in sekme açması için köprü. */
    var newTabSessionProvider: ((String) -> GeckoSession?)? = null

    /** Eklentinin kendi arayüzü (popup) isteği geldiğinde çağrılır. */
    private val actionDelegate = object : WebExtension.ActionDelegate {
        override fun onBrowserAction(
            extension: WebExtension,
            session: org.mozilla.geckoview.GeckoSession?,
            action: WebExtension.Action
        ) {
            // Sekmeye özel (session != null) bildirim de dahil her aksiyonu
            // önbelleğe al; popup sorgusu yalnızca extensionId + tür kullanır.
            actions[extension.id] = CachedAction(action, isBrowserAction = true)
            log("Eklenti aksiyonu alındı: ${extension.metaData?.name ?: extension.id}")
        }

        override fun onPageAction(
            extension: WebExtension,
            session: org.mozilla.geckoview.GeckoSession?,
            action: WebExtension.Action
        ) {
            if (!actions.containsKey(extension.id)) {
                actions[extension.id] = CachedAction(action, isBrowserAction = false)
                log("Eklenti aksiyonu alındı: ${extension.metaData?.name ?: extension.id}")
            }
        }

        override fun onTogglePopup(
            extension: WebExtension,
            action: WebExtension.Action
        ): GeckoResult<org.mozilla.geckoview.GeckoSession>? {
            popupShown = true
            log("Popup açılıyor: ${extension.metaData?.name ?: extension.id}")
            val session = org.mozilla.geckoview.GeckoSession()
            runCatching { session.open(runtimeProvider()) }.onFailure {
                log("Popup oturumu açılamadı: ${it.message}")
                return null
            }
            update {
                it.copy(
                    activePopup = ActivePopup(
                        extension.metaData?.name ?: extension.id ?: "Eklenti",
                        session
                    )
                )
            }
            return GeckoResult.fromValue(session)
        }

        override fun onOpenPopup(
            extension: WebExtension,
            action: WebExtension.Action
        ): GeckoResult<org.mozilla.geckoview.GeckoSession>? = onTogglePopup(extension, action)
    }

    /**
     * Varsayılan sekme delegesi (Firefox Android / Android Components
     * düzeni). Varlığı, GeckoView'ün JS tarafındaki sekme takipçisinin
     * oturumları sekme olarak tanımasını sağlar; eklenti popup'ı aktif
     * sekmeyi ancak böyle bulabilir.
     */
    private val tabDelegate = object : WebExtension.TabDelegate {
        override fun onNewTab(
            source: WebExtension,
            createDetails: WebExtension.CreateTabDetails
        ): GeckoResult<GeckoSession>? {
            val url = createDetails.url
            log("Eklenti yeni sekme istedi: ${url ?: ""}")
            if (url.isNullOrEmpty()) return null
            val session = runCatching { newTabSessionProvider?.invoke(url) }.getOrNull()
            return session?.let { GeckoResult.fromValue(it) }
        }

        override fun onOpenOptionsPage(source: WebExtension) {
            val url = source.metaData?.optionsPageUrl
            log("Eklenti ayarlar sayfası istedi: ${url ?: ""}")
            if (!url.isNullOrEmpty()) {
                runCatching { newTabSessionProvider?.invoke(url) }
            }
        }
    }

    /** Oturum bazlı sekme delegesi (bkz. [tabDelegate]). */
    private val sessionTabDelegate = object : WebExtension.SessionTabDelegate {
        override fun onUpdateTab(
            source: WebExtension,
            session: GeckoSession,
            updateDetails: WebExtension.UpdateTabDetails
        ): GeckoResult<AllowOrDeny> {
            return GeckoResult.fromValue(AllowOrDeny.ALLOW)
        }

        override fun onCloseTab(
            source: WebExtension?,
            session: GeckoSession
        ): GeckoResult<AllowOrDeny> {
            log("Eklenti sekmeyi kapatmak istedi (reddedildi)")
            return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
    }

    /**
     * Oturumu eklenti tarafında aktif/pasif sekme olarak işaretler.
     * GeckoView'ün JS sekme takipçisi oturumu ancak bu çağrıyla tanır;
     * eklenti popup'ı aktif sekmeyi bu sayede bulur. (AC karşılığı:
     * GeckoEngineSession.markActiveForWebExtensions)
     */
    fun setTabActive(session: GeckoSession, active: Boolean) {
        runCatching { controller().setTabActive(session, active) }
            .onFailure { log("setTabActive çağrılamadı: ${it.message}") }
        if (active) {
            log("Aktif sekme işaretlendi (eklenti tarafında)")
        }
    }

    /**
     * Sekme oturumuna kurulu eklentilerin aksiyon delegesini kaydeder.
     * GeckoView'ün JS tarafındaki sekme takipçisi oturumu ancak bu
     * kayıtla tanır; eklenti popup'ı aktif sekmeyi bu sayede bulur.
     */
    fun registerSessionActionDelegate(session: GeckoSession) {
        _state.value.installed.forEach { addon ->
            runCatching {
                session.webExtensionController.setActionDelegate(addon.ref, actionDelegate)
                session.webExtensionController.setTabDelegate(addon.ref, sessionTabDelegate)
            }
        }
    }

    /**
     * Eklentinin kendi arayüzünü açar: önce popup (aksiyon bildirimi),
     * bildirim gelmezse ayarlar sayfası. Aksiyon bildirimi henüz
     * gelmemişse eklentiyi etkinleştirip bildirimi bir süre bekler;
     * ayarlar sayfasına ancak popup bildirimi gelmezse düşer.
     */
    fun openExtensionUi(addon: InstalledAddon, openUrl: (String) -> Unit) {
        popupShown = false
        val cached = actions[addon.id]
        if (cached != null) {
            clickAction(addon, cached, openUrl)
            return
        }
        log("Eklenti popup bildirimi bekleniyor: ${addon.name}")
        if (!addon.isEnabled) {
            runCatching {
                controller().enable(addon.ref, WebExtensionController.EnableSource.USER).accept(
                    { log("Etkinleştirildi: ${addon.name}") },
                    { e -> log("Etkinleştirme hatası: ${e?.message ?: "bilinmeyen hata"}") }
                )
            }.onFailure { log("Etkinleştirme çağrılamadı: ${it.message}") }
        }
        runCatching { addon.ref.setActionDelegate(actionDelegate) }
        scope.launch {
            var cachedAction: CachedAction? = null
            repeat(10) { // ~3 sn boyunca aksiyon bildirimi beklenir
                delay(300)
                cachedAction = actions[addon.id]
                if (cachedAction != null) return@repeat
            }
            if (cachedAction != null) {
                clickAction(addon, cachedAction, openUrl)
            } else if (!addon.optionsPageUrl.isNullOrBlank()) {
                log("Popup bildirimi gelmedi, ayarlar sayfası açılıyor: ${addon.name}")
                openUrl(addon.optionsPageUrl!!)
            } else {
                log("Bu eklentinin kendi arayüzü yok: ${addon.name}")
            }
        }
    }

    /**
     * Popup'ı açar. Native click sorgusu Anka'da hiç cevap vermiyor
     * (ne adres ne hata dönüyor), bu yüzden tahmini popup adresini
     * (baseUrl + popup.html) hemen açıyoruz; native cevabı arka planda
     * dinleyip gerçek adres gelirse onu yüklüyoruz. Hiçbiri olmazsa
     * ayarlar sayfasına düşüyoruz.
     */
    private fun clickAction(addon: InstalledAddon, cached: CachedAction, openUrl: (String) -> Unit) {
        log("Eklenti popup'ı açılıyor: ${addon.name}")
        val baseUrl = addon.ref.metaData?.baseUrl
        val guess = baseUrl?.let {
            if (it.endsWith("/")) it + "popup.html" else "$it/popup.html"
        }
        var openedUri: String? = null
        if (!guess.isNullOrEmpty()) {
            if (openPopupSession(addon, guess)) {
                openedUri = guess
                log("Popup tahmini adresi açılıyor: $guess")
            }
        }
        val event = if (cached.isBrowserAction) {
            "GeckoView:BrowserAction:Click"
        } else {
            "GeckoView:PageAction:Click"
        }
        val bundle = GeckoBundle(1)
        bundle.putString("extensionId", addon.id)
        runCatching {
            EventDispatcher.getInstance().queryString(event, bundle).accept(
                { uri ->
                    if (!uri.isNullOrEmpty()) {
                        log("Popup adresi alındı: $uri")
                        if (uri == openedUri) {
                            // Tahmin zaten doğruydu.
                        } else if (openedUri != null) {
                            log("Popup gerçek adresi yükleniyor: $uri")
                            val current = _state.value.activePopup
                            if (current != null && current.extensionName == addon.name) {
                                runCatching { current.session.loadUri(uri) }
                            } else if (!openPopupSession(addon, uri)) {
                                fallbackToOptions(addon, openUrl, "Popup açılamadı")
                            }
                        } else if (!openPopupSession(addon, uri)) {
                            fallbackToOptions(addon, openUrl, "Popup açılamadı")
                        }
                    } else {
                        log("Popup adresi boş geldi: ${addon.name}")
                    }
                },
                { e ->
                    log("Popup sorgu hatası: ${e?.message ?: "bilinmeyen hata"}")
                }
            )
        }.onFailure {
            log("Popup sorgusu gönderilemedi: ${it.message}")
        }
        // Tahmin de açılamadıysa ve native de cevap vermezse ayarlara düş.
        scope.launch {
            delay(3000)
            if (!popupShown) {
                fallbackToOptions(addon, openUrl, "Popup açılamadı")
            }
        }
    }

    private fun openPopupSession(addon: InstalledAddon, uri: String): Boolean {
        val session = org.mozilla.geckoview.GeckoSession()
        // Oturumun extension popup olarak işaretlenmesi şart: aksi halde
        // eklenti popup'ı aktif sekmeyi bulamayıp beyaz açılıyor.
        // Setter GeckoView 138'de package-private olduğu için reflection.
        runCatching {
            val settings = session.settings
            val setter = settings.javaClass.getDeclaredMethod(
                "setIsExtensionPopup",
                java.lang.Boolean.TYPE
            )
            setter.isAccessible = true
            setter.invoke(settings, true)
            log("Popup isExtensionPopup işaretlendi: ${addon.name}")
        }.onFailure {
            log("isExtensionPopup ayarlanamadı: ${it.message}")
        }
        session.setProgressDelegate(object : GeckoSession.ProgressDelegate {
            override fun onPageStart(popupSession: GeckoSession, url: String) {
                log("Popup sayfası açılıyor: $url")
            }

            override fun onPageStop(popupSession: GeckoSession, success: Boolean) {
                log("Popup sayfası yüklendi (başarılı=$success)")
            }
        })
        try {
            session.open(runtimeProvider())
        } catch (e: Exception) {
            log("Popup oturumu açılamadı: ${e.message}")
            return false
        }
        runCatching { session.setActive(true) }
        runCatching {
            session.webExtensionController.setActionDelegate(addon.ref, actionDelegate)
        }
        popupShown = true
        update { it.copy(activePopup = ActivePopup(addon.name, session)) }
        runCatching { session.loadUri(uri) }.onFailure {
            log("Popup adresi yüklenemedi: ${it.message}")
            return false
        }
        return true
    }

    private fun fallbackToOptions(addon: InstalledAddon, openUrl: (String) -> Unit, reason: String) {
        if (popupShown) return
        if (!addon.optionsPageUrl.isNullOrBlank()) {
            log("$reason, ayarlar sayfası açılıyor: ${addon.name}")
            openUrl(addon.optionsPageUrl!!)
        } else {
            log("$reason ve ayarlar sayfası da yok: ${addon.name}")
        }
    }

    fun dismissPopup() {
        val popup = _state.value.activePopup ?: return
        runCatching { if (popup.session.isOpen) popup.session.close() }
        update { it.copy(activePopup = null) }
    }

    init {
        // AMO'daki "Yükle" akışı PromptDelegate olmadan reddedilir;
        // bu yüzden yöneticisi uygulama açılışında kurulur.
        runCatching { ensurePromptDelegate() }
    }

    private fun update(block: (AddonUiState) -> AddonUiState) {
        _state.value = block(_state.value)
    }

    private fun log(line: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        update { it.copy(logLines = (it.logLines + "[$stamp] $line").takeLast(200)) }
    }

    /** Tek bir PromptDelegate örneği; her zaman aynı nesne döner. */
    val promptDelegate: WebExtensionController.PromptDelegate by lazy {
        object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>
            ): GeckoResult<WebExtension.PermissionPromptResponse>? {
                val meta = extension.metaData
                val name = meta?.name ?: extension.id ?: "Eklenti"
                log("Kurulum onayı bekleniyor: $name v${meta?.version ?: "?"}")
                if (_state.value.pendingInstall != null) {
                    // Zaten bir onay ekranı açık; ikincisi reddedilir.
                    return GeckoResult.fromValue(
                        WebExtension.PermissionPromptResponse(false, false)
                    )
                }
                val result = GeckoResult<WebExtension.PermissionPromptResponse>()
                update {
                    it.copy(
                        pendingInstall = PendingInstallPrompt(
                            name = name,
                            version = meta?.version ?: "",
                            description = meta?.description ?: "",
                            permissions = permissions.toList(),
                            origins = origins.toList(),
                            result = result
                        ),
                        statusText = "Eklenti kurulum onayı bekleniyor: $name"
                    )
                }
                return result
            }

            override fun onUpdatePrompt(
                currentlyInstalled: WebExtension,
                updatedExtension: WebExtension,
                newPermissions: Array<String>,
                newOrigins: Array<String>
            ): GeckoResult<AllowOrDeny>? {
                val meta = updatedExtension.metaData
                val name = meta?.name ?: updatedExtension.id ?: "Eklenti"
                log("Güncelleme onayı bekleniyor: $name v${meta?.version ?: "?"}")
                if (_state.value.pendingUpdate != null) {
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                val result = GeckoResult<AllowOrDeny>()
                update {
                    it.copy(
                        pendingUpdate = PendingUpdatePrompt(
                            name = name,
                            version = meta?.version ?: "",
                            newPermissions = newPermissions.toList(),
                            newOrigins = newOrigins.toList(),
                            result = result
                        ),
                        statusText = "Eklenti güncelleme onayı bekleniyor: $name"
                    )
                }
                return result
            }

            override fun onOptionalPrompt(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>
            ): GeckoResult<AllowOrDeny>? {
                log("İsteğe bağlı izin otomatik onaylandı: ${extension.metaData?.name ?: extension.id} — ${permissions.joinToString(", ")}")
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }
        }
    }

    private fun controller(): WebExtensionController {
        val ctrl = runtimeProvider().webExtensionController
        ensurePromptDelegate(ctrl)
        return ctrl
    }

    /** AMO kurulum onayları için PromptDelegate'i bir kez kurar. */
    fun ensurePromptDelegate(ctrl: WebExtensionController = runtimeProvider().webExtensionController) {
        if (promptDelegateSet) return
        runCatching {
            ctrl.setPromptDelegate(promptDelegate)
            promptDelegateSet = true
            update { it.copy(promptDelegateRegistered = true) }
        }.onFailure { e ->
            log("PromptDelegate kurulamadı: ${e.message}")
        }
    }

    /** Kullanıcı onay ekranında "Ekle" (kabul) veya "İptal" (reddet) dedi. */
    fun resolveInstallPrompt(accept: Boolean) {
        val prompt = _state.value.pendingInstall ?: return
        update {
            it.copy(
                pendingInstall = null,
                statusText = if (accept) "Eklenti ekleniyor: ${prompt.name}" else "Kurulum reddedildi: ${prompt.name}"
            )
        }
        runCatching {
            prompt.result.complete(
                WebExtension.PermissionPromptResponse(accept, accept)
            )
            log(if (accept) "Onay verildi: ${prompt.name}" else "Onay reddedildi: ${prompt.name}")
        }.onFailure { log("Onay sonucu tamamlanamadı: ${it.message}") }
        if (accept) {
            // Kurulum tamamlanınca listeyi tazele
            scope.launch {
                delay(1500)
                refreshInstalled()
            }
        }
    }

    /** Kullanıcı güncelleme onayı verdi mi? */
    fun resolveUpdatePrompt(allow: Boolean) {
        val prompt = _state.value.pendingUpdate ?: return
        update { it.copy(pendingUpdate = null) }
        runCatching {
            prompt.result.complete(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
        }.onFailure { log("Güncelleme sonucu tamamlanamadı: ${it.message}") }
    }

    /**
     * AMO sitesindeki "Firefox'a ekle" düğmesinden gelen XPI URL'sini kurar.
     * Kurulum, PromptDelegate üzerinden onay ekranını gösterir; kullanıcı
     * "Ekle" dediyse GeckoView XPI'yi indirip imzası doğrulayarak kurar.
     */
    fun installFromAmoFileUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        if (_state.value.pendingInstall != null || !installingUrls.add(trimmed)) {
            log("Kurulum zaten sürüyor, atlandı: $trimmed")
            return
        }
        update { it.copy(busy = true, statusText = "Eklenti kurulum onayı bekleniyor...") }
        log("AMO kurulumu başlatıldı: $trimmed")
        runCatching {
            controller().install(trimmed).accept(
                { ext ->
                    installingUrls.remove(trimmed)
                    log("Eklenti başarıyla yüklendi: ${ext?.metaData?.name ?: ext?.id ?: "eklenti"}")
                    // Kurulum bitince eklenti otomatik etkinleşsin.
                    ext?.let { installed ->
                        runCatching {
                            controller().enable(installed, WebExtensionController.EnableSource.USER)
                                .accept(
                                    { log("Otomatik etkinleştirildi: ${installed.metaData?.name ?: installed.id}") },
                                    { e -> log("Otomatik etkinleştirme hatası: ${e?.message ?: "bilinmeyen hata"}") }
                                )
                        }.onFailure { log("Otomatik etkinleştirme çağrılamadı: ${it.message}") }
                    }
                    update {
                        it.copy(
                            busy = false,
                            statusText = "Eklenti başarıyla yüklendi: ${ext?.metaData?.name ?: ext?.id ?: "eklenti"}"
                        )
                    }
                    refreshInstalled()
                },
                { e ->
                    installingUrls.remove(trimmed)
                    log("Kurulum hatası: ${e?.message ?: "bilinmeyen hata"}")
                    update {
                        it.copy(
                            busy = false,
                            statusText = "Kurulum başarısız: ${e?.message ?: "bilinmeyen hata"}"
                        )
                    }
                }
            )
        }.onFailure { e ->
            installingUrls.remove(trimmed)
            log("install çağrılamadı: ${e.message}")
            update { it.copy(busy = false, statusText = "Kurulum başlatılamadı: ${e.message}") }
        }
        // Yedek: accept geri çağırımı gelmezse kilidi aç (onay beklerken de
        // aynı URL tekrar gelirse dedupe zaten pendingInstall ile çalışır).
        scope.launch {
            delay(30_000)
            installingUrls.remove(trimmed)
        }
    }

    /** Kurulu WebExtension'ları listeler. */
    fun refreshInstalled() {
        runCatching {
            controller().list().accept(
                { list ->
                    val mapped = (list ?: emptyList()).map { ext ->
                        runCatching { ext.setActionDelegate(actionDelegate) }
                        runCatching { ext.tabDelegate = tabDelegate }
                        InstalledAddon(
                            id = ext.id ?: "",
                            name = ext.metaData?.name ?: ext.id ?: "",
                            version = ext.metaData?.version ?: "",
                            description = ext.metaData?.description ?: "",
                            isBuiltIn = ext.isBuiltIn,
                            isEnabled = ext.metaData?.enabled ?: false,
                            optionsPageUrl = ext.metaData?.optionsPageUrl,
                            ref = ext
                        )
                    }
                    update { it.copy(installed = mapped) }
                    log("Kurulu eklenti sayısı: ${mapped.size}")
                },
                { e ->
                    log("Liste hatası: ${e?.message ?: "bilinmeyen hata"}")
                    update { it.copy(statusText = "Kurulu eklentiler alınamadı: ${e?.message ?: "bilinmeyen hata"}") }
                }
            )
        }.onFailure { e -> log("list çağrılamadı: ${e.message}") }
    }

    fun uninstall(addon: InstalledAddon) {
        update { it.copy(busy = true) }
        runCatching {
            controller().uninstall(addon.ref).accept(
                { log("Kaldırıldı: ${addon.name}"); refreshInstalled() },
                { e -> log("Kaldırma hatası: ${e?.message ?: "bilinmeyen hata"}") }
            )
        }.onFailure { e -> log("uninstall çağrılamadı: ${e.message}") }
        update { it.copy(busy = false) }
    }

    fun setEnabled(addon: InstalledAddon, enabled: Boolean) {
        update { it.copy(busy = true) }
        runCatching {
            val result = if (enabled) controller().enable(addon.ref, WebExtensionController.EnableSource.USER) else controller().disable(addon.ref, WebExtensionController.EnableSource.USER)
            result.accept(
                { log("${if (enabled) "Etkinleştirildi" else "Devre dışı"}: ${addon.name}"); refreshInstalled() },
                { e -> log("Durum değiştirme hatası: ${e?.message ?: "bilinmeyen hata"}") }
            )
        }.onFailure { e -> log("enable/disable çağrılamadı: ${e.message}") }
        update { it.copy(busy = false) }
    }

    fun clearLog() = update { it.copy(logLines = emptyList()) }
}
