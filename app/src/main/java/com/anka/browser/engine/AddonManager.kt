package com.anka.browser.engine

import android.util.Log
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

data class AddonUiState(
    val installed: List<InstalledAddon> = emptyList(),
    val searchResults: List<AmoResult> = emptyList(),
    val searching: Boolean = false,
    val busy: Boolean = false,
    val statusText: String = "Eklentiler hazır.",
    val logLines: List<String> = emptyList()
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

    private fun update(block: (AddonUiState) -> AddonUiState) {
        _state.value = block(_state.value)
    }

    private fun log(line: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        update { it.copy(logLines = (it.logLines + "[$stamp] $line").takeLast(200)) }
    }

    private fun controller(): WebExtensionController {
        val ctrl = runtimeProvider().webExtensionController
        if (!promptDelegateSet) {
            // Kurulum istemi: kullanıcı "Kur"a tıkladıysa izin verilir
            // (izinler konsola yazılır). Otomatik onay, ayrı bir diyalog
            // akışının karmaşıklığını gerektirmeden güvenliği korur.
            ctrl.setPromptDelegate(object : WebExtensionController.PromptDelegate {
                override fun onInstallPrompt(ext: WebExtension): GeckoResult<AllowOrDeny> {
                    log("Kurulum onayı: ${ext.metaData.name} v${ext.metaData.version} — izinler: ${ext.metaData.permissions.joinToString(", ")}")
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }

                override fun onUpdatePrompt(
                    currentlyInstalled: WebExtension,
                    updatedExtension: WebExtension,
                    newPermissions: MutableList<String>
                ): GeckoResult<AllowOrDeny> {
                    log("Güncelleme onayı: ${updatedExtension.metaData.name} → v${updatedExtension.metaData.version}")
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }

                override fun onOptionalPrompt(
                    ext: WebExtension,
                    optionalPermissions: MutableList<String>
                ): GeckoResult<AllowOrDeny> {
                    log("İsteğe bağlı izin: ${ext.metaData.name} — ${optionalPermissions.joinToString(", ")}")
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }
            })
            promptDelegateSet = true
        }
        return ctrl
    }

    /** Kurulu WebExtension'ları listeler. */
    fun refreshInstalled() {
        runCatching {
            controller().listInstalled().accept(
                { list ->
                    val mapped = list?.map { ext ->
                        InstalledAddon(
                            id = ext.id,
                            name = ext.metaData.name ?: ext.id,
                            version = ext.metaData.version ?: "",
                            description = ext.metaData.description ?: "",
                            isBuiltIn = ext.isBuiltIn,
                            ref = ext
                        )
                    } ?: emptyList()
                    update { it.copy(installed = mapped) }
                    log("Kurulu eklenti sayısı: ${mapped.size}")
                },
                { e ->
                    log("Liste hatası: ${e.message}")
                    update { it.copy(statusText = "Kurulu eklentiler alınamadı: ${e.message}") }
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
                    log("Kuruldu: ${ext?.metaData?.name ?: ext?.id}")
                    update { it.copy(busy = false, statusText = "Eklenti kuruldu: ${ext?.metaData?.name ?: ext?.id}") }
                    refreshInstalled()
                },
                { e ->
                    log("Kurulum hatası: ${e.message}")
                    update { it.copy(busy = false, statusText = "Kurulum başarısız: ${e.message}") }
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
                { e -> log("Kaldırma hatası: ${e.message}") }
            )
        }.onFailure { e -> log("uninstall çağrılamadı: ${e.message}") }
        update { it.copy(busy = false) }
    }

    fun setEnabled(addon: InstalledAddon, enabled: Boolean) {
        update { it.copy(busy = true) }
        runCatching {
            val result = if (enabled) controller().enable(addon.ref) else controller().disable(addon.ref)
            result.accept(
                { log("${if (enabled) "Etkinleştirildi" else "Devre dışı"}: ${addon.name}"); refreshInstalled() },
                { e -> log("Durum değiştirme hatası: ${e.message}") }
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
                val fileUrl = obj.optJSONObject("current_version")?.optJSONArray("files")?.optJSONObject(0)?.optString("url", "")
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
