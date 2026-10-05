/*
 * ANKA Browser — filtre listesi kataloğu (Kotlin)
 *
 * Her liste derleme sırasında C++ aracıyla (tools/native/filtergen) ikili
 * biçime çevrilir: assets/adblock/bin/<id>.bin. Çalışma zamanında yalnızca
 * kullanıcının açtığı listeler yüklenir.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

data class FilterList(
    val id: String,
    val name: String,
    val description: String,
    val license: String,
    val homepage: String,
    val defaultOn: Boolean,
    val category: String
)

object FilterLists {

    val ALL: List<FilterList> = listOf(
        FilterList("easylist", "EasyList",
            "Reklamları engelleyen ana liste (dünya genelinde en yaygın kullanılan liste).",
            "GPLv3 / CC BY-SA 3.0", "https://easylist.to/", true, "Reklam"),
        FilterList("turkiye-adguard", "AdGuard Türkçe",
            "Türkçe sitelerdeki reklam ve izleyiciler için yerelleştirilmiş liste.",
            "GPLv3", "https://github.com/AdguardTeam/AdguardFilters", true, "Bölgesel"),
        FilterList("easyprivacy", "EasyPrivacy",
            "İzleme sayaçları, parmak izi toplama ve analitik betikleri engeller.",
            "GPLv3 / CC BY-SA 3.0", "https://easylist.to/", true, "Gizlilik"),
        FilterList("ublock-filters", "uBlock Origin filtreleri",
            "uBlock Origin'in kendi genel amaçlı reklam listesi.",
            "GPLv3", "https://github.com/uBlockOrigin/uAssets", true, "Reklam"),
        FilterList("ublock-badware", "uBlock Badware",
            "Zararlı yazılım ve dolandırıcılık alan adlarını engeller.",
            "GPLv3", "https://github.com/uBlockOrigin/uAssets", true, "Güvenlik"),
        FilterList("ublock-privacy", "uBlock Gizlilik",
            "Gizlilik ihlallerini ve izleyicileri engeller.",
            "GPLv3", "https://github.com/uBlockOrigin/uAssets", true, "Gizlilik"),
        FilterList("ublock-quick-fixes", "uBlock Hızlı Düzeltmeler",
            "Kırılan siteler için hızlı istisna ve yama listesi.",
            "GPLv3", "https://github.com/uBlockOrigin/uAssets", true, "Reklam"),
        FilterList("ublock-mobile", "uBlock Mobil",
            "Mobil sayfalara özel engelleme kuralları.",
            "GPLv3", "https://github.com/uBlockOrigin/uAssets", true, "Mobil"),
        FilterList("ublock-unbreak", "uBlock Unbreak",
            "Engelleme nedeniyle bozulan siteleri düzeltir (istisna listesi).",
            "GPLv3", "https://github.com/uBlockOrigin/uAssets", true, "Uyumluluk"),
        FilterList("annoyances-cookies", "Çerez Uyarıları",
            "Çerez onay pencerelerini gizler (isteğe bağlı).",
            "GPLv3", "https://github.com/uBlockOrigin/uAssets", false, "Rahatsız edici"),
        FilterList("annoyances-others", "Diğer Rahatsız Ediciler",
            "Sohbet balonları, bülten pencereleri ve benzeri öğeler (isteğe bağlı).",
            "GPLv3", "https://github.com/uBlockOrigin/uAssets", false, "Rahatsız edici")
    )

    fun byId(id: String): FilterList? = ALL.firstOrNull { it.id == id }

    val defaultEnabled: Set<String> get() = ALL.filter { it.defaultOn }.map { it.id }.toSet()
}
