/*
 * ANKA Browser (GeckoView) — uzantı yönetimi
 *
 * GeckoView gerçek WebExtension altyapısını içerir: .xpi paketleri kurulur,
 * arka plan betikleri çalışır, içerik betikleri sayfalara enjekte edilir.
 * Bu sınıf; kurulum (dosyadan ve AMO'dan), aç/kapat, kaldırma, listeleme ve
 * pencere/ayar sayfası adreslerini çözer.
 *
 * uBlock Origin paketle birlikte gelir ve ilk açılışta kurulur.
 */
package com.anka.gecko;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public final class Extensions {

    private static final String TAG = "AnkaExtensions";
    private static final String RECORDS = "anka_extensions";

    /** Paketle gelen uzantılar: dosya adı → görünen ad. */
    public static final String BUNDLED_DIR = "extensions";

    private final Context context;
    private final GeckoEngine engine;
    private final Prefs prefs;
    private final SharedPreferences records;
    private final List<Object> live = new ArrayList<>();
    private Runnable onChange = () -> { };

    public Extensions(Context context, GeckoEngine engine, Prefs prefs) {
        this.context = context.getApplicationContext();
        this.engine = engine;
        this.prefs = prefs;
        this.records = this.context.getSharedPreferences(RECORDS, Context.MODE_PRIVATE);
    }

    public void setOnChange(Runnable listener) { this.onChange = listener; }

    // --------------------------------------------------------------- kurulum
    /** Paketle gelen .xpi dosyalarını (uBlock Origin) ilk açılışta kurar. */
    public void installBundled() {
        if (!prefs.getExtensionsEnabled()) return;
        try {
            String[] files = context.getAssets().list(BUNDLED_DIR);
            if (files == null) return;
            for (String name : files) {
                if (!name.endsWith(".xpi")) continue;
                if (recordForKey(name) != null) continue;
                File target = new File(context.getFilesDir(), "ext/" + name);
                if (!target.exists()) {
                    try (InputStream in = context.getAssets().open(BUNDLED_DIR + "/" + name);
                         FileOutputStream out = new FileOutputStream(target)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                }
                Log.i(TAG, "paketli uzantı kuruluyor: " + name);
                install(target, "bundled:" + name, false);
            }
        } catch (Exception e) {
            Log.w(TAG, "paketli uzantılar kurulamadı: " + e);
        }
    }

    /**
     * .xpi dosyasını kurar.
     * @param source anahtar kaydı (paketli dosya adı veya AMO slug'ı)
     */
    public void install(File xpi, String source, boolean fromStore) {
        if (xpi == null || !xpi.exists()) {
            fail("Uzantı dosyası bulunamadı");
            return;
        }
        XpiReader.Info info = XpiReader.read(xpi);
        WebExtensionController controller = engine.extensions();
        if (controller == null) {
            fail("Uzantı motoru hazır değil");
            return;
        }
        Object result = installViaReflection(controller, xpi);
        if (result == null) {
            fail("Bu GeckoView sürümü uzantı kurulumunu desteklemiyor");
            return;
        }
        GeckoCompat.accept(result, (value, error) -> {
            if (error != null) {
                Log.w(TAG, "kurulum hatası: " + error);
                fail("Kurulamadı: " + error.getMessage());
                return;
            }
            saveRecord(info, xpi, source, fromStore);
            Log.i(TAG, "uzantı kuruldu: " + info.name + " " + info.version);
            refresh();
        });
    }

    private Object installViaReflection(WebExtensionController controller, File xpi) {
        String uri = "file://" + xpi.getAbsolutePath();
        Object result = GeckoCompat.call(controller, "install", uri, null, null);
        if (result == null) result = GeckoCompat.call(controller, "install", uri, null);
        if (result == null) result = GeckoCompat.call(controller, "install", uri);
        if (result == null) result = GeckoCompat.call(controller, "install", xpi);
        return result;
    }

    /** Kurulum başarısız olduğunda son hata (iç sayfalar gösterir). */
    private volatile String lastError = "";

    public String lastError() { return lastError; }

    private void fail(String message) {
        lastError = message;
        Log.w(TAG, message);
        onChange.run();
    }

    /** Kurulu uzantıları GeckoView'den yeniden okur. */
    public void refresh() {
        WebExtensionController controller = engine.extensions();
        if (controller == null) return;
        Object result = GeckoCompat.call(controller, "list");
        if (result == null) return;
        GeckoCompat.accept(result, (value, error) -> {
            if (error != null || !(value instanceof List)) return;
            List<?> list = (List<?>) value;
            live.clear();
            live.addAll(list);
            onChange.run();
        });
    }

    // ------------------------------------------------------------ aç / kapat
    public boolean setEnabled(String id, boolean enabled) {
        Object ext = find(id);
        if (ext == null) return false;
        Object result = GeckoCompat.call(ext, "setEnabled", enabled);
        if (result == null) {
            result = GeckoCompat.call(engine.extensions(), "setEnabled", ext, enabled);
        }
        if (result != null) {
            GeckoCompat.accept(result, (value, error) -> refresh());
            return true;
        }
        return false;
    }

    public boolean remove(String id) {
        Object ext = find(id);
        if (ext == null) return false;
        Object result = GeckoCompat.call(engine.extensions(), "uninstall", ext);
        if (result == null) result = GeckoCompat.call(ext, "uninstall");
        removeRecord(id);
        if (result != null) GeckoCompat.accept(result, (value, error) -> refresh());
        else refresh();
        return true;
    }

    private Object find(String id) {
        for (Object ext : live) {
            if (id != null && id.equals(extensionId(ext))) return ext;
        }
        return null;
    }

    /** GeckoView uzantı kimliği (metaData.id). */
    public static String extensionId(Object ext) {
        Object meta = GeckoCompat.field(ext, "metaData");
        Object id = GeckoCompat.field(meta, "id");
        return id == null ? "" : String.valueOf(id);
    }

    /** Uzantının taban adresi (moz-extension://<uuid>/). */
    public static String baseUrl(Object ext) {
        Object meta = GeckoCompat.field(ext, "metaData");
        Object url = GeckoCompat.field(meta, "baseUrl");
        return url == null ? "" : String.valueOf(url);
    }

    /** Popup sayfasının tam adresi (yoksa null). */
    public String popupUrl(String id) {
        JSONObject record = record(id);
        if (record == null || record.optString("popup").isEmpty()) return null;
        Object ext = find(id);
        String base = ext == null ? "" : baseUrl(ext);
        if (!base.isEmpty()) return base + record.optString("popup");
        return null;
    }

    /** Seçenekler sayfasının adresi (yoksa null). */
    public String optionsUrl(String id) {
        JSONObject record = record(id);
        if (record == null) return null;
        Object ext = find(id);
        String base = ext == null ? "" : baseUrl(ext);
        // Firefox uzantıları açıkken moz-extension adresi kullanılır.
        if (!base.isEmpty() && !record.optString("options").isEmpty()) {
            return base + record.optString("options");
        }
        String options = record.optString("options");
        if (!options.isEmpty()) return options;
        // GeckoView bazı uzantılarda seçenekler sayfasını kendi sunar.
        Object meta = ext == null ? null : GeckoCompat.field(ext, "metaData");
        Object optionsPage = meta == null ? null : GeckoCompat.field(meta, "optionsPageUrl");
        return optionsPage == null ? null : String.valueOf(optionsPage);
    }

    /** .xpi dosyasının cihazdaki yolu (paketli uzantılar için). */
    public String xpiPath(String id) {
        JSONObject record = record(id);
        return record == null ? null : record.optString("xpi", null);
    }

    // ------------------------------------------------------------- listeleme
    /** İç sayfaların beklediği uzantı listesi (önbellekten okunur). */
    public JSONArray json() {
        JSONArray out = new JSONArray();
        for (Object ext : live) {
            String id = extensionId(ext);
            JSONObject record = record(id);
            Object meta = GeckoCompat.field(ext, "metaData");
            try {
                JSONObject item = new JSONObject();
                item.put("id", id);
                item.put("name", meta == null ? (record != null ? record.optString("name") : id)
                        : GeckoCompat.string(meta, "name"));
                item.put("version", meta == null ? "" : GeckoCompat.string(meta, "version"));
                item.put("description", meta == null ? "" : GeckoCompat.string(meta, "description"));
                item.put("author", meta == null ? "" : GeckoCompat.string(meta, "creatorName"));
                item.put("enabled", meta == null || GeckoCompat.bool(meta, "enabled", true));
                item.put("hasPopup", record != null && !record.optString("popup").isEmpty());
                item.put("hasOptions", record != null && !record.optString("options").isEmpty());
                item.put("fromStore", record != null && record.optBoolean("fromStore"));
                item.put("sourceUrl", record == null ? "" : record.optString("source"));
                item.put("icon", record == null ? "" : record.optString("icon"));
                item.put("background", true);
                item.put("errors", new JSONArray());
                JSONArray permissions = new JSONArray();
                if (meta != null) {
                    Object perms = GeckoCompat.field(meta, "permissions");
                    if (perms instanceof List) {
                        for (Object p : (List<?>) perms) permissions.put(String.valueOf(p));
                    }
                }
                item.put("permissions", permissions);
                out.put(item);
            } catch (Exception ignored) { }
        }
        if (out.length() == 0) {
            // GeckoView listesi henüz gelmediyse kayıtlardan gösterelim.
            for (JSONObject record : allRecords()) {
                try {
                    out.put(new JSONObject()
                            .put("id", record.optString("id"))
                            .put("name", record.optString("name"))
                            .put("version", record.optString("version"))
                            .put("description", record.optString("description"))
                            .put("author", record.optString("author"))
                            .put("enabled", true)
                            .put("hasPopup", !record.optString("popup").isEmpty())
                            .put("hasOptions", !record.optString("options").isEmpty())
                            .put("fromStore", record.optBoolean("fromStore"))
                            .put("icon", record.optString("icon"))
                            .put("background", true)
                            .put("errors", new JSONArray())
                            .put("permissions", new JSONArray()));
                } catch (Exception ignored) { }
            }
        }
        return out;
    }

    public int count() { return json().length(); }

    public JSONObject status(String id) {
        JSONObject record = record(id);
        JSONObject out = new JSONObject();
        try {
            out.put("id", id);
            out.put("name", record == null ? id : record.optString("name"));
            out.put("version", record == null ? "" : record.optString("version"));
            out.put("installed", record != null);
            out.put("backend", engine.engineVersion());
            out.put("fromStore", record != null && record.optBoolean("fromStore"));
            out.put("sourceUrl", record == null ? "" : record.optString("source"));
        } catch (Exception ignored) { }
        return out;
    }

    /** Uzantı silinince kaydı da temizler. */
    public void removeRecord(String id) {
        records.edit().remove(id).apply();
    }

    // -------------------------------------------------------------- kayıtlar
    private void saveRecord(XpiReader.Info info, File xpi, String source, boolean fromStore) {
        try {
            JSONObject record = new JSONObject();
            record.put("id", info.id);
            record.put("name", info.name);
            record.put("version", info.version);
            record.put("description", info.description);
            record.put("author", info.author);
            record.put("popup", info.popupPath);
            record.put("options", info.optionsPath);
            record.put("source", source);
            record.put("fromStore", fromStore);
            record.put("xpi", xpi.getAbsolutePath());
            record.put("installedAt", System.currentTimeMillis());
            if (info.iconBytes != null) {
                String mime = info.iconPath.endsWith(".svg") ? "image/svg+xml" : "image/png";
                record.put("icon", "data:" + mime + ";base64,"
                        + Base64.encodeToString(info.iconBytes, Base64.NO_WRAP));
            }
            records.edit().putString(info.id, record.toString()).apply();
        } catch (Exception e) {
            Log.w(TAG, "uzantı kaydı yazılamadı: " + e);
        }
    }

    private JSONObject record(String id) {
        if (id == null) return null;
        String raw = records.getString(id, null);
        if (raw == null) return null;
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return null;
        }
    }

    /** Paketli uzantı dosya adıyla eşleşen kayıt var mı? */
    private JSONObject recordForKey(String assetName) {
        for (JSONObject o : allRecords()) {
            if (assetName.equals(o.optString("source").replace("bundled:", ""))) return o;
        }
        return null;
    }

    private List<JSONObject> allRecords() {
        List<JSONObject> list = new ArrayList<>();
        for (java.util.Map.Entry<String, ?> entry : records.getAll().entrySet()) {
            Object value = entry.getValue();
            if (!(value instanceof String)) continue;
            try {
                list.add(new JSONObject((String) value));
            } catch (Exception ignored) { }
        }
        return list;
    }

    /** GeckoRuntime yeniden başlatılırsa canlı listeyi tazeler. */
    public void attach(GeckoRuntime runtime) {
        refresh();
    }
}
