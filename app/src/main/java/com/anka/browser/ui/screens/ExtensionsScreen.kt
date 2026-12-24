package com.anka.browser.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anka.browser.data.AnkaStore
import com.anka.browser.data.ExtensionItem
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.AddonPromptDialogs
import com.anka.browser.ui.components.PhoenixHeader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsScreen(vm: BrowserViewModel) {
    var editing by remember { mutableStateOf<ExtensionItem?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    val addons by vm.addonManager.state.collectAsState()
    var amoQuery by remember { mutableStateOf("") }
    var directUrl by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.addonManager.refreshInstalled() }

    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("Eklentiler", "Mozilla mağazasından (AMO) WebExtension kurun")
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ---- Mozilla Mağazası (AMO) ----
            item {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Icon(Icons.Filled.Store, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text("Mozilla Eklenti Mağazası", fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Eklenti kurmak için Firefox'un kendi mağazasını açın: eklentiyi seçin, " +
                                "\"Yükle\"ye basın, çıkan onay ekranında \"Ekle\" deyin. " +
                                "Kurulum, GeckoView tarafından imzası doğrulanarak yapılır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { vm.navigate("https://addons.mozilla.org/tr/firefox/") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Store, null)
                            Spacer(Modifier.width(8.dp))
                            Text("addons.mozilla.org'ta Eklenti Kur")
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("veya hızlı arama:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = amoQuery,
                                onValueChange = { amoQuery = it },
                                placeholder = { Text("Eklenti ara (örn. uBlock, Dark Reader)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { if (amoQuery.isNotBlank()) vm.addonManager.searchAmo(amoQuery) },
                                enabled = !addons.searching
                            ) { Text(if (addons.searching) "Aranıyor..." else "Ara") }
                        }
                        Row(modifier = Modifier.padding(top = 8.dp)) {
                            TextButton(onClick = { vm.addonManager.refreshInstalled() }) {
                                Text("Kuruluları Yenile")
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = directUrl,
                            onValueChange = { directUrl = it },
                            placeholder = { Text("Doğrudan: AMO sayfası veya .xpi URL'si") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.padding(top = 8.dp)) {
                            Button(
                                onClick = {
                                    if (directUrl.contains(".xpi") || directUrl.contains("/downloads/")) {
                                        vm.addonManager.installFromUrl(directUrl)
                                    } else if (directUrl.contains("addons.mozilla.org")) {
                                        vm.addonManager.installFromAmoPageUrl(directUrl)
                                    }
                                },
                                enabled = directUrl.isNotBlank() && !addons.busy
                            ) { Text("Doğrudan Kur") }
                        }
                        Text(addons.statusText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }

            // ---- Arama sonuçları ----
            if (addons.searchResults.isNotEmpty()) {
                item { Text("Arama Sonuçları", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                items(addons.searchResults, key = { it.guid }) { r ->
                    Card(shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(r.name, fontWeight = FontWeight.SemiBold)
                            if (r.summary.isNotBlank()) {
                                Text(r.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
                            }
                            Row(modifier = Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip(onClick = {}, label = { Text("v${r.version}") })
                                Spacer(Modifier.weight(1f))
                                Button(
                                    onClick = { vm.addonManager.installSearchResult(r) },
                                    enabled = !addons.busy
                                ) { Text("Kur") }
                            }
                        }
                    }
                }
            }

            // ---- Kurulu WebExtension'lar ----
            item { Text("Kurulu WebExtension'lar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            if (addons.installed.isEmpty()) {
                item {
                    Text(
                        "Henüz WebExtension kurulu değil. Yukarıdan AMO'da arama yapın.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(addons.installed, key = { it.id }) { ext ->
                    Card(shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(ext.name, fontWeight = FontWeight.SemiBold)
                            Text("v${ext.version} · ${ext.id}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (ext.description.isNotBlank()) {
                                Text(ext.description, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            }
                            Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { vm.addonManager.setEnabled(ext, true) }, enabled = !addons.busy) { Text("Etkinleştir") }
                                OutlinedButton(onClick = { vm.addonManager.setEnabled(ext, false) }, enabled = !addons.busy) { Text("Devre Dışı") }
                                TextButton(onClick = { vm.addonManager.uninstall(ext) }, enabled = !addons.busy) { Text("Kaldır") }
                            }
                        }
                    }
                }
            }

            // ---- Kayıt (log) ----
            if (addons.logLines.isNotEmpty()) {
                item {
                    Card(shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Eklenti Günlüğü", fontWeight = FontWeight.SemiBold)
                            addons.logLines.takeLast(30).forEach { line ->
                                Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            // ---- Yerel JS eklentiler ----
            item {
                Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Yerel JS Eklentiler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Button(onClick = { showAdd = true }) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Yeni JS Eklentisi")
                    }
                }
                Text(
                    "Sayfaya JS enjekte eden yerel eklentiler (GeckoView 138'de evaluateJS yok; enjeksiyon şu an devre dışıdır).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(vm.extensions) { ext ->
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Icon(Icons.Filled.Extension, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ext.name, fontWeight = FontWeight.SemiBold)
                                Text(ext.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = ext.enabled, onCheckedChange = { vm.toggleExtension(ext.id) })
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Eşleşme: ${ext.matchPattern}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editing = ext }) { Text("Düzenle") }
                            if (!ext.builtIn) {
                                TextButton(onClick = { vm.deleteExtension(ext.id) }) { Text("Sil") }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    val target = editing ?: if (showAdd) ExtensionItem(AnkaStore.newId("ext"), "", "", "*://*/*", "", true, false) else null
    if (target != null) {
        var name by remember(target.id) { mutableStateOf(target.name) }
        var desc by remember(target.id) { mutableStateOf(target.description) }
        var match by remember(target.id) { mutableStateOf(target.matchPattern) }
        var code by remember(target.id) { mutableStateOf(target.code) }
        AlertDialog(
            onDismissRequest = { editing = null; showAdd = false },
            title = { Text(if (target.builtIn) "Eklentiyi Görüntüle" else "Eklenti Düzenle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Ad") }, singleLine = true, enabled = !target.builtIn)
                    OutlinedTextField(desc, { desc = it }, label = { Text("Açıklama") }, singleLine = true, enabled = !target.builtIn)
                    OutlinedTextField(match, { match = it }, label = { Text("Eşleşme deseni (örn. *://*.example.com/*)") }, singleLine = true, enabled = !target.builtIn)
                    OutlinedTextField(code, { code = it }, label = { Text("JavaScript") }, minLines = 6, maxLines = 14, enabled = !target.builtIn)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (!target.builtIn && name.isNotBlank()) {
                        vm.saveExtension(target.copy(name = name, description = desc, matchPattern = match, code = code))
                    }
                    editing = null; showAdd = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { editing = null; showAdd = false }) { Text("Kapat") } }
        )
    }

    // AMO'dan "Yükle"ye basınca çıkan kurulum onay ekranı
    AddonPromptDialogs(vm)
}
