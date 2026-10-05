/*
 * ANKA Browser — tema yöneticisi (Kotlin)
 *
 * Mevcut ANKA web arayüzündeki renk paletleriyle (Chrome Klasik Açık, Chrome
 * Koyu, Anka Ateşi, Gece Mavisi) uyumlu bir palet sağlar. Palet hem yerel
 * tarayıcı arayüzüne (XML) hem de iç sayfalara (CSS değişkenleri) uygulanır.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

data class AnkaTheme(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val toolbarBg: Int,
    val tabStripBg: Int,
    val tabActiveBg: Int,
    val omniboxBg: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val border: Int,
    val pageBg: Int
)

object ThemeManager {

    val ALL = listOf(
        AnkaTheme("light", "Chrome Klasik Açık", false, 0xFFFFFFFF.toInt(), 0xFFDFE1E5.toInt(),
            0xFFFFFFFF.toInt(), 0xFFF1F3F4.toInt(), 0xFF202124.toInt(), 0xFF5F6368.toInt(),
            0xFF1A73E8.toInt(), 0xFFE8EAED.toInt(), 0xFFFFFFFF.toInt()),
        AnkaTheme("dark", "Chrome Koyu Mod", true, 0xFF2B2B2B.toInt(), 0xFF1F1F1F.toInt(),
            0xFF2B2B2B.toInt(), 0xFF1F1F1F.toInt(), 0xFFE8EAED.toInt(), 0xFF9AA0A6.toInt(),
            0xFF8AB4F8.toInt(), 0xFF3C4043.toInt(), 0xFF202124.toInt()),
        AnkaTheme("anka-phoenix", "Anka Ateşi (Özel)", true, 0xFF291418.toInt(),
            0xFF1A0C0E.toInt(), 0xFF291418.toInt(), 0xFF1B0E11.toInt(), 0xFFFFF1F2.toInt(),
            0xFFFCA5A5.toInt(), 0xFFFF6D00.toInt(), 0xFF3D151D.toInt(), 0xFF180B0D.toInt()),
        AnkaTheme("midnight", "Gece Mavisi", true, 0xFF1E293B.toInt(), 0xFF0F172A.toInt(),
            0xFF1E293B.toInt(), 0xFF0F172A.toInt(), 0xFFF8FAFC.toInt(), 0xFF94A3B8.toInt(),
            0xFF38BDF8.toInt(), 0xFF334155.toInt(), 0xFF0F172A.toInt())
    )

    fun byId(id: String): AnkaTheme = ALL.firstOrNull { it.id == id } ?: ALL[0]

    /** "system" seçiliyse cihazın karanlık moduna göre karar verir. */
    fun resolve(context: Context, prefs: Prefs): AnkaTheme {
        val id = prefs.theme
        if (id == "system") {
            val night = (context.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            return byId(if (night) "dark" else "light")
        }
        return byId(id)
    }

    fun isDark(context: Context, prefs: Prefs): Boolean = resolve(context, prefs).isDark

    /** İç sayfalara aktarılan CSS değişkenleri. */
    fun cssVariables(theme: AnkaTheme): String = buildString {
        append("--anka-toolbar:").append(hex(theme.toolbarBg)).append(';')
        append("--anka-tabstrip:").append(hex(theme.tabStripBg)).append(';')
        append("--anka-tab-active:").append(hex(theme.tabActiveBg)).append(';')
        append("--anka-omnibox:").append(hex(theme.omniboxBg)).append(';')
        append("--anka-text:").append(hex(theme.textPrimary)).append(';')
        append("--anka-text-dim:").append(hex(theme.textSecondary)).append(';')
        append("--anka-accent:").append(hex(theme.accent)).append(';')
        append("--anka-border:").append(hex(theme.border)).append(';')
        append("--anka-page:").append(hex(theme.pageBg)).append(';')
        append("--anka-scheme:").append(if (theme.isDark) "dark" else "light").append(';')
    }

    private fun hex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)

    /** Renk açık mı? (metin rengi seçimi için) */
    fun isLight(color: Int): Boolean {
        val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
        return (0.299 * r + 0.587 * g + 0.114 * b) > 186
    }
}
