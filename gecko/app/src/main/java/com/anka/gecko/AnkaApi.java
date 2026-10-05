/*
 * ANKA Browser (GeckoView) — iç sayfa API'si
 *
 * İç sayfalar bu API üzerinden tarayıcıyla konuşur (GET /api/state ve
 * POST /api/op). Adlar ve JSON alanları, arayüzün önceki sürümle uyumlu
 * kalması için korunmuştur.
 *
 * Reklam/izleyici engelleme iki katmanlıdır:
 *   • uBlock Origin (paketle gelir, gerçek WebExtension) — alt kaynaklar ve kozmetik
 *   • ANKA Kalkanı — üst düzey gezintide izleyici alan adı engelleme (C listesi)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.gecko;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class AnkaApi implements PageServer.Api {

    private static final String TAG = "AnkaApi";

    /** Kalkan listeleri (raporlama amaçlı; kurallar uBO ve yerel listeden gelir). */
    public static final class FilterList {
        public final String id, name, description, license, homepage, category;

        FilterList(String id, String name, String description, String license,
                   String homepage, String category) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.license = license;
            this.homepage = homepage;
            this.category = category;
        }
    }

    public static final List<FilterList> LISTS = new ArrayList<>();

    static {
        LISTS.add(new FilterList("ublock-filters", "uBlock Origin filtreleri",
                "uBO'nun varsayılan listesi", "GPLv3",
                "https://github.com/uBlockOrigin/uAssets", "Reklam"));
        LISTS.add(new FilterList("easylist", "EasyList",
                "En yaygın reklam filtresi", "GPLv3 / CC BY-SA 3.0",
                "https://easylist.to/", "Reklam"));
        LISTS.add(new FilterList("easyprivacy", "EasyPrivacy",
                "İzleyici ve ölçümleme", "GPLv3 / CC BY-SA 3.0",
                "https://easylist.to/", "Gizlilik"));
        LISTS.add(new FilterList("adguard-tr", "AdGuard Türkçe",
                "Türkiye sitelerine özel reklam filtresi", "GPLv3",
                "https://github.com/AdguardTeam/AdguardFilters", "Bölgesel"));
        LISTS.add(new FilterList("ubo-badware", "Zararlı yazılım",
                "Zararlı ve dolandırıcı alan adları", "GPLv3",
                "https://github.com/uBlockOrigin/uAssets", "Güvenlik"));
        LISTS.add(new FilterList("annoyances", "Rahatsız edici öğeler",
                "Çerez uyarıları ve açılır pencereler", "GPLv3",
                "https://github.com/AdguardTeam/AdguardFilters", "Rahatsızlık"));
    }

    private final AnkaApiHost host;
    private final Context context;
    private final Prefs prefs;
    private final Store store;
    private final Extensions extensions;

    private final Set<String> trackerHosts = new HashSet<>();
    private volatile int blockedCount;
    private final Set<String> allowlist = new HashSet<>();
    private String userFilters = "";

    public AnkaApi(AnkaApiHost host, Prefs prefs, Store store, Extensions extensions) {
        this.host = host;
        this.context = host.context();
        this.prefs = prefs;
        this.store = store;
        this.extensions = extensions;
        loadTrackers();
        loadAllowlist();
        blockedCount = prefs.getShieldBlocked();
        userFilters = prefs.getUserFilters();
    }

    private void loadTrackers() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open("adblock/trackers.txt")))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String host = line.trim().toLowerCase(Locale.ROOT);
                if (host.isEmpty() || host.startsWith("#")) continue;
                trackerHosts.add(host);
            }
        } catch (Exception e) {
            Log.w(TAG, "izleyici listesi okunamadı: " + e);
        }
    }

    private void loadAllowlist() {
        for (String host : prefs.getAllowlist().split("\n")) {
            if (!host.trim().isEmpty()) allowlist.add(host.trim().toLowerCase(Locale.ROOT));
        }
    }

    public int trackerRuleCount() { return trackerHosts.size(); }

    /** Üst düzey gezinti engellensin mi? */
    public boolean shouldBlockNavigation(String url) {
        if (url == null || !url.startsWith("http")) return false;
        if (!prefs.getAdblockEnabled() || "off".equals(prefs.getShieldMode())) return false;
        String host = Urls.host(url).toLowerCase(Locale.ROOT);
        if (host.isEmpty() || allowlist.contains(host)) return false;
        for (String entry : allowlist) {
            if (host.endsWith("." + entry)) return false;
        }
        boolean blocked = trackerHosts.contains(host);
        if (blocked) {
            blockedCount++;
            prefs.setShieldBlocked(blockedCount);
        }
        return blocked;
    }

    // ------------------------------------------------------------------ durum
    @Override
    public String state() {
        try {
            JSONObject out = new JSONObject();
            out.put("init", init());
            out.put("settings", prefs.toJson());
            out.put("engines", engines());
            out.put("bookmarks", new JSONObject().put("items", store.bookmarks()));
            out.put("history", new JSONObject().put("items", store.history()));
            out.put("topsites", new JSONObject().put("items", store.topSites(8)));
            out.put("downloads", new JSONObject().put("items", store.downloads()));
            out.put("extensions", extensionsJson());
            out.put("shield", shield());
            out.put("about", about());
            out.put("tabs", new JSONObject().put("items", host.tabsJson()));
            return out.toString();
        } catch (Exception e) {
            Log.w(TAG, "durum üretilemedi: " + e);
            return "{}";
        }
    }

    private JSONObject init() throws Exception {
        ThemeManager.Theme theme = ThemeManager.resolve(context, prefs);
        JSONObject j = prefs.toJson();
        j.put("version", AnkaInfo.VERSION_NAME);
        j.put("versionCode", AnkaInfo.VERSION_CODE);
        j.put("apiLevel", android.os.Build.VERSION.SDK_INT);
        j.put("device", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
        j.put("webViewVersion", host.engineVersion());
        j.put("engine", "GeckoView (Firefox motoru)");
        j.put("nativeBackend", NativeAnka.backendName());
        j.put("nativeAvailable", NativeAnka.available());
        j.put("darkMode", theme.dark);
        j.put("themeVars", ThemeManager.cssVariables(theme));
        j.put("blockedCount", blockedCount);
        j.put("networkRules", trackerHosts.size());
        j.put("homepageLabel", prefs.getHomepage());
        j.put("installedExtensions", extensions.count());
        j.put("ublockInstalled", hasUblock());
        j.put("buildDate", AnkaInfo.BUILD_DATE);
        j.put("tabs", host.tabsJson());
        return j;
    }

    private boolean hasUblock() {
        JSONArray list = extensions.json();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null) continue;
            if ("uBlock0@raymondhill.net".equals(item.optString("id"))
                    || item.optString("name").toLowerCase(Locale.ROOT).contains("ublock")) {
                return true;
            }
        }
        return false;
    }

    private JSONObject engines() throws Exception {
        JSONArray arr = new JSONArray();
        for (SearchEngines.Engine e : SearchEngines.ALL) {
            arr.put(new JSONObject().put("id", e.id).put("name", e.name).put("url", e.searchUrl));
        }
        arr.put(new JSONObject().put("id", "custom").put("name", "Özel…").put("url", ""));
        return new JSONObject().put("engines", arr).put("current", prefs.getSearchEngineId());
    }

    private JSONObject extensionsJson() throws Exception {
        return new JSONObject()
                .put("items", extensions.json())
                .put("devMode", prefs.getExtensionDevMode())
                .put("enabled", prefs.getExtensionsEnabled())
                .put("lastError", extensions.lastError())
                .put("store", "https://addons.mozilla.org/tr/firefox/");
    }

    public JSONObject shield() throws Exception {
        JSONArray lists = new JSONArray();
        for (FilterList list : LISTS) {
            lists.put(new JSONObject()
                    .put("id", list.id)
                    .put("name", list.name)
                    .put("description", list.description)
                    .put("license", list.license)
                    .put("homepage", list.homepage)
                    .put("category", list.category)
                    .put("enabled", prefs.getAdblockEnabled()));
        }
        JSONArray allow = new JSONArray();
        for (String host : allowlist) allow.put(host);
        JSONObject j = new JSONObject();
        j.put("blocked", blockedCount);
        j.put("networkRules", trackerHosts.size());
        j.put("cosmeticDomains", 0);
        j.put("genericCosmetic", 0);
        j.put("allowed", allowlist.size());
        j.put("backend", "GeckoView + uBlock Origin");
        j.put("engine", "Gecko + C/C++ yerel katman");
        j.put("loaded", true);
        j.put("enabled", prefs.getAdblockEnabled());
        j.put("mode", prefs.getShieldMode());
        j.put("lists", lists);
        j.put("allowlist", allow);
        j.put("userFilters", userFilters);
        j.put("listStats", new JSONObject().put("rules", trackerHosts.size()));
        return j;
    }

    private JSONObject about() throws Exception {
        JSONArray licenses = new JSONArray()
                .put(new JSONObject().put("name", "GeckoView (Mozilla)").put("license", "MPL-2.0"))
                .put(new JSONObject().put("name", "uBlock Origin").put("license", "GPLv3"))
                .put(new JSONObject().put("name", "EasyList").put("license", "GPLv3 / CC BY-SA 3.0"))
                .put(new JSONObject().put("name", "AdGuard Türkçe Filtre").put("license", "GPLv3"));
        JSONObject ubo = new JSONObject();
        JSONArray list = extensions.json();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item != null && item.optString("name").toLowerCase(Locale.ROOT).contains("ublock")) {
                ubo = item;
            }
        }
        return new JSONObject()
                .put("name", "ANKA Browser")
                .put("version", AnkaInfo.VERSION_NAME)
                .put("versionCode", AnkaInfo.VERSION_CODE)
                .put("package", "com.anka.browser")
                .put("engine", "GeckoView " + host.engineVersion() + " (Firefox motoru)")
                .put("nativeBackend", NativeAnka.backendName())
                .put("nativeAvailable", NativeAnka.available())
                .put("ublockVersion", ubo.optString("version", "-"))
                .put("ublockInstalled", ubo.length() > 0)
                .put("shield", shield())
                .put("licenses", licenses)
                .put("buildDate", AnkaInfo.BUILD_DATE);
    }

    // --------------------------------------------------------------- işlemler
    @Override
    public String op(String name, Map<String, String> args) {
        try {
            switch (name) {
                // ---- okuma (sayfa çoğunlukla önbellekten karşılar, burada da tam)
                case "getSettings": return prefs.toJson().toString();
                case "getEngines": return engines().toString();
                case "getBookmarks": return new JSONObject().put("items", store.bookmarks()).toString();
                case "getHistory": return new JSONObject().put("items", store.history()).toString();
                case "getTopSites": return new JSONObject().put("items", store.topSites(8)).toString();
                case "getDownloads": return new JSONObject().put("items", store.downloads()).toString();
                case "getExtensions": return extensionsJson().toString();
                case "getShield": return shield().toString();
                case "getAbout": return about().toString();
                case "getTabs": return new JSONObject().put("items", host.tabsJson()).toString();
                case "getInit": return init().toString();
                case "getExtensionStatus":
                    return extensions.status(args.get("id")).toString();
                case "searchHistory": {
                    JSONArray items = new JSONArray();
                    JSONArray found = store.searchHistory(args.get("q"));
                    for (int i = 0; i < found.length(); i++) items.put(found.optJSONObject(i));
                    return new JSONObject().put("items", items).toString();
                }

                // ---- ayarlar
                case "setSetting": {
                    Map.Entry<String, String> single = single(args);
                    JSONObject json = new JSONObject();
                    json.put(single.getKey(), coerce(single.getValue()));
                    prefs.updateFromJson(json);
                    host.onSettingsChanged(single.getKey());
                    return ok().toString();
                }
                case "setSettings": {
                    JSONObject json = new JSONObject(args.get("json") == null ? "{}" : args.get("json"));
                    prefs.updateFromJson(json);
                    host.onSettingsChanged("");
                    return ok().toString();
                }

                // ---- yer imleri
                case "addBookmark": {
                    store.addBookmark(args.get("title"), args.get("url"));
                    return ok().put("items", store.bookmarks()).toString();
                }
                case "editBookmark": {
                    store.removeBookmark(args.get("url"));
                    store.addBookmark(args.get("title"), args.get("url"));
                    return ok().put("items", store.bookmarks()).toString();
                }
                case "removeBookmark": {
                    store.removeBookmark(args.get("url"));
                    return ok().put("items", store.bookmarks()).toString();
                }
                case "isBookmarked":
                    return new JSONObject().put("bookmarked", store.isBookmarked(args.get("url"))).toString();

                // ---- geçmiş
                case "clearHistory":
                    store.clearHistory();
                    return ok().toString();
                case "deleteHistory": {
                    store.deleteHistoryEntry(args.get("url"), args.get("time"));
                    return ok().put("items", store.history()).toString();
                }

                // ---- indirmeler
                case "removeDownload": {
                    store.removeDownload(parseLong(args.get("id")));
                    return ok().put("items", store.downloads()).toString();
                }
                case "clearDownloads":
                    store.clearDownloads();
                    return ok().put("items", store.downloads()).toString();
                case "openDownload":
                    host.openDownloadedFile(args.get("path"), args.get("mime"));
                    return ok().toString();

                // ---- uzantılar
                case "setExtensionEnabled":
                    extensions.setEnabled(args.get("id"), !"false".equals(args.get("enabled")));
                    return ok().put("items", extensions.json()).toString();
                case "removeExtension":
                    extensions.remove(args.get("id"));
                    return ok().put("items", extensions.json()).toString();
                case "installExtension":
                    host.installExtensionFromInput(args.get("input"));
                    return ok().toString();
                case "pickExtensionFile":
                    host.pickExtensionFile();
                    return ok().toString();
                case "openExtensionPopup":
                    host.openExtensionPopup(args.get("id"));
                    return ok().toString();
                case "openExtensionOptions":
                    host.openExtensionOptions(args.get("id"));
                    return ok().toString();

                // ---- kalkan
                case "setListEnabled":
                    prefs.put("adblockEnabled", !"false".equals(args.get("enabled")));
                    return ok().toString();
                case "setUserFilters":
                    userFilters = args.get("filters") == null ? "" : args.get("filters");
                    prefs.setUserFilters(userFilters);
                    return ok().toString();
                case "addAllowlistEntry": {
                    String host = args.get("host");
                    if (host != null && !host.trim().isEmpty()) {
                        allowlist.add(host.trim().toLowerCase(Locale.ROOT));
                        saveAllowlist();
                    }
                    return ok().put("allowlist", new JSONArray(allowlist)).toString();
                }
                case "removeAllowlistEntry": {
                    String host = args.get("host");
                    if (host != null) {
                        allowlist.remove(host.trim().toLowerCase(Locale.ROOT));
                        saveAllowlist();
                    }
                    return ok().put("allowlist", new JSONArray(allowlist)).toString();
                }
                case "resetShieldCounters":
                    blockedCount = 0;
                    prefs.setShieldBlocked(0);
                    return ok().toString();

                // ---- gezinme
                case "openUrl":
                    host.navigate(args.get("url"), false);
                    return ok().toString();
                case "allowAndOpen": {
                    // Kalkanın engellediği siteye kullanıcı devam etmek istedi:
                    // alan adı muaf listesine eklenir ve sayfa yeniden yüklenir.
                    String target = args.get("url");
                    String blockedHost = Urls.host(target).toLowerCase(Locale.ROOT);
                    if (!blockedHost.isEmpty()) {
                        allowlist.add(blockedHost);
                        saveAllowlist();
                    }
                    host.navigate(target, false);
                    return ok().toString();
                }
                case "openInNewTab":
                    host.navigate(args.get("url"), true);
                    return ok().toString();
                case "closeCurrentTab":
                    host.closeCurrentTab();
                    return ok().toString();
                case "shareCurrentUrl":
                    host.shareCurrentUrl();
                    return ok().toString();
                case "refreshChrome":
                    host.applyTheme();
                    return ok().toString();
                case "toast":
                    host.showToast(args.get("message"));
                    return ok().toString();

                // ---- uzantı mağazası (AMO)
                case "amoFeatured":
                    return new JSONObject()
                            .put("items", AmClient.featured(parseInt(args.get("limit"), 24)))
                            .put("store", "https://addons.mozilla.org/tr/firefox/").toString();
                case "amoSearch":
                    return new JSONObject()
                            .put("items", AmClient.search(args.get("query"), 24)).toString();
                case "amoInstall":
                    host.installFromAmo(args.get("slug"));
                    return ok().toString();

                // ---- bilgi
                case "trackerCheck":
                    return new JSONObject()
                            .put("host", Urls.host(args.get("url")))
                            .put("blocked", shouldBlockNavigation(args.get("url"))).toString();

                default:
                    return "{\"ok\":false,\"error\":\"bilinmeyen işlem: " + name + "\"}";
            }
        } catch (Throwable t) {
            Log.w(TAG, "işlem hatası (" + name + "): " + t);
            return "{\"ok\":false,\"error\":\"" + t.getClass().getSimpleName() + "\"}";
        }
    }

    private void saveAllowlist() {
        StringBuilder sb = new StringBuilder();
        for (String host : allowlist) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(host);
        }
        prefs.put("allowlist", sb.toString());
    }

    private static Map.Entry<String, String> single(Map<String, String> args) {
        for (Map.Entry<String, String> entry : args.entrySet()) {
            if (!"op".equals(entry.getKey())) return entry;
        }
        return new java.util.AbstractMap.SimpleEntry<>("", "");
    }

    private static Object coerce(String value) {
        if (value == null) return "";
        if ("true".equals(value)) return Boolean.TRUE;
        if ("false".equals(value)) return Boolean.FALSE;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) { }
        return value;
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value == null ? "0" : value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int parseInt(String value, int def) {
        try {
            return Integer.parseInt(value == null ? "" : value);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static JSONObject ok() {
        try {
            return new JSONObject().put("ok", true);
        } catch (Exception e) {
            return new JSONObject();
        }
    }
}
