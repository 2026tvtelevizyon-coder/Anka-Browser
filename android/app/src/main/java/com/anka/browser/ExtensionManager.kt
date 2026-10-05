/*
 * ANKA Browser — uzantı yöneticisi (Kotlin)
 *
 * • Chrome Web Mağazası'ndan CRX indirip kurar (gerçek indirme + CRX3 imza
 *   doğrulaması + ZIP çıkarma + manifest ayrıştırma).
 * • uBlock Origin'i uygulamayla birlikte gelen paketten ilk açılışta kurar.
 * • Paketlenmemiş uzantıları (.crx/.zip dosyası veya klasör) yükler.
 * • MV3 declarativeNetRequest kurallarını ANKA Shield motoruna aktarır.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.ZipFile

class ExtensionManager(private val context: Context, private val prefs: Prefs) {

    companion object {
        private const val TAG = "AnkaExtensions"
        const val UBO_ID = "cjpalhdlnbpafiamejdnhcphjbkeiagm"
        private const val CWS_UPDATE_URL =
            "https://clients2.google.com/service/update2/crx?response=redirect&os=android" +
            "&arch=arm64&os_arch=arm64&nacl_arch=arm64&prod=chromiumcrx&prodchannel=unknown" +
            "&prodversion=120.0.6099.109&acceptformat=crx2,crx3&x=id%3D%s%26uc"
        private const val UA =
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0.0.0 Mobile Safari/537.36"

        /** ANKA'nın desteklediği izinler (kalanı raporlanır). */
        private val SUPPORTED_PERMISSIONS = setOf(
            "storage", "tabs", "activeTab", "scripting", "webRequest", "webRequestBlocking",
            "declarativeNetRequest", "declarativeNetRequestFeedback", "alarms", "notifications",
            "contextMenus", "unlimitedStorage", "cookies", "idle", "management", "privacy",
            "webNavigation", "downloads", "i18n", "fontSettings", "sessions", "topSites",
            "history", "bookmarks", "declarativeContent"
        )

        private val UNSUPPORTED_HINTS = mapOf(
            "nativeMessaging" to "yerel uygulama mesajlaşması",
            "debugger" to "hata ayıklayıcı",
            "usb" to "USB erişimi",
            "bluetooth" to "Bluetooth",
            "geolocation" to "konum",
            "offscreen" to "offscreen belgeler",
            "identity" to "Google kimliği",
            "gcm" to "bulut mesajlaşma",
            "fontSettings" to "yazı tipi ayarları"
        )
    }

    private val extRoot = File(context.filesDir, "extensions").apply { mkdirs() }
    private val dataRoot = File(context.filesDir, "extension_data").apply { mkdirs() }
    private val registryFile = File(extRoot, "registry.json")

    private val extensions = LinkedHashMap<String, Extension>()
    val runtime = ExtensionRuntime(context, this)

    /** Uzantı dizinine erişim için kullanılan rastgele jeton (yalıtım amaçlı). */
    private val tokens = HashMap<String, String>()

    fun tokenFor(id: String): String = tokens.getOrPut(id) {
        val token = (1..24).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")
        tokens[id] = token
        token
    }

    // ------------------------------------------------------------- kayıt defteri

    fun load() {
        extensions.clear()
        if (registryFile.exists()) {
            try {
                val arr = JSONArray(registryFile.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val dir = File(extRoot, id)
                    if (!dir.exists()) continue
                    val manifest = readManifest(dir) ?: continue
                    val ext = buildExtension(id, dir, manifest, o.optBoolean("enabled", true),
                        o.optBoolean("fromStore", true), o.optLong("installedAt", 0),
                        o.optString("sourceUrl").ifEmpty { null })
                    extensions[id] = ext
                    tokens[id] = o.optString("token").ifEmpty { tokenFor(id) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "kayıt defteri okunamadı: ${e.message}")
            }
        }
        Log.i(TAG, "${extensions.size} uzantı yüklendi")
    }

    private fun save() {
        val arr = JSONArray()
        for (ext in extensions.values) {
            arr.put(JSONObject().apply {
                put("id", ext.id)
                put("enabled", ext.enabled)
                put("fromStore", ext.fromStore)
                put("installedAt", ext.installedAt)
                put("sourceUrl", ext.sourceUrl ?: "")
                put("token", tokenFor(ext.id))
            })
        }
        try {
            registryFile.writeText(arr.toString())
        } catch (e: Exception) {
            Log.w(TAG, "kayıt defteri yazılamadı: ${e.message}")
        }
    }

    fun all(): List<Extension> = extensions.values.toList()
    fun enabled(): List<Extension> = extensions.values.filter { it.enabled && prefs.extensionsEnabled }
    fun byId(id: String): Extension? = extensions[id]

    fun setEnabled(id: String, enabled: Boolean): Boolean {
        val ext = extensions[id] ?: return false
        ext.enabled = enabled
        save()
        if (!enabled) runtime.stopExtension(id) else runtime.ensureBackground(id)
        return true
    }

    fun remove(id: String): Boolean {
        val ext = extensions[id] ?: return false
        runtime.stopExtension(id)
        extensions.remove(id)
        save()
        try {
            ext.dir.deleteRecursively()
            File(dataRoot, id).deleteRecursively()
        } catch (e: Exception) {
            Log.w(TAG, "uzantı dosyaları silinemedi: ${e.message}")
        }
        applyDeclarativeRules()
        return true
    }

    // ------------------------------------------------------------ yükleme işlemleri

    /**
     * Chrome Web Mağazası adresinden veya kimliğinden uzantı kurar.
     * Örn: https://chromewebstore.google.com/detail/ublock-origin/cjpalhdlnbpafiamejdnhcphjbkeiagm
     */
    fun installFromStore(input: String): Result<Extension> {
        val id = extractExtensionId(input)
            ?: return Result.failure(IllegalArgumentException(
                "Uzantı kimliği bulunamadı. Chrome Web Mağazası adresini ya da 32 karakterlik kimliği girin."))
        return try {
            val url = URL(String.format(CWS_UPDATE_URL, id))
            Log.i(TAG, "CRX indiriliyor: $id")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20000
                readTimeout = 60000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "*/*")
            }
            val bytes = connection.inputStream.use { CrxReader.readAll(it) }
            connection.disconnect()
            val result = CrxReader.parse(bytes)
            installFromCrx(result, id, "https://chromewebstore.google.com/detail/$id")
        } catch (e: Exception) {
            Log.w(TAG, "mağaza kurulumu başarısız: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Java köprüsü (AnkaJsBridge) için: kurulum sonucunu (uzantı, hata mesajı)
     * çifti olarak döndürür. Kotlin `Result` sınıfı Java'dan doğrudan
     * kullanılamadığı için bu sarmalayıcı gereklidir.
     */
    fun installFromStoreResult(input: String): Pair<Extension?, String?> {
        val result = installFromStore(input)
        return Pair(result.getOrNull(), result.exceptionOrNull()?.message)
    }

    /** Çözülmüş CRX içeriğini kurar. */
    fun installFromCrx(crx: CrxReader.Result, requestedId: String?, sourceUrl: String?):
            Result<Extension> {
        val id = requestedId ?: crx.extensionId
            ?: return Result.failure(IllegalArgumentException("Uzantı kimliği belirlenemedi"))
        val target = File(extRoot, id)
        if (target.exists()) target.deleteRecursively()
        val fileCount = CrxReader.extractZip(crx.zipData, target)
        val manifest = readManifest(target)
            ?: return Result.failure(IllegalArgumentException("manifest.json okunamadı"))
        Log.i(TAG, "kuruldu: $id ($fileCount dosya, imza=${crx.signatureValid})")
        val ext = register(id, target, manifest, fromStore = true, sourceUrl = sourceUrl)
        applyDeclarativeRules()
        return Result.success(ext)
    }

    /** Paketlenmemiş uzantı (.zip/.crx dosyası) kurar. */
    fun installFromFile(file: File): Result<Extension> {
        return try {
            val name = file.name.lowercase(Locale.ROOT)
            val target: File
            if (name.endsWith(".crx")) {
                val crx = CrxReader.parse(file.readBytes())
                val id = crx.extensionId ?: CrxReader.extensionIdFromPublicKey(byteArrayOf())
                target = File(extRoot, id)
                if (target.exists()) target.deleteRecursively()
                CrxReader.extractZip(crx.zipData, target)
            } else {
                target = File(extRoot, "unpacked-" + file.nameWithoutExtension
                    .replace(Regex("[^A-Za-z0-9_.-]"), "_").take(24))
                if (target.exists()) target.deleteRecursively()
                target.mkdirs()
                ZipFile(file).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val out = File(target, entry.name)
                        if (entry.isDirectory) { out.mkdirs(); continue }
                        out.parentFile?.mkdirs()
                        zip.getInputStream(entry).use { input ->
                            out.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                }
            }
            // ZIP kökünde tek klasör varsa içine in
            val nested = File(target, "manifest.json")
            if (!nested.exists()) {
                val children = target.listFiles()?.filter { it.isDirectory } ?: emptyList()
                if (children.size == 1 && File(children[0], "manifest.json").exists()) {
                    val inner = children[0]
                    val tmp = File(extRoot, target.name + "-tmp")
                    if (tmp.exists()) tmp.deleteRecursively()
                    inner.copyRecursively(tmp, overwrite = true)
                    target.deleteRecursively()
                    tmp.renameTo(target)
                }
            }
            val manifest = readManifest(target)
                ?: return Result.failure(IllegalArgumentException("manifest.json bulunamadı"))
            val id = deriveUnpackedId(target, manifest)
            val finalDir = File(extRoot, id)
            if (finalDir.exists()) finalDir.deleteRecursively()
            target.renameTo(finalDir)
            val ext = register(id, finalDir, manifest, fromStore = false, sourceUrl = null)
            applyDeclarativeRules()
            Result.success(ext)
        } catch (e: Exception) {
            Log.w(TAG, "dosyadan kurulum başarısız: ${e.message}")
            Result.failure(e)
        }
    }

    /** Paketlenmemiş klasörden kurar (geliştirici modu). */
    fun installFromDirectory(dir: File): Result<Extension> {
        val manifest = readManifest(dir)
            ?: return Result.failure(IllegalArgumentException("manifest.json bulunamadı"))
        val id = deriveUnpackedId(dir, manifest)
        val target = File(extRoot, id)
        if (target.exists()) target.deleteRecursively()
        try {
            dir.copyRecursively(target, overwrite = true)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val ext = register(id, target, manifest, fromStore = false, sourceUrl = "file://${dir.path}")
        applyDeclarativeRules()
        return Result.success(ext)
    }

    private fun deriveUnpackedId(dir: File, manifest: ExtensionManifest): String {
        val key = "${manifest.name}|${manifest.version}|${dir.absolutePath}"
        return CrxReader.bytesToExtensionId(
            java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()))
    }

    private fun register(id: String, dir: File, manifest: ExtensionManifest,
                         fromStore: Boolean, sourceUrl: String?): Extension {
        val old = extensions[id]
        val ext = buildExtension(id, dir, manifest, old?.enabled ?: true, fromStore,
            System.currentTimeMillis(), sourceUrl)
        extensions[id] = ext
        tokens.getOrPut(id) { tokenFor(id) }
        save()
        runtime.stopExtension(id)
        if (ext.enabled) runtime.ensureBackground(id)
        return ext
    }

    private fun buildExtension(id: String, dir: File, manifest: ExtensionManifest,
                               enabled: Boolean, fromStore: Boolean, installedAt: Long,
                               sourceUrl: String?): Extension {
        val iconPath = pickIcon(dir, manifest)
        val unsupported = manifest.permissions.filter { p ->
            !SUPPORTED_PERMISSIONS.contains(p) || UNSUPPORTED_HINTS.containsKey(p)
        } + manifest.hostPermissions.filter { it.contains("<all_urls>") || it == "*://*/*" }
            .map { "all_urls" }
        return Extension(
            id = id,
            name = resolveName(dir, manifest),
            version = manifest.version,
            description = resolveMessage(dir, manifest, manifest.description),
            dir = dir,
            manifest = manifest,
            enabled = enabled,
            fromStore = fromStore,
            installedAt = installedAt,
            iconPath = iconPath,
            sourceUrl = sourceUrl,
            unsupportedPermissions = unsupported.distinct(),
            manifestVersion = manifest.manifestVersion
        )
    }

    private fun pickIcon(dir: File, manifest: ExtensionManifest): String? {
        if (manifest.icons.isEmpty()) return null
        val sorted = manifest.icons.entries.sortedByDescending { it.key }
        for (entry in sorted) {
            val candidate = File(dir, entry.value)
            if (candidate.exists() && candidate.isFile) {
                return candidate.relativeTo(dir).path.replace('\\', '/')
            }
        }
        return null
    }

    // ---------------------------------------------------------- manifest okuma

    fun readManifest(dir: File): ExtensionManifest? {
        val file = File(dir, "manifest.json")
        if (!file.exists()) return null
        return try {
            val json = JSONObject(file.readText())
            val background = json.optJSONObject("background")
            val action = json.optJSONObject("action") ?: json.optJSONObject("browser_action")
            val optionsUi = json.optJSONObject("options_ui")
            val contentScripts = ArrayList<ContentScriptSpec>()
            json.optJSONArray("content_scripts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    contentScripts.add(ContentScriptSpec(
                        matches = o.optJSONArray("matches").toStringList(),
                        excludeMatches = o.optJSONArray("exclude_matches").toStringList(),
                        js = o.optJSONArray("js").toStringList(),
                        css = o.optJSONArray("css").toStringList(),
                        runAt = o.optString("run_at", "document_idle"),
                        allFrames = o.optBoolean("all_frames", false)
                    ))
                }
            }
            val permissions = json.optJSONArray("permissions").toStringList().filter { !it.contains("://") }
            val hostPermissions = json.optJSONArray("permissions").toStringList().filter { it.contains("://") } +
                json.optJSONArray("host_permissions").toStringList()

            ExtensionManifest(
                manifestVersion = json.optInt("manifest_version", 2),
                name = json.optString("name", dir.name),
                version = json.optString("version", "0"),
                description = json.optString("description", ""),
                permissions = permissions,
                hostPermissions = hostPermissions,
                contentScripts = contentScripts,
                backgroundPage = background?.optString("page")?.ifEmpty { null },
                backgroundScripts = background?.optJSONArray("scripts").toStringList(),
                backgroundServiceWorker = background?.optString("service_worker")?.ifEmpty { null },
                actionPopup = action?.optString("default_popup")?.ifEmpty { null },
                optionsPage = json.optString("options_page").ifEmpty {
                    optionsUi?.optString("page")?.ifEmpty { null }
                },
                defaultLocale = json.optString("default_locale").ifEmpty { null },
                icons = parseIcons(json.optJSONObject("icons")),
                dnrRuleResources = parseDnr(json),
                webAccessibleResources = json.optJSONArray("web_accessible_resources")
                    ?.let { arr ->
                        val list = ArrayList<String>()
                        for (i in 0 until arr.length()) {
                            val item = arr.opt(i)
                            when (item) {
                                is String -> list.add(item)
                                is JSONObject -> item.optJSONArray("resources")
                                    ?.let { r -> for (j in 0 until r.length()) list.add(r.optString(j)) }
                            }
                        }
                        list
                    } ?: emptyList()
            )
        } catch (e: Exception) {
            Log.w(TAG, "manifest.json okunamadı (${dir.name}): ${e.message}")
            null
        }
    }

    private fun parseIcons(json: JSONObject?): Map<Int, String> {
        if (json == null) return emptyMap()
        val map = HashMap<Int, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            key.toIntOrNull()?.let { map[it] = json.optString(key) }
        }
        return map
    }

    private fun parseDnr(json: JSONObject): List<String> {
        val out = ArrayList<String>()
        val dnr = json.optJSONObject("declarative_net_request") ?: return out
        val arr = dnr.optJSONArray("rule_resources") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val path = o.optString("path")
            if (path.isNotEmpty()) out.add(path)
        }
        return out
    }

    /** __MSG_anahtar__ biçimindeki adları yerelleştirme dosyasından çözer. */
    private fun resolveName(dir: File, manifest: ExtensionManifest): String =
        resolveMessage(dir, manifest, manifest.name)

    private fun resolveMessage(dir: File, manifest: ExtensionManifest, value: String): String {
        if (!value.startsWith("__MSG_")) return value
        val key = value.removePrefix("__MSG_").removeSuffix("__")
        val candidates = listOfNotNull(
            manifest.defaultLocale,
            Locale.getDefault().language,
            "en", "en_US"
        )
        for (locale in candidates) {
            for (path in listOf("_locales/$locale/messages.json", "_locales/${locale.replace('_', '-')}/messages.json")) {
                val file = File(dir, path)
                if (!file.exists()) continue
                try {
                    val json = JSONObject(file.readText())
                    val entry = json.optJSONObject(key) ?: continue
                    return entry.optString("message", value)
                } catch (e: Exception) { /* sonraki aday */ }
            }
        }
        return value.removePrefix("__MSG_").removeSuffix("__")
    }

    // ------------------------------------------------------- mağaza URL işleme

    fun extractExtensionId(input: String): String? {
        val trimmed = input.trim()
        if (Regex("^[a-p]{32}$").matches(trimmed)) return trimmed
        val match = Regex("([a-p]{32})").find(trimmed)
        if (match != null) return match.groupValues[1]
        // .../detail/<ad>/<id> biçiminde olmayan ama id içeren sorgu parametreleri
        val param = Regex("[?&]id=([a-p]{32})").find(trimmed)
        return param?.groupValues?.get(1)
    }

    // ---------------------------------------- uBlock Origin'i paketle gelen kurulum

    /** Uygulamayla birlikte gelen uBlock Origin paketini kurar (ilk açılış). */
    fun installBundledExtensions(): Int {
        val stamp = File(dataRoot, "bundled.stamp")
        val current = try {
            context.assets.open("thirdparty/manifest.json").use { it.readBytes() }
                .let { CrxReader.sha256Hex(it) }
        } catch (e: Exception) { "yok" }
        if (stamp.exists() && stamp.readText() == current && extensions.containsKey(UBO_ID)) {
            return 0
        }
        var installed = 0
        try {
            val zipBytes = context.assets.open("thirdparty/uBlock0.chromium.zip").use {
                CrxReader.readAll(it)
            }
            val target = File(extRoot, UBO_ID)
            if (target.exists()) target.deleteRecursively()
            CrxReader.extractZip(zipBytes, target)
            val manifest = readManifest(target)
            if (manifest != null) {
                val existing = extensions[UBO_ID]
                register(UBO_ID, target, manifest, fromStore = false,
                    sourceUrl = "https://github.com/gorhill/uBlock")
                extensions[UBO_ID]?.enabled = existing?.enabled ?: true
                save()
                installed = 1
                Log.i(TAG, "uBlock Origin kuruldu: ${manifest.version}")
            }
            stamp.writeText(current)
        } catch (e: Exception) {
            Log.w(TAG, "uBlock Origin kurulamadı: ${e.message}")
        }
        return installed
    }

    // --------------------------------------- MV3 declarativeNetRequest → Shield

    /** Uzantıların DNR kurallarını ANKA Shield motoruna aktarır. */
    fun applyDeclarativeRules() {
        val blocker = AdBlocker.get(context, prefs)
        val converted = ArrayList<NetRule>()
        for (ext in extensions.values) {
            if (!ext.enabled) continue
            for (path in ext.manifest.dnrRuleResources) {
                val file = File(ext.dir, path)
                if (!file.exists()) continue
                try {
                    val arr = JSONArray(file.readText())
                    for (i in 0 until arr.length()) {
                        val rule = arr.optJSONObject(i) ?: continue
                        convertDnrRule(rule)?.let { converted.add(it) }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "DNR kuralları okunamadı ($path): ${e.message}")
                }
            }
        }
        blocker.setExtensionRules(converted)
        Log.i(TAG, "${converted.size} DNR kuralı ANKA Shield'e aktarıldı")
    }

    private fun convertDnrRule(rule: JSONObject): NetRule? {
        val action = rule.optJSONObject("action") ?: return null
        val type = action.optString("type")
        val kind = when (type) {
            "block" -> 0
            "allow", "allowAllRequests" -> 1
            else -> return null           // modifyHeaders/redirect desteklenmiyor
        }
        val condition = rule.optJSONObject("condition") ?: return null
        val urlFilter = condition.optString("urlFilter")
        val regexFilter = condition.optString("regexFilter")
        if (urlFilter.isEmpty() && regexFilter.isEmpty()) return null

        var pattern = urlFilter
        var flags = 0
        if (regexFilter.isNotEmpty()) {
            pattern = regexFilter
            flags = flags or NetRule.FLAG_REGEX
        } else {
            if (pattern.startsWith("||")) {
                flags = flags or NetRule.FLAG_HOST_ANCHOR
                pattern = pattern.substring(2)
            } else if (pattern.startsWith("|")) {
                flags = flags or NetRule.FLAG_ANCHOR_START
                pattern = pattern.substring(1)
            }
            if (pattern.endsWith("|")) {
                flags = flags or NetRule.FLAG_ANCHOR_END
                pattern = pattern.dropLast(1)
            }
            if (pattern.contains('*')) flags = flags or NetRule.FLAG_WILDCARD
            if (pattern.contains('^')) flags = flags or NetRule.FLAG_SEPARATOR
        }
        if (pattern.isEmpty()) return null

        var typeMask = 0
        condition.optJSONArray("resourceTypes")?.let { arr ->
            for (i in 0 until arr.length()) {
                typeMask = typeMask or when (arr.optString(i)) {
                    "main_frame" -> NetRule.T_DOCUMENT
                    "sub_frame" -> NetRule.T_SUBDOCUMENT
                    "script" -> NetRule.T_SCRIPT
                    "image" -> NetRule.T_IMAGE
                    "stylesheet" -> NetRule.T_STYLESHEET
                    "object" -> NetRule.T_OBJECT
                    "xmlhttprequest" -> NetRule.T_XHR
                    "websocket" -> NetRule.T_WEBSOCKET
                    "font" -> NetRule.T_FONT
                    "media" -> NetRule.T_MEDIA
                    else -> NetRule.T_OTHER
                }
            }
        }
        if (typeMask == 0) typeMask = NetRule.T_ALL

        var partyMask = NetRule.PARTY_BOTH
        when (condition.optString("domainType")) {
            "firstParty" -> partyMask = NetRule.PARTY_FIRST
            "thirdParty" -> partyMask = NetRule.PARTY_THIRD
        }

        val domains = ArrayList<String>()
        condition.optJSONArray("initiatorDomains")?.let { arr ->
            for (i in 0 until arr.length()) domains.add(arr.optString(i))
        }
        condition.optJSONArray("requestDomains")?.let { arr ->
            for (i in 0 until arr.length()) {
                val d = arr.optString(i)
                if (d.isNotEmpty()) domains.add(d)
            }
        }
        return NetRule(kind, typeMask, partyMask, flags, pattern, domains)
    }

    // ------------------------------------------------------- iç sayfa için JSON

    fun toJsonArray(): JSONArray {
        val arr = JSONArray()
        for (ext in extensions.values) {
            arr.put(JSONObject().apply {
                put("id", ext.id)
                put("name", ext.name)
                put("version", ext.version)
                put("description", ext.description)
                put("enabled", ext.enabled)
                put("fromStore", ext.fromStore)
                put("manifestVersion", ext.manifestVersion)
                put("icon", ext.iconUrl() ?: "")
                put("permissions", JSONArray(ext.manifest.permissions))
                put("hostPermissions", JSONArray(ext.manifest.hostPermissions))
                put("unsupported", JSONArray(ext.unsupportedPermissions))
                put("hasPopup", !ext.manifest.actionPopup.isNullOrEmpty())
                put("hasOptions", !ext.manifest.optionsPage.isNullOrEmpty())
                put("sourceUrl", ext.sourceUrl ?: "")
                put("contentScriptCount", ext.manifest.contentScripts.size)
                put("dnrRuleFiles", JSONArray(ext.manifest.dnrRuleResources))
                put("preinstalled", ext.id == UBO_ID)
            })
        }
        return arr
    }

    /** Uzantının çalışma zamanı durumu (Extensions sayfasında gösterilir). */
    fun runtimeStatus(id: String): JSONObject = runtime.status(id)
}

// ---------------------------------------------------------------- yardımcılar

fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    val out = ArrayList<String>(length())
    for (i in 0 until length()) out.add(optString(i))
    return out
}
