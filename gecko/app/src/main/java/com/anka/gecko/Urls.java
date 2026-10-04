/*
 * ANKA Browser (GeckoView) — adres yardımcıları
 *
 * İç sayfalar (anka://newtab, anka://settings …) yerel HTTP sunucusundan
 * (127.0.0.1) sunulur; böylece WebExtension köprüsü ve normal sayfa API'leri
 * çalışır, file:// kısıtlarına takılmayız.
 */
package com.anka.gecko;

import android.net.Uri;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Urls {

    private Urls() { }

    public static final String NEW_TAB = "anka://newtab";
    public static final String SETTINGS = "anka://settings";
    public static final String EXTENSIONS = "anka://extensions";
    public static final String STORE = "anka://store";
    public static final String HISTORY = "anka://history";
    public static final String BOOKMARKS = "anka://bookmarks";
    public static final String DOWNLOADS = "anka://downloads";
    public static final String SHIELD = "anka://shield";
    public static final String ABOUT = "anka://about";
    public static final String PRIVATE = "anka://private";

    public static final Map<String, String> INTERNAL_PAGES = new LinkedHashMap<>();

    static {
        INTERNAL_PAGES.put("newtab", "newtab.html");
        INTERNAL_PAGES.put("settings", "settings.html");
        INTERNAL_PAGES.put("extensions", "extensions.html");
        INTERNAL_PAGES.put("store", "store.html");
        INTERNAL_PAGES.put("history", "history.html");
        INTERNAL_PAGES.put("bookmarks", "bookmarks.html");
        INTERNAL_PAGES.put("downloads", "downloads.html");
        INTERNAL_PAGES.put("shield", "shield.html");
        INTERNAL_PAGES.put("about", "about.html");
        INTERNAL_PAGES.put("error", "error.html");
    }

    public static boolean isInternal(String url) {
        return url != null && url.startsWith("anka://");
    }

    /** anka://settings → http://127.0.0.1:PORT/anka/settings.html */
    public static String resolveInternal(String url) {
        if (url == null || !url.startsWith("anka://")) return url;
        String name = url.substring("anka://".length()).split("[?#]")[0];
        if (name.isEmpty()) name = "newtab";
        if ("private".equals(name)) name = "newtab";
        String file = INTERNAL_PAGES.get(name);
        if (file == null) file = "newtab.html";
        return PageServer.origin() + "/anka/" + file;
    }

    /** http://127.0.0.1:PORT/anka/settings.html → anka://settings */
    public static String toInternalDisplay(String url) {
        if (url == null) return null;
        String origin = PageServer.origin();
        if (!url.startsWith(origin + "/anka/")) return null;
        String tail = url.substring((origin + "/anka/").length());
        if (tail.contains("?")) tail = tail.substring(0, tail.indexOf('?'));
        for (Map.Entry<String, String> e : INTERNAL_PAGES.entrySet()) {
            if (e.getValue().equals(tail)) return "anka://" + e.getKey();
        }
        return null;
    }

    /** Adres çubuğuna yazılanı yüklenecek adrese çevirir. */
    public static String fromUserInput(String input, SearchEngines.Engine engine) {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty()) return NEW_TAB;
        if (text.startsWith("anka://")) return text;
        for (String scheme : new String[]{"http://", "https://", "file://", "about:", "data:",
                "content://", "mailto:", "tel:", "sms:", "ftp://"}) {
            if (text.toLowerCase().startsWith(scheme)) return normalize(text);
        }
        boolean looksLikeHost = !text.contains(" ") &&
                (text.contains(".") || text.equalsIgnoreCase("localhost")
                        || text.matches("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?$")
                        || text.matches("^[a-zA-Z0-9-]+:\\d+$"));
        if (looksLikeHost) return normalize("https://" + text);
        return engine.build(text);
    }

    public static String normalize(String url) {
        if (url == null) return NEW_TAB;
        String t = url.trim().replace(" ", "%20");
        if (t.isEmpty()) return NEW_TAB;
        if (t.contains("://") || t.startsWith("about:") || t.startsWith("data:")
                || t.startsWith("file:") || t.startsWith("mailto:") || t.startsWith("tel:")
                || t.startsWith("content:")) {
            return t;
        }
        return "https://" + t;
    }

    /** Adres çubuğunda gösterilecek kısa biçim. */
    public static String forDisplay(String url) {
        if (url == null) return "";
        String internal = toInternalDisplay(url);
        if (internal != null) return internal;
        if (NEW_TAB.equals(url)) return "";
        String u = url;
        u = u.replaceFirst("^https://", "").replaceFirst("^http://", "").replaceFirst("^www\\.", "");
        if (u.length() > 1 && u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    public static String host(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h == null ? "" : h;
        } catch (Exception e) {
            return "";
        }
    }

    public static String label(String url) {
        String internal = toInternalDisplay(url);
        if (internal != null) {
            String name = internal.substring("anka://".length());
            switch (name) {
                case "newtab": return "Yeni sekme";
                case "settings": return "Ayarlar";
                case "extensions": return "Uzantılar";
                case "store": return "Uzantı Mağazası";
                case "history": return "Geçmiş";
                case "bookmarks": return "Yer imleri";
                case "downloads": return "İndirilenler";
                case "shield": return "ANKA Kalkanı";
                case "about": return "Hakkında";
                default: return "ANKA";
            }
        }
        return url;
    }
}
