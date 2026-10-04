/*
 * ANKA Browser — chrome.* API köprüsü (Java)
 *
 * Uzantı sayfalarına (arka plan / popup / seçenekler) ve içerik betiklerine
 * JavaScript arayüzü olarak bağlanır. Gelen çağrılar JSON biçimindedir:
 *
 *   { "id": 12, "api": "storage.local", "method": "get", "args": [["k1"]] }
 *
 * Yanıt ya doğrudan (senkron) döner ya da işlem arka planda tamamlanıp
 * window.__ankaExtCallback(id, hata, sonuç) çağrısıyla iletilir.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser;

import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

public class ExtensionApiBridge {

    private static final String TAG = "AnkaExtBridge";

    private final ExtensionRuntime runtime;
    private final WebView webView;
    private final String extId;
    private final boolean backgroundContext;

    public ExtensionApiBridge(ExtensionRuntime runtime, WebView webView, String extId,
                              boolean backgroundContext) {
        this.runtime = runtime;
        this.webView = webView;
        this.extId = extId;
        this.backgroundContext = backgroundContext;
    }

    /**
     * Köprünün bu WebView'de kullanılabilir olup olmadığını doğrular.
     * Arka plan köprüsü yalnızca ilgili uzantının sayfasında geçerlidir; bu,
     * normal web sayfalarının uzantı API'lerini taklit etmesini engeller.
     */
    private boolean isContextAllowed() {
        final String url = webView.getUrl();
        if (url == null) return false;
        if (backgroundContext) {
            return url.startsWith(Urls.LOCAL_ORIGIN + "/ext/" + extId + "/")
                    || url.startsWith(Urls.LOCAL_ORIGIN + "/ext-shim/" + extId + "/");
        }
        // içerik betiği: normal web sayfalarında çalışır, uzantı sayfalarında çalışmaz
        return !url.startsWith(Urls.LOCAL_ORIGIN + "/ext/")
                && !url.startsWith(Urls.LOCAL_ORIGIN + "/ext-shim/");
    }

    /** JavaScript'ten gelen ana giriş noktası. */
    @JavascriptInterface
    public String call(String requestJson) {
        JSONObject response = new JSONObject();
        try {
            if (!isContextAllowed()) {
                response.put("error", "bu bağlamda uzantı API'si kullanılamaz");
                return response.toString();
            }
            JSONObject request = new JSONObject(requestJson);
            String targetExtId = request.optString("extId", extId);
            if (backgroundContext && !targetExtId.equals(extId)) {
                response.put("error", "farklı uzantı adına çağrı yapılamaz");
                return response.toString();
            }
            return dispatch(request, targetExtId, 0);
        } catch (Exception e) {
            Log.w(TAG, "köprü hatası: " + e.getMessage());
            try {
                response.put("error", String.valueOf(e.getMessage()));
            } catch (Exception ignored) { }
            return response.toString();
        }
    }

    /** Ortak dağıtıcı: hem arka plan hem içerik betiği çağrıları buradan geçer. */
    private String dispatch(JSONObject request, String targetExtId, int forcedCallbackId)
            throws Exception {
        JSONObject response = new JSONObject();
        try {
            String api = request.optString("api");
            String method = request.optString("method");
            JSONArray args = request.optJSONArray("args");
            int callbackId = forcedCallbackId != 0 ? forcedCallbackId : request.optInt("id", 0);

            switch (api) {
                case "storage":
                    return handleStorage(method, args, response);
                case "runtime":
                    return handleRuntime(method, args, targetExtId, callbackId, response);
                case "tabs":
                    return handleTabs(method, args, callbackId, response);
                case "scripting":
                case "extension":
                    return handleScripting(method, args, callbackId, response);
                case "action":
                case "browserAction":
                    return handleAction(method, args, targetExtId, response);
                case "cookies":
                    return handleCookies(method, args, response);
                case "webRequest":
                    return handleWebRequest(method, args, targetExtId, response);
                case "notifications":
                    runtime.toast("Uzantı bildirimi: "
                            + (args != null && args.length() > 0 ? args.optString(0) : ""));
                    return ok(response, JSONObject.NULL);
                case "i18n":
                    return handleI18n(method, args, response);
                case "alarms":
                case "contextMenus":
                case "management":
                case "idle":
                case "permissions":
                    // Kabul edilir; ANKA tarafında karşılığı yoktur (uyumluluk katmanı).
                    return ok(response, JSONObject.NULL);
                default:
                    response.put("error", "desteklenmeyen API: " + api);
                    return response.toString();
            }
        } catch (Exception e) {
            Log.w(TAG, "köprü hatası: " + e.getMessage());
            try {
                response.put("error", String.valueOf(e.getMessage()));
            } catch (Exception ignored) { }
            return response.toString();
        }
    }

    /** İçerik betiğinden arka plana mesaj gönderir (uzantı kimliği ile). */
    @JavascriptInterface
    public void pageSendMessage(String targetExtId, String messageJson, int callbackId) {
        try {
            if (!isPageContextAllowed(targetExtId)) return;
            runtime.messageFromContentScript(webView, targetExtId, messageJson, callbackId);
        } catch (Exception e) {
            Log.w(TAG, "pageSendMessage hatası: " + e.getMessage());
        }
    }

    /** İçerik betiğinden chrome.* çağrısı (uzantı kimliği ile). */
    @JavascriptInterface
    public String pageCall(String targetExtId, String requestJson) {
        try {
            if (!isPageContextAllowed(targetExtId)) {
                return "{\"error\":\"bu bağlamda uzantı API'si kullanılamaz\"}";
            }
            JSONObject request = new JSONObject(requestJson);
            request.put("extId", targetExtId);
            return dispatch(request, targetExtId, 0);
        } catch (Exception e) {
            Log.w(TAG, "pageCall hatası: " + e.getMessage());
            return "{\"error\":\"geçersiz istek\"}";
        }
    }

    /** İçerik betiğinin bulunduğu sayfa bağlamı uygun mu? */
    private boolean isPageContextAllowed(String targetExtId) {
        if (!isContextAllowed()) return false;
        return ExtensionManagerHolder.manager != null
                && ExtensionManagerHolder.manager.byId(targetExtId) != null;
    }

    /** Arka plandan içerik betiğine gönderilen yanıtı iletir. */
    @JavascriptInterface
    public void respond(String responseJson, int callbackId) {
        try {
            if (!isContextAllowed()) return;
            runtime.respond(webView, callbackId, null, responseJson, true);
        } catch (Exception e) {
            Log.w(TAG, "respond hatası: " + e.getMessage());
        }
    }

    /** Uzantı seçenekleri sayfasını açar. */
    @JavascriptInterface
    public void openOptionsPage() {
        runtime.openOptions(extId);
    }

    @JavascriptInterface
    public void log(String message) {
        Log.i(TAG, "[" + extId + "] " + message);
    }

    @JavascriptInterface
    public String getExtensionId() {
        return extId;
    }

    // ------------------------------------------------------------- işleyiciler

    private String handleStorage(String method, JSONArray args, JSONObject response)
            throws Exception {
        JSONObject store = runtime.storage(extId);
        switch (method) {
            case "get": {
                Object keys = args != null && args.length() > 0 ? args.opt(0) : null;
                JSONObject result = new JSONObject();
                if (keys == null || keys == JSONObject.NULL) {
                    // tüm anahtarlar
                    java.util.Iterator<String> it = store.keys();
                    while (it.hasNext()) {
                        String key = it.next();
                        result.put(key, store.opt(key));
                    }
                } else if (keys instanceof String) {
                    String key = (String) keys;
                    if (store.has(key)) result.put(key, store.opt(key));
                } else if (keys instanceof JSONArray) {
                    JSONArray arr = (JSONArray) keys;
                    for (int i = 0; i < arr.length(); i++) {
                        String key = arr.optString(i);
                        if (store.has(key)) result.put(key, store.opt(key));
                    }
                } else if (keys instanceof JSONObject) {
                    // varsayılan değerler
                    java.util.Iterator<String> it = ((JSONObject) keys).keys();
                    while (it.hasNext()) {
                        String key = it.next();
                        result.put(key, store.has(key) ? store.opt(key)
                                : ((JSONObject) keys).opt(key));
                    }
                }
                return ok(response, result);
            }
            case "set": {
                if (args != null && args.length() > 0 && args.opt(0) instanceof JSONObject) {
                    JSONObject values = (JSONObject) args.opt(0);
                    java.util.Iterator<String> it = values.keys();
                    while (it.hasNext()) {
                        String key = it.next();
                        store.put(key, values.opt(key));
                    }
                    runtime.persistStorage(extId);
                }
                return ok(response, JSONObject.NULL);
            }
            case "remove": {
                if (args != null && args.length() > 0) {
                    Object keys = args.opt(0);
                    if (keys instanceof String) store.remove((String) keys);
                    else if (keys instanceof JSONArray) {
                        JSONArray arr = (JSONArray) keys;
                        for (int i = 0; i < arr.length(); i++) store.remove(arr.optString(i));
                    }
                    runtime.persistStorage(extId);
                }
                return ok(response, JSONObject.NULL);
            }
            case "clear": {
                java.util.List<String> keys = new java.util.ArrayList<>();
                java.util.Iterator<String> it = store.keys();
                while (it.hasNext()) keys.add(it.next());
                for (String key : keys) store.remove(key);
                runtime.persistStorage(extId);
                return ok(response, JSONObject.NULL);
            }
            default:
                response.put("error", "desteklenmeyen storage yöntemi: " + method);
                return response.toString();
        }
    }

    private String handleRuntime(String method, JSONArray args, String targetExtId,
                                 int callbackId, JSONObject response) throws Exception {
        Extension ext = ExtensionManagerHolder.manager != null
                ? ExtensionManagerHolder.manager.byId(targetExtId) : null;
        switch (method) {
            case "getManifest": {
                if (ext == null) {
                    response.put("error", "uzantı bulunamadı");
                    return response.toString();
                }
                JSONObject manifest = new JSONObject();
                manifest.put("manifest_version", ext.getManifest().getManifestVersion());
                manifest.put("name", ext.getName());
                manifest.put("version", ext.getVersion());
                manifest.put("description", ext.getDescription());
                manifest.put("permissions",
                        new JSONArray(ext.getManifest().getPermissions()));
                manifest.put("host_permissions",
                        new JSONArray(ext.getManifest().getHostPermissions()));
                return ok(response, manifest);
            }
            case "getURL": {
                String path = args != null && args.length() > 0 ? args.optString(0) : "";
                if (ext == null) {
                    response.put("error", "uzantı bulunamadı");
                    return response.toString();
                }
                return ok(response, runtime.extensionUrl(ext, path));
            }
            case "getPlatformInfo": {
                JSONObject info = new JSONObject();
                info.put("os", "android");
                info.put("arch", System.getProperty("os.arch", "arm64"));
                info.put("nacl_arch", "arm64");
                return ok(response, info);
            }
            case "openOptionsPage":
                runtime.openOptions(targetExtId);
                return ok(response, JSONObject.NULL);
            case "reload":
                runtime.stopExtension(targetExtId);
                runtime.ensureBackground(targetExtId);
                return ok(response, JSONObject.NULL);
            case "setUninstallURL":
                return ok(response, JSONObject.NULL);
            case "getBackgroundPage":
                runtime.ensureBackground(targetExtId);
                return ok(response, JSONObject.NULL);
            case "sendMessage": {
                String message = args != null && args.length() > 0
                        ? String.valueOf(args.opt(0)) : "{}";
                runtime.messageToActiveTab(message, callbackId != 0 ? callbackId : 0, webView);
                if (callbackId != 0) return pending(response);
                return ok(response, JSONObject.NULL);
            }
            default:
                response.put("error", "desteklenmeyen runtime yöntemi: " + method);
                return response.toString();
        }
    }

    private String handleTabs(String method, JSONArray args, int callbackId,
                              JSONObject response) throws Exception {
        BrowserHost.HostImpl host = BrowserHost.INSTANCE.getImpl();
        if (host == null) {
            response.put("error", "tarayıcı ana bilgisayarı hazır değil");
            return response.toString();
        }
        switch (method) {
            case "query":
                return ok(response, host.tabsJson());
            case "getCurrent":
                return ok(response, host.currentTabJson());
            case "create": {
                JSONObject createProperties = args != null && args.length() > 0
                        && args.opt(0) instanceof JSONObject ? (JSONObject) args.opt(0) : null;
                String url = createProperties != null ? createProperties.optString("url", "") : "";
                boolean active = createProperties == null || createProperties.optBoolean("active", true);
                String id = host.createTab(url.isEmpty() ? Urls.NEW_TAB : url, active);
                JSONObject tab = new JSONObject();
                tab.put("id", id);
                tab.put("url", url);
                return ok(response, tab);
            }
            case "update": {
                if (args == null || args.length() < 2) {
                    response.put("error", "geçersiz parametreler");
                    return response.toString();
                }
                Object tabRef = args.opt(0) instanceof JSONObject
                        ? ((JSONObject) args.opt(0)).opt("id") : args.opt(0);
                String tabId = String.valueOf(tabRef);
                JSONObject props = args.opt(1) instanceof JSONObject
                        ? (JSONObject) args.opt(1) : new JSONObject();
                host.updateTab(tabId, props.has("url") ? props.optString("url") : null);
                return ok(response, new JSONObject().put("id", tabId));
            }
            case "remove": {
                Object tabRef = args != null && args.length() > 0 ? args.opt(0) : null;
                String tabId = tabRef instanceof JSONObject
                        ? String.valueOf(((JSONObject) tabRef).opt("id")) : String.valueOf(tabRef);
                host.closeTab(tabId);
                return ok(response, JSONObject.NULL);
            }
            case "reload": {
                Object tabRef = args != null && args.length() > 0 ? args.opt(0) : null;
                String tabId = tabRef instanceof JSONObject
                        ? String.valueOf(((JSONObject) tabRef).opt("id")) : String.valueOf(tabRef);
                host.reloadTab(tabId);
                return ok(response, JSONObject.NULL);
            }
            case "sendMessage": {
                Object tabRef = args != null && args.length() > 0 ? args.opt(0) : null;
                String tabId = tabRef instanceof JSONObject
                        ? String.valueOf(((JSONObject) tabRef).opt("id")) : String.valueOf(tabRef);
                String message = args != null && args.length() > 1
                        ? String.valueOf(args.opt(1)) : "{}";
                runtime.messageToTab(host.webViewForTab(tabId), message, callbackId, webView);
                return pending(response);
            }
            default:
                response.put("error", "desteklenmeyen tabs yöntemi: " + method);
                return response.toString();
        }
    }

    private String handleScripting(String method, JSONArray args, int callbackId,
                                   JSONObject response) throws Exception {
        BrowserHost.HostImpl host = BrowserHost.INSTANCE.getImpl();
        if (host == null) {
            response.put("error", "tarayıcı ana bilgisayarı hazır değil");
            return response.toString();
        }
        if ("executeScript".equals(method)) {
            JSONObject details = args != null && args.length() > 0
                    && args.opt(0) instanceof JSONObject ? (JSONObject) args.opt(0) : null;
            if (details == null) {
                response.put("error", "geçersiz parametreler");
                return response.toString();
            }
            String tabId = String.valueOf(host.currentTabId());
            if (details.has("target") && details.optJSONObject("target") != null) {
                JSONObject target = details.optJSONObject("target");
                if (target.has("tabId")) tabId = target.optString("tabId");
            }
            JSONArray files = details.optJSONArray("files");
            String code = details.optString("code", "");
            StringBuilder script = new StringBuilder();
            if (files != null && files.length() > 0) {
                Extension ext = extId != null && ExtensionManagerHolder.manager != null
                        ? ExtensionManagerHolder.manager.byId(extId) : null;
                if (ext != null) {
                    for (int i = 0; i < files.length(); i++) {
                        java.io.File file = new java.io.File(ext.getDir(), files.optString(i));
                        if (file.exists()) {
                            try {
                                script.append(new String(readAll(file), "UTF-8")).append('\n');
                            } catch (Exception ignored) { }
                        }
                    }
                }
            }
            if (!code.isEmpty()) script.append(code);
            if (script.length() > 0) host.evaluateInTab(tabId, script.toString());
            return ok(response, new JSONArray());
        }
        response.put("error", "desteklenmeyen scripting yöntemi: " + method);
        return response.toString();
    }

    private String handleAction(String method, JSONArray args, String targetExtId,
                                JSONObject response) throws Exception {
        switch (method) {
            case "setBadgeText":
            case "setTitle":
            case "setBadgeBackgroundColor":
            case "setIcon":
            case "enable":
            case "disable":
                // ANKA arayüzünde uzantı rozetleri henüz çizilmiyor; durum saklanır.
                runtime.dispatchEvent(targetExtId, "action.onUpdated", new JSONObject());
                return ok(response, JSONObject.NULL);
            case "openPopup":
                runtime.openPopup(targetExtId);
                return ok(response, JSONObject.NULL);
            default:
                response.put("error", "desteklenmeyen action yöntemi: " + method);
                return response.toString();
        }
    }

    private String handleCookies(String method, JSONArray args, JSONObject response)
            throws Exception {
        String url = args != null && args.length() > 0 && args.opt(0) instanceof JSONObject
                ? ((JSONObject) args.opt(0)).optString("url", "") : "";
        String cookie = CookieManager.getInstance().getCookie(url);
        JSONArray out = new JSONArray();
        if (cookie != null && !cookie.isEmpty()) {
            for (String part : cookie.split(";")) {
                String trimmed = part.trim();
                int eq = trimmed.indexOf('=');
                if (eq <= 0) continue;
                JSONObject entry = new JSONObject();
                entry.put("name", trimmed.substring(0, eq));
                entry.put("value", trimmed.substring(eq + 1));
                entry.put("domain", runtime.originOf(url));
                out.put(entry);
            }
        }
        return ok(response, out);
    }

    private String handleWebRequest(String method, JSONArray args, String targetExtId,
                                    JSONObject response) throws Exception {
        // Engelleme (blocking) webRequest Android WebView'de JavaScript tarafından
        // uygulanamaz. Kayıt tutulur; istek açıklaması ANKA Shield'e bildirilir.
        RuntimeRegistry.register(targetExtId, method, args != null ? args.toString() : "[]");
        return ok(response, JSONObject.NULL);
    }

    private String handleI18n(String method, JSONArray args, JSONObject response)
            throws Exception {
        if (!"getMessage".equals(method)) {
            response.put("error", "desteklenmeyen i18n yöntemi: " + method);
            return response.toString();
        }
        String key = args != null && args.length() > 0 ? args.optString(0) : "";
        Extension ext = ExtensionManagerHolder.manager != null
                ? ExtensionManagerHolder.manager.byId(extId) : null;
        String message = key;
        if (ext != null && ext.getManifest().getDefaultLocale() != null) {
            java.io.File file = new java.io.File(ext.getDir(),
                    "_locales/" + ext.getManifest().getDefaultLocale() + "/messages.json");
            if (file.exists()) {
                try {
                    JSONObject json = new JSONObject(new String(readAll(file), "UTF-8"));
                    JSONObject entry = json.optJSONObject(key);
                    if (entry != null) message = entry.optString("message", key);
                } catch (Exception ignored) { }
            }
        }
        return ok(response, message);
    }

    // --------------------------------------------------------------- yardımcı

    private static String ok(JSONObject response, Object value) throws Exception {
        response.put("ok", true);
        response.put("value", value);
        return response.toString();
    }

    private static String pending(JSONObject response) throws Exception {
        response.put("pending", true);
        return response.toString();
    }

    private static byte[] readAll(java.io.File file) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(file);
        try {
            return CrxReader.readAll(in);
        } finally {
            in.close();
        }
    }
}
