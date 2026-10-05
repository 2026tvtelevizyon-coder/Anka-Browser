package org.mozilla.geckoview;
import android.content.Context;
public class GeckoRuntime {
    public static class Settings { }
    public static GeckoRuntime create(Context context) { return null; }
    public static GeckoRuntime create(Context context, GeckoRuntimeSettings settings) { return null; }
    public GeckoRuntimeSettings getSettings() { return null; }
    public WebExtensionController getWebExtensionController() { return null; }
    public String getVersion() { return "stub"; }
    public void shutdown() { }
}
