/*
 * ANKA Browser (GeckoView) — tema yöneticisi
 *
 * Paletler hem yerel arayüz (XML/Java) hem de iç sayfalar (CSS değişkenleri)
 * için tek kaynaktan üretilir: Chrome Klasik Açık, Chrome Koyu, Anka Ateşi,
 * Gece Mavisi. "system" seçiliyse cihazın karanlık moduna uyulur.
 */
package com.anka.gecko;

import android.content.Context;
import android.content.res.Configuration;

public final class ThemeManager {

    public static final class Theme {
        public final String id;
        public final String name;
        public final boolean dark;
        public final int toolbarBg;
        public final int tabStripBg;
        public final int omniboxBg;
        public final int textPrimary;
        public final int textSecondary;
        public final int accent;
        public final int border;
        public final int pageBg;

        Theme(String id, String name, boolean dark, int toolbarBg, int tabStripBg, int omniboxBg,
              int textPrimary, int textSecondary, int accent, int border, int pageBg) {
            this.id = id;
            this.name = name;
            this.dark = dark;
            this.toolbarBg = toolbarBg;
            this.tabStripBg = tabStripBg;
            this.omniboxBg = omniboxBg;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.accent = accent;
            this.border = border;
            this.pageBg = pageBg;
        }
    }

    public static final Theme LIGHT = new Theme("light", "Chrome Klasik Açık", false,
            0xFFFFFFFF, 0xFFDFE1E5, 0xFFF1F3F4, 0xFF202124, 0xFF5F6368, 0xFF1A73E8,
            0xFFE8EAED, 0xFFFFFFFF);

    public static final Theme DARK = new Theme("dark", "Chrome Koyu Mod", true,
            0xFF2B2B2B, 0xFF1F1F1F, 0xFF1F1F1F, 0xFFE8EAED, 0xFF9AA0A6, 0xFF8AB4F8,
            0xFF3C4043, 0xFF202124);

    public static final Theme PHOENIX = new Theme("anka-phoenix", "Anka Ateşi (Özel)", true,
            0xFF291418, 0xFF1A0C0E, 0xFF1B0E11, 0xFFFFF1F2, 0xFFFCA5A5, 0xFFFF6D00,
            0xFF3D151D, 0xFF180B0D);

    public static final Theme MIDNIGHT = new Theme("midnight", "Gece Mavisi", true,
            0xFF1E293B, 0xFF0F172A, 0xFF0F172A, 0xFFF8FAFC, 0xFF94A3B8, 0xFF38BDF8,
            0xFF334155, 0xFF0F172A);

    public static final Theme[] ALL = {LIGHT, DARK, PHOENIX, MIDNIGHT};

    private ThemeManager() { }

    public static Theme byId(String id) {
        for (Theme t : ALL) {
            if (t.id.equals(id)) return t;
        }
        return LIGHT;
    }

    public static Theme resolve(Context context, Prefs prefs) {
        String id = prefs.getTheme();
        if ("system".equals(id)) {
            boolean night = (context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            return night ? DARK : LIGHT;
        }
        return byId(id);
    }

    /** İç sayfalara aktarılan CSS değişkenleri ("--anka-toolbar:#FFFFFF;…"). */
    public static String cssVariables(Theme t) {
        StringBuilder sb = new StringBuilder();
        sb.append("--anka-toolbar:").append(hex(t.toolbarBg)).append(';');
        sb.append("--anka-tabstrip:").append(hex(t.tabStripBg)).append(';');
        sb.append("--anka-tab-active:").append(hex(t.toolbarBg)).append(';');
        sb.append("--anka-omnibox:").append(hex(t.omniboxBg)).append(';');
        sb.append("--anka-text:").append(hex(t.textPrimary)).append(';');
        sb.append("--anka-text-dim:").append(hex(t.textSecondary)).append(';');
        sb.append("--anka-accent:").append(hex(t.accent)).append(';');
        sb.append("--anka-border:").append(hex(t.border)).append(';');
        sb.append("--anka-page:").append(hex(t.pageBg)).append(';');
        sb.append("--anka-scheme:").append(t.dark ? "dark" : "light").append(';');
        return sb.toString();
    }

    private static String hex(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }
}
