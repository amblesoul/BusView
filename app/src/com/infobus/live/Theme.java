package com.infobus.live;

import android.content.Context;
import android.content.res.Configuration;

/**
 * BusView palette — navy / cream / sand / sage (fixed, from the brand reference), with a dark variant.
 * Typography lives in {@link Ui}: serif display + Poppins.
 */
public final class Theme {
    public int primary, onPrimary, primaryContainer, onPrimaryContainer;
    public int background, onBackground;
    public int surface, surfaceContainer, onSurface, onSurfaceVariant;
    public int outline, outlineVariant, surfaceVariant;
    public int green, blue, orange, red, gray;
    public boolean dark;
    private static Theme inst;

    public static Theme get() { return inst; }

    public static void init(Context c) {
        Theme t = new Theme();
        Configuration cfg = c.getResources().getConfiguration();
        boolean systemDark = (cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int mode = App.store == null ? 0 : App.store.themeMode();
        t.dark = mode == 2 || (mode == 0 && systemDark);
        if (!t.dark) {
            t.primary = 0xFF0D1B2A; t.onPrimary = 0xFFF4F1DE; t.primaryContainer = 0xFFD4C4A8; t.onPrimaryContainer = 0xFF0D1B2A;
            t.background = 0xFFF4F1DE; t.onBackground = 0xFF0D1B2A;
            t.surface = 0xFFFBF9F1; t.surfaceContainer = 0xFFEFEADB; t.onSurface = 0xFF0D1B2A; t.onSurfaceVariant = 0xFF415A77;
            t.outline = 0xFFD4C4A8; t.outlineVariant = 0xFFE6DFCC; t.surfaceVariant = 0xFFEAE4D2;
            t.green = 0xFF5F7A63; t.blue = 0xFF415A77; t.orange = 0xFFB07D4B; t.red = 0xFFA44A3F; t.gray = 0xFF8A8F98;
        } else {
            t.primary = 0xFFF4F1DE; t.onPrimary = 0xFF0D1B2A; t.primaryContainer = 0xFF415A77; t.onPrimaryContainer = 0xFFF4F1DE;
            t.background = 0xFF0D1B2A; t.onBackground = 0xFFF4F1DE;
            t.surface = 0xFF1B263B; t.surfaceContainer = 0xFF16202F; t.onSurface = 0xFFF4F1DE; t.onSurfaceVariant = 0xFFB8C0CC;
            t.outline = 0xFF415A77; t.outlineVariant = 0xFF2A3850; t.surfaceVariant = 0xFF22314A;
            t.green = 0xFF9DB8A0; t.blue = 0xFF9FB3C8; t.orange = 0xFFD4A574; t.red = 0xFFE08B80; t.gray = 0xFF8A94A3;
        }
        inst = t;
    }
}
