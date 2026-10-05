/*
 * ANKA Browser — uzantı veri modeli (Kotlin)
 *
 * Chrome Uzantı API'sinin ANKA tarafından desteklenen alt kümesinin modeli.
 * manifest.json (v2 ve v3) okunur; desteklenmeyen izinler kullanıcıya açıkça
 * raporlanır (bkz. ExtensionManager.unsupportedPermissions).
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import java.io.File

/** İçerik betiği tanımı (manifest content_scripts girdisi). */
data class ContentScriptSpec(
    val matches: List<String>,
    val excludeMatches: List<String>,
    val js: List<String>,
    val css: List<String>,
    val runAt: String,          // document_start | document_end | document_idle
    val allFrames: Boolean
)

/** Uzantı manifestosunun ANKA'nın ilgilendiği alanları. */
data class ExtensionManifest(
    val manifestVersion: Int,
    val name: String,
    val version: String,
    val description: String,
    val permissions: List<String>,
    val hostPermissions: List<String>,
    val contentScripts: List<ContentScriptSpec>,
    val backgroundPage: String?,
    val backgroundScripts: List<String>,
    val backgroundServiceWorker: String?,
    val actionPopup: String?,
    val optionsPage: String?,
    val defaultLocale: String?,
    val icons: Map<Int, String>,
    val dnrRuleResources: List<String>,
    val webAccessibleResources: List<String>
)

/** Kurulu bir uzantı. */
data class Extension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val dir: File,
    val manifest: ExtensionManifest,
    var enabled: Boolean,
    val fromStore: Boolean,
    val installedAt: Long,
    val iconPath: String?,
    val sourceUrl: String?,
    val unsupportedPermissions: List<String>,
    val manifestVersion: Int
) {
    /** Arka plan sayfasının uzantı içindeki yolu (yoksa null). */
    val backgroundPath: String?
        get() = manifest.backgroundPage
            ?: manifest.backgroundServiceWorker
            ?: if (manifest.backgroundScripts.isNotEmpty()) "__anka_background.html" else null

    fun iconUrl(): String? = iconPath?.let { "ext-icon/${id}/$it" }
}
