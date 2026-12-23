package com.anka.browser

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.anka.browser.data.Page
import com.anka.browser.state.BrowserViewModel
import com.anka.browser.ui.screens.*
import com.anka.browser.ui.theme.AnkaTheme

class MainActivity : ComponentActivity() {
    private val vm: BrowserViewModel by viewModels()
    private var pendingDeepLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingDeepLink = intent?.data?.toString()
        setContent {
            AnkaTheme(themeId = vm.settings.themeId) {
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavItem(Icons.Filled.Home, "Tarayıcı", vm.page == Page.Browser || vm.page == Page.NewTab) {
                                vm.setPage(Page.Browser)
                            }
                            NavItem(Icons.Filled.Tab, "Sekmeler", vm.page == Page.Tabs) {
                                vm.setPage(Page.Tabs)
                            }
                            NavItem(Icons.Filled.AddCircle, "Yeni Sekme", false) {
                                vm.newTab()
                            }
                            NavItem(Icons.Filled.BugReport, "Frida Lab", vm.page == Page.Frida) {
                                vm.setPage(Page.Frida)
                            }
                            NavItem(Icons.Filled.Settings, "Ayarlar", vm.page == Page.Settings) {
                                vm.setPage(Page.Settings)
                            }
                        }
                    }
                ) { padding ->
                    when (vm.page) {
                        Page.Browser -> BoxWithPadding(padding) { BrowserScreen(vm) }
                        Page.NewTab -> BoxWithPadding(padding) { NewTabScreen(vm) }
                        Page.Tabs -> BoxWithPadding(padding) { TabSwitcherScreen(vm) }
                        Page.Bookmarks -> BoxWithPadding(padding) { BookmarksScreen(vm) }
                        Page.History -> BoxWithPadding(padding) { HistoryScreen(vm) }
                        Page.Downloads -> BoxWithPadding(padding) { DownloadsScreen(vm) }
                        Page.Extensions -> BoxWithPadding(padding) { ExtensionsScreen(vm) }
                        Page.Settings -> BoxWithPadding(padding) { SettingsScreen(vm) }
                        Page.DevTools -> BoxWithPadding(padding) { DevToolsScreen(vm) }
                        Page.Frida -> BoxWithPadding(padding) { FridaScreen(vm) }
                    }
                }
            }
        }
        pendingDeepLink?.let { link -> if (link.isNotBlank()) vm.navigate(link) }
        pendingDeepLink = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.toString()?.let { vm.navigate(it) }
    }

    @androidx.compose.runtime.Composable
    private fun androidx.compose.foundation.layout.RowScope.NavItem(
        icon: androidx.compose.ui.graphics.vector.ImageVector,
        label: String,
        selected: Boolean,
        onClick: () -> Unit
    ) {
        NavigationBarItem(
            selected = selected,
            onClick = onClick,
            icon = { Icon(icon, label) },
            label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) }
        )
    }

    @androidx.compose.runtime.Composable
    private fun BoxWithPadding(padding: androidx.compose.foundation.layout.PaddingValues, content: @androidx.compose.runtime.Composable () -> Unit) {
        androidx.compose.foundation.layout.Box(modifier = androidx.compose.ui.Modifier.padding(padding)) { content() }
    }
}
