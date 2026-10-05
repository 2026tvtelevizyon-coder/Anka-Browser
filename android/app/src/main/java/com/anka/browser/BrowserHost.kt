/*
 * ANKA Browser — tarayıcı ana bilgisayarı arayüzü (Kotlin)
 *
 * Uzantı çalışma zamanı, chrome.tabs.* API'lerini uygulamak için bu arayüzü
 * kullanır. MainActivity bu arayüzü uygular; böylece uzantı motoru ile
 * arayüz arasında sıkı bir bağımlılık oluşmaz.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject

object BrowserHost {

    @Volatile
    var impl: HostImpl? = null

    interface HostImpl {
        /** Tüm sekmelerin JSON listesi (chrome.tabs.query sonucu). */
        fun tabsJson(): JSONArray

        /** Etkin sekmenin JSON gösterimi. */
        fun currentTabJson(): JSONObject

        /** Etkin sekme kimliği. */
        fun currentTabId(): String

        /** Yeni sekme açar; sekme kimliğini döndürür. */
        fun createTab(url: String, foreground: Boolean): String

        /** Sekmeyi günceller (url verilirse o adrese gider). */
        fun updateTab(id: String, url: String?)

        /** Sekmeyi kapatır. */
        fun closeTab(id: String)

        /** Sekmeyi yeniler. */
        fun reloadTab(id: String)

        /** Sekmenin WebView'i. */
        fun webViewForTab(id: String): WebView?

        /** Sekmede JavaScript çalıştırır. */
        fun evaluateInTab(id: String, script: String)

        /** Uzantı açılır penceresini gösterir. */
        fun openExtensionPopup(extId: String)

        /** Adresi yeni sekmede açar (iç sayfalar dahil). */
        fun openUrl(url: String)

        /** Sekme listesi değiştiğinde uzantılara haber verilir. */
        fun notifyTabsChanged()
    }
}
