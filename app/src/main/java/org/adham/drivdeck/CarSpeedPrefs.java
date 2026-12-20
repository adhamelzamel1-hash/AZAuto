package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Phone-side switches for the live driving scene: the car moving with the real speedometer, the
 * speed readout, and the limit that turns the sign red. All of it stays off until he asks for it,
 * so the scene everyone already has keeps cruising the way it did.
 */
public final class CarSpeedPrefs {
    public static final String PREFS = "car_speed_v1";
    private static final String LIVE = "live_driving";
    private static final String LIMIT = "speed_limit_kmh";
    private static final String BEEP = "speed_beep";

    private CarSpeedPrefs() {
    }

    /** Speed, wheels, trees and lamps follow the real car instead of a fixed cruise. */
    public static boolean live(Context context) {
        return preferences(context).getBoolean(LIVE, false);
    }

    public static void setLive(Context context, boolean live) {
        preferences(context).edit().putBoolean(LIVE, live).apply();
    }

    /** The limit in km/h, or zero for no sign at all. */
    public static int limit(Context context) {
        return clampLimit(preferences(context).getInt(LIMIT, 0));
    }

    public static void setLimit(Context context, int kmh) {
        preferences(context).edit().putInt(LIMIT, clampLimit(kmh)).apply();
    }

    public static boolean beep(Context context) {
        return preferences(context).getBoolean(BEEP, true);
    }

    public static void setBeep(Context context, boolean beep) {
        preferences(context).edit().putBoolean(BEEP, beep).apply();
    }

    /** A limit outside a plausible road range is treated as no limit. */
    static int clampLimit(int kmh) {
        return kmh < 10 || kmh > 250 ? 0 : kmh;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static double kmh(float metresPerSecond) {
        return metresPerSecond * 3.6;
    }

    /** A parked receiver still drifts a kilometre or two an hour; that is not a car rolling. */
    static final double STOP_KMH = 2.0;

    static double withDeadband(double kmh) {
        return kmh < STOP_KMH ? 0 : kmh;
    }
}
