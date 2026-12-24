package com.anka.browser.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anka.browser.data.AnkaStore
import com.anka.browser.data.FridaScript
import com.anka.browser.data.Page
import com.anka.browser.frida.FridaManager
import com.anka.browser.frida.FridaScripts
import com.anka.browser.frida.ProcInfo
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.OutlinedCard
import com.anka.browser.ui.components.PhoenixHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FridaScreen(vm: BrowserViewModel) {
    // İlk kullanım: sorumluluk reddi beyanı kabul edilmeden laboratuvar açılmaz.
    var showDisclaimer by remember { mutableStateOf(!AnkaStore.isFridaDisclaimerAccepted()) }
    if (showDisclaimer) {
        AlertDialog(
            onDismissRequest = { /* Kabul edilmeden kapatılamaz */ },
            title = { Text("Frida Lab — Sorumluluk Reddi Beyanı") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Bu laboratuvar, cihazınızda çalışan Frida araçlarını (frida-server ve frida-gadget) yönetir. " +
                            "Frida; çalışan uygulamalara bağlanarak bellek, Java sınıfı ve çağrı akışlarını izleyebilir.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Frida'yı yalnızca kendi cihazınızda ve kendi uygulamalarınızda veya açık izniniz olan " +
                            "uygulamalarda, güvenlik araştırması / hata ayıklama amacıyla kullanmalısınız.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Yetkisiz erişim, başkalarının cihazlarını/uygulamalarını izleme, DRM ve koruma önlemlerini " +
                            "aşma, oyun/uygulama hileleri ve kullanım koşullarını ihlal eden her türlü kullanım yasaktır. " +
                            "Bu özellikler, yasa ve platform kurallarına aykırı kullanımlarda hukuki sorumluluk doğurur.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Anka Browser, bu araçların kötüye kullanımından sorumlu değildir. Devam ederek yukarıdakileri kabul etmiş olursunuz.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    AnkaStore.setFridaDisclaimerAccepted()
                    showDisclaimer = false
                }) { Text("Kabul Ediyorum") }
            },
            dismissButton = {
                TextButton(onClick = { vm.page = Page.NewTab }) { Text("Vazgeç") }
            }
        )
        return
    }

    val context = LocalContext.current
    val state by FridaManager.state.collectAsState()
    var processes by remember { mutableStateOf<List<ProcInfo>>(emptyList()) }
    var procQuery by remember { mutableStateOf("") }
    var selectedScript by remember { mutableStateOf<FridaScript?>(null) }
    var editorCode by remember { mutableStateOf("") }
    var showCustom by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(selectedScript) {
        editorCode = selectedScript?.code ?: ""
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PhoenixHeader("Frida Lab", "Gömülü Frida ${FridaManager.VERSION} · eklenti gibi çalışır")

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.BugReport, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Durum", fontWeight = FontWeight.SemiBold)
                            Text(
                                "frida-server: ${if (state.serverInstalled) "kurulu" else "eksik"} · " +
                                    "gadget: ${if (state.gadgetInstalled) "kurulu" else "eksik"} · " +
                                    "sunucu: ${if (state.serverRunning) "çalışıyor (:" + 27042 + ")" else "kapalı"} · " +
                                    "gadget (kendi süreç): ${if (state.gadgetLoaded) "yüklü" else "yüklenmedi"} · " +
                                    "root: ${if (state.rooted) "evet" else "hayır"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Text(state.statusText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    if (state.downloadProgress in 0..100) {
                        LinearProgressIndicator(progress = { state.downloadProgress / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        Text("İndiriliyor: %${state.downloadProgress}", style = MaterialTheme.typography.labelMedium)
                    }
                    Row(modifier = Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = FridaManager::downloadOfficial,
                            enabled = !state.busy && !(state.serverInstalled && state.gadgetInstalled)
                        ) { Text("Frida'yı Kur") }
                        OutlinedButton(onClick = FridaManager::refresh, enabled = !state.busy) { Text("Yenile") }
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (state.serverRunning) FridaManager.stopServer() else FridaManager.startServer() },
                            enabled = !state.busy && state.serverInstalled
                        ) { Text(if (state.serverRunning) "Sunucuyu Durdur" else "Sunucuyu Başlat") }
                        OutlinedButton(
                            onClick = FridaManager::loadGadgetIntoSelf,
                            enabled = !state.busy && state.gadgetInstalled && !state.gadgetLoaded
                        ) { Text("Gadget'ı Kendi Sürece Yükle") }
                    }
                    Text(
                        "Sunucu modu root gerektirir (/data/local/tmp). Gadget modu root gerektirmez ve yalnızca Anka'nın kendi sürecini araçsallaştırır.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            item {
                OutlinedCard {
                    Text("Nasıl Kullanılır?", fontWeight = FontWeight.SemiBold)
                    Text(
                        "1) Frida'yı Kur: APK'daki gömülü asetler çıkarıldıysa gerekmez; yoksa 'Frida'yı Kur' ile indirir.\n" +
                            "2) Mod seç: Root'lu cihazda 'Sunucuyu Başlat' (frida-server, 127.0.0.1:27042). " +
                            "Root'suzsa 'Gadget'ı Kendi Sürece Yükle' — yalnızca Anka'nın kendi sürecine etki eder.\n" +
                            "3) Bağlan: Masaüstünde frida-tools kurulu olmalı. Sunucu modunda:\n" +
                            "     frida -U -p <PID> -l script.js\n" +
                            "   Gadget modunda:\n" +
                            "     frida -H 127.0.0.1:27042 -p <PID> -l script.js\n" +
                            "4) Script: 'Script Kütüphanesi'nden bir örnek seçin, 'Dosyaya Kaydet' ile kaydedin, " +
                            "komutu kopyalayıp masaüstünde çalıştırın. 'Çalışan Süreçler' listesinden PID'i bulun.\n" +
                            "Not: Bu ekran yalnızca Frida'yı yönetir; script'ler masaüstü frida istemcisiyle çalışır. " +
                            "Sadece kendi cihazınızda / izni olan uygulamalarda kullanın.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }

            item {
                OutlinedCard {
                    Text("Cihaz", fontWeight = FontWeight.SemiBold)
                    Text(FridaManager.deviceInfo(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Çalışan Süreçler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = {
                        scope.launch { processes = withContext(Dispatchers.IO) { FridaManager.listProcesses() } }
                    }) { Text("Listele") }
                }
                OutlinedTextField(
                    procQuery, { procQuery = it }, placeholder = { Text("Süreç ara (örn. com.anka)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                val shown = processes.filter { procQuery.isBlank() || it.name.contains(procQuery, ignoreCase = true) }.take(60)
                if (shown.isEmpty()) {
                    Text("Henüz liste yok. 'Listele' düğmesine dokunun.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                } else {
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        shown.forEach { p ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (p.isApp) "📱" else "⚙️")
                                Spacer(Modifier.width(8.dp))
                                Text(p.name, modifier = Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                                Text("PID ${p.pid}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Script Kütüphanesi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = {
                        selectedScript = FridaScript("custom", "Özel Script", "Kendi yazdığınız Frida JS", "", false)
                        showCustom = true
                    }) { Text("Yeni") }
                }
                Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FridaScripts.builtIn.forEach { script ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { selectedScript = script; showCustom = true }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Code, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(script.name, fontWeight = FontWeight.SemiBold)
                                    Text(script.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Filled.ChevronRight, null)
                            }
                        }
                    }
                }
            }

            if (showCustom && selectedScript != null) {
                item {
                    OutlinedCard {
                        Text(selectedScript!!.name, fontWeight = FontWeight.SemiBold)
                        Text(selectedScript!!.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = editorCode, onValueChange = { editorCode = it },
                            label = { Text("Frida JavaScript") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 320.dp),
                            minLines = 8, maxLines = 20
                        )
                        Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val f = FridaManager.saveScriptToFile(selectedScript!!.name.replace(Regex("[^A-Za-z0-9_-]"), "_"), editorCode)
                                Toast.makeText(context, if (f != null) "Kaydedildi: ${f.absolutePath}" else "Kaydedilemedi", Toast.LENGTH_SHORT).show()
                            }) { Text("Dosyaya Kaydet") }
                            OutlinedButton(onClick = {
                                val cmd = "frida -U -p <PID> -l \"${selectedScript!!.name.replace(Regex("[^A-Za-z0-9_-]"), "_")}.js\""
                                copyToClipboard(context, "Frida komutu", cmd)
                                Toast.makeText(context, "Komut kopyalandı", Toast.LENGTH_SHORT).show()
                            }) { Text("Çalıştırma Komutunu Kopyala") }
                        }
                        Text(
                            "Sunucu çalışırken masaüstü frida ile: frida -U -p <PID> -l script.js\n" +
                                "Gadget (kendi süreç) modunda 127.0.0.1:27042 üzerinden bağlanın.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }

            item {
                OutlinedCard {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Frida Konsolu", fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = FridaManager::clearLog) { Text("Temizle") }
                    }
                    if (state.logLines.isEmpty()) {
                        Text("Kayıt yok.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    } else {
                        state.logLines.takeLast(80).forEach { line ->
                            Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB9F6CA))
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }

            item {
                OutlinedCard {
                    Text("Güvenlik ve Kullanım", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Frida, yalnızca kendi cihazınızda ve izni olan uygulamalar üzerinde hata ayıklama / güvenlik araştırması için kullanılmalıdır. " +
                            "Bu laboratuvar, APK'ya gömülü resmi Frida 16.5.7 asetlerini yönetir; DRM aşımı, oyun hilesi veya yetkisiz erişim amaçlı hiçbir script içermez.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
