package com.anka.browser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anka.browser.data.Page
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.LetterAvatar
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NewTabScreen(vm: BrowserViewModel) {
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = Date() } }

    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 5..11 -> "Günaydın"
        in 12..17 -> "İyi günler"
        in 18..22 -> "İyi akşamlar"
        else -> "İyi geceler"
    }
    val dateStr = SimpleDateFormat("d MMMM yyyy, EEEE", Locale("tr")).format(now)
    val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFFFF6D00), Color(0xFFD84315), Color(0xFF5D1A1A))))
                .padding(20.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🔥", fontSize = 30.sp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Anka Browser", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("Firefox motoru · Frida Lab hazır", style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFE0B2))
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(greeting, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                Text(dateStr, color = Color(0xFFFFCC80))
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Ara veya URL yaz…") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, "Ara") },
                    trailingIcon = {
                        IconButton(onClick = { if (query.isNotBlank()) vm.navigate(query) }) {
                            Icon(Icons.Filled.ArrowForward, "Git")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (query.isNotBlank()) vm.navigate(query) }),
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.95f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.9f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Hızlı Erişim", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { showAdd = true }) { Text("Kısayol Ekle") }
                }
            }
            item {
                val chunks = vm.shortcuts.chunked(3)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    chunks.forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowItems.forEach { sc ->
                                Card(
                                    modifier = Modifier.weight(1f).clickable { vm.navigate(sc.url) },
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(android.graphics.Color.parseColor(sc.bg))),
                                            contentAlignment = Alignment.Center
                                        ) { Text(sc.char, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                                        Spacer(Modifier.height(6.dp))
                                        Text(sc.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            if (vm.bookmarks.isNotEmpty()) {
                item { Text("Yer İmleri", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                items(vm.bookmarks.take(6)) { b ->
                    com.anka.browser.ui.components.UrlRow(
                        title = b.title, url = b.url, onClick = { vm.navigate(b.url) }
                    ) {
                        IconButton(onClick = { vm.deleteBookmark(b.id) }) { Icon(Icons.Filled.Delete, "Sil", modifier = Modifier.size(18.dp)) }
                    }
                }
            }

            item {
                Text("Uygulama", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickLink(Icons.Filled.BugReport, "Frida Lab — gömülü Frida") { vm.setPage(Page.Frida) }
                    QuickLink(Icons.Filled.Terminal, "Geliştirici Konsolu") { vm.setPage(Page.DevTools) }
                    QuickLink(Icons.Filled.Extension, "Eklentiler (JS)") { vm.setPage(Page.Extensions) }
                    QuickLink(Icons.Filled.Download, "İndirilenler") { vm.setPage(Page.Downloads) }
                    QuickLink(Icons.Filled.History, "Geçmiş") { vm.setPage(Page.History) }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Kısayol Ekle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Ad") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("URL") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { if (name.isNotBlank() && url.isNotBlank()) { vm.addShortcut(name, url); showAdd = false } }) { Text("Ekle") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Vazgeç") } }
        )
    }
}

@Composable
private fun QuickLink(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(14.dp)) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(label, fontWeight = FontWeight.Medium)
        }
    }
}
