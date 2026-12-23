package com.anka.browser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anka.browser.data.AppSettings
import com.anka.browser.data.SearchEngines
import com.anka.browser.data.Themes
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.PhoenixHeader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: BrowserViewModel) {
    var showClearConfirm by remember { mutableStateOf(false) }
    var engineExpanded by remember { mutableStateOf(false) }
    val s = vm.settings

    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("Ayarlar", "Görünüm, gizlilik ve motor seçenekleri")
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Text("Tema", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
                    Themes.all.forEach { t ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier.size(52.dp).clip(CircleShape)
                                    .background(Color(t.primary))
                                    .border(if (s.themeId == t.id) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    .clickable { vm.updateSettings(s.copy(themeId = t.id)) },
                                contentAlignment = Alignment.Center
                            ) { Text("A", color = Color.White, fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.height(6.dp))
                            Text(t.name, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            item {
                Text("Arama Motoru", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                ExposedDropdownMenuBox(expanded = engineExpanded, onExpandedChange = { engineExpanded = it }) {
                    OutlinedTextField(
                        value = SearchEngines.name(s.searchEngine), onValueChange = {}, readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = engineExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor()
                    )
                    ExposedDropdownMenu(expanded = engineExpanded, onDismissRequest = { engineExpanded = false }) {
                        SearchEngines.all.forEach { (id, pair) ->
                            DropdownMenuItem(
                                text = { Text(pair.first) },
                                onClick = { vm.updateSettings(s.copy(searchEngine = id)); engineExpanded = false }
                            )
                        }
                    }
                }
            }

            item {
                Text("Ana Sayfa", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    FilterChip(s.homepage == "anka://newtab", { vm.updateSettings(s.copy(homepage = "anka://newtab")) }, { Text("Yeni Sekme") })
                    FilterChip(s.homepage == "https://www.google.com", { vm.updateSettings(s.copy(homepage = "https://www.google.com")) }, { Text("Google") })
                    FilterChip(s.homepage == "https://duckduckgo.com", { vm.updateSettings(s.copy(homepage = "https://duckduckgo.com")) }, { Text("DuckDuckGo") })
                }
            }

            item {
                Text("Tarama", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                SettingSwitch(Icons.Filled.DesktopWindows, "Masaüstü görünümü", "Yeni sekmeler masaüstü sitesini açar", s.desktopMode) {
                    vm.updateSettings(s.copy(desktopMode = it))
                }
                SettingSwitch(Icons.Filled.Shield, "Reklam engelleyici", "Yaygın izleme alan adlarını engeller", s.adBlock) {
                    vm.updateSettings(s.copy(adBlock = it))
                }
                SettingSwitch(Icons.Filled.Bookmark, "Yer imleri çubuğu", "Sayfanın altında yer imlerini göster", s.showBookmarksBar) {
                    vm.updateSettings(s.copy(showBookmarksBar = it))
                }
                SettingSwitch(Icons.Filled.BugReport, "Frida otomatik başlat", "Açılışta Frida Lab durumunu yeniler", s.fridaAutoStart) {
                    vm.updateSettings(s.copy(fridaAutoStart = it))
                }
            }

            item {
                Text("Yazı Ölçeği", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = s.fontScale, onValueChange = { vm.updateSettings(s.copy(fontScale = it)) },
                    valueRange = 0.85f..1.35f, steps = 4
                )
                Text("${(s.fontScale * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            }

            item {
                Text("Veri", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { showClearConfirm = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Filled.DeleteForever, null); Spacer(Modifier.width(8.dp)); Text("Geçmiş, Sekmeler ve Çerezleri Temizle")
                }
            }

            item {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Hakkında", fontWeight = FontWeight.SemiBold)
                        Text("Anka Browser v1.0.0")
                        Text("Motor: Mozilla GeckoView 138 (Firefox)")
                        Text("Frida Lab: Frida 16.5.7 (gömülü)")
                        Text("Platform: Android 8.0+ (API 26+) · arm64 / x86_64")
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Veriler temizlensin mi?") },
            text = { Text("Geçmiş, açık sekmeler ve çerezler silinecek. Yer imleri korunur.") },
            confirmButton = {
                TextButton(onClick = { vm.clearData(); showClearConfirm = false }) { Text("Temizle") }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Vazgeç") } }
        )
    }
}

@Composable
private fun SettingSwitch(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Suppress("unused")
private fun dummy() = AppSettings()
