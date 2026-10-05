/*
 * ANKA Browser (GeckoView) — sekme yöneticisi
 *
 * Her sekme bir GeckoSession + GeckoView çiftidir. Gezinti, başlık, ilerleme,
 * yeni pencere (target=_blank), indirme ve iletişim kutuları burada bağlanır.
 */
package com.anka.gecko;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission;
import org.mozilla.geckoview.GeckoSession.PromptDelegate;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebResponse;

import java.util.ArrayList;
import java.util.List;

public final class TabManager {

    private static final String TAG = "AnkaTabs";
    private static final int REQ_ANDROID_PERMISSION = 1003;

    private GeckoSession.PermissionDelegate.Callback pendingAndroidPermissionCallback;

    public interface Listener {
        void onTabsChanged();
        void onActiveTabChanged(Tab tab);
        void onTabStateChanged(Tab tab);
        void openDownload(Tab tab, WebResponse response);
        void onLongPress(Tab tab);
        GeckoResult<GeckoSession.PromptDelegate.PromptResponse> onFileRequest(
                GeckoSession session, GeckoSession.PromptDelegate.FilePrompt prompt);
    }

    private final MainActivity activity;
    private final GeckoEngine engine;
    private final FrameLayout container;
    private final Listener listener;
    private final List<Tab> tabs = new ArrayList<>();
    private int counter = 0;
    private String activeId;

    public TabManager(MainActivity activity, GeckoEngine engine, FrameLayout container,
                      Listener listener) {
        this.activity = activity;
        this.engine = engine;
        this.container = container;
        this.listener = listener;
    }

    public List<Tab> tabs() { return tabs; }

    public Tab active() {
        for (Tab t : tabs) {
            if (t.id.equals(activeId)) return t;
        }
        return tabs.isEmpty() ? null : tabs.get(tabs.size() - 1);
    }

    public Tab byId(String id) {
        for (Tab t : tabs) {
            if (t.id.equals(id)) return t;
        }
        return null;
    }

    public Tab create(String url, boolean foreground, boolean incognito) {
        boolean desktop = activity.prefs().getDesktopMode();
        GeckoSession session = engine.newSession(incognito, desktop);
        GeckoView view = new GeckoView(activity);
        view.setSession(session);
        String id = "tab-" + (++counter);
        Tab tab = new Tab(id, incognito, session, view);
        tab.desktopMode = desktop;
        tab.displayUrl = Urls.toInternalDisplay(url) == null ? url : Urls.toInternalDisplay(url);
        wire(tab);
        tabs.add(tab);
        container.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (foreground) {
            select(id);
        } else {
            view.setVisibility(View.GONE);
        }
        load(tab, url);
        listener.onTabsChanged();
        return tab;
    }

    public void select(String id) {
        Tab tab = byId(id);
        if (tab == null) return;
        activeId = id;
        for (Tab t : tabs) {
            t.view.setVisibility(t.id.equals(id) ? View.VISIBLE : View.GONE);
        }
        listener.onActiveTabChanged(tab);
        listener.onTabsChanged();
    }

    public void close(String id) {
        Tab tab = byId(id);
        if (tab == null) return;
        try {
            container.removeView(tab.view);
            tab.view.releaseSession();
            tab.session.close();
        } catch (Throwable t) {
            Log.w(TAG, "sekme kapatılamadı: " + t);
        }
        tabs.remove(tab);
        if (id.equals(activeId)) {
            Tab next = tabs.isEmpty() ? null : tabs.get(tabs.size() - 1);
            if (next != null) select(next.id);
            else activeId = null;
        }
        listener.onTabsChanged();
    }

    public void closeAll() {
        for (Tab tab : new ArrayList<>(tabs)) {
            try {
                container.removeView(tab.view);
                tab.view.releaseSession();
                tab.session.close();
            } catch (Throwable ignored) { }
        }
        tabs.clear();
        activeId = null;
    }

    /** Adresi (anka:// dâhil) yükler. */
    public void load(Tab tab, String input) {
        if (tab == null) return;
        String url = Urls.resolveInternal(input);
        tab.url = input;
        String internalDisplay = Urls.toInternalDisplay(url);
        tab.displayUrl = internalDisplay != null ? internalDisplay : url;
        try {
            tab.session.loadUri(url);
        } catch (Throwable t) {
            Log.w(TAG, "yüklenemedi (" + url + "): " + t);
        }
    }

