package com.anka.browser.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anka.browser.data.*
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BookmarksScreen(vm: BrowserViewModel) {
    var query by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("Tümü") }
    var showAdd by remember { mutableStateOf(false) }
    val folders = listOf("Tümü") + vm.bookmarks.map { it.folder }.distinct()
    val filtered = vm.bookmarks.filter {
        (folder == "Tümü" || it.folder == folder) &&
            (query.isBlank() || it.title.contains(query, true) || it.url.contains(query, true))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("Yer İmleri", "${vm.bookmarks.size} kayıtlı · klasörlü yönetim")
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            folders.forEach { f ->
                FilterChip(selected = folder == f, onClick = { folder = f }, label = { Text(f) })
            }
        }
        OutlinedTextField(
            query, { query = it }, placeholder = { Text("Yer imlerinde ara…") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        )
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Yer İmi Ekle")
            }
        }
        if (filtered.isEmpty()) {
            EmptyState("⭐", "Yer imi bulunamadı", "Yıldız simgesiyle veya buradan yer imi ekleyin.")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered) { b ->
                    UrlRow(title = b.title, url = b.url, onClick = { vm.navigate(b.url) }) {
                        IconButton(onClick = { vm.deleteBookmark(b.id) }) { Icon(Icons.Filled.Delete, "Sil", modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var title by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var fold by remember { mutableStateOf("Genel") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Yer İmi Ekle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Başlık") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("URL") }, singleLine = true)
                    OutlinedTextField(fold, { fold = it }, label = { Text("Klasör") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { if (title.isNotBlank() && url.isNotBlank()) { vm.addBookmark(title, url, fold.ifBlank { "Genel" }); showAdd = false } }) { Text("Ekle") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Vazgeç") } }
        )
    }
}

@Composable
fun HistoryScreen(vm: BrowserViewModel) {
    var query by remember { mutableStateOf("") }
    val filtered = vm.history.filter { query.isBlank() || it.title.contains(query, true) || it.url.contains(query, true) }
    val fmt = SimpleDateFormat("d MMM HH:mm", Locale("tr"))
    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("Geçmiş", "Gizli sekmeler geçmişe kaydedilmez")
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                query, { query = it }, placeholder = { Text("Geçmişte ara…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = vm::clearHistory, enabled = vm.history.isNotEmpty()) { Text("Tümünü Sil") }
        }
        if (filtered.isEmpty()) {
            EmptyState("🕘", "Geçmiş boş", "Ziyaret ettiğiniz sayfalar burada görünür.")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered) { h ->
                    UrlRow(title = h.title, url = h.url, onClick = { vm.openHistoryEntry(h) }) {
                        Text(fmt.format(Date(h.time)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton(onClick = { vm.deleteHistoryEntry(h.id) }) { Icon(Icons.Filled.Delete, "Sil", modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(vm: BrowserViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("İndirilenler", "Dosyalar uygulama klasöründe saklanır")
        if (vm.downloads.isEmpty()) {
            EmptyState("⬇️", "Henüz indirme yok", "İndirilen dosyalar burada listelenir.")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
                items(vm.downloads) { d ->
                    Card(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Icon(Icons.Filled.Download, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d.filename, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(d.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                Text(d.status, style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { vm.openDownload(d) }) { Icon(Icons.Filled.OpenInNew, "Aç") }
                            IconButton(onClick = { vm.deleteDownload(d.id) }) { Icon(Icons.Filled.Delete, "Sil") }
                        }
                    }
                }
            }
        }
    }
}
