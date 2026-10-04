/*
 * ANKA Browser (GeckoView) — sekme modeli
 */
package com.anka.gecko;

import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;

public final class Tab {

    public final String id;
    public final boolean incognito;
    public final GeckoSession session;
    public final GeckoView view;

    public String title = "";
    public String url = "";
    public String displayUrl = "";
    public boolean desktopMode;
    public int progress;
    public boolean loading;
    public boolean canGoBack;
    public boolean canGoForward;

    public Tab(String id, boolean incognito, GeckoSession session, GeckoView view) {
        this.id = id;
        this.incognito = incognito;
        this.session = session;
        this.view = view;
    }
}
