package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Phone-side switches for the live driving scene: the car moving with the real speedometer, the
 * speed readout, the correction that lines that reading up with the car's own dial, and the limit
 * that turns the sign red. All of it stays off until he asks for it, so the scene everyone already
 * has keeps cruising the way it did.
 */
public final class CarSpeedPrefs {
    public static final String PREFS = "car_speed_v1";
    /** Past this the correction is a mistake in the entry, not a difference between dials. */
    public static final int MAX_OFFSET = 30;
    private static final String LIVE = "live_driving";
    private static final String LIMIT = "speed_limit_kmh";
    private static final String BEEP = "speed_beep";
    private static final String OFFSET = "speed_offset_kmh";
    private static final String MAP = "speed_map_limit";

    /**
     * The round numbers a driver reaches for. Anything else is typed on the phone, where there is
     * a keyboard; on the car screen these are the taps.
     */
    public static final int[] CAR_PRESETS = {30, 50, 70, 90, 110, 120};
    /** One car-side tap moves the plate this much, which is a whole step between road limits. */
    public static final int CAR_STEP = 5;
    private static final int MIN_LIMIT = 10;
    private static final int MAX_LIMIT = 250;

    private CarSpeedPrefs() {
    }

    /** Speed, wheels, trees and lamps follow the real car instead of a fixed cruise. */
    public static boolean live(Context context) {
        return preferences(context).getBoolean(LIVE, false);
    }

    public static void setLive(Context context, boolean live) {
        preferences(context).edit().putBoolean(LIVE, live).apply();
    }

    /**
     * Take the limit on the car sign from the street's mapped speed limit instead of the number
     * typed in by hand. Off by default, and a street without a mapped limit keeps the manual one.
     */
    public static boolean mapLimit(Context context) {
        return preferences(context).getBoolean(MAP, false);
    }

    public static void setMapLimit(Context context, boolean on) {
        preferences(context).edit().putBoolean(MAP, on).apply();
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

    /**
     * How far the phone's GPS reading sits from the car's own dial, in km/h. Zero means the
     * screen shows the receiver's number untouched, which is how it behaved before the option.
     */
    public static int offset(Context context) {
        return clampOffset(preferences(context).getInt(OFFSET, 0));
    }

    public static void setOffset(Context context, int kmh) {
        preferences(context).edit().putInt(OFFSET, clampOffset(kmh)).apply();
    }

    /** A correction large enough to hide the real speed is not a correction. */
    static int clampOffset(int kmh) {
        return Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, kmh));
    }

    /**
     * The number the car screen shows and the tone listens to. A parked receiver drifts a couple
     * of kilometres an hour, and adding five to that would have the scene rolling while stopped.
     */
    static double corrected(double kmh, int offset) {
        if (kmh <= 0) {
            return 0;
        }
        double value = kmh + offset;
        return value < 0 ? 0 : value;
    }

    /** A limit outside a plausible road range is treated as no limit. */
    static int clampLimit(int kmh) {
        return kmh < MIN_LIMIT || kmh > MAX_LIMIT ? 0 : kmh;
    }

    /**
     * The plate after one car-side tap. From no sign at all, a lift lands on the lowest preset
     * rather than a single-digit number nobody chose, and dropping past the smallest one turns the
     * sign off instead of leaving a plate reading five.
     */
    public static int stepped(int current, int delta) {
        if (current <= 0) {
            return delta > 0 ? CAR_PRESETS[0] : 0;
        }
        int next = current + delta;
        if (next < MIN_LIMIT) {
            return 0;
        }
        return Math.min(next, MAX_LIMIT);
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
