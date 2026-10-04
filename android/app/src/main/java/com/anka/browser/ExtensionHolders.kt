/*
 * ANKA Browser — uzantı yöneticisi global erişimi ve webRequest kayıtları
 *
 * Java köprüsü (ExtensionApiBridge) Kotlin nesnelerine buradan erişir.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections

/** Uygulama genelinde tek ExtensionManager örneği. */
object ExtensionManagerHolder {
    @JvmField
    @Volatile
    var manager: ExtensionManager? = null
}

/**
 * Uzantıların chrome.webRequest kayıtları.
 *
 * Android WebView'de JavaScript'ten engelleme (blocking) webRequest
 * uygulanamadığı için uzantıların kaydettiği URL desenleri burada toplanır ve
 * ANKA Shield'e ek kural olarak aktarılabilir. Uzantılar sayfasında kullanıcıya
 * hangi uzantının hangi desenleri istediği gösterilir.
 */
object RuntimeRegistry {

    private val registrations = Collections.synchronizedList(ArrayList<WebRequestRegistration>())

    /**
     * Kayıtlar değiştiğinde tetiklenir; ANKA Shield kuralları bu geri çağrı
     * üzerinden yeniden hesaplanır (bkz. MainActivity: blocker.setExtensionRules).
     */
    @JvmField
    var onChange: Runnable? = null

    data class WebRequestRegistration(
        val extensionId: String,
        val event: String,
        val detailJson: String
    )

    @JvmStatic
    fun register(extensionId: String, event: String, detailJson: String) {
        // Aynı uzantı + olay için son kayıt tutulur (dosya büyümesin)
        synchronized(registrations) {
            registrations.removeAll { it.extensionId == extensionId && it.event == event }
            registrations.add(WebRequestRegistration(extensionId, event, detailJson))
        }
        onChange?.run()
    }

    @JvmStatic
    fun forExtension(extensionId: String): List<WebRequestRegistration> =
        synchronized(registrations) { registrations.filter { it.extensionId == extensionId } }

    @JvmStatic
    fun clear(extensionId: String) {
        synchronized(registrations) { registrations.removeAll { it.extensionId == extensionId } }
        onChange?.run()
    }

    /**
     * Kayıtlı webRequest desenlerinden ANKA Shield için ek kurallar üretir.
     * Yalnızca `urls` listesindeki desenler dönüştürülür; seçenekler korunur.
     */
    @JvmStatic
    fun toNetRules(): List<NetRule> {
        val rules = ArrayList<NetRule>()
        val snapshot = synchronized(registrations) { ArrayList(registrations) }
        for (registration in snapshot) {
            try {
                val entry = JSONObject(registration.detailJson)
                val filter = entry.optJSONObject("filter") ?: continue
                val urls = filter.optJSONArray("urls") ?: continue
                val types = filter.optJSONArray("types")
                var typeMask = 0
                if (types != null) {
                    for (i in 0 until types.length()) {
                        typeMask = typeMask or when (types.optString(i)) {
                            "main_frame" -> NetRule.T_DOCUMENT
                            "sub_frame" -> NetRule.T_SUBDOCUMENT
                            "script" -> NetRule.T_SCRIPT
                            "image" -> NetRule.T_IMAGE
                            "stylesheet" -> NetRule.T_STYLESHEET
                            "xmlhttprequest" -> NetRule.T_XHR
                            "font" -> NetRule.T_FONT
                            "media" -> NetRule.T_MEDIA
                            "websocket" -> NetRule.T_WEBSOCKET
                            else -> NetRule.T_OTHER
                        }
                    }
                }
                if (typeMask == 0) typeMask = NetRule.T_ALL
                for (i in 0 until urls.length()) {
                    val pattern = urls.optString(i)
                    if (pattern.isEmpty() || pattern == "<all_urls>") continue
                    var flags = 0
                    var body = pattern
                    if (body.startsWith("||")) {
                        flags = flags or NetRule.FLAG_HOST_ANCHOR
                        body = body.substring(2)
                    } else if (body.startsWith("|")) {
                        flags = flags or NetRule.FLAG_ANCHOR_START
                        body = body.substring(1)
                    }
                    if (body.endsWith("|")) {
                        flags = flags or NetRule.FLAG_ANCHOR_END
                        body = body.dropLast(1)
                    }
                    if (body.contains('*')) flags = flags or NetRule.FLAG_WILDCARD
                    if (body.contains('^')) flags = flags or NetRule.FLAG_SEPARATOR
                    if (body.isEmpty()) continue
                    rules.add(NetRule(0, typeMask, NetRule.PARTY_BOTH, flags, body.lowercase(), emptyList()))
                }
            } catch (e: Exception) {
                // bozuk kayıt — yok say
            }
        }
        return rules
    }

    @JvmStatic
    fun toJson(): JSONArray {
        val arr = JSONArray()
        val snapshot = synchronized(registrations) { ArrayList(registrations) }
        for (entry in snapshot) {
            arr.put(JSONObject().apply {
                put("extensionId", entry.extensionId)
                put("event", entry.event)
                put("detail", entry.detailJson)
            })
        }
        return arr
    }
}
