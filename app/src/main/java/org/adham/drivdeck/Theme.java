package org.adham.drivdeck;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.view.Window;
import android.view.WindowInsetsController;

public final class Theme {
    public static final String AUTO = "auto";
    public static final String DAY = "day";
    public static final String NIGHT = "night";

    private static final String PREFS = "app_theme";
    private static final String KEY_MODE = "mode";

    private static final int NIGHT_FROM_HOUR = 19;
    private static final int NIGHT_TO_HOUR = 6;

    private static int generation;

    private Theme() {
    }

    public static String mode(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String value = prefs.getString(KEY_MODE, AUTO);
        return DAY.equals(value) || NIGHT.equals(value) ? value : AUTO;
    }

    public static void setMode(Context context, String mode) {
        String value = DAY.equals(mode) || NIGHT.equals(mode) ? mode : AUTO;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_MODE, value).commit();
        generation++;
    }

    public static void bumpGeneration() {
        generation++;
    }

    public static int getGeneration() {
        return generation;
    }

    /** How much phone text grows or shrinks; the car display keeps its own size. */
    public static float fontScale(Context context) {
        if (UiKit.isCarContext(context)) {
            return 1f;
        }
        return AppearancePrefs.fontScale(context);
    }

    public static boolean isDark(Context context) {
        // A dark palette picked in Appearance replaces the automatic light look on the phone.
        if (!UiKit.isCarContext(context)
                && !AppearancePrefs.THEME_DEFAULT.equals(AppearancePrefs.variant(context))) {
            return true;
        }
        String mode = mode(context);
        if (NIGHT.equals(mode)) {
            return true;
        }
        if (DAY.equals(mode)) {
            return false;
        }
        if (isNightTime()) {
            return true;
        }
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static boolean isNightTime() {
        int hour = java.time.LocalTime.now().getHour();
        return hour >= NIGHT_FROM_HOUR || hour < NIGHT_TO_HOUR;
    }

    public static int color(Context context, int resource) {
        boolean dark = isDark(context);
        int base = dark ? context.getColor(resource) : dayColor(resource);
        if (base == 0) {
            base = context.getColor(resource);
        }
        if (!UiKit.isCarContext(context)) {
            base = AppearancePrefs.themedColor(context, resource, dark, base);
        }
        return base;
    }

    private static int dayColor(int resource) {
        if (resource == R.color.deck_background) {
            return 0xFFF3F6FA;
        }
        if (resource == R.color.deck_surface) {
            return 0xFFFFFFFF;
        }
        if (resource == R.color.deck_surface_elevated) {
            return 0xFFE7EDF5;
        }
        if (resource == R.color.deck_border) {
            return 0xFFC9D5E3;
        }
        if (resource == R.color.deck_text) {
            return 0xFF0B1220;
        }
        if (resource == R.color.deck_muted) {
            return 0xFF47576E;
        }
        if (resource == R.color.deck_accent) {
            return 0xFF0369A1;
        }
        if (resource == R.color.deck_accent_dark) {
            return 0xFFFFFFFF;
        }
        if (resource == R.color.deck_danger) {
            return 0xFFB91C1C;
        }
        if (resource == R.color.deck_amber) {
            return 0xFFB45309;
        }
        if (resource == R.color.deck_success) {
            return 0xFF15803D;
        }
        return 0;
    }

    public static void applyWindow(Activity activity) {
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        int bar = color(activity, R.color.deck_background) | 0xFF000000;
        window.setStatusBarColor(bar);
        window.setNavigationBarColor(bar);
        WindowInsetsController controller = window.getDecorView().getWindowInsetsController();
        if (controller != null) {
            int lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(isDark(activity) ? 0 : lightBars, lightBars);
        }
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }
}
