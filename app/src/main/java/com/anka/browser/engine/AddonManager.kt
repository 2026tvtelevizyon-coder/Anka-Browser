package com.anka.browser.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** AMO arama sonucundaki tek eklenti. */
data class AmoResult(
    val guid: String,
    val name: String,
    val summary: String,
    val version: String,
    val downloadUrl: String
)

/** Kurulu WebExtension (Mozilla eklentisi). */
data class InstalledAddon(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val isBuiltIn: Boolean,
    val ref: WebExtension
)

/** AMO'dan "Yükle"ye basınca gelen bekleyen kurulum onayı. */
data class PendingInstallPrompt(
    val name: String,
    val version: String,
    val description: String,
    val permissions: List<String>,
    val origins: List<String>,
    val dataCollection: List<String>,
    val result: GeckoResult<WebExtension.PermissionPromptResponse>
)

/** Kurulu eklentinin yeni sürümü için bekleyen güncelleme onayı. */
data class PendingUpdatePrompt(
    val name: String,
    val version: String,
    val newPermissions: List<String>,
    val newOrigins: List<String>,
    val newDataCollection: List<String>,
    val result: GeckoResult<AllowOrDeny>
)

data class AddonUiState(
    val installed: List<InstalledAddon> = emptyList(),
    val searchResults: List<AmoResult> = emptyList(),
    val searching: Boolean = false,
    val busy: Boolean = false,
    val statusText: String = "Eklentiler hazır.",
    val logLines: List<String> = emptyList(),
    val pendingInstall: PendingInstallPrompt? = null,
    val pendingUpdate: PendingUpdatePrompt? = null
)

/**
 * Mozilla eklenti mağazası (addons.mozilla.org) üzerinden WebExtension
 * kurulumu/yönetimi. Kurulum, `WebExtensionController.install(httpsUrl)`
 * ile yapılır; GeckoView XPI'yi indirir, imzasını doğrular ve kalıcı
 * kurar. AMO arama API'si (v4) ile sonuçlar listelenir.
 */
class AddonManager(private val runtimeProvider: () -> GeckoRuntime) {
    private val scope = CoroutineScope(Dispatchers.Main)
    private val _state = MutableStateFlow(AddonUiState())
    val state: StateFlow<AddonUiState> get() = _state
    private var promptDelegateSet = false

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

    private fun controller(): WebExtensionController {
        val ctrl = runtimeProvider().webExtensionController
        if (!promptDelegateSet) ensurePromptDelegate(ctrl)
        return ctrl
    }

