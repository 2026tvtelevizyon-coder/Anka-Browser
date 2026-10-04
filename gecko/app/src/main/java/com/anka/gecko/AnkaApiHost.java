/*
 * ANKA Browser (GeckoView) — iç sayfa API'sinin etkinlikten beklediği işlemler
 *
 * AnkaApi bu arayüz üzerinden arayüzle konuşur; böylece köprü ile arayüz
 * birbirinden ayrılır ve test edilebilir kalır.
 */
package com.anka.gecko;

import android.content.Context;

public interface AnkaApiHost {

    Context context();

    String tabsJson();

    String engineVersion();

    void onSettingsChanged(String key);

    void applyTheme();

    void navigate(String url, boolean newTab);

    void closeCurrentTab();

    void shareCurrentUrl();

    void showToast(String message);

    void openDownloadedFile(String path, String mime);

    void installExtensionFromInput(String input);

    void pickExtensionFile();

    void openExtensionPopup(String id);

    void openExtensionOptions(String id);

    void installFromAmo(String slug);

    boolean shouldBlockNavigation(String url);
}
