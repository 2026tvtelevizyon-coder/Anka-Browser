/*
 * ANKA Browser (GeckoView) — uygulama sınıfı
 */
package com.anka.gecko;

import android.app.Application;
import android.util.Log;

public final class AnkaApp extends Application {

    private static final String TAG = "AnkaApp";

    @Override
    public void onCreate() {
        super.onCreate();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            Log.e(TAG, "yakalanmayan hata (" + thread.getName() + ")", error);
            android.os.Process.killProcess(android.os.Process.myPid());
        });
        Log.i(TAG, "ANKA " + AnkaInfo.VERSION_NAME + " başlatıldı · motor: GeckoView");
    }
}