    /** AMO kurulum onayları için PromptDelegate'i bir kez kurar. */
    private fun ensurePromptDelegate(ctrl: WebExtensionController = runtimeProvider().webExtensionController) {
        if (promptDelegateSet) return
        ctrl.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>,
                dataCollectionPermissions: Array<String>
            ): GeckoResult<WebExtension.PermissionPromptResponse>? {
                val meta = extension.metaData
                val name = meta?.name ?: extension.id ?: "Eklenti"
                log("Kurulum onayı bekleniyor: $name v${meta?.version ?: "?"}")
                if (_state.value.pendingInstall != null) {
                    // Zaten bir onay ekranı açık; ikincisi reddedilir.
                    return GeckoResult.fromValue(
                        WebExtension.PermissionPromptResponse(false, false, false)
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
                            dataCollection = dataCollectionPermissions.toList(),
                            result = result
                        ),
                        statusText = "Eklenti kurulum onayı bekleniyor: $name"
                    )
                }
                return result
            }

            override fun onUpdatePrompt(
                updatedExtension: WebExtension,
                newPermissions: Array<String>,
                newOrigins: Array<String>,
                newDataCollectionPermissions: Array<String>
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
                            newDataCollection = newDataCollectionPermissions.toList(),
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
                origins: Array<String>,
                dataCollectionPermissions: Array<String>
            ): GeckoResult<AllowOrDeny>? {
                log("İsteğe bağlı izin otomatik onaylandı: ${extension.metaData?.name ?: extension.id} — ${permissions.joinToString(", ")}")
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }
        })
        promptDelegateSet = true
    }

    /** Kullanıcı onay ekranında "Ekle" (kabul) veya "İptal" (reddet) dedi. */
    fun resolveInstallPrompt(accept: Boolean) {
        val prompt = _state.value.pendingInstall ?: return
        update { it.copy(pendingInstall = null, statusText = if (accept) "Eklenti ekleniyor: ${prompt.name}" else "Kurulum reddedildi: ${prompt.name}") }
        runCatching {
            prompt.result.complete(
                WebExtension.PermissionPromptResponse(accept, accept, accept)
            )
        }.onFailure { log("Onay sonucu tamamlanamadı: ${it.message}") }
        if (accept) {
            // Kurulum tamamlanınca listeyi tazele
            scope.launch {
                kotlinx.coroutines.delay(1500)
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

    /** Kurulu WebExtension'ları listeler. */
    fun refreshInstalled() {
        runCatching {
            controller().list().accept(
                { list ->
                    val mapped = list?.map { ext ->
                        InstalledAddon(
                            id = ext.id ?: "",
                            name = ext.metaData?.name ?: ext.id ?: "",
                            version = ext.metaData?.version ?: "",
                            description = ext.metaData?.description ?: "",
                            isBuiltIn = ext.isBuiltIn,
                            ref = ext
                        )
                    } ?: emptyList()
                    update { it.copy(installed = mapped) }
                    log("Kurulu eklenti sayısı: ${mapped.size}")
                },
                { e ->
                    log("Liste hatası: ${e?.message ?: "bilinmeyen hata"}")
                    update { it.copy(statusText = "Kurulu eklentiler alınamadı: ${e?.message ?: "bilinmeyen hata"}") }
                }
            )
        }.onFailure { e -> log("listInstalled çağrılamadı: ${e.message}") }
    }

    /** Bir XPI indirme URL'sini (https) kurar. */
    fun installFromUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        update { it.copy(busy = true, statusText = "Eklenti kuruluyor...") }
        log("Kurulum başlatıldı: $trimmed")
        runCatching {
            controller().install(trimmed).accept(
                { ext ->
                    log("Kuruldu: ${ext?.metaData?.name ?: ext?.id ?: "eklenti"}")
                    update { it.copy(busy = false, statusText = "Eklenti kuruldu: ${ext?.metaData?.name ?: ext?.id ?: "eklenti"}") }
                    refreshInstalled()
                },
                { e ->
                    log("Kurulum hatası: ${e?.message ?: "bilinmeyen hata"}")
                    update { it.copy(busy = false, statusText = "Kurulum başarısız: ${e?.message ?: "bilinmeyen hata"}") }
                }
            )
        }.onFailure { e ->
            log("install çağrılamadı: ${e.message}")
            update { it.copy(busy = false, statusText = "Kurulum başlatılamadı: ${e.message}") }
        }
    }

    fun installSearchResult(result: AmoResult) = installFromUrl(result.downloadUrl)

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

    /** AMO v4 arama API'si ile eklenti arar. */
    fun searchAmo(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        update { it.copy(searching = true, statusText = "AMO'da aranıyor: $q") }
        scope.launch {
            runCatching {
                val url = "https://addons.mozilla.org/api/v4/addons/search/?q=" +
                    URLEncoder.encode(q, Charsets.UTF_8.name()) +
                    "&type=extension&lang=tr&page_size=20"
                val json = withContext(Dispatchers.IO) { httpGet(url) }
                val results = parseSearchResults(JSONObject(json))
                update {
                    it.copy(
                        searching = false,
                        searchResults = results,
                        statusText = if (results.isEmpty()) "Sonuç bulunamadı: $q" else "${results.size} sonuç bulundu: $q"
                    )
                }
            }.onFailure { e ->
                log("AMO arama hatası: ${e.message}")
                update { it.copy(searching = false, statusText = "Arama başarısız: ${e.message}") }
            }
        }
    }

    /** AMO eklenti sayfası URL'sinden (örn. .../addon/<slug>/) indirme URL'si çözer ve kurar. */
    fun installFromAmoPageUrl(pageUrl: String) {
        val slug = pageUrl.trim().trimEnd('/').substringAfterLast('/')
        if (slug.isBlank()) return
        update { it.copy(busy = true, statusText = "AMO sayfası çözümleniyor: $slug") }
        scope.launch {
            runCatching {
                val url = "https://addons.mozilla.org/api/v4/addons/addon/$slug/?lang=tr"
                val json = withContext(Dispatchers.IO) { httpGet(url) }
                val obj = JSONObject(json)
                val fileUrl = obj.optJSONObject("current_version")?.optJSONArray("files")?.optJSONObject(0)?.optString("url", "") ?: ""
                if (fileUrl.isBlank()) {
                    log("AMO sayfasında indirme URL'si bulunamadı: $slug")
                    update { it.copy(statusText = "İndirme URL'si bulunamadı: $slug") }
                } else {
                    log("AMO'dan çözümlendi: ${localized(obj, "name")} → $fileUrl")
                    installFromUrl(fileUrl)
                }
            }.onFailure { e ->
                log("AMO sayfası çözümlenemedi: ${e.message}")
                update { it.copy(statusText = "Sayfa çözümlenemedi: ${e.message}") }
            }
            update { it.copy(busy = false) }
        }
    }

    private fun parseSearchResults(root: JSONObject): List<AmoResult> {
        val arr = root.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<AmoResult>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val cv = o.optJSONObject("current_version") ?: continue
            val fileUrl = cv.optJSONArray("files")?.optJSONObject(0)?.optString("url", "") ?: ""
            if (fileUrl.isBlank()) continue
            out.add(
                AmoResult(
                    guid = o.optString("guid", ""),
                    name = localized(o, "name"),
                    summary = localized(o, "summary"),
                    version = cv.optString("version", ""),
                    downloadUrl = fileUrl
                )
            )
        }
        return out
    }

    /** Yerelleştirilmiş alan: String ya da {tr, en} nesnesi olabilir. */
    private fun localized(obj: JSONObject, key: String): String {
        val v = obj.opt(key) ?: return ""
        return when (v) {
            is String -> v
            is JSONObject -> v.optString("tr", "").ifBlank { v.optString("en", "") }.ifBlank {
                val it = v.keys()
                if (it.hasNext()) v.optString(it.next(), "") else ""
            }
            else -> v.toString()
        }
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Anka-Browser/1.0 (AMO API)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            conn.connect()
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream ?: conn.inputStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) throw IllegalStateException("HTTP $code: ${body.take(120)}")
            return body
        } finally {
            conn.disconnect()
        }
    }

    fun clearLog() = update { it.copy(logLines = emptyList()) }
}
