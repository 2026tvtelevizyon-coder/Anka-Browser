/*
 * ANKA Browser (GeckoView) — arama motorları
 *
 * Varsayılan: DuckDuckGo. Kullanıcı Ayarlar'dan değiştirebilir (Google, Bing,
 * Yandex, Brave, Startpage, Ecosia, Qwant, Vikipedi, YouTube, Özel…).
 */
package com.anka.gecko;

import java.util.ArrayList;
import java.util.List;

public final class SearchEngines {

    public static final class Engine {
        public final String id;
        public final String name;
        public final String searchUrl;
        public final String suggestUrl;
        public final String shortLabel;

        Engine(String id, String name, String searchUrl, String suggestUrl, String shortLabel) {
            this.id = id;
            this.name = name;
            this.searchUrl = searchUrl;
            this.suggestUrl = suggestUrl;
            this.shortLabel = shortLabel;
        }

        public String build(String query) {
            String encoded = android.net.Uri.encode(query);
            return searchUrl.contains("%s")
                    ? searchUrl.replace("%s", encoded)
                    : searchUrl + encoded;
        }
    }

    public static final List<Engine> ALL = new ArrayList<>();

    static {
        ALL.add(new Engine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s",
                "https://duckduckgo.com/ac/?q=%s&type=list", "DDG"));
        ALL.add(new Engine("google", "Google", "https://www.google.com/search?q=%s",
                "https://suggestqueries.google.com/complete/search?client=firefox&q=%s", "G"));
        ALL.add(new Engine("bing", "Bing", "https://www.bing.com/search?q=%s",
                "https://api.bing.com/osjson.aspx?query=%s", "B"));
        ALL.add(new Engine("yandex", "Yandex", "https://yandex.com/search/?text=%s", "", "Ya"));
        ALL.add(new Engine("brave", "Brave Search", "https://search.brave.com/search?q=%s", "", "Br"));
        ALL.add(new Engine("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s", "", "S"));
        ALL.add(new Engine("ecosia", "Ecosia", "https://www.ecosia.org/search?q=%s", "", "E"));
        ALL.add(new Engine("qwant", "Qwant", "https://www.qwant.com/?q=%s&t=web", "", "Q"));
        ALL.add(new Engine("wikipedia_tr", "Vikipedi (TR)",
                "https://tr.wikipedia.org/w/index.php?search=%s", "", "V"));
        ALL.add(new Engine("youtube", "YouTube", "https://www.youtube.com/results?search_query=%s", "", "YT"));
    }

    public static Engine byId(String id) {
        for (Engine e : ALL) {
            if (e.id.equals(id)) return e;
        }
        return ALL.get(0);
    }

    /** "Özel" motor: %s yerine sorgu yazılır. */
    public static Engine custom(String url) {
        if (url == null || url.trim().isEmpty()) return ALL.get(0);
        return new Engine("custom", "Özel", url, "", "Ö");
    }
}
