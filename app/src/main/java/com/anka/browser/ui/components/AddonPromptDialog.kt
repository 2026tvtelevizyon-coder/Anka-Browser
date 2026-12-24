package com.anka.browser.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anka.browser.state.BrowserViewModel

/**
 * AMO'dan "Yükle"ye basınca çıkan onay ekranı. "Ekle" denirse eklenti
 * tarayıcıya eklenir; "İptal" denirse kurulum reddedilir.
 */
@Composable
fun AddonPromptDialogs(vm: BrowserViewModel) {
    val state by vm.addonManager.state.collectAsState()

    state.pendingInstall?.let { prompt ->
        AlertDialog(
            onDismissRequest = { vm.addonManager.resolveInstallPrompt(false) },
            title = {
                Text(
                    if (prompt.name.isBlank()) "Eklenti Ekleniyor" else prompt.name,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (prompt.version.isNotBlank()) {
                        Text("Sürüm: ${prompt.version}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (prompt.description.isNotBlank()) {
                        Text(prompt.description, style = MaterialTheme.typography.bodySmall)
                    }
                    if (prompt.permissions.isNotEmpty()) {
                        PermissionSection("İstenen izinler:", prompt.permissions)
                    }
                    if (prompt.origins.isNotEmpty()) {
                        PermissionSection("Erişilecek siteler:", prompt.origins)
                    }
                    if (prompt.dataCollection.isNotEmpty()) {
                        PermissionSection("Toplanacak veriler:", prompt.dataCollection)
                    }
                    Text(
                        "Bu eklentiyi ekleyerek izinleri kabul etmiş olursunuz.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { vm.addonManager.resolveInstallPrompt(true) }) { Text("Ekle") }
            },
            dismissButton = {
                TextButton(onClick = { vm.addonManager.resolveInstallPrompt(false) }) { Text("İptal") }
            }
        )
    }

    state.pendingUpdate?.let { prompt ->
        AlertDialog(
            onDismissRequest = { vm.addonManager.resolveUpdatePrompt(false) },
            title = { Text("Eklenti Güncelleniyor", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${prompt.name} v${prompt.version}", fontWeight = FontWeight.SemiBold)
                    if (prompt.newPermissions.isNotEmpty()) {
                        PermissionSection("Yeni izinler:", prompt.newPermissions)
                    }
                    if (prompt.newOrigins.isNotEmpty()) {
                        PermissionSection("Yeni siteler:", prompt.newOrigins)
                    }
                    if (prompt.newDataCollection.isNotEmpty()) {
                        PermissionSection("Yeni veri toplama:", prompt.newDataCollection)
                    }
                    Text(
                        "Güncelleme, yukarıdaki yeni izinleri isteyebilir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { vm.addonManager.resolveUpdatePrompt(true) }) { Text("Güncelle") }
            },
            dismissButton = {
                TextButton(onClick = { vm.addonManager.resolveUpdatePrompt(false) }) { Text("İptal") }
            }
        )
    }
}

@Composable
private fun PermissionSection(title: String, items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        items.forEach { item ->
            Text("• $item", style = MaterialTheme.typography.bodySmall)
        }
    }
}
