package io.github.election;

import android.content.Context;
import android.content.res.Configuration;

/** Warna tampilan Election. */
class Theme {
    static final String[] KEYS = {"dark", "light", "ae", "amoled", "system"};
    static final int[] NAMES = {R.string.theme_dark, R.string.theme_light, R.string.theme_ae,
            R.string.theme_amoled, R.string.theme_system};

    final boolean light;
    final int strip;
    final int toolbar;
    final int field;
    final int text;
    final int dim;
    final int accent;
    final int page;
    final int card;

    private Theme(boolean light, int strip, int toolbar, int field, int text, int dim,
            int accent, int page, int card) {
        this.light = light;
        this.strip = strip;
        this.toolbar = toolbar;
        this.field = field;
        this.text = text;
        this.dim = dim;
        this.accent = accent;
        this.page = page;
        this.card = card;
    }

    static int index(Context context) {
        int i = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("theme", 0);
        return i >= 0 && i < KEYS.length ? i : 0;
    }

    static Theme current(Context context) {
        return of(context, index(context));
    }

    static Theme of(Context context, int index) {
        String key = KEYS[index];
        if (key.equals("system")) {
            int night = context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            key = night == Configuration.UI_MODE_NIGHT_YES ? "dark" : "light";
        }
        switch (key) {
            case "light":
                return new Theme(true, 0xFFDEE1E6, 0xFFFFFFFF, 0xFFF1F3F4, 0xFF202124,
                        0xFF5F6368, 0xFF1A73E8, 0xFFF9F9FB, 0xFFFFFFFF);
            case "ae":
                return new Theme(false, 0xFF00003A, 0xFF1B1B66, 0xFF0C0C4A, 0xFFE4E4FF,
                        0xFF9999FF, 0xFF9999FF, 0xFF0A0A2E, 0xFF1D1D55);
            case "amoled":
                return new Theme(false, 0xFF000000, 0xFF121212, 0xFF1E1E1E, 0xFFEDEDED,
                        0xFF8A8A8A, 0xFF8AB4F8, 0xFF000000, 0xFF171717);
            default:
                return new Theme(false, 0xFF303540, 0xFF4F5561, 0xFF3A404C, 0xFFE8EAED,
                        0xFF9AA0A6, 0xFF8AB4F8, 0xFF2B2A33, 0xFF42414D);
        }
    }
}
