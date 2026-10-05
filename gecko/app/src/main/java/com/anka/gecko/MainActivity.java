/*
 * ANKA Browser (GeckoView) — ana etkinlik
 *
 * Gerçek bir tarayıcı arayüzü: adres çubuğu (arama + gezinme), sekmeler,
 * alt sayfa menüsü, uzantı yönetimi ve AMO (addons.mozilla.org) mağazası.
 *
 * Motor: GeckoView (Firefox motoru, APK içinde) — WebView/Chromium kullanılmaz.
 * Uzantılar: gerçek WebExtension API'leri; uBlock Origin paketle gelir.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.gecko;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;
import org.mozilla.geckoview.WebResponse;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity
        implements TabManager.Listener, AnkaApiHost {

    private static final String TAG = "AnkaMain";

    private static final int REQ_FILE_CHOOSER = 1001;
    private static final int REQ_EXTENSION_FILE = 1002;

    Prefs prefs;
    Store store;
    GeckoEngine engine;
    TabManager tabs;
    PageServer pageServer;
    AnkaApi api;
    Extensions extensions;
    ThemeManager.Theme theme;

    private View rootView;
    private FrameLayout topSlot;
    private FrameLayout bottomSlot;
    private FrameLayout contentContainer;
    private ProgressBar progressBar;
    private View toolbarView;
    private ImageButton btnBack;
    private ImageButton btnForward;
    private ImageButton btnOmniboxAction;
    private ImageButton btnTabs;
    private ImageButton btnMenu;
    private TextView tabsBadge;
    private EditText omnibox;
    private ImageView securityIcon;
    private LinearLayout omniboxBox;

    private PopupWindow suggestionsWindow;
    private ArrayAdapter<String> suggestionsAdapter;
    private final List<String> suggestionTargets = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private GeckoSession promptSession;
    private GeckoSession.PromptDelegate.FilePrompt pendingFilePrompt;
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> pendingFileResult;
    private boolean lastLoadSucceeded = true;

    // ------------------------------------------------------------------ yaşam
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        store = new Store(this);
        engine = new GeckoEngine(this, prefs);
        theme = ThemeManager.resolve(this, prefs);

        setContentView(R.layout.activity_main);
        rootView = findViewById(R.id.root);
        topSlot = findViewById(R.id.top_slot);
        bottomSlot = findViewById(R.id.bottom_slot);
        contentContainer = findViewById(R.id.content_container);
        progressBar = findViewById(R.id.progress);

        inflateToolbar();
        applyTheme();

        extensions = new Extensions(this, engine, prefs);
        extensions.setOnChange(() -> handler.post(this::onExtensionsChanged));
        api = new AnkaApi(this, prefs, store, extensions);
        pageServer = new PageServer(this, api);
        pageServer.start();

        tabs = new TabManager(this, engine, contentContainer, this);
        wireToolbar();

        // Motoru ısıt ve paketli uzantıları (uBlock Origin) kur.
        engine.runtime();
        attachExtensionPrompt();
        new Thread(() -> {
            extensions.installBundled();
            extensions.refresh();
        }, "anka-ext-bootstrap").start();

        restoreOrOpenStartPage();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveOpenTabs();
    }

    @Override
    protected void onDestroy() {
        saveOpenTabs();
        if (pageServer != null) pageServer.stop();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        com.anka.gecko.Tab tab = tabs == null ? null : tabs.active();
        if (tab != null && tab.canGoBack) {
            tab.session.goBack();
            return;
        }
        if (tab != null && tab.canGoBack) return;
        super.onBackPressed();
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action) && intent.getData() != null) {
            navigate(intent.getData().toString(), false);
        } else if (Intent.ACTION_SEND.equals(action)) {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null) navigate(Urls.fromUserInput(text, prefs.engine()), false);
        } else if (Intent.ACTION_WEB_SEARCH.equals(action)) {
            String query = intent.getStringExtra("query");
            if (query != null) navigate(prefs.engine().build(query), false);
        }
    }

    private void saveOpenTabs() {
        if (prefs == null || tabs == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (com.anka.gecko.Tab tab : tabs.tabs()) {
                if (!tab.incognito && tab.url != null && !tab.url.isEmpty()
                        && !Urls.isInternal(tab.url)) {
                    arr.put(tab.url);
                }
            }
            prefs.put("openTabs", arr.toString());
        } catch (Exception ignored) { }
    }

    private void restoreOrOpenStartPage() {
        if (prefs.getRestoreTabs()) {
            String raw = "";
            try {
                raw = new JSONObject(prefs.toJson().toString()).optString("openTabs", "");
            } catch (Exception ignored) { }
            if (raw == null || raw.isEmpty()) {
                try {
                    raw = prefs.getString("openTabs", "[]");
                } catch (Exception ignored) { }
            }
            try {
                JSONArray arr = new JSONArray(raw == null ? "[]" : raw);
                for (int i = 0; i < arr.length(); i++) {
                    tabs.create(arr.optString(i), i == 0, false);
                }
            } catch (Exception ignored) { }
        }
        if (tabs.tabs().isEmpty()) {
            tabs.create(prefs.getHomepage(), true, false);
        }
    }

    // --------------------------------------------------------------- arayüz
    private void inflateToolbar() {
        toolbarView = LayoutInflater.from(this).inflate(R.layout.toolbar, null, false);
        boolean bottom = "bottom".equals(prefs.getToolbarPosition());
        FrameLayout slot = bottom ? bottomSlot : topSlot;
        FrameLayout other = bottom ? topSlot : bottomSlot;
        slot.removeAllViews();
        other.removeAllViews();
        slot.addView(toolbarView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        btnBack = toolbarView.findViewById(R.id.btn_back);
        btnForward = toolbarView.findViewById(R.id.btn_forward);
        btnOmniboxAction = toolbarView.findViewById(R.id.btn_omnibox_action);
        btnTabs = toolbarView.findViewById(R.id.btn_tabs);
        btnMenu = toolbarView.findViewById(R.id.btn_menu);
        tabsBadge = toolbarView.findViewById(R.id.tabs_badge);
        omnibox = toolbarView.findViewById(R.id.omnibox_input);
        securityIcon = toolbarView.findViewById(R.id.omnibox_security);
        omniboxBox = toolbarView.findViewById(R.id.omnibox_box);
    }

    private void wireToolbar() {
        btnBack.setOnClickListener(v -> {
            com.anka.gecko.Tab tab = tabs.active();
            if (tab != null && tab.canGoBack) tab.session.goBack();
        });
        btnForward.setOnClickListener(v -> {
            com.anka.gecko.Tab tab = tabs.active();
            if (tab != null && tab.canGoForward) tab.session.goForward();
        });
        // Yenile / durdur: yüklenirken "durdur", boştayken "yenile"
        btnOmniboxAction.setOnClickListener(v -> {
            com.anka.gecko.Tab tab = tabs.active();
            if (tab == null) return;
            if (tab.loading) tab.session.stop();
            else tab.session.reload();
        });
        btnTabs.setOnClickListener(v -> showTabSwitcher());
        btnMenu.setOnClickListener(this::showMainMenu);

        // Klavyedeki Git/Ara/Tamam/Gönder/Enter tuşlarının tümü gezinmeyi başlatır
        // (1.0.x sürümünde yalnızca IME_ACTION_GO çalışıyordu — asıl arama hatası).
        omnibox.setOnEditorActionListener((v, actionId, event) -> {
            boolean goAction = actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_SEND
                    || actionId == EditorInfo.IME_ACTION_UNSPECIFIED
                    || actionId == EditorInfo.IME_ACTION_NEXT;
            boolean enterKey = event != null
                    && (event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    || event.getKeyCode() == KeyEvent.KEYCODE_NUMPAD_ENTER);
            if (goAction || enterKey) {
                navigateFromOmnibox(omnibox.getText().toString());
                return true;
            }
            return false;
        });
        omnibox.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_UP
                    && (keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                navigateFromOmnibox(omnibox.getText().toString());
                return true;
            }
            return false;
        });
        omnibox.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                omnibox.selectAll();
                showSuggestions(omnibox.getText().toString());
            } else {
                hideSuggestions();
            }
        });
        omnibox.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (omnibox.hasFocus()) showSuggestions(s.toString());
            }

            public void afterTextChanged(android.text.Editable s) { }
        });
        securityIcon.setOnClickListener(v -> {
            com.anka.gecko.Tab tab = tabs.active();
            if (tab != null) showToast("Motor: " + engine.engineVersion() + " · " + Urls.forDisplay(tab.displayUrl));
        });
    }

    /** Adres çubuğundan gezinme: arama mı adres mi olduğuna karar verilir. */
    private void navigateFromOmnibox(String input) {
        hideSuggestions();
        hideKeyboard();
        String url = Urls.fromUserInput(input, prefs.engine());
        navigate(url, false);
    }

    /** Adres çubuğu önerileri: geçmiş eşleşmeleri + "ara" satırı. */
    private void showSuggestions(String query) {
        if (!prefs.getSearchSuggestions() || query == null || query.trim().isEmpty()) {
            hideSuggestions();
            return;
        }
        List<String> labels = new ArrayList<>();
        suggestionTargets.clear();
        SearchEngines.Engine engine0 = prefs.engine();
        labels.add("Ara: “" + query.trim() + "” — " + engine0.name);
        suggestionTargets.add(engine0.build(query.trim()));

        JSONArray history = store.searchHistory(query.trim());
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item == null) continue;
            String url = item.optString("url");
            labels.add(item.optString("title") + " — " + Urls.forDisplay(url));
            suggestionTargets.add(url);
        }

        if (suggestionsWindow == null) {
            ListView list = new ListView(this);
            list.setDivider(new ColorDrawable(0x00000000));
            list.setDividerHeight(0);
            suggestionsAdapter = new ArrayAdapter<String>(this,
                    android.R.layout.simple_list_item_1, new ArrayList<>()) {
                @Override
                public View getView(int position, View convertView, ViewGroup parent) {
                    View view = super.getView(position, convertView, parent);
                    if (view instanceof TextView) {
                        ((TextView) view).setTextColor(theme.textPrimary);
                        float density = getResources().getDisplayMetrics().density;
                        ((TextView) view).setPadding(24, (int) (11 * density), 24,
                                (int) (11 * density));
                    }
                    return view;
                }
            };
            list.setAdapter(suggestionsAdapter);
            list.setOnItemClickListener((parent, view, position, id) -> {
                if (position < suggestionTargets.size()) {
                    navigate(suggestionTargets.get(position), false);
                }
                hideSuggestions();
                omnibox.clearFocus();
                hideKeyboard();
            });
            // ÖNEMLİ: pencere odaklanabilir olursa klavyeyi/odağı çalar (1.0.0 hatası).
            list.setFocusable(false);
            list.setItemsCanFocus(false);
            list.setClickable(true);
            PopupWindow window = new PopupWindow(list, ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, false);
            window.setOutsideTouchable(true);
            window.setFocusable(false);
            window.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
            window.setOnDismissListener(() -> {
                suggestionsWindow = null;
                suggestionsAdapter = null;
            });
            suggestionsWindow = window;
        }
        if (suggestionsAdapter != null) {
            suggestionsAdapter.clear();
            suggestionsAdapter.addAll(labels);
            suggestionsAdapter.notifyDataSetChanged();
        }
        float density = getResources().getDisplayMetrics().density;
        suggestionsWindow.setBackgroundDrawable(new ColorDrawable(theme.toolbarBg));
        int rows = Math.min(labels.size(), 6);
        suggestionsWindow.setHeight((int) (rows * 48 * density + 8 * density));
        try {
            suggestionsWindow.showAsDropDown(omniboxBox, 0, (int) (6 * density));
        } catch (Exception e) {
            Log.d(TAG, "öneri penceresi gösterilemedi: " + e.getMessage());
        }
    }

    private void hideSuggestions() {
        try {
            if (suggestionsWindow != null) suggestionsWindow.dismiss();
        } catch (Exception ignored) { }
        suggestionsWindow = null;
        suggestionsAdapter = null;
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && omnibox != null) {
            imm.hideSoftInputFromWindow(omnibox.getWindowToken(), 0);
        }
    }

    // ---------------------------------------------------------------- tema
    public void applyTheme() {
        theme = ThemeManager.resolve(this, prefs);
        rootView.setBackgroundColor(theme.pageBg);
        contentContainer.setBackgroundColor(theme.pageBg);
        if (toolbarView != null) {
            toolbarView.setBackgroundColor(theme.toolbarBg);
            topSlot.setBackgroundColor(theme.toolbarBg);
            bottomSlot.setBackgroundColor(theme.toolbarBg);
            GradientDrawable omniboxBg = new GradientDrawable();
            float radius = 21 * getResources().getDisplayMetrics().density;
            omniboxBg.setCornerRadius(radius);
            omniboxBg.setColor(theme.omniboxBg);
            omniboxBg.setStroke((int) getResources().getDisplayMetrics().density, theme.border);
            omniboxBox.setBackground(omniboxBg);
        }
        if (omnibox != null) {
            omnibox.setTextColor(theme.textPrimary);
            omnibox.setHintTextColor(theme.textSecondary);
        }
        if (tabsBadge != null) {
            tabsBadge.setTextColor(theme.textPrimary);
            GradientDrawable badge = new GradientDrawable();
            badge.setCornerRadius(8 * getResources().getDisplayMetrics().density);
            badge.setColor(theme.accent);
            badge.setStroke((int) (1.5f * getResources().getDisplayMetrics().density), theme.toolbarBg);
            tabsBadge.setBackground(badge);
        }
        int iconTint = theme.textPrimary;
        if (btnBack != null) btnBack.setColorFilter(iconTint);
        if (btnForward != null) btnForward.setColorFilter(iconTint);
        if (btnOmniboxAction != null) btnOmniboxAction.setColorFilter(iconTint);
        if (btnTabs != null) btnTabs.setColorFilter(iconTint);
        if (btnMenu != null) btnMenu.setColorFilter(iconTint);
        if (securityIcon != null) securityIcon.setColorFilter(theme.textSecondary);
        getWindow().setStatusBarColor(theme.tabStripBg);
        getWindow().setNavigationBarColor(theme.toolbarBg);
        View decor = getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (theme.dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        decor.setSystemUiVisibility(flags);
    }

    public void onSettingsChanged(String key) {
        handler.post(() -> {
            if ("theme".equals(key) || key == null || key.isEmpty()) {
                applyTheme();
                for (com.anka.gecko.Tab tab : tabs.tabs()) {
                    engine.applySettings(tab.session.getSettings(), tab.incognito, tab.desktopMode);
                }
            }
            if ("toolbarPosition".equals(key)) {
                inflateToolbar();
                wireToolbar();
                applyTheme();
            }
            refreshActiveTab();
        });
    }

    private void refreshActiveTab() {
        com.anka.gecko.Tab tab = tabs == null ? null : tabs.active();
        if (tab == null) return;
        updateToolbar(tab);
    }

    // -------------------------------------------------------------- sekme UI
    void updateToolbar(com.anka.gecko.Tab tab) {
        if (tab == null) {
            if (omnibox != null) omnibox.setText("");
            return;
        }
        if (!omnibox.hasFocus()) {
            omnibox.setText(Urls.forDisplay(tab.displayUrl));
        }
        btnBack.setAlpha(tab.canGoBack ? 1f : 0.35f);
        btnForward.setAlpha(tab.canGoForward ? 1f : 0.35f);
        btnOmniboxAction.setImageResource(tab.loading ? R.drawable.ic_close : R.drawable.ic_refresh);
        securityIcon.setImageResource(tab.url != null && tab.url.startsWith("https")
                ? R.drawable.ic_lock : R.drawable.ic_info);
        progressBar.setVisibility(tab.loading ? View.VISIBLE : View.GONE);
        progressBar.setProgress(tab.progress);
        if (tabsBadge != null) {
            tabsBadge.setText(String.valueOf(Math.max(1, tabs.tabs().size())));
        }
        applyThemeColorsToToolbar();
    }

    private void applyThemeColorsToToolbar() {
        if (btnBack == null) return;
        btnBack.setColorFilter(theme.textPrimary);
        btnForward.setColorFilter(theme.textPrimary);
        btnOmniboxAction.setColorFilter(theme.textPrimary);
        btnTabs.setColorFilter(theme.textPrimary);
        btnMenu.setColorFilter(theme.textPrimary);
        securityIcon.setColorFilter(theme.textSecondary);
    }

    /** Sekme değiştirici (yeni sekme + liste). */
    private void showTabSwitcher() {
        final Dialog[] dialogHolder = new Dialog[1];
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad, pad, pad);
        container.setBackgroundColor(theme.toolbarBg);

        TextView title = new TextView(this);
        title.setText("Sekmeler · " + tabs.tabs().size());
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTextColor(theme.textPrimary);
        title.setPadding(0, 0, 0, pad / 2);
        container.addView(title);

        ScrollView scroller = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (final com.anka.gecko.Tab tab : tabs.tabs()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);
            row.setBackgroundColor(tab == tabs.active() ? theme.omniboxBg : theme.toolbarBg);
            TextView titleView = new TextView(this);
            titleView.setText((tab.incognito ? "🕶 " : "") + (tab.title.isEmpty()
                    ? Urls.forDisplay(tab.displayUrl) : tab.title));
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            titleView.setTextColor(theme.textPrimary);
            titleView.setMaxLines(1);
            TextView urlView = new TextView(this);
            urlView.setText(Urls.forDisplay(tab.displayUrl));
            urlView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            urlView.setTextColor(theme.textSecondary);
            urlView.setMaxLines(1);
            row.addView(titleView);
            row.addView(urlView);
            row.setOnClickListener(v -> {
                tabs.select(tab.id);
                dialogHolder[0].dismiss();
            });
            row.setOnLongClickListener(v -> {
                tabs.close(tab.id);
                dialogHolder[0].dismiss();
                return true;
            });
            list.addView(row);
        }
        scroller.addView(list);
        container.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView newTab = new TextView(this);
        newTab.setText("+ Yeni sekme");
        newTab.setTextColor(theme.accent);
        newTab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        newTab.setPadding(0, pad / 2, pad, pad / 2);
        newTab.setOnClickListener(v -> {
            tabs.create(Urls.NEW_TAB, true, false);
            dialogHolder[0].dismiss();
        });
        TextView newPrivate = new TextView(this);
        newPrivate.setText("+ Gizli sekme");
        newPrivate.setTextColor(theme.accent);
        newPrivate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        newPrivate.setPadding(0, pad / 2, 0, pad / 2);
        newPrivate.setOnClickListener(v -> {
            tabs.create(Urls.NEW_TAB, true, true);
            dialogHolder[0].dismiss();
        });
        actions.addView(newTab);
        actions.addView(newPrivate);
        container.addView(actions);

        Dialog dialog = new Dialog(this);
        dialogHolder[0] = dialog;
        dialog.setContentView(container);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.72f));
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(theme.toolbarBg));
        }
    }

    // ------------------------------------------------------------- ana menü
    private static final class MenuEntry {
        final String title;
        final int icon;
        final String sub;
        final String value;
        final Runnable action;

        MenuEntry(String title, int icon, String sub, String value, Runnable action) {
            this.title = title;
            this.icon = icon;
            this.sub = sub;
            this.value = value;
            this.action = action;
        }
    }

    private void showMainMenu(View anchor) {
        final com.anka.gecko.Tab tab = tabs.active();
        if (tab == null) return;
        final Dialog dialog = new Dialog(this);
        View sheet = LayoutInflater.from(this).inflate(R.layout.menu_sheet, null, false);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dialog.setContentView(sheet);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0x00000000));
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams attrs = dialog.getWindow().getAttributes();
            attrs.dimAmount = 0.45f;
            attrs.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            dialog.getWindow().setAttributes(attrs);
        }
        dialog.setCanceledOnTouchOutside(true);

        LinearLayout list = sheet.findViewById(R.id.menu_sheet_list);
        ScrollView scroller = sheet.findViewById(R.id.menu_sheet_scroll);
        TextView title = sheet.findViewById(R.id.menu_sheet_title);
        TextView sub = sheet.findViewById(R.id.menu_sheet_sub);

        float density = getResources().getDisplayMetrics().density;
        GradientDrawable background = new GradientDrawable();
        float corner = 20 * density;
        background.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        background.setColor(theme.toolbarBg);
        sheet.setBackground(background);
        sheet.findViewById(R.id.menu_sheet_handle).setBackgroundColor(theme.border);
        title.setTextColor(theme.textPrimary);
        sub.setTextColor(theme.textSecondary);
        scroller.getLayoutParams().height = Math.min(
                (int) (getResources().getDisplayMetrics().heightPixels * 0.66f),
                (int) (560 * density));

        title.setText(tab.title.isEmpty() ? Urls.forDisplay(tab.displayUrl) : tab.title);
        sub.setText(Urls.forDisplay(tab.displayUrl));

        JSONObject shield = new JSONObject();
        try {
            shield = api.shield();
        } catch (Exception ignored) { }
        String blocked = shield.optString("blocked", "0");

        List<MenuEntry> entries = new ArrayList<>();
        entries.add(new MenuEntry("Yeni sekme", R.drawable.ic_add, null, null,
                () -> tabs.create(Urls.NEW_TAB, true, false)));
        entries.add(new MenuEntry("Yeni gizli sekme", R.drawable.ic_incognito, null, null,
                () -> tabs.create(Urls.NEW_TAB, true, true)));
        entries.add(new MenuEntry(store.isBookmarked(tab.url) ? "Yer iminden çıkar"
                : "Yer imlerine ekle", R.drawable.ic_star, null, null, () -> {
            if (store.isBookmarked(tab.url)) store.removeBookmark(tab.url);
            else store.addBookmark(tab.title, tab.url);
            showToast(store.isBookmarked(tab.url) ? "Yer imlerine eklendi" : "Yer iminden çıkarıldı");
        }));
        entries.add(new MenuEntry("Uzantılar", R.drawable.ic_extension,
                extensions.count() + " kurulu uzantı", null,
                () -> navigate(Urls.EXTENSIONS, false)));
        entries.add(new MenuEntry("Uzantı Mağazası (AMO)", R.drawable.ic_store,
                "addons.mozilla.org'dan kur", null, () -> navigate(Urls.STORE, false)));
        entries.add(new MenuEntry("ANKA Kalkanı", R.drawable.ic_shield,
                blocked + " üst düzey engelleme · " + api.trackerRuleCount() + " kural", null,
                () -> navigate(Urls.SHIELD, false)));
        entries.add(new MenuEntry("Geçmiş", R.drawable.ic_history, null, null,
                () -> navigate(Urls.HISTORY, false)));
        entries.add(new MenuEntry("Yer imleri", R.drawable.ic_star_border, null, null,
                () -> navigate(Urls.BOOKMARKS, false)));
        entries.add(new MenuEntry("İndirilenler", R.drawable.ic_download, null, null,
                () -> navigate(Urls.DOWNLOADS, false)));
        entries.add(new MenuEntry("Masaüstü sitesi", R.drawable.ic_desktop, null,
                tab.desktopMode ? "Açık" : "Kapalı", () -> {
            tab.desktopMode = !tab.desktopMode;
            engine.applySettings(tab.session.getSettings(), tab.incognito, tab.desktopMode);
            tab.session.reload();
            showToast(tab.desktopMode ? "Masaüstü sitesi açık" : "Masaüstü sitesi kapalı");
        }));
        entries.add(new MenuEntry("Sayfayı yenile", R.drawable.ic_refresh, null, null,
                () -> tab.session.reload()));
        entries.add(new MenuEntry("Paylaş", R.drawable.ic_share, null, null,
                this::shareCurrentUrl));
        entries.add(new MenuEntry("Bağlantıyı kopyala", R.drawable.ic_copy, null, null, () -> {
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("ANKA", tab.displayUrl));
                showToast("Bağlantı kopyalandı");
            }
        }));
        entries.add(new MenuEntry("Ayarlar", R.drawable.ic_settings, null, null,
                () -> navigate(Urls.SETTINGS, false)));
        entries.add(new MenuEntry("Hakkında", R.drawable.ic_info, null, null,
                () -> navigate(Urls.ABOUT, false)));
        entries.add(new MenuEntry("Sekmeyi kapat", R.drawable.ic_close, null, null,
                () -> tabs.close(tab.id)));

        for (MenuEntry entry : entries) {
            View row = LayoutInflater.from(this).inflate(R.layout.item_menu_row, list, false);
            ImageView icon = row.findViewById(R.id.menu_row_icon);
            icon.setImageResource(entry.icon);
            icon.setColorFilter(entry.icon == R.drawable.ic_shield ? theme.accent : theme.textSecondary);
            TextView rowTitle = row.findViewById(R.id.menu_row_title);
            rowTitle.setText(entry.title);
            rowTitle.setTextColor(theme.textPrimary);
            TextView rowSub = row.findViewById(R.id.menu_row_sub);
            if (entry.sub != null) {
                rowSub.setText(entry.sub);
                rowSub.setTextColor(theme.textSecondary);
                rowSub.setVisibility(View.VISIBLE);
            }
            TextView value = row.findViewById(R.id.menu_row_value);
            if (entry.value != null) {
                value.setText(entry.value);
                value.setTextColor(theme.textSecondary);
                value.setVisibility(View.VISIBLE);
            }
            row.setOnClickListener(v -> {
                dialog.dismiss();
                handler.post(entry.action);
            });
            list.addView(row);
        }
        dialog.show();
    }

    // ------------------------------------------------------ TabManager dinleyici
    @Override
    public void onTabsChanged() {
        handler.post(() -> {
            if (tabsBadge != null) tabsBadge.setText(String.valueOf(Math.max(1, tabs.tabs().size())));
        });
    }

    @Override
    public void onActiveTabChanged(com.anka.gecko.Tab tab) {
        handler.post(() -> updateToolbar(tab));
    }

    @Override
    public void onTabStateChanged(com.anka.gecko.Tab tab) {
        handler.post(() -> {
            if (tab == tabs.active()) updateToolbar(tab);
        });
    }

    @Override
    public void onLongPress(com.anka.gecko.Tab tab) {
        handler.post(() -> showMainMenu(contentContainer));
    }

    @Override
    public GeckoResult<GeckoSession.PromptDelegate.PromptResponse> onFileRequest(
            GeckoSession session, GeckoSession.PromptDelegate.FilePrompt prompt) {
        final GeckoResult<GeckoSession.PromptDelegate.PromptResponse> result = new GeckoResult<>();
        promptSession = session;
        pendingFilePrompt = prompt;
        pendingFileResult = result;
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("*/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(intent, "Dosya seç"), REQ_FILE_CHOOSER);
        } catch (Exception e) {
            pendingFilePrompt = null;
            pendingFileResult = null;
            Object response = GeckoCompat.call(prompt, "dismiss");
            result.complete(response instanceof GeckoSession.PromptDelegate.PromptResponse
                    ? (GeckoSession.PromptDelegate.PromptResponse) response : null);
        }
        return result;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (tabs != null) tabs.onAndroidPermissionsResult(requestCode, grantResults);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE_CHOOSER) {
            completeFilePrompt(resultCode == RESULT_OK && data != null ? data.getData() : null);
        } else if (requestCode == REQ_EXTENSION_FILE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                final Uri uri = data.getData();
                new Thread(() -> {
                    File xpi = copyToCache(uri, "ext-" + System.currentTimeMillis() + ".xpi");
                    if (xpi != null) {
                        extensions.install(xpi, uri.toString(), false);
                        handler.post(() -> showToast("Uzantı kuruluyor: " + xpi.getName()));
                    } else {
                        handler.post(() -> showToast("Dosya okunamadı"));
                    }
                }, "anka-ext-file").start();
            }
        }
    }

    private void completeFilePrompt(Uri uri) {
        GeckoSession.PromptDelegate.FilePrompt prompt = pendingFilePrompt;
        GeckoResult<GeckoSession.PromptDelegate.PromptResponse> result = pendingFileResult;
        pendingFilePrompt = null;
        pendingFileResult = null;
        if (prompt == null || result == null) return;
        Object response = null;
        if (uri != null) {
            // FilePrompt.confirm(GeckoSession, Context, Uri)
            response = GeckoCompat.call(prompt, "confirm", promptSession, this, uri);
            if (response == null) response = GeckoCompat.call(prompt, "confirm", this, uri);
        }
        if (response == null) response = GeckoCompat.call(prompt, "dismiss");
        result.complete(response instanceof GeckoSession.PromptDelegate.PromptResponse
                ? (GeckoSession.PromptDelegate.PromptResponse) response : null);
    }

    // --------------------------------------------------------------- indirme
    @Override
    public void openDownload(com.anka.gecko.Tab tab, WebResponse response) {
        final String url = response.uri;
        final String disposition = headerOf(response, "content-disposition");
        final String mime = headerOf(response, "content-type");
        handler.post(() -> startDownload(url, disposition, mime));
    }

    private static String headerOf(WebResponse response, String name) {
        try {
            java.util.Map<String, String> headers = response.headers;
            if (headers == null) return "";
            for (java.util.Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                    return entry.getValue() == null ? "" : entry.getValue();
                }
            }
        } catch (Exception ignored) { }
        return "";
    }

    void startDownload(String url, String contentDisposition, String mime) {
        try {
            String fileName = Store.guessFileName(url, contentDisposition, mime);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setTitle(fileName);
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, fileName);
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            long id = manager == null ? -1 : manager.enqueue(request);
            File target = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName);
            store.recordDownload(url, fileName, target.getAbsolutePath(), mime);
            showToast("İndiriliyor: " + fileName + (id < 0 ? " (kuyruğa alınamadı)" : ""));
            navigate(Urls.DOWNLOADS, false);
        } catch (Throwable t) {
            Log.w(TAG, "indirme başlatılamadı: " + t);
            showToast("İndirme başlatılamadı");
        }
    }

    // ------------------------------------------------------------- AnkaApiHost
    @Override
    public void navigate(String url, boolean newTab) {
        handler.post(() -> {
            String target = url == null || url.trim().isEmpty() ? Urls.NEW_TAB : url.trim();
            if (newTab) {
                tabs.create(target, true, false);
            } else {
                com.anka.gecko.Tab tab = tabs.active();
                if (tab == null) tabs.create(target, true, false);
                else tabs.load(tab, target);
            }
        });
    }

    @Override
    public void closeCurrentTab() {
        handler.post(() -> {
            com.anka.gecko.Tab tab = tabs.active();
            if (tab != null) tabs.close(tab.id);
        });
    }

    @Override
    public void shareCurrentUrl() {
        com.anka.gecko.Tab tab = tabs.active();
        if (tab == null) return;
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, tab.displayUrl);
        try {
            startActivity(Intent.createChooser(intent, "Paylaş"));
        } catch (ActivityNotFoundException e) {
            showToast("Paylaşılacak uygulama yok");
        }
    }

    @Override
    public void showToast(String message) {
        if (message == null) return;
        handler.post(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    @Override
    public String tabsJson() {
        return tabs == null ? "[]" : tabs.json().toString();
    }

    @Override
    public String engineVersion() {
        return engine == null ? "GeckoView" : engine.engineVersion();
    }

    @Override
    public boolean shouldBlockNavigation(String url) {
        return api != null && api.shouldBlockNavigation(url);
    }

    public void recordVisit(String url, String title) {
        if (prefs.getSaveHistory() && !Urls.isInternal(url)) {
            store.addVisit(url, title);
        }
    }

    @Override
    public void openDownloadedFile(String path, String mime) {
        if (path == null || path.isEmpty()) return;
        try {
            File file = new File(path);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.fromFile(file), mime == null || mime.isEmpty()
                    ? MimeTypes.of(file.getName()) : mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception e) {
            showToast("Dosya açılamadı: " + e.getMessage());
        }
    }

    @Override
    public void installExtensionFromInput(String input) {
        if (input == null || input.trim().isEmpty()) {
            showToast("Adres veya paket yolu gerekli");
            return;
        }
        String value = input.trim();
        if (value.startsWith("http")) {
            String slug = slugOf(value);
            if (slug != null) {
                installFromAmo(slug);
                return;
            }
            new Thread(() -> {
                File file = AmClient.download(value, new File(getCacheDir(), "ext"),
                        "ext-" + System.currentTimeMillis() + ".xpi");
                if (file != null) extensions.install(file, value, true);
                else showToast("Uzantı indirilemedi");
            }, "anka-ext-url").start();
            return;
        }
        File file = new File(value);
        if (file.exists()) {
            extensions.install(file, value, false);
        } else {
            installFromAmo(value);
        }
    }

    /** AMO bağlantısından eklenti kısa adını çıkarır. */
    private static String slugOf(String url) {
        try {
            Uri uri = Uri.parse(url);
            if (uri.getHost() == null || !uri.getHost().contains("addons.mozilla.org")) return null;
            List<String> segments = uri.getPathSegments();
            for (int i = 0; i < segments.size(); i++) {
                if ("addon".equals(segments.get(i)) && i + 1 < segments.size()) {
                    return segments.get(i + 1);
                }
            }
            return segments.isEmpty() ? null : segments.get(segments.size() - 1);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void pickExtensionFile() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(intent, ".xpi dosyası seç"),
                    REQ_EXTENSION_FILE);
        } catch (ActivityNotFoundException e) {
            showToast("Dosya seçici bulunamadı");
        }
    }

    /** AMO'dan kurulum: imzalı .xpi indirilir ve GeckoView'e verilir. */
    @Override
    public void installFromAmo(String slug) {
        if (slug == null || slug.isEmpty()) {
            showToast("Eklenti adı gerekli");
            return;
        }
        showToast("Mağazadan indiriliyor: " + slug);
        new Thread(() -> {
            String xpiUrl = AmClient.resolveXpiUrl(slug);
            if (xpiUrl == null) {
                showToast("Eklenti bulunamadı: " + slug);
                return;
            }
            File file = AmClient.download(xpiUrl, new File(getCacheDir(), "ext"),
                    slug.replaceAll("[^a-zA-Z0-9._-]", "_") + ".xpi");
            if (file == null) {
                showToast("İndirme başarısız: " + slug);
                return;
            }
            extensions.install(file, "amo:" + slug, true);
            showToast("Kuruluyor: " + slug);
        }, "anka-amo-install").start();
    }

    @Override
    public void openExtensionPopup(String id) {
        String url = extensions.popupUrl(id);
        if (url == null) {
            showToast("Bu uzantının penceresi yok");
            return;
        }
        showExtensionWindow(id, url, "Uzantı penceresi");
    }

    @Override
    public void openExtensionOptions(String id) {
        String url = extensions.optionsUrl(id);
        if (url == null) {
            showToast("Bu uzantının ayar sayfası yok");
            return;
        }
        showExtensionWindow(id, url, "Uzantı ayarları");
    }

    /** Uzantı sayfasını küçük bir GeckoView penceresinde açar. */
    private void showExtensionWindow(String id, String url, String title) {
        FrameLayout container = new FrameLayout(this);
        GeckoSession session = engine.newSession(false, false);
        GeckoView view = new GeckoView(this);
        view.setSession(session);
        container.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Dialog dialog = new Dialog(this);
        dialog.setTitle(title + " · " + id);
        dialog.setContentView(container);
        dialog.setOnDismissListener(d -> {
            try {
                view.releaseSession();
                session.close();
            } catch (Throwable ignored) { }
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.94f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.72f));
        }
        session.loadUri(url);
    }

    private void onExtensionsChanged() {
        extensions.refresh();
    }

    // ------------------------------------------------------------- kullanıcı
    void onPageLoaded(com.anka.gecko.Tab tab) {
        lastLoadSucceeded = true;
        handler.post(() -> updateToolbar(tab));
    }

    /** ANKA Kalkanı bir gezinmeyi engellediğinde bilgi sayfası gösterilir. */
    void showBlockedPage(final com.anka.gecko.Tab tab, final String url) {
        final String page = PageServer.origin() + "/anka/error.html?blocked=1&url="
                + Uri.encode(Urls.forDisplay(url)) + "&desc=" + Uri.encode("Engellendi");
        handler.post(() -> {
            if (tabs.active() == tab) {
                try {
                    tab.session.loadUri(page);
                } catch (Throwable t) {
                    Log.w(TAG, "engelleme sayfası yüklenemedi: " + t);
                }
            }
            updateToolbar(tab);
        });
    }

    /** Yükleme başarısızsa ANKA hata sayfası gösterilir. */
    void onPageFailed(com.anka.gecko.Tab tab) {
        if (tab != activeTabOrNull()) return;
        if (Urls.isInternal(tab.url)) return;
        final String errorUrl = PageServer.origin() + "/anka/error.html?url="
                + Uri.encode(tab.displayUrl) + "&desc=" + Uri.encode("Sayfaya ulaşılamadı.");
        handler.post(() -> tab.session.loadUri(errorUrl));
    }

    private com.anka.gecko.Tab activeTabOrNull() {
        return tabs == null ? null : tabs.active();
    }

    private File copyToCache(Uri uri, String name) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            File out = new File(getCacheDir(), name);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
            }
            return out;
        } catch (Exception e) {
            Log.w(TAG, "dosya kopyalanamadı: " + e);
            return null;
        }
    }

    /**
     * GeckoView uzantı kurulum/izin istemleri: ANKA kendi arayüzünde onay
     * gösterdiği için motor tarafında onaylanır (dinamik vekil — sürüm uyumlu).
     */
    void attachExtensionPrompt() {
        WebExtensionController controller = engine.extensions();
        if (controller == null) return;
        Object allow = GeckoCompat.constant("org.mozilla.geckoview.AllowOrDeny", "ALLOW");
        Object delegate = GeckoCompat.proxy(
                "org.mozilla.geckoview.WebExtensionController$PromptDelegate",
                (proxy, method, args) -> {
                    if (method.getName().startsWith("on")) {
                        return GeckoResult.fromValue(allow);
                    }
                    return null;
                });
        if (delegate != null) {
            GeckoCompat.call(controller, "setPromptDelegate", delegate);
        }
    }

    // ---------------------------------------------------------------- getter
    Prefs prefs() { return prefs; }

    @Override
    public Context context() { return this; }
}
