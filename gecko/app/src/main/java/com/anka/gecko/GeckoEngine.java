/*
 * ANKA Browser (GeckoView) — motor çekirdeği
 *
 * GeckoRuntime tek seferlik oluşturulur; her sekme bir GeckoSession'dır.
 * Motor APK'nın içinde gelir (cihazın WebView'ine bağımlı değildir), bu yüzden
 * sürüm sabittir ve uzantılar gerçek WebExtension API'leriyle çalışır.
 */
package com.anka.gecko;

import android.content.Context;
import android.util.Log;

import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.WebExtensionController;

public final class GeckoEngine {

    private static final String TAG = "AnkaGecko";

    private final Context context;
    private final Prefs prefs;
    private GeckoRuntime runtime;

    public GeckoEngine(Context context, Prefs prefs) {
        this.context = context.getApplicationContext();
        this.prefs = prefs;
    }

    /** Motoru başlatır (ilk çağrıda oluşturulur). */
    public GeckoRuntime runtime() {
        if (runtime != null) return runtime;
        GeckoRuntimeSettings.Builder builder = new GeckoRuntimeSettings.Builder()
                .consoleOutput(false)
                .remoteDebuggingEnabled(false)
                .aboutConfigEnabled(true);

        // Otomatik oynatma: ayar kapalıysa sesli medya kendiliğinden başlamaz.
        Object autoplay = GeckoCompat.constant("org.mozilla.geckoview.GeckoRuntimeSettings",
                prefs.getMediaAutoPlay() ? "AUTOPLAY_DEFAULT_ALLOWED" : "AUTOPLAY_DEFAULT_BLOCKED_ALL");
        if (autoplay instanceof Integer) {
            GeckoCompat.call(builder, "autoplayDefault", autoplay);
        }
        // JavaScript motoru genel anahtarı (sekme ayarı ayrıca uygulanır).
        GeckoCompat.call(builder, "javaScriptEnabled", prefs.getJavaScriptEnabled());

        try {
            runtime = GeckoRuntime.create(context, builder.build());
        } catch (Throwable t) {
            Log.w(TAG, "zengin ayarlarla başlatılamadı, varsayılanlara dönülüyor: " + t);
            runtime = GeckoRuntime.create(context);
        }
        GeckoRuntimeSettings settings = runtime.getSettings();
        if (settings != null) {
            GeckoCompat.call(settings, "setJavaScriptEnabled", prefs.getJavaScriptEnabled());
            GeckoCompat.call(settings, "setAutoplayDefault", autoplay);
            GeckoCompat.call(settings, "setAboutConfigEnabled", true);
        }
        Log.i(TAG, "GeckoView motoru hazır · " + engineVersion());
        return runtime;
    }

    /** Motor sürümü (Hakkında ve Ayarlar ekranlarında gösterilir). */
    public String engineVersion() {
        try {
            if (runtime != null) {
                Object value = GeckoCompat.call(runtime, "getVersion");
                if (value instanceof String && !((String) value).isEmpty()) {
                    return "GeckoView " + value;
                }
            }
        } catch (Throwable ignored) { }
        return "GeckoView";
    }

    public WebExtensionController extensions() {
        try {
            return runtime().getWebExtensionController();
        } catch (Throwable t) {
            Log.w(TAG, "uzantı denetleyicisi alınamadı: " + t);
            return null;
        }
    }

    /** Yeni sekme oturumu (gizli mod ve masaüstü modu desteklenir). */
    public GeckoSession newSession(boolean privateMode, boolean desktopMode) {
        GeckoSession session = new GeckoSession();
        session.open(runtime());
        GeckoSessionSettings s = session.getSettings();
        applySettings(s, privateMode, desktopMode);
        return session;
    }

    /** Sekme ayarlarını tercihlere göre uygular. */
    public void applySettings(GeckoSessionSettings s, boolean privateMode, boolean desktopMode) {
        if (s == null) return;
        GeckoCompat.call(s, "setUsePrivateMode", privateMode);
        GeckoCompat.call(s, "setDesktopMode", desktopMode);
        Object uaMode = GeckoCompat.constant("org.mozilla.geckoview.GeckoSessionSettings",
                desktopMode ? "USER_AGENT_MODE_DESKTOP" : "USER_AGENT_MODE_MOBILE");
        if (uaMode instanceof Integer) {
            GeckoCompat.call(s, "setUserAgentMode", uaMode);
        }
        GeckoCompat.call(s, "setJavaScriptEnabled", prefs.getJavaScriptEnabled());
        GeckoCompat.call(s, "setShowImages", prefs.getImagesEnabled());
        GeckoCompat.call(s, "setDoNotTrack", prefs.getDoNotTrack());
        // İzleme koruması: kalkan ayarına göre (reflection; sürüm farklarına dayanıklı).
        String shield = prefs.getShieldMode();
        GeckoCompat.call(s, "setUseTrackingProtection", prefs.getAdblockEnabled()
                && !"off".equals(shield));
    }
}
