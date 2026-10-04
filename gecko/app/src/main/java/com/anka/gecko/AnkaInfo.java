/*
 * ANKA Browser (GeckoView) — sürüm bilgileri
 */
package com.anka.gecko;

import android.content.Context;

public final class AnkaInfo {

    public static final String PACKAGE_NAME = "com.anka.browser";
    public static final String VERSION_NAME = "2.0.0";
    public static final int VERSION_CODE = 3;
    public static final String BUILD_DATE = "2026-10-04";

    private AnkaInfo() { }

    public static String versionName(Context context) {
        try {
            String name = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
            return name == null ? VERSION_NAME : name;
        } catch (Exception e) {
            return VERSION_NAME;
        }
    }
}
