package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Which cards the car home shows. Every card starts on, so updating the app leaves the screen
 * exactly as an existing user left it; the phone menu is the only thing that switches one off.
 */
public final class CarHomeCards {
    public static final String PREFS = "car_home_cards";
    public static final String HERO = "hero";
    public static final String CONTINUE = "continue_watching";
    public static final String RECENT = "recently_watched";
    public static final String NEWS = "news_ticker";
    public static final String WEATHER = "weather_pill";

    private CarHomeCards() {
    }

    public static boolean shown(Context context, String key) {
        return preferences(context).getBoolean(key, true);
    }

    public static void setShown(Context context, String key, boolean shown) {
        preferences(context).edit().putBoolean(key, shown).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
