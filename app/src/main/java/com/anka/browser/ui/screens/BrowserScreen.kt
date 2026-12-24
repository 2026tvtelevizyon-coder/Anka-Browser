package com.anka.browser.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.anka.browser.data.Page
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.components.AddonPromptDialogs
import com.anka.browser.ui.components.LetterAvatar
import com.anka.browser.ui.components.domainOf
import org.mozilla.geckoview.GeckoView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(vm: BrowserViewModel) {
    // Hiç sekme kalmadıysa Anka ana sayfasına dön.
    LaunchedEffect(vm.tabs.isEmpty()) {
        if (vm.tabs.isEmpty()) vm.page = Page.NewTab
    }
    val tab = vm.activeTab ?: return
    val state = vm.activeState
    var omniboxText by remember(tab.id) { mutableStateOf(tab.url) }
    var showMenu by remember { mutableStateOf(false) }
    var chromeHidden by remember { mutableStateOf(false) }

    LaunchedEffect(state?.url) {
        omniboxText = state?.url ?: tab.url
    }

    // Menüdeki eklenti araçları için kurulu eklentileri tazele.
    LaunchedEffect(Unit) { vm.addonManager.refreshInstalled() }
    val addonsState by vm.addonManager.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        // ---- Sekmeler en üstte ----
        if (!chromeHidden) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                vm.tabs.forEach { t ->
                    val selected = t.id == vm.activeTabId
                    InputChip(
                        selected = selected,
                        onClick = { vm.switchTab(t.id) },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (t.isIncognito) Icon(Icons.Filled.VisibilityOff, null, modifier = Modifier.size(14.dp))
                                else LetterAvatar(t.title.ifBlank { t.url }, 18, false)
                                Spacer(Modifier.width(4.dp))
                                Text(t.title.ifBlank { domainOf(t.url) }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                            }
                        },
                        trailingIcon = {
                            IconButton(modifier = Modifier.size(16.dp), onClick = { vm.closeTab(t.id) }) {
                                Icon(Icons.Filled.Close, "Kapat", modifier = Modifier.size(14.dp))
                            }
                        }
                    )
                }
                IconButton(onClick = { vm.newTab() }) { Icon(Icons.Filled.Add, "Yeni sekme") }
            }
        }

        // ---- Üst araç çubuğu + adres çubuğu (web alanı için yer açar) ----
        if (!chromeHidden) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { vm.goBack() }, enabled = state?.canGoBack == true) {
                    Icon(Icons.Filled.ArrowBack, "Geri")
                }
                IconButton(onClick = { vm.goForward() }, enabled = state?.canGoForward == true) {
                    Icon(Icons.Filled.ArrowForward, "İleri")
                }
                IconButton(onClick = { if (state?.isLoading == true) vm.stopLoading() else vm.reload() }) {
                    Icon(if (state?.isLoading == true) Icons.Filled.Close else Icons.Filled.Refresh, "Yenile / Durdur")
                }
                OutlinedTextField(
                    value = omniboxText,
                    onValueChange = { omniboxText = it },
                    placeholder = { Text("${com.anka.browser.data.SearchEngines.name(vm.settings.searchEngine)} ile ara veya URL yaz") },
                    singleLine = true,
                    leadingIcon = {
                        if (tab.isIncognito) Icon(Icons.Filled.VisibilityOff, "Gizli sekme")
                        else if (state?.isSecure == true) Icon(Icons.Filled.Lock, "Güvenli")
                        else Icon(Icons.Filled.Search, "Ara")
                    },
                    trailingIcon = {
                        if (omniboxText.isNotBlank()) IconButton(onClick = { omniboxText = "" }) {
                            Icon(Icons.Filled.Clear, "Temizle")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { vm.navigate(omniboxText) }),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = vm::toggleBookmark) {
                    Icon(
                        if (vm.isBookmarked(tab.url)) Icons.Filled.Star else Icons.Filled.StarBorder,
                        "Yer imi ekle",
                        tint = if (vm.isBookmarked(tab.url)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.MoreVert, "Menü") }
            }

            // ---- İlerleme çubuğu ----
            if (state?.isLoading == true && (state?.progress ?: 0) in 1..99) {
                LinearProgressIndicator(
                    progress = { (state?.progress ?: 0) / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // ---- GeckoView (Firefox motoru) — kalan tüm alanı doldurur ----
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (tab.url.startsWith("anka://")) {
                when {
                    tab.url.contains("settings") -> SettingsScreen(vm)
                    tab.url.contains("bookmarks") -> BookmarksScreen(vm)
                    tab.url.contains("history") -> HistoryScreen(vm)
                    tab.url.contains("downloads") -> DownloadsScreen(vm)
                    tab.url.contains("extensions") -> ExtensionsScreen(vm)
                    tab.url.contains("frida") -> FridaScreen(vm)
                    else -> NewTabScreen(vm)
                }
            } else {
                AndroidView(
                    factory = { GeckoView(it) },
                    modifier = Modifier.fillMaxSize(),
                    update = { view -> vm.browserController.attach(view, tab) }
                )
                if (!state?.error.isNullOrBlank() && state?.isLoading == false) {
                    Card(
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Sayfa yüklenemedi", fontWeight = FontWeight.Bold)
                            Text(state!!.error, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { vm.reload() }) { Text("Tekrar Dene") }
                        }
                    }
                }
            }
            // Tam ekran modunda arayüzü geri getiren yüzen düğme
            if (chromeHidden) {
                IconButton(
                    onClick = { chromeHidden = false },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                ) { Icon(Icons.Filled.Menu, "Arayüzü göster") }
            }
        }

        // ---- Alt alanlar (yer imi / bul varsa) ----
        if (!chromeHidden) {
            // ---- Yer imleri çubuğu ----
            if (vm.settings.showBookmarksBar && vm.bookmarks.isNotEmpty() && !tab.url.startsWith("anka://")) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    vm.bookmarks.take(12).forEach { b ->
                        InputChip(selected = false, onClick = { vm.navigate(b.url) }, label = { Text(b.title, maxLines = 1) })
                    }
                }
            }

            // ---- Sayfada bul çubuğu ----
            if (vm.findVisible) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = vm.findQuery,
                        onValueChange = { vm.findQuery = it },
                        placeholder = { Text("Sayfada bul...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardActions = KeyboardActions(onGo = { vm.runFind(true) })
                    )
                    IconButton(onClick = { vm.runFind(false) }) { Icon(Icons.Filled.KeyboardArrowUp, "Önceki") }
                    IconButton(onClick = { vm.runFind(true) }) { Icon(Icons.Filled.KeyboardArrowDown, "Sonraki") }
                    IconButton(onClick = { vm.hideFindBar() }) { Icon(Icons.Filled.Close, "Kapat") }
                }
                if (vm.findInfo.isNotBlank()) {
                    Text(vm.findInfo, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }

    // ---- Menü sayfası ----
    if (showMenu) {
        ModalBottomSheet(onDismissRequest = { showMenu = false }) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                MenuItem(Icons.Filled.Fullscreen, "Tam ekran") { chromeHidden = true; showMenu = false }
                MenuItem(Icons.Filled.Add, "Yeni sekme") { vm.newTab(); showMenu = false }
                MenuItem(Icons.Filled.VisibilityOff, "Gizli sekme aç") { vm.newTab(incognito = true); showMenu = false }
                MenuItem(Icons.Filled.Tab, "Tüm sekmeler") { vm.page = Page.Tabs; showMenu = false }
                MenuItem(Icons.Filled.Star, "Yer imleri") { vm.page = Page.Bookmarks; showMenu = false }
                MenuItem(Icons.Filled.History, "Geçmiş") { vm.page = Page.History; showMenu = false }
                MenuItem(Icons.Filled.Download, "İndirilenler") { vm.page = Page.Downloads; showMenu = false }
                MenuItem(Icons.Filled.Extension, "Eklentiler") { vm.page = Page.Extensions; showMenu = false }
                // Kurulu eklentilerin kendi arayüzü (popup / ayarlar sayfası)
                if (addonsState.installed.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Eklenti Araçları", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    addonsState.installed.forEach { ext ->
                        MenuItem(Icons.Filled.Extension, ext.name) {
                            showMenu = false
                            vm.addonManager.openExtensionUi(ext, openUrl = { url -> vm.newTab(url = url) })
                        }
                    }
                }
                MenuItem(Icons.Filled.BugReport, "Frida Lab") { vm.page = Page.Frida; showMenu = false }
                MenuItem(Icons.Filled.Terminal, "Geliştirici konsolu") { vm.page = Page.DevTools; showMenu = false }
                MenuItem(Icons.Filled.Article, "Okuyucu modu") { vm.openReader(); showMenu = false }
                MenuItem(Icons.Filled.FindInPage, "Sayfada bul") { vm.findVisible = true; showMenu = false }
                MenuItem(Icons.Filled.DesktopWindows, if (vm.settings.desktopMode) "Masaüstü modu: Açık" else "Masaüstü modu: Kapalı") {
                    val s = vm.settings.copy(desktopMode = !vm.settings.desktopMode)
                    vm.updateSettings(s)
                    // Masaüstü modu yeni sekmede tam etki eder; mevcut sayfayı yeniler
                    vm.reload()
                    showMenu = false
                }
                MenuItem(Icons.Filled.Lock, if (vm.settings.adBlock) "Reklam engelleyici: Açık" else "Reklam engelleyici: Kapalı") {
                    vm.updateSettings(vm.settings.copy(adBlock = !vm.settings.adBlock)); showMenu = false
                }
                MenuItem(Icons.Filled.Settings, "Ayarlar") { vm.page = Page.Settings; showMenu = false }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // AMO'dan "Yükle"ye basınca çıkan kurulum onay ekranı
    AddonPromptDialogs(vm)

    // Eklentinin kendi arayüzü (popup) — üç nokta menüsünden açılır.
    addonsState.activePopup?.let { popup ->
        ModalBottomSheet(onDismissRequest = { vm.addonManager.dismissPopup() }) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Extension, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(popup.extensionName, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.addonManager.dismissPopup() }) {
                        Icon(Icons.Filled.Close, "Kapat")
                    }
                }
                AndroidView(
                    factory = { ctx -> GeckoView(ctx) },
                    update = { view ->
                        if (view.session !== popup.session) {
                            view.setSession(popup.session)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)
                )
            }
        }
    }
}

@Composable
private fun MenuItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(icon, null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}
