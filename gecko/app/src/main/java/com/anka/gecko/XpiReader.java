/*
 * ANKA Browser (GeckoView) — XPI (WebExtension paketi) okuyucu
 *
 * GeckoView, kurulu bir uzantının manifest ayrıntılarını (popup, options, ikon)
 * doğrudan vermez. Bu yardımcı, .xpi dosyasını bir ZIP olarak açıp
 * manifest.json'u ve ikon baytlarını okur.
 */
package com.anka.gecko;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class XpiReader {

    public static final class Info {
        public String id = "";
        public String name = "";
        public String version = "";
        public String description = "";
        public String author = "";
        public String homepage = "";
        public String popupPath = "";
        public String optionsPath = "";
        public String iconPath = "";
        public byte[] iconBytes;
        public int iconColor = 0xFF1A73E8;
    }

    private XpiReader() { }

    /** XPI dosyasından manifest bilgilerini okur. */
    public static Info read(File xpi) {
        Info info = new Info();
        try (ZipFile zip = new ZipFile(xpi)) {
            ZipEntry manifestEntry = zip.getEntry("manifest.json");
            if (manifestEntry == null) return info;
            String json;
            try (InputStream in = zip.getInputStream(manifestEntry)) {
                json = new String(readAll(in), "UTF-8");
            }
            JSONObject m = new JSONObject(json);
            info.name = localized(m.optJSONObject("name"), m.optString("name", ""));
            info.description = localized(m.optJSONObject("description"), m.optString("description", ""));
            info.version = m.optString("version", "");
            info.homepage = m.optString("homepage_url", "");

            JSONObject author = m.optJSONObject("author");
            if (author != null) info.author = author.optString("name", "");
            if (info.author.isEmpty()) info.author = m.optString("author", "");

            JSONObject browserAction = m.optJSONObject("browser_action");
            if (browserAction == null) browserAction = m.optJSONObject("action");
            if (browserAction != null) {
                info.popupPath = sanitize(browserAction.optString("default_popup", ""));
            }

            JSONObject optionsUi = m.optJSONObject("options_ui");
            if (optionsUi != null) {
                info.optionsPath = sanitize(optionsUi.optString("page", ""));
            }
            if (info.optionsPath.isEmpty()) {
                info.optionsPath = sanitize(m.optString("options_page", ""));
            }

            JSONObject icons = m.optJSONObject("icons");
            if (icons != null) {
                int best = Integer.MAX_VALUE;
                java.util.Iterator<String> it = icons.keys();
                while (it.hasNext()) {
                    String key = it.next();
                    try {
                        int size = Integer.parseInt(key);
                        if (size < best) {
                            best = size;
                            info.iconPath = sanitize(icons.optString(key, ""));
                        }
                    } catch (NumberFormatException ignored) { }
                }
            }
            if (!info.iconPath.isEmpty()) {
                ZipEntry iconEntry = zip.getEntry(info.iconPath);
                if (iconEntry != null) {
                    try (InputStream in = zip.getInputStream(iconEntry)) {
                        info.iconBytes = readAll(in);
                    }
                }
            }
        } catch (Exception ignored) { }
        if (info.name.isEmpty()) info.name = xpi.getName();
        return info;
    }

    private static String localized(JSONObject obj, String fallback) {
        if (obj == null) return fallback;
        String tr = obj.optString("tr", "");
        if (!tr.isEmpty()) return tr;
        String en = obj.optString("en", "");
        if (!en.isEmpty()) return en;
        String us = obj.optString("en-US", "");
        if (!us.isEmpty()) return us;
        java.util.Iterator<String> it = obj.keys();
        if (it.hasNext()) return obj.optString(it.next(), fallback);
        return fallback;
    }

    private static String sanitize(String path) {
        if (path == null) return "";
        String p = path.trim();
        while (p.startsWith("/")) p = p.substring(1);
        return p;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    /** Kurulu bir uzantının dosyalarını (ör. arka plan betiği) dizine çıkarır. */
    public static boolean extractTo(File xpi, File targetDir) {
        try (ZipFile zip = new ZipFile(xpi)) {
            if (!targetDir.exists() && !targetDir.mkdirs()) return false;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                File out = new File(targetDir, entry.getName());
                File parent = out.getParentFile();
                if (parent == null || (parent.exists() ? !parent.isDirectory() : !parent.mkdirs())) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry);
                     FileOutputStream fos = new FileOutputStream(out)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
