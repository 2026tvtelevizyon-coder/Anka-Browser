package com.anka.browser.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.PhoenixHeader

@Composable
fun DevToolsScreen(vm: BrowserViewModel) {
    var script by remember { mutableStateOf("document.title") }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.consoleLines.size) {
        if (vm.consoleLines.isNotEmpty()) listState.animateScrollToItem(vm.consoleLines.size - 1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("Geliştirici Konsolu", "Sayfa JavaScript'i çalıştırın ve çıktıları izleyin")
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = vm::pageInfo, label = { Text("Sayfa Bilgisi") })
            AssistChip(onClick = vm::clearConsole, label = { Text("Konsolu Temizle") })
            AssistChip(onClick = { script = "navigator.userAgent" }, label = { Text("User-Agent") })
            AssistChip(onClick = { script = "document.cookie" }, label = { Text("Çerezler") })
        }
        Card(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF121212))
        ) {
            if (vm.consoleLines.isEmpty()) {
                Text(
                    "Konsol boş. Sayfadaki console.log çıktuları ve komut sonuçları burada görünür.",
                    color = Color(0xFFB0BEC5), modifier = Modifier.padding(14.dp)
                )
            } else {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
                    items(vm.consoleLines) { line ->
                        Text(line, fontFamily = FontFamily.Monospace, color = Color(0xFFE8F5E9), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            OutlinedTextField(
                value = script, onValueChange = { script = it },
                label = { Text("JavaScript") }, singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { if (script.isNotBlank()) vm.evaluateInPage(script) }) {
                Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Çalıştır")
            }
        }
        Text(
            "İpucu: Sayfa console.log() çağrıları da bu konsola düşer (ContentDelegate).",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
    }
}
