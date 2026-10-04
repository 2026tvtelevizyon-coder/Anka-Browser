/*
 * ANKA Browser (GeckoView) — addons.mozilla.org (AMO) istemcisi
 *
 * Uzantı Mağazası ekranı bu API üzerinden çalışır: arama, öne çıkanlar,
 * sürüm bilgisi ve imzalı .xpi indirme. Tüm istekler cihazdan doğrudan
 * AMO'ya gider; araya sunucu girmez.
 */
package com.anka.gecko;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

public final class AmClient {

    private static final String API = "https://addons.mozilla.org/api/v5/addons";
    /** GeckoView uygulamaları Firefox uzantılarını (imzalı XPI) kullanır. */
    private static final String QUERY = "?app=firefox&lang=tr&page_size=%d";

    /** Uygulamanın kullanıcı aracısı. */
    public static String userAgent = "ANKA/2.0 (Android)";

    private AmClient() { }

    /** Öne çıkan / en çok kullanılan uzantılar. */
    public static JSONArray featured(int limit) {
        return request(API + "/search/" + String.format(Locale.ROOT, QUERY, limit)
                + "&sort=users&type=extension", limit);
    }

    /** Arama. */
    public static JSONArray search(String query, int limit) {
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            return request(API + "/search/" + String.format(Locale.ROOT, QUERY, limit)
                    + "&q=" + encoded + "&type=extension", limit);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static JSONArray request(String url, int limit) {
        JSONArray out = new JSONArray();
        try {
            String body = httpGet(url);
            if (body == null) return out;
            JSONObject json = new JSONObject(body);
            JSONArray results = json.optJSONArray("results");
            if (results == null) return out;
            for (int i = 0; i < results.length() && out.length() < limit; i++) {
                JSONObject addon = results.optJSONObject(i);
                if (addon == null) continue;
                out.put(map(addon));
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** AMO yanıtını arayüzün beklediği sade biçime çevirir. */
    private static JSONObject map(JSONObject addon) throws Exception {
        JSONObject o = new JSONObject();
        o.put("slug", addon.optString("slug", ""));
        o.put("name", localized(addon.optJSONObject("name"), addon.optString("name", "")));
        o.put("summary", localized(addon.optJSONObject("summary"),
                addon.optString("summary", "")));
        o.put("icon", addon.optString("icon_url", ""));
        o.put("id", addon.optString("guid", addon.optString("id", "")));
        o.put("users", addon.optInt("average_daily_users", 0));
        JSONObject ratings = addon.optJSONObject("ratings");
        o.put("rating", ratings == null ? 0 : ratings.optDouble("average", 0));
        o.put("author", authorOf(addon));
        JSONObject current = addon.optJSONObject("current_version");
        if (current != null) {
            o.put("version", current.optString("version", ""));
            JSONObject file = current.optJSONObject("file");
            if (file != null) {
                o.put("fileUrl", file.optString("url", ""));
                o.put("fileSize", file.optLong("size", 0));
            }
        }
        return o;
    }

    private static String authorOf(JSONObject addon) {
        JSONArray authors = addon.optJSONArray("authors");
        if (authors == null || authors.length() == 0) return "";
        JSONObject first = authors.optJSONObject(0);
        return first == null ? "" : first.optString("name", "");
    }

    private static String localized(JSONObject obj, String fallback) {
        if (obj == null) return fallback;
        for (String key : new String[]{"tr", "en-US", "en"}) {
            String value = obj.optString(key, "");
            if (!value.isEmpty()) return value;
        }
        java.util.Iterator<String> it = obj.keys();
        return it.hasNext() ? obj.optString(it.next(), fallback) : fallback;
    }

    /** Add-on ayrıntısından güncel XPI indirme adresini çözer. */
    public static String resolveXpiUrl(String slug) {
        try {
            String body = httpGet(API + "/addon/" + slug + "/?app=firefox&lang=tr");
            if (body == null) return null;
            JSONObject addon = new JSONObject(body);
            JSONObject current = addon.optJSONObject("current_version");
            if (current == null) return null;
            JSONObject file = current.optJSONObject("file");
            return file == null ? null : file.optString("url", null);
        } catch (Exception e) {
            return null;
        }
    }

    /** XPI dosyasını indirir (imzalı paket). */
    public static File download(String url, File targetDir, String fileName) {
        try {
            if (!targetDir.exists() && !targetDir.mkdirs()) return null;
            File out = new File(targetDir, fileName);
            HttpURLConnection conn = open(url);
            if (conn == null) return null;
            if (conn.getResponseCode() >= 400) {
                conn.disconnect();
                return null;
            }
            try (InputStream in = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
            }
            conn.disconnect();
            return out.length() > 0 ? out : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String httpGet(String url) {
        try {
            HttpURLConnection conn = open(url);
            if (conn == null) return null;
            int code = conn.getResponseCode();
            if (code >= 400) {
                conn.disconnect();
                return null;
            }
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return new String(out.toByteArray(), "UTF-8");
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static HttpURLConnection open(String url) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(25000);
            conn.setRequestProperty("User-Agent", userAgent);
            conn.setRequestProperty("Accept", "application/json, */*");
            conn.setInstanceFollowRedirects(true);
            return conn;
        } catch (Exception e) {
            return null;
        }
    }
}
