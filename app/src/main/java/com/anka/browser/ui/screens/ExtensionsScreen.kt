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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anka.browser.data.AnkaStore
import com.anka.browser.data.ExtensionItem
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.PhoenixHeader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsScreen(vm: BrowserViewModel) {
    var editing by remember { mutableStateOf<ExtensionItem?>(null) }
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("Eklentiler", "Sayfaya JS enjekte eden yerel eklentiler")
        Row(modifier = Modifier.padding(12.dp)) {
            Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Yeni JS Eklentisi")
            }
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
}
