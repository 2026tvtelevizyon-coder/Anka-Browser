package com.anka.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.anka.browser.data.Themes

@Composable
fun AnkaTheme(themeId: String, content: @Composable () -> Unit) {
    val t = Themes.get(themeId)
    val scheme = if (t.isDark) {
        darkColorScheme(
            primary = Color(t.primary), onPrimary = Color(t.onPrimary),
            background = Color(t.background), surface = Color(t.surface),
            onSurface = Color(t.onSurface), surfaceVariant = Color(t.surfaceVariant),
            onSurfaceVariant = Color(t.onSurfaceVariant), outline = Color(t.outline)
        )
    } else {
        lightColorScheme(
            primary = Color(t.primary), onPrimary = Color(t.onPrimary),
            background = Color(t.background), surface = Color(t.surface),
            onSurface = Color(t.onSurface), surfaceVariant = Color(t.surfaceVariant),
            onSurfaceVariant = Color(t.onSurfaceVariant), outline = Color(t.outline)
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Suppress("unused")
@Composable
fun rememberIsDark(themeId: String): Boolean = Themes.get(themeId).isDark || isSystemInDarkTheme()
