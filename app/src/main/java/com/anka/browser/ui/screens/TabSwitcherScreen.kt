package com.anka.browser.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anka.browser.data.Page
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.LetterAvatar
import com.anka.browser.ui.components.PhoenixHeader
import com.anka.browser.ui.components.domainOf

@Composable
fun TabSwitcherScreen(vm: BrowserViewModel) {
    // Hiç sekme kalmadıysa Anka ana sayfasına dön.
    LaunchedEffect(vm.tabs.isEmpty()) {
        if (vm.tabs.isEmpty()) vm.page = Page.NewTab
    }
    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("Sekmeler", "${vm.tabs.size} açık sekme · ${vm.tabs.count { it.isIncognito }} gizli")
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.newTab() }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Yeni Sekme")
            }
            OutlinedButton(onClick = { vm.newTab(incognito = true) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.VisibilityOff, null); Spacer(Modifier.width(6.dp)); Text("Gizli Sekme")
            }
        }
        if (vm.tabs.isEmpty()) {
            com.anka.browser.ui.components.EmptyState("🕊️", "Açık sekme yok", "Yeni bir sekme açın.")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(vm.tabs) { tab ->
                    val selected = tab.id == vm.activeTabId
                    Card(
                        modifier = Modifier.clickable { vm.switchTab(tab.id) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LetterAvatar(tab.title.ifBlank { tab.url }, 32, tab.isIncognito)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tab.title.ifBlank { domainOf(tab.url) }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text(domainOf(tab.url), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { vm.closeTab(tab.id) }) {
                                    Icon(Icons.Filled.Close, "Kapat", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (tab.isPinned) {
                                Spacer(Modifier.height(6.dp))
                                Text("📌 Sabitli", style = MaterialTheme.typography.labelSmall)
                            }
                            if (tab.isIncognito) {
                                Spacer(Modifier.height(6.dp))
                                Text("◆ Gizli sekme — geçmişe kaydedilmez", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
