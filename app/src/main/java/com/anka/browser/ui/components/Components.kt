package com.anka.browser.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anka.browser.data.TabData

fun domainOf(url: String): String = url
    .removePrefix("https://").removePrefix("http://").removePrefix("anka://")
    .substringBefore('/').ifBlank { url }

fun colorFor(seed: String): Color {
    val palette = listOf(0xFF4285F4, 0xFFEA4335, 0xFFFBBC04, 0xFF34A853, 0xFF9C27B0, 0xFF00ACC1, 0xFFFB8C00, 0xFF5E35B1)
    return Color(palette[seed.hashCode().mod(palette.size)])
}

@Composable
fun LetterAvatar(text: String, size: Int = 40, incognito: Boolean = false) {
    Box(
        modifier = Modifier.size(size.dp).clip(CircleShape)
            .background(if (incognito) Color(0xFF37474F) else colorFor(text)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.take(1).uppercase(),
            color = Color.White, fontWeight = FontWeight.Bold,
            fontSize = (size / 2.2).dp, maxLines = 1
        )
    }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun EmptyState(iconText: String, title: String, message: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(iconText, fontSize = 44.sp)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun UrlRow(
    title: String, url: String, incognito: Boolean = false,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LetterAvatar(title.ifBlank { url }, 36, incognito)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title.ifBlank { domainOf(url) }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(domainOf(url), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { trailing() }
    }
}

@Composable
fun PhoenixHeader(title: String, subtitle: String? = null) {
    Box(
        modifier = Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(Color(0xFFFF6D00), Color(0xFFD84315), Color(0xFF7C1D2E))))
            .padding(horizontal = 16.dp, vertical = 18.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔥", fontSize = 26.sp)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
            }
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, color = Color(0xFFFFE0B2), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun OutlinedCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) { Column(modifier = Modifier.padding(14.dp), content = content) }
}
