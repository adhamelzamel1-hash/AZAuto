package org.adham.drivdeck;

import android.content.Context;

public final class AutoStart {
    private static final String PREFS = "azauto_autostart";
    private static final String KEY_ENABLED = "enabled";

    private AutoStart() {
    }

    public static boolean isEnabled(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLED, enabled).apply();
    }
}
