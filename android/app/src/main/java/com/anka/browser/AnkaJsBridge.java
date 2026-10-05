/*
 * ANKA Browser — iç sayfa JavaScript köprüsü (Java)
 *
 * anka://newtab, anka://settings, anka://extensions, anka://history,
 * anka://bookmarks, anka://downloads, anka://shield ve anka://about sayfaları
 * tarayıcının geri kalanıyla bu köprü üzerinden konuşur. Tüm yöntemler JSON
 * dizesi döndürür; uzun süren işlemler arka planda yürütülür ve sonuç
 * window.AnkaInternalEvent(olay, veri) çağrısıyla bildirilir.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class AnkaJsBridge {

    private static final String TAG = "AnkaInternalBridge";

    private final Context context;
    private final Prefs prefs;
    private final Store store;
    private final ExtensionManager extensions;
    private final AdBlocker blocker;
    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());

    private WebView webView;

    public AnkaJsBridge(Activity activity, Context context, Prefs prefs, Store store,
                        ExtensionManager extensions, AdBlocker blocker) {
        this.activity = activity;
        this.context = context;
        this.prefs = prefs;
        this.store = store;
        this.extensions = extensions;
        this.blocker = blocker;
    }

    /** Köprünün bağlı olduğu WebView (olay yayınlamak için). */
    public void setWebView(WebView view) {
        this.webView = view;
    }

    /** İç sayfalara olay gönderir: window.AnkaInternalEvent(olay, veri). */
    public void emitEvent(final String event, final JSONObject payload) {
        final WebView view = webView;
        if (view == null) return;
        main.post(() -> {
            try {
                String script = "window.AnkaInternalEvent && window.AnkaInternalEvent("
                        + JSONObject.quote(event) + "," + payload.toString() + ");";
                view.evaluateJavascript(script, null);
            } catch (Exception e) {
                Log.w(TAG, "olay gönderilemedi: " + e.getMessage());
            }
        });
    }

    // ------------------------------------------------------------------ başlangıç

    @JavascriptInterface
    public String getInit() {
        return safe(() -> {
            JSONObject json = prefs.toJson();
            json.put("version", AnkaInfo.INSTANCE.versionName(context));
            json.put("versionCode", AnkaInfo.INSTANCE.versionCode(context));
            json.put("apiLevel", android.os.Build.VERSION.SDK_INT);
            json.put("device", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
            json.put("webViewVersion", webViewPackageVersion());
            json.put("nativeBackend", NativeBridge.INSTANCE.getBackendName());
            json.put("nativeAvailable", NativeBridge.INSTANCE.isNativeAvailable());
            json.put("darkMode", ThemeManager.INSTANCE.isDark(context, prefs));
            json.put("themeVars", ThemeManager.INSTANCE.cssVariables(
                    ThemeManager.INSTANCE.resolve(context, prefs)));
            json.put("tabs", new JSONArray(InternalHostHolder.INSTANCE.getImpl() != null
                    ? InternalHostHolder.INSTANCE.getImpl().openTabsJson() : "[]"));
            json.put("blockedCount", blocker.statsJson().optLong("blocked", 0));
            json.put("networkRules", blocker.statsJson().optInt("networkRules", 0));
            json.put("homepageLabel", prefs.getHomepage());
            json.put("installedExtensions", extensions.all().size());
            json.put("ublockInstalled", extensions.byId(ExtensionManager.UBO_ID) != null);
            json.put("buildDate", AnkaInfo.BUILD_DATE);
            return json;
        });
    }

    @JavascriptInterface
    public String getSettings() {
        return safe(() -> prefs.toJson());
    }

    @JavascriptInterface
    public String setSetting(String key, String value) {
        return safe(() -> {
            JSONObject json = new JSONObject();
            json.put(key, coerce(value));
            prefs.updateFromJson(json);
            if ("theme".equals(key) || "toolbarPosition".equals(key)) {
                refreshChrome();
            }
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String setSettings(String settingsJson) {
        return safe(() -> {
            JSONObject json = new JSONObject(settingsJson);
            prefs.updateFromJson(json);
            refreshChrome();
            return new JSONObject().put("ok", true);
        });
    }

    /** JavaScript dizesini uygun JSON türüne çevirir. */
    private Object coerce(String value) {
        if (value == null) return JSONObject.NULL;
        if ("true".equals(value)) return Boolean.TRUE;
        if ("false".equals(value)) return Boolean.FALSE;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) { }
        if (value.startsWith("[") || value.startsWith("{")) {
            try {
                return value.startsWith("[") ? new JSONArray(value) : new JSONObject(value);
            } catch (Exception ignored) { }
        }
        return value;
    }

    @JavascriptInterface
    public String getEngines() {
        return safe(() -> {
            JSONArray arr = new JSONArray();
            for (SearchEngine engine : SearchEngines.INSTANCE.getALL()) {
                arr.put(new JSONObject()
                        .put("id", engine.getId())
                        .put("name", engine.getName())
                        .put("url", engine.getSearchUrl()));
            }
            return new JSONObject().put("engines", arr)
                    .put("current", prefs.getSearchEngineId());
        });
    }

    // --------------------------------------------------------------- yer imleri

    @JavascriptInterface
    public String getBookmarks() {
        return safe(() -> new JSONObject().put("items", store.bookmarks()));
    }

    @JavascriptInterface
    public String addBookmark(String title, String url) {
        return safe(() -> {
            store.addBookmark(title, url);
            SyncBus.INSTANCE.notifyBookmarks();
            return new JSONObject().put("ok", true).put("items", store.bookmarks());
        });
    }

    @JavascriptInterface
    public String editBookmark(String id, String title, String url) {
        return safe(() -> {
            store.updateBookmark(id, title, url);
            return new JSONObject().put("ok", true).put("items", store.bookmarks());
        });
    }

    @JavascriptInterface
    public String removeBookmark(String url) {
        return safe(() -> {
            store.removeBookmark(url);
            SyncBus.INSTANCE.notifyBookmarks();
            return new JSONObject().put("ok", true).put("items", store.bookmarks());
        });
    }

    @JavascriptInterface
    public String isBookmarked(String url) {
        return safe(() -> new JSONObject().put("bookmarked", store.isBookmarked(url)));
    }

    // ------------------------------------------------------------------ geçmiş

    @JavascriptInterface
    public String getHistory() {
        return safe(() -> new JSONObject().put("items", store.history()));
    }

    @JavascriptInterface
    public String clearHistory() {
        return safe(() -> {
            store.clearHistory();
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String deleteHistory(String url, String time) {
        return safe(() -> {
            store.deleteHistoryEntry(url, time);
            return new JSONObject().put("ok", true).put("items", store.history());
        });
    }

    @JavascriptInterface
    public String searchHistory(String query) {
        return safe(() -> {
            JSONArray items = new JSONArray();
            for (kotlin.Pair<String, String> entry : store.searchHistory(query)) {
                items.put(new JSONObject()
                        .put("url", entry.getFirst())
                        .put("title", entry.getSecond()));
            }
            return new JSONObject().put("items", items);
        });
    }

    @JavascriptInterface
    public String getTopSites() {
        return safe(() -> new JSONObject().put("items", store.topSites(8)));
    }

    // ------------------------------------------------------------ indirilenler

    @JavascriptInterface
    public String getDownloads() {
        return safe(() -> new JSONObject().put("items", store.downloads()));
    }

    @JavascriptInterface
    public String removeDownload(long id) {
        return safe(() -> {
            store.removeDownload(id);
            return new JSONObject().put("ok", true).put("items", store.downloads());
        });
    }

    @JavascriptInterface
    public String clearDownloads() {
        return safe(() -> {
            store.clearDownloads();
            return new JSONObject().put("ok", true).put("items", store.downloads());
        });
    }

    @JavascriptInterface
    public String openDownload(String path, String mime) {
        return safe(() -> {
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.openDownloadedFile(path, mime);
            return new JSONObject().put("ok", true);
        });
    }

    // ---------------------------------------------------------------- uzantılar

    @JavascriptInterface
    public String getExtensions() {
        return safe(() -> {
            JSONObject json = new JSONObject();
            json.put("items", extensions.toJsonArray());
            json.put("devMode", prefs.getExtensionDevMode());
            json.put("enabled", prefs.getExtensionsEnabled());
            json.put("webRequest", RuntimeRegistry.INSTANCE.toJson());
            return json;
        });
    }

    @JavascriptInterface
    public String setExtensionEnabled(String id, boolean enabled) {
        return safe(() -> {
            extensions.setEnabled(id, enabled);
            if (id.equals(ExtensionManager.UBO_ID) && !enabled) {
                Log.i(TAG, "uBlock Origin devre dışı bırakıldı");
            }
            return new JSONObject().put("ok", true).put("items", extensions.toJsonArray());
        });
    }

    @JavascriptInterface
    public String removeExtension(String id) {
        return safe(() -> {
            extensions.remove(id);
            RuntimeRegistry.INSTANCE.clear(id);
            extensions.applyDeclarativeRules();
            return new JSONObject().put("ok", true).put("items", extensions.toJsonArray());
        });
    }

    @JavascriptInterface
    public String getExtensionStatus(String id) {
        return safe(() -> extensions.runtimeStatus(id));
    }

    /** Mağazadan kurulum: arka planda indirir, bitince olay gönderir. */
    @JavascriptInterface
    public String installExtension(final String input) {
        final String id = extensions.extractExtensionId(input);
        new Thread(() -> {
            JSONObject payload = new JSONObject();
            try {
                kotlin.Pair<Extension, String> result = extensions.installFromStoreResult(input);
                Extension ext = result.getFirst();
                if (ext != null) {
                    payload.put("ok", true);
                    payload.put("id", ext.getId());
                    payload.put("name", ext.getName());
                    payload.put("items", extensions.toJsonArray());
                } else {
                    String error = result.getSecond();
                    payload.put("ok", false);
                    payload.put("error", error != null ? error : "bilinmeyen hata");
                }
            } catch (Exception e) {
                try {
                    payload.put("ok", false);
                    payload.put("error", String.valueOf(e.getMessage()));
                } catch (Exception ignored) { }
            }
            extensions.applyDeclarativeRules();
            emitEvent("extensionInstall", payload);
        }, "anka-ext-install").start();
        JSONObject response = new JSONObject();
        try {
            response.put("started", true);
            response.put("id", id == null ? "" : id);
        } catch (Exception ignored) { }
        return response.toString();
    }

    @JavascriptInterface
    public String pickExtensionFile() {
        return safe(() -> {
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.pickExtensionFile();
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String openExtensionPopup(String id) {
        return safe(() -> {
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.showExtensionPopup(id);
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String openExtensionOptions(String id) {
        return safe(() -> {
            Extension ext = extensions.byId(id);
            if (ext == null) return new JSONObject().put("ok", false);
            String url = extensions.getRuntime().optionsUrl(ext);
            if (url == null) return new JSONObject().put("ok", false);
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.openUrlInNewTab(url);
            return new JSONObject().put("ok", true);
        });
    }

    // ------------------------------------------------------------- ANKA Shield

    @JavascriptInterface
    public String getShield() {
        return safe(() -> {
            JSONObject json = blocker.statsJson();
            JSONArray lists = new JSONArray();
            java.util.Set<String> enabled = prefs.getEnabledLists();
            for (FilterList list : FilterLists.INSTANCE.getALL()) {
                lists.put(new JSONObject()
                        .put("id", list.getId())
                        .put("name", list.getName())
                        .put("description", list.getDescription())
                        .put("license", list.getLicense())
                        .put("homepage", list.getHomepage())
                        .put("category", list.getCategory())
                        .put("enabled", enabled.contains(list.getId())));
            }
            json.put("lists", lists);
            JSONArray allow = new JSONArray();
            for (String host : blocker.allowlist()) allow.put(host);
            json.put("allowlist", allow);
            json.put("userFilters", prefs.getUserFilters());
            json.put("listStats", new JSONObject(blocker.getListStats()));
            return json;
        });
    }

    @JavascriptInterface
    public String setListEnabled(String id, boolean enabled) {
        return safe(() -> {
            java.util.Set<String> current = new java.util.HashSet<>(prefs.getEnabledLists());
            if (enabled) current.add(id); else current.remove(id);
            prefs.setEnabledLists(current);
            reloadShieldAsync();
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String setUserFilters(String filters) {
        return safe(() -> {
            prefs.setUserFilters(filters);
            reloadShieldAsync();
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String addAllowlistEntry(String host) {
        return safe(() -> {
            blocker.addAllowlistEntry(host);
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String removeAllowlistEntry(String host) {
        return safe(() -> {
            blocker.removeAllowlistEntry(host);
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String resetShieldCounters() {
        return safe(() -> {
            blocker.resetCounters();
            return new JSONObject().put("ok", true);
        });
    }

    private void reloadShieldAsync() {
        new Thread(() -> {
            blocker.loadAll();
            emitEvent("shieldReloaded", blocker.statsJson());
        }, "anka-shield-reload").start();
    }

    // ------------------------------------------------------------- sekmeler/URL

    @JavascriptInterface
    public String getTabs() {
        return safe(() -> new JSONObject().put("items",
                new JSONArray(InternalHostHolder.INSTANCE.getImpl() != null
                        ? InternalHostHolder.INSTANCE.getImpl().openTabsJson() : "[]")));
    }

    @JavascriptInterface
    public String openUrl(String url) {
        return safe(() -> {
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.navigateCurrentTab(url);
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String openInNewTab(String url) {
        return safe(() -> {
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.openUrlInNewTab(url);
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String closeCurrentTab() {
        return safe(() -> {
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.closeCurrentTab();
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String shareCurrentUrl() {
        return safe(() -> {
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.shareCurrentUrl();
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public String refreshChrome() {
        return safe(() -> {
            InternalHost host = InternalHostHolder.INSTANCE.getImpl();
            if (host != null) host.refreshChrome();
            return new JSONObject().put("ok", true);
        });
    }

    @JavascriptInterface
    public void toast(String message) {
        InternalHost host = InternalHostHolder.INSTANCE.getImpl();
        if (host != null) {
            main.post(() -> android.widget.Toast.makeText(context, message,
                    android.widget.Toast.LENGTH_SHORT).show());
        }
    }

    // ------------------------------------------------------------------ hakkında

    @JavascriptInterface
    public String getAbout() {
        return safe(() -> {
            JSONObject json = new JSONObject();
            json.put("name", "ANKA Browser");
            json.put("version", AnkaInfo.INSTANCE.versionName(context));
            json.put("versionCode", AnkaInfo.INSTANCE.versionCode(context));
            json.put("package", AnkaInfo.PACKAGE_NAME);
            json.put("engine", "Chromium (Android System WebView " + webViewPackageVersion() + ")");
            json.put("nativeBackend", NativeBridge.INSTANCE.getBackendName());
            json.put("nativeAvailable", NativeBridge.INSTANCE.isNativeAvailable());
            Extension ubo = extensions.byId(ExtensionManager.UBO_ID);
            json.put("ublockVersion", ubo != null ? ubo.getVersion() : "-");
            json.put("ublockInstalled", ubo != null);
            json.put("shield", blocker.statsJson());
            json.put("licenses", new JSONArray()
                    .put(new JSONObject().put("name", "uBlock Origin").put("license", "GPLv3"))
                    .put(new JSONObject().put("name", "EasyList").put("license", "GPLv3 / CC BY-SA 3.0"))
                    .put(new JSONObject().put("name", "AdGuard Türkçe Filtre").put("license", "GPLv3"))
                    .put(new JSONObject().put("name", "AndroidX").put("license", "Apache-2.0")));
            json.put("buildDate", AnkaInfo.BUILD_DATE);
            return json;
        });
    }

    // ---------------------------------------------------------------- yardımcı

    private String webViewPackageVersion() {
        try {
            android.content.pm.PackageInfo info = android.webkit.WebView.getCurrentWebViewPackage();
            return info != null ? info.versionName : "bilinmiyor";
        } catch (Throwable t) {
            return "bilinmiyor";
        }
    }

    private void refreshChromeUi() {
        InternalHost host = InternalHostHolder.INSTANCE.getImpl();
        if (host != null) main.post(host::refreshChrome);
    }

    /** İşleyici imzası — istisnaları JSON hatasına çevirir. */
    private interface Handler0 {
        JSONObject run() throws Exception;
    }

    private String safe(Handler0 handler) {
        try {
            return handler.run().toString();
        } catch (Exception e) {
            Log.w(TAG, "köprü hatası: " + e.getMessage());
            try {
                return new JSONObject().put("error", String.valueOf(e.getMessage())).toString();
            } catch (Exception ignored) {
                return "{\"error\":\"bilinmeyen hata\"}";
            }
        }
    }
}
