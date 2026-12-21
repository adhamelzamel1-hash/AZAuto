package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The last weather answer, kept so a dead connection still shows a real reading instead of an error.
 * Only the payload is stored: no credentials, and no coordinates beyond the two numbers that tell
 * whether the phone has moved away from the place the answer describes.
 */
public final class WeatherCache {
    private static final String PREFS = "azauto_weather_cache_v1";
    private static final String KEY_PAYLOAD = "payload";
    private static final String KEY_DUST = "dust";
    private static final String KEY_LATITUDE = "latitude";
    private static final String KEY_LONGITUDE = "longitude";
    private static final String KEY_SAVED_AT = "saved_at";
    /** Roughly five kilometres: far enough that a moved phone asks again, close enough to drift. */
    private static final double PLACE_TOLERANCE = 0.05;
    /** Past a day the reading describes some other day's weather, so it stops being worth showing. */
    private static final long MAX_AGE_MILLIS = 24 * 60 * 60 * 1000L;

    private WeatherCache() {
    }

    public static void save(Context context, double latitude, double longitude,
            String payload, double dust) {
        if (payload == null || payload.isEmpty()) {
            return;
        }
        preferences(context).edit()
                .putString(KEY_PAYLOAD, payload)
                .putLong(KEY_LATITUDE, Math.round(latitude * 1e6))
                .putLong(KEY_LONGITUDE, Math.round(longitude * 1e6))
                .putLong(KEY_DUST, Math.round(dust * 100))
                .putLong(KEY_SAVED_AT, System.currentTimeMillis())
                .apply();
    }

    /** The cached reading for this place, or null when there is nothing usable to fall back on. */
    public static NewsWeatherRepository.Weather load(Context context, double latitude,
            double longitude) {
        SharedPreferences preferences = preferences(context);
        String payload = preferences.getString(KEY_PAYLOAD, null);
        if (payload == null || payload.isEmpty()) {
            return null;
        }
        if (!samePlace(latitude, longitude, preferences.getLong(KEY_LATITUDE, 0) / 1e6,
                preferences.getLong(KEY_LONGITUDE, 0) / 1e6)) {
            return null;
        }
        long savedAt = preferences.getLong(KEY_SAVED_AT, 0);
        if (!fresh(savedAt, System.currentTimeMillis(), MAX_AGE_MILLIS)) {
            return null;
        }
        try {
            return NewsWeatherRepository.parseWeather(payload,
                    preferences.getLong(KEY_DUST, 0) / 100.0, savedAt);
        } catch (Exception error) {
            clear(context);
            return null;
        }
    }

    /** True while a reading saved at {@code savedAt} still describes today's weather. */
    static boolean fresh(long savedAt, long now, long maxAgeMillis) {
        return savedAt > 0 && now >= savedAt && now - savedAt <= maxAgeMillis;
    }

    static boolean samePlace(double latitude, double longitude,
            double savedLatitude, double savedLongitude) {
        return Math.abs(latitude - savedLatitude) <= PLACE_TOLERANCE
                && Math.abs(longitude - savedLongitude) <= PLACE_TOLERANCE;
    }

    /** True when a last reading is stored, which is the one entry the cache holds. */
    public static boolean hasReading(Context context) {
        String payload = preferences(context).getString(KEY_PAYLOAD, "");
        return payload != null && !payload.isEmpty();
    }

    /** Bytes the stored reading takes, for the storage screen. */
    public static long storedBytes(Context context) {
        String payload = preferences(context).getString(KEY_PAYLOAD, "");
        return payload == null ? 0
                : payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    public static void clear(Context context) {
        preferences(context).edit().clear().apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
