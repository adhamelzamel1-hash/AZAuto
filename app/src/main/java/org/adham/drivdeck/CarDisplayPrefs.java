package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Where the head unit opens when the phone starts projecting, and whether it goes back to the last
 * place that was being browsed instead. Both start on the home screen with restoring switched off, so
 * an existing user's car opens exactly the way it did before this existed.
 */
public final class CarDisplayPrefs {
    public static final String PREFS = "car_display_v1";

    public static final String HOME = "home";
    public static final String LIVE = "live";
    public static final String VOD = "vod";
    public static final String YOUTUBE = "youtube";
    public static final String OFFLINE = "offline";
    public static final String NEWS = "news";

    /** The screens the rail can open, in the order the head unit lists them. */
    public static final String[] DESTINATIONS = {HOME, LIVE, VOD, YOUTUBE, OFFLINE, NEWS};

    /** Clock format choices: follow the phone setting, or force 12/24-hour time. */
    public static final String CLOCK_SYSTEM = "";
    public static final String CLOCK_12 = "12";
    public static final String CLOCK_24 = "24";

    private static final String KEY_STARTUP = "startup_destination";
    private static final String KEY_RESTORE = "restore_previous";
    private static final String KEY_LAST = "last_destination";
    private static final String KEY_VIEWPORT = "detected_viewport";
    private static final String KEY_AREA = "rendering_area";
    private static final String KEY_CLOCK_FORMAT = "clock_format";

    private CarDisplayPrefs() {
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Where to open. Anything unknown, including nothing at all, means the home screen. */
    public static String startupDestination(Context context) {
        String value = preferences(context).getString(KEY_STARTUP, HOME);
        return known(value) ? value : HOME;
    }

    public static void setStartupDestination(Context context, String value) {
        preferences(context).edit().putString(KEY_STARTUP, known(value) ? value : HOME).apply();
    }

    public static boolean restorePrevious(Context context) {
        return preferences(context).getBoolean(KEY_RESTORE, false);
    }

    public static void setRestorePrevious(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(KEY_RESTORE, enabled).apply();
    }

    /** The last screen the viewer was looking at, kept whether or not restoring is switched on. */
    public static String lastDestination(Context context) {
        String value = preferences(context).getString(KEY_LAST, "");
        return known(value) && !HOME.equals(value) ? value : "";
    }

    public static void setLastDestination(Context context, String value) {
        if (!known(value)) {
            return;
        }
        preferences(context).edit().putString(KEY_LAST, value).apply();
    }

    /**
     * The screen to open now: the remembered one while restoring is on, otherwise the chosen start,
     * and the home screen when there is nothing to restore to.
     */
    public static String openingDestination(Context context) {
        if (restorePrevious(context)) {
            String last = lastDestination(context);
            if (!last.isEmpty()) {
                return last;
            }
        }
        return startupDestination(context);
    }

    static boolean known(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (String candidate : DESTINATIONS) {
            if (candidate.equals(value)) {
                return true;
            }
        }
        return false;
    }

    /** The chosen clock format, or {@link #CLOCK_SYSTEM} to follow the phone setting. */
    public static String clockFormat(Context context) {
        String value = preferences(context).getString(KEY_CLOCK_FORMAT, CLOCK_SYSTEM);
        return CLOCK_12.equals(value) || CLOCK_24.equals(value) ? value : CLOCK_SYSTEM;
    }

    public static void setClockFormat(Context context, String value) {
        String stored = CLOCK_12.equals(value) || CLOCK_24.equals(value)
                ? value : CLOCK_SYSTEM;
        preferences(context).edit().putString(KEY_CLOCK_FORMAT, stored).apply();
    }

    /** Whether the clock draws 24-hour time: the chosen format, else the phone setting. */
    public static boolean use24Hour(Context context) {
        String value = clockFormat(context);
        if (CLOCK_24.equals(value)) {
            return true;
        }
        if (CLOCK_12.equals(value)) {
            return false;
        }
        return android.text.format.DateFormat.is24HourFormat(context);
    }

    /** The screen the head unit reported, kept so the preview can be drawn at the size it has. */
    public static final class Viewport {
        public final int widthPx;
        public final int heightPx;
        public final int densityDpi;
        public final float density;
        public final float uiScale;

        Viewport(int widthPx, int heightPx, int densityDpi, float density, float uiScale) {
            this.widthPx = widthPx;
            this.heightPx = heightPx;
            this.densityDpi = densityDpi;
            this.density = density;
            this.uiScale = uiScale;
        }

        /** The pixels one dp of the car's design space costs, which is what the preview scales by. */
        public float pixelsPerDp() {
            return density * uiScale;
        }

        String encode() {
            return widthPx + "," + heightPx + "," + densityDpi + "," + density + "," + uiScale;
        }

        /** Anything unreadable, or a screen with no size in it, is no viewport at all. */
        static Viewport parse(String stored) {
            if (stored == null || stored.isEmpty()) {
                return null;
            }
            String[] parts = stored.split(",");
            if (parts.length != 5) {
                return null;
            }
            try {
                int width = Integer.parseInt(parts[0].trim());
                int height = Integer.parseInt(parts[1].trim());
                int dpi = Integer.parseInt(parts[2].trim());
                float density = Float.parseFloat(parts[3].trim());
                float scale = Float.parseFloat(parts[4].trim());
                if (width <= 0 || height <= 0 || dpi <= 0 || density <= 0f || scale <= 0f) {
                    return null;
                }
                return new Viewport(width, height, dpi, density, scale);
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }

    /**
     * A screen the app has not been on yet, dressed the way a head unit of that size dresses
     * itself: the same scale rule the car screen applies to its own dp, and a density that stands
     * in for the one the real screen would report.
     */
    public static Viewport preset(int widthPx, int heightPx, float density) {
        int shortSide = Math.min(widthPx, heightPx);
        float scale = Math.min(3f, Math.max(1f, shortSide / 360f));
        return new Viewport(widthPx, heightPx, Math.round(density * 160f), density, scale);
    }

    public static Viewport detectedViewport(Context context) {
        return Viewport.parse(preferences(context).getString(KEY_VIEWPORT, ""));
    }

    /** The size the car screen actually laid the app out in, as {width, height} px, or null. */
    public static int[] renderingArea(Context context) {
        String stored = preferences(context).getString(KEY_AREA, "");
        if (stored == null || stored.isEmpty()) {
            return null;
        }
        String[] parts = stored.split(",");
        if (parts.length != 2) {
            return null;
        }
        try {
            int width = Integer.parseInt(parts[0].trim());
            int height = Integer.parseInt(parts[1].trim());
            return width > 0 && height > 0 ? new int[]{width, height} : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Written when the car screen lays out, so diagnostics can report the real drawing area. */
    public static void noteRenderingArea(Context context, int widthPx, int heightPx) {
        if (widthPx <= 0 || heightPx <= 0) {
            return;
        }
        String value = widthPx + "," + heightPx;
        SharedPreferences prefs = preferences(context);
        if (value.equals(prefs.getString(KEY_AREA, ""))) {
            return;
        }
        prefs.edit().putString(KEY_AREA, value).apply();
    }

    /** Written every time the car screen starts, so the preview follows the head unit it saw. */
    public static void noteViewport(Context context, int widthPx, int heightPx, int densityDpi,
                                    float density, float uiScale) {
        Viewport viewport = Viewport.parse(
                widthPx + "," + heightPx + "," + densityDpi + "," + density + "," + uiScale);
        if (viewport == null) {
            return;
        }
        preferences(context).edit().putString(KEY_VIEWPORT, viewport.encode()).apply();
    }
}
