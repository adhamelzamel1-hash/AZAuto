package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/** Phone-side switches for how the car YouTube tab opens a video. */
public final class CarYouTubePrefs {
    public static final String PREFS = "car_youtube_prefs";
    private static final String AUTO_FULLSCREEN = "auto_fullscreen";

    private CarYouTubePrefs() {
    }

    /** Videos fill the head unit as soon as they start, unless the user turns this off. */
    public static boolean autoFullscreen(Context context) {
        return preferences(context).getBoolean(AUTO_FULLSCREEN, true);
    }

    public static void setAutoFullscreen(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(AUTO_FULLSCREEN, enabled).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
