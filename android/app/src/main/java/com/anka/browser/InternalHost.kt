/*
 * ANKA Browser — iç sayfa ana bilgisayarı arayüzü (Kotlin)
 *
 * İç sayfaların JavaScript köprüsü (AnkaJsBridge) tarayıcı arayüzünü bu arayüz
 * üzerinden yönetir. MainActivity bu arayüzü uygular.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

interface InternalHost {
    /** Adresi yeni sekmede açar. */
    fun openUrlInNewTab(url: String)

    /** Etkin sekmeyi verilen adrese götürür. */
    fun navigateCurrentTab(url: String)

    /** Tarayıcı arayüzünü (tema, araç çubuğu konumu, sekme başlıkları) yeniler. */
    fun refreshChrome()

    /** Uzantı açılır penceresini gösterir. */
    fun showExtensionPopup(extensionId: String)

    /** Uzantılar değişti (kuruldu/kaldırıldı) — çalışma zamanını güncelle. */
    fun didChangeExtensions()

    /** Dosya seçici ile uzantı yükleme akışını başlatır. */
    fun pickExtensionFile()

    /** Filtre listeleri değişti — ANKA Shield'i yeniden yükle. */
    fun reloadFilterEngine()

    /** İndirilenler sayfasından dosya açma. */
    fun openDownloadedFile(path: String, mime: String)

    /** Sekme listesi anlık görüntüsü (iç sayfalar için). */
    fun openTabsJson(): String

    /** Etkin sekmeyi kapatır. */
    fun closeCurrentTab()

    /** Geçerli sekmeyi paylaşır. */
    fun shareCurrentUrl()
}

/** Global erişim — MainActivity örneği buraya kaydolur. */
object InternalHostHolder {
    @Volatile
    var impl: InternalHost? = null
}
