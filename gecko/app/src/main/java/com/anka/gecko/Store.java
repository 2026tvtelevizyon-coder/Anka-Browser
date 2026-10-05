/*
 * ANKA Browser (GeckoView) — yerel veri deposu (yer imleri, geçmiş, indirmeler)
 *
 * Veriler cihazda JSON olarak tutulur; iç sayfaların beklediği alan adları
 * korunur (id, title, url, time, date, host, count, fileName, path, mime…).
 */
package com.anka.gecko;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Store {

    private static final int HISTORY_LIMIT = 800;

    private final SharedPreferences sp;

    public Store(Context context) {
        sp = context.getApplicationContext().getSharedPreferences("anka_store", Context.MODE_PRIVATE);
    }

    private JSONArray array(String key) {
        try {
            String raw = sp.getString(key, "[]");
            return new JSONArray(raw == null ? "[]" : raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void save(String key, JSONArray arr) {
        sp.edit().putString(key, arr.toString()).apply();
    }

    private static long now() { return System.currentTimeMillis(); }

    private static String dateLabel() {
        return new SimpleDateFormat("dd MMM yyyy", new Locale("tr", "TR")).format(new Date());
    }

    // ------------------------------------------------------------- yer imleri
    public JSONArray bookmarks() {
        JSONArray items = array("bookmarks");
        List<JSONObject> list = toList(items);
        Collections.sort(list, (a, b) -> Long.compare(b.optLong("added"), a.optLong("added")));
        return fromList(list);
    }

    public boolean isBookmarked(String url) {
        for (JSONObject o : toList(array("bookmarks"))) {
            if (url != null && url.equals(o.optString("url"))) return true;
        }
        return false;
    }

    public void addBookmark(String title, String url) {
        if (url == null || url.isEmpty()) return;
        JSONArray arr = array("bookmarks");
        for (JSONObject o : toList(arr)) {
            if (url.equals(o.optString("url"))) return;
        }
        try {
            arr.put(new JSONObject()
                    .put("id", "bm-" + now())
                    .put("title", title == null || title.isEmpty() ? Urls.forDisplay(url) : title)
                    .put("url", url)
                    .put("folder", "")
                    .put("added", now()));
            save("bookmarks", arr);
        } catch (Exception ignored) { }
    }

    public void removeBookmark(String url) {
        JSONArray arr = array("bookmarks");
        JSONArray out = new JSONArray();
        for (JSONObject o : toList(arr)) {
            if (!(url != null && url.equals(o.optString("url")))) out.put(o);
        }
        save("bookmarks", out);
    }

    // ----------------------------------------------------------------- geçmiş
    public JSONArray history() {
        return array("history");
    }

    /** Aynı adres tekrar ziyaret edilirse kayıt güncellenir (saat/tarih yenilenir). */
    public void addVisit(String url, String title) {
        if (url == null || url.isEmpty() || url.startsWith("about:")
                || url.startsWith("data:") || Urls.isInternal(url)) {
            return;
        }
        JSONArray arr = array("history");
        JSONArray out = new JSONArray();
        boolean found = false;
        for (JSONObject o : toList(arr)) {
            if (!found && url.equals(o.optString("url"))) {
                try {
                    o.put("time", now());
                    o.put("date", dateLabel());
                    if (title != null && !title.isEmpty()) o.put("title", title);
                } catch (Exception ignored) { }
                found = true;
            }
            out.put(o);
        }
        if (!found) {
            try {
                out.put(new JSONObject()
                        .put("title", title == null || title.isEmpty() ? Urls.forDisplay(url) : title)
                        .put("url", url)
                        .put("time", now())
                        .put("date", dateLabel()));
            } catch (Exception ignored) { }
        }
        List<JSONObject> list = toList(out);
        if (list.size() > HISTORY_LIMIT) list = list.subList(0, HISTORY_LIMIT);
        JSONArray trimmed = new JSONArray();
        for (JSONObject o : list) trimmed.put(o);
        save("history", trimmed);
        addTopSite(url);
    }

    public void clearHistory() { save("history", new JSONArray()); }

    public void deleteHistoryEntry(String url, String time) {
        JSONArray out = new JSONArray();
        for (JSONObject o : toList(array("history"))) {
            boolean sameUrl = url != null && url.equals(o.optString("url"));
            boolean sameTime = time == null || time.isEmpty()
                    || time.equals(String.valueOf(o.optLong("time")));
            if (!(sameUrl && sameTime)) out.put(o);
        }
        save("history", out);
    }

    // -------------------------------------------------------------- sık gelen
    private void addTopSite(String url) {
        String host = Urls.host(url);
        if (host.isEmpty()) return;
        JSONArray arr = array("topsites");
        JSONArray out = new JSONArray();
        boolean found = false;
        for (JSONObject o : toList(arr)) {
            if (!found && host.equals(o.optString("host"))) {
                try {
                    o.put("count", o.optInt("count", 0) + 1);
                    o.put("last", now());
                } catch (Exception ignored) { }
                found = true;
            }
            out.put(o);
        }
        if (!found) {
            try {
                out.put(new JSONObject().put("host", host).put("url", "https://" + host)
                        .put("count", 1).put("last", now()));
            } catch (Exception ignored) { }
        }
        save("topsites", out);
    }

    public JSONArray topSites(int limit) {
        List<JSONObject> list = toList(array("topsites"));
        Collections.sort(list, (a, b) -> Integer.compare(b.optInt("count"), a.optInt("count")));
        if (list.size() > limit) list = list.subList(0, limit);
        return fromList(list);
    }

    /** Adres çubuğu önerileri için geçmiş araması. */
    public JSONArray searchHistory(String query) {
        JSONArray out = new JSONArray();
        if (query == null || query.trim().isEmpty()) return out;
        String q = query.toLowerCase(new Locale("tr", "TR"));
        List<JSONObject> list = toList(array("history"));
        for (JSONObject o : list) {
            String url = o.optString("url").toLowerCase(new Locale("tr", "TR"));
            String title = o.optString("title").toLowerCase(new Locale("tr", "TR"));
            if (url.contains(q) || title.contains(q)) {
                try {
                    out.put(new JSONObject().put("url", o.optString("url"))
                            .put("title", o.optString("title")));
                } catch (Exception ignored) { }
                if (out.length() >= 6) break;
            }
        }
        return out;
    }

    // ------------------------------------------------------------ indirmeler
    public JSONArray downloads() {
        List<JSONObject> list = toList(array("downloads"));
        Collections.sort(list, (a, b) -> Long.compare(b.optLong("time"), a.optLong("time")));
        return fromList(list);
    }

    public long recordDownload(String url, String fileName, String path, String mime) {
        long id = now();
        JSONArray arr = array("downloads");
        try {
            arr.put(new JSONObject()
                    .put("id", id)
                    .put("fileName", fileName)
                    .put("url", url)
                    .put("path", path)
                    .put("mime", mime == null ? "" : mime)
                    .put("status", "downloading")
                    .put("time", id));
            save("downloads", arr);
        } catch (Exception ignored) { }
        return id;
    }

    public void updateDownload(long id, String status, long size) {
        JSONArray out = new JSONArray();
        for (JSONObject o : toList(array("downloads"))) {
            if (o.optLong("id") == id) {
                try {
                    o.put("status", status);
                    if (size >= 0) o.put("size", size);
                } catch (Exception ignored) { }
            }
            out.put(o);
        }
        save("downloads", out);
    }

    public void removeDownload(long id) {
        JSONArray out = new JSONArray();
        for (JSONObject o : toList(array("downloads"))) {
            if (o.optLong("id") != id) out.put(o);
        }
        save("downloads", out);
    }

    public void clearDownloads() { save("downloads", new JSONArray()); }

    // -------------------------------------------------------------- yardımcı
    private static List<JSONObject> toList(JSONArray arr) {
        List<JSONObject> list = new ArrayList<>();
        Map<String, JSONObject> dedupe = new LinkedHashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) list.add(o);
        }
        return list;
    }

    private static JSONArray fromList(List<JSONObject> list) {
        JSONArray arr = new JSONArray();
        for (JSONObject o : list) arr.put(o);
        return arr;
    }

    /** Dosya adı tahmini (indirme kaydı için). */
    public static String guessFileName(String url, String contentDisposition, String mime) {
        if (contentDisposition != null) {
            String[] parts = contentDisposition.split(";");
            for (String part : parts) {
                String p = part.trim();
                if (p.toLowerCase(Locale.ROOT).startsWith("filename=")) {
                    String name = p.substring("filename=".length()).replace("\"", "").trim();
                    if (!name.isEmpty()) return name;
                }
            }
        }
        try {
            String last = Uri.parse(url).getLastPathSegment();
            if (last != null && !last.isEmpty()) return last;
        } catch (Exception ignored) { }
        String ext = mime != null && mime.contains("pdf") ? ".pdf" : ".bin";
        return "anka-indirme-" + now() + ext;
    }
}