    public void loadInActive(String input) {
        Tab tab = active();
        if (tab != null) load(tab, input);
        else create(input, true, false);
    }

    /** Aynı adres başka sekmede açıksa onu öne alır (sekme çoğaltmayı önler). */
    public Tab find(String url) {
        for (Tab t : tabs) {
            if (url != null && url.equals(t.url)) return t;
        }
        return null;
    }

    public JSONArray json() {
        JSONArray arr = new JSONArray();
        for (Tab t : tabs) {
            try {
                arr.put(new JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("url", t.displayUrl)
                        .put("incognito", t.incognito)
                        .put("active", t.id.equals(activeId))
                        .put("loading", t.loading));
            } catch (Exception ignored) { }
        }
        return arr;
    }

    // ------------------------------------------------------------------ bağlama
    private void wire(final Tab tab) {
        final GeckoSession session = tab.session;

        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            public void onPageStart(GeckoSession s) {
                tab.loading = true;
                listener.onTabStateChanged(tab);
            }

            public void onPageStop(GeckoSession s, boolean success) {
                tab.loading = false;
                tab.progress = 100;
                if (success) {
                    activity.onPageLoaded(tab);
                } else {
                    activity.onPageFailed(tab);
                }
                listener.onTabStateChanged(tab);
            }

            public void onProgressChange(GeckoSession s, int progress) {
                tab.progress = progress;
                listener.onTabStateChanged(tab);
            }
        });

        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            public void onTitleChange(GeckoSession s, String title) {
                tab.title = title == null ? "" : title;
                listener.onTabsChanged();
                if (tab == active()) listener.onTabStateChanged(tab);
            }

            public void onExternalResponse(GeckoSession s, WebResponse response) {
                listener.openDownload(tab, response);
            }

            public void onCrash(GeckoSession s) {
                activity.showToast("Sekme çöktü, yeniden yükleniyor");
                load(tab, tab.url.isEmpty() ? Urls.NEW_TAB : tab.url);
            }

            public void onLongPress(GeckoSession s, int screenX, int screenY) {
                listener.onLongPress(tab);
            }
        });

        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            public void onLocationChange(GeckoSession s, String url) {
                tab.url = url == null ? tab.url : url;
                String internalDisplay = Urls.toInternalDisplay(url);
                tab.displayUrl = internalDisplay != null ? internalDisplay : url;
                if (tab == active()) listener.onTabStateChanged(tab);
                if (prefs().getSaveHistory()) activity.recordVisit(url, tab.title);
            }

            public void onCanGoBack(GeckoSession s, boolean value) {
                tab.canGoBack = value;
                if (tab == active()) listener.onTabStateChanged(tab);
            }

            public void onCanGoForward(GeckoSession s, boolean value) {
                tab.canGoForward = value;
                if (tab == active()) listener.onTabStateChanged(tab);
            }

            /** target="_blank" / window.open → ANKA yeni sekmede açar. */
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                Tab created = create(uri, true, tab.incognito);
                return GeckoResult.fromValue(created.session);
            }

            /** Üst düzey gezintide ANKA Kalkanı reklam/izleyici alan adlarını engeller. */
            public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest request) {
                String uri = GeckoCompat.string(request, "uri");
                if (uri == null) uri = "";
                if (activity.shouldBlockNavigation(uri)) {
                    // Engellenen sayfa yerine ANKA'nın bilgi sayfası gösterilir;
                    // kullanıcı "Devam et" derse alan adı muaf listesine eklenir.
                    activity.showBlockedPage(tab, uri);
                    return GeckoResult.fromValue(AllowOrDeny.DENY);
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW);
            }
        });

        session.setPromptDelegate(new GeckoSession.PromptDelegate() {
            public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt prompt) {
                final GeckoResult<PromptResponse> result = new GeckoResult<>();
                AlertDialog.Builder builder = dialogBuilder();
                builder.setTitle(GeckoCompat.string(prompt, "title"));
                builder.setMessage(GeckoCompat.string(prompt, "message"));
                builder.setPositiveButton("Tamam", (d, w) -> result.complete(dismiss(prompt)));
                builder.setCancelable(false);
                builder.show();
                return result;
            }

            public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt prompt) {
                final GeckoResult<PromptResponse> result = new GeckoResult<>();
                AlertDialog.Builder builder = dialogBuilder();
                builder.setTitle(GeckoCompat.string(prompt, "title"));
                builder.setMessage(GeckoCompat.string(prompt, "message"));
                builder.setPositiveButton("Tamam", (d, w) -> result.complete(dismiss(prompt)));
                builder.setNegativeButton("İptal", (d, w) -> result.complete(dismiss(prompt)));
                builder.setCancelable(false);
                builder.show();
                return result;
            }

            public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt prompt) {
                final GeckoResult<PromptResponse> result = new GeckoResult<>();
                final EditText input = new EditText(activity);
                input.setText(GeckoCompat.string(prompt, "defaultValue"));
                AlertDialog.Builder builder = dialogBuilder();
                builder.setTitle(GeckoCompat.string(prompt, "title"));
                builder.setMessage(GeckoCompat.string(prompt, "message"));
                builder.setView(input);
                builder.setPositiveButton("Tamam", (d, w) -> {
                    Object response = GeckoCompat.call(prompt, "confirm", input.getText().toString());
                    result.complete(response instanceof PromptDelegate.PromptResponse
                            ? (PromptDelegate.PromptResponse) response : dismiss(prompt));
                });
                builder.setNegativeButton("İptal", (d, w) -> result.complete(dismiss(prompt)));
                builder.setCancelable(false);
                builder.show();
                return result;
            }

            /** <input type="file"> → sistem dosya seçici. */
            public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s, FilePrompt prompt) {
                return listener.onFileRequest(s, prompt);
            }
        });

        session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override
            public void onAndroidPermissionsRequest(GeckoSession s, String[] permissions,
                    GeckoSession.PermissionDelegate.Callback callback) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                    callback.grant();
                    return;
                }
                List<String> missing = new ArrayList<>();
                if (permissions != null) {
                    for (String permission : permissions) {
                        if (permission != null
                                && activity.checkSelfPermission(permission)
                                != PackageManager.PERMISSION_GRANTED) {
                            missing.add(permission);
                        }
                    }
                }
                if (missing.isEmpty()) {
                    callback.grant();
                } else if (pendingAndroidPermissionCallback != null) {
                    callback.reject();
                } else {
                    pendingAndroidPermissionCallback = callback;
                    activity.requestPermissions(missing.toArray(new String[0]),
                            REQ_ANDROID_PERMISSION);
                }
            }

            /** Konum ve diğer site izinleri için kullanıcı onayı. */
            @Override
            public GeckoResult<Integer> onContentPermissionRequest(
                    GeckoSession s, ContentPermission permission) {
                final GeckoResult<Integer> result = new GeckoResult<>();
                String label;
                switch (permission.permission) {
                    case GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION:
                        label = "Konum erişimi";
                        break;
                    case GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION:
                        label = "Bildirim izni";
                        break;
                    case GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE:
                        label = "Kalıcı depolama";
                        break;
                    case GeckoSession.PermissionDelegate.PERMISSION_XR:
                        label = "Sanal gerçeklik izni";
                        break;
                    default:
                        label = "Site izin istiyor";
                }
                String host = Urls.host(permission.uri);
                AlertDialog.Builder builder = new AlertDialog.Builder(activity);
                builder.setTitle(label);
                builder.setMessage((host.isEmpty() ? "Bu site" : host)
                        + " bu izni istiyor. İzin verilsin mi?");
                builder.setPositiveButton("İzin ver",
                        (d, w) -> result.complete(ContentPermission.VALUE_ALLOW));
                builder.setNegativeButton("Engelle",
                        (d, w) -> result.complete(ContentPermission.VALUE_DENY));
                builder.setCancelable(false);
                builder.show();
                return result;
            }
        });
    }

    public void onAndroidPermissionsResult(int requestCode, int[] grantResults) {
        if (requestCode != REQ_ANDROID_PERMISSION) return;
        GeckoSession.PermissionDelegate.Callback callback = pendingAndroidPermissionCallback;
        pendingAndroidPermissionCallback = null;
        if (callback == null) return;
        boolean granted = grantResults != null && grantResults.length > 0;
        if (granted) {
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    granted = false;
                    break;
                }
            }
        }
        if (granted) callback.grant();
        else callback.reject();
    }

    private AlertDialog.Builder dialogBuilder() {
        return new AlertDialog.Builder(activity);
    }

    private PromptDelegate.PromptResponse dismiss(PromptDelegate.BasePrompt prompt) {
        Object response = GeckoCompat.call(prompt, "dismiss");
        return response instanceof PromptDelegate.PromptResponse
                ? (PromptDelegate.PromptResponse) response : null;
    }

    private Prefs prefs() { return activity.prefs(); }
}
