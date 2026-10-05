/*
 * ANKA Browser (GeckoView) — tercihler
 *
 * İç sayfalar (Ayarlar) ile aynı anahtar adlarını kullanır; böylece mevcut
 * arayüz kodu değişmeden çalışır.
 */
package com.anka.gecko;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

public final class Prefs {

    private static final String FILE = "anka_prefs";

    private final SharedPreferences sp;

    public Prefs(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private String str(String key, String def) {
        return sp.getString(key, def);
    }

    private boolean bool(String key, boolean def) {
        return sp.getBoolean(key, def);
    }

    // ------------------------------------------------------------------ arama
    public String getSearchEngineId() { return str("searchEngineId", "duckduckgo"); }
    public void setSearchEngineId(String v) { put("searchEngineId", v); }

    public String getCustomSearchUrl() { return str("customSearchUrl", ""); }
    public void setCustomSearchUrl(String v) { put("customSearchUrl", v); }

    public SearchEngines.Engine engine() {
        return "custom".equals(getSearchEngineId())
                ? SearchEngines.custom(getCustomSearchUrl())
                : SearchEngines.byId(getSearchEngineId());
    }

    public String getHomepage() { return str("homepage", Urls.NEW_TAB); }
    public void setHomepage(String v) { put("homepage", v); }

    public boolean getSearchSuggestions() { return bool("searchSuggestions", false); }
    public boolean getSaveHistory() { return bool("saveHistory", true); }

    // --------------------------------------------------------------- görünüm
    public String getTheme() { return str("theme", "system"); }
    public String getToolbarPosition() { return str("toolbarPosition", "top"); }

    // ------------------------------------------------------------- gizlilik
    public boolean getAdblockEnabled() { return bool("adblockEnabled", true); }
    public String getShieldMode() { return str("shieldMode", "standard"); }
    public String getAllowlist() { return str("allowlist", ""); }
    public boolean getDoNotTrack() { return bool("doNotTrack", true); }
    public boolean getJavaScriptEnabled() { return bool("javaScriptEnabled", true); }
    public boolean getImagesEnabled() { return bool("imagesEnabled", true); }
    public boolean getMediaAutoPlay() { return bool("mediaAutoPlay", false); }
    public boolean getRestoreTabs() { return bool("restoreTabs", true); }

    // ------------------------------------------------------------- uzantılar
    public boolean getExtensionsEnabled() { return bool("extensionsEnabled", true); }
    public boolean getExtensionDevMode() { return bool("extensionDevMode", false); }

    public boolean getDesktopMode() { return bool("desktopMode", false); }

    // --------------------------------------------------------------- kalkan
    public int getShieldBlocked() { return sp.getInt("shieldBlocked", 0); }
    public void setShieldBlocked(int value) { sp.edit().putInt("shieldBlocked", value).apply(); }
    public String getUserFilters() { return str("userFilters", ""); }
    public void setUserFilters(String value) { put("userFilters", value); }

    // ------------------------------------------------------------------ yazma
    /** Ham dize okuma (kayıtlı sekmeler gibi iç kullanım alanları için). */
    public String getString(String key, String def) { return str(key, def); }

    public void put(String key, Object value) {
        SharedPreferences.Editor e = sp.edit();
        if (value instanceof Boolean) e.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) e.putInt(key, (Integer) value);
        else e.putString(key, String.valueOf(value));
        e.apply();
    }

    /** İç sayfaların beklediği JSON görünümü. */
    public JSONObject toJson() {
        try {
            JSONObject j = new JSONObject();
            j.put("searchEngineId", getSearchEngineId());
            j.put("searchEngineName", engine().name);
            j.put("customSearchUrl", getCustomSearchUrl());
            j.put("homepage", getHomepage());
            j.put("searchSuggestions", getSearchSuggestions());
            j.put("saveHistory", getSaveHistory());
            j.put("theme", getTheme());
            j.put("toolbarPosition", getToolbarPosition());
            j.put("adblockEnabled", getAdblockEnabled());
            j.put("shieldMode", getShieldMode());
            j.put("doNotTrack", getDoNotTrack());
            j.put("javaScriptEnabled", getJavaScriptEnabled());
            j.put("imagesEnabled", getImagesEnabled());
            j.put("mediaAutoPlay", getMediaAutoPlay());
            j.put("restoreTabs", getRestoreTabs());
            j.put("extensionsEnabled", getExtensionsEnabled());
            j.put("extensionDevMode", getExtensionDevMode());
            j.put("desktopMode", getDesktopMode());
            return j;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** İç sayfalardan gelen tek bir ayarı yazar. */
    public void set(String key, Object value) {
        if (value == null) return;
        if ("searchEngineId".equals(key)) setSearchEngineId(String.valueOf(value));
        else if ("customSearchUrl".equals(key)) setCustomSearchUrl(String.valueOf(value));
        else if ("homepage".equals(key)) setHomepage(String.valueOf(value));
        else put(key, value);
    }

    /** İç sayfalardan gelen toplu ayar güncellemesi. */
    public void updateFromJson(JSONObject json) {
        java.util.Iterator<String> keys = json.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = json.opt(key);
            if (value instanceof String && ("true".equals(value) || "false".equals(value))) {
                value = Boolean.parseBoolean((String) value);
            } else if (value instanceof String && ((String) value).matches("-?\\d+")) {
                try { value = Integer.parseInt((String) value); } catch (NumberFormatException ignored) { }
            }
            set(key, value);
        }
    }
}
