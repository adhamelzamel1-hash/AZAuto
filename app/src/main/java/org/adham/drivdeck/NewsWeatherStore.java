package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

public final class NewsWeatherStore {
    private static final String PREFS = "azauto_news_weather";
    private static final String KEY_COUNTRY = "country_iso";
    private static final String KEY_LATITUDE = "last_latitude";
    private static final String KEY_LONGITUDE = "last_longitude";
    private static final String KEY_REFRESH_MINUTES = "refresh_minutes";
    private static final int DEFAULT_REFRESH_MINUTES = 30;

    private NewsWeatherStore() {
    }

    public static String getCountryIso(Context context) {
        String saved = preferences(context).getString(KEY_COUNTRY, "");
        if (isCountryCode(saved)) {
            return saved.toUpperCase(Locale.US);
        }
        String local = Locale.getDefault().getCountry();
        return isCountryCode(local) ? local.toUpperCase(Locale.US) : "US";
    }

    public static void setCountryIso(Context context, String countryIso) {
        preferences(context).edit().putString(KEY_COUNTRY, countryIso).apply();
    }

    public static int getRefreshMinutes(Context context) {
        int saved = preferences(context).getInt(KEY_REFRESH_MINUTES,
                DEFAULT_REFRESH_MINUTES);
        return saved == 15 || saved == 30 || saved == 60
                ? saved : DEFAULT_REFRESH_MINUTES;
    }

    public static void setRefreshMinutes(Context context, int minutes) {
        if (minutes != 15 && minutes != 30 && minutes != 60) {
            return;
        }
        preferences(context).edit().putInt(KEY_REFRESH_MINUTES, minutes).apply();
    }

    public static String getCountryName(Context context, String countryIso) {
        Locale displayLocale = Locale.getDefault();
        String name = new Locale(displayLocale.getLanguage(), countryIso)
                .getDisplayCountry(displayLocale);
        return name == null || name.isEmpty() ? countryIso : name;
    }

    public static String getNewsLanguage(Context context) {
        return "ar".equals(Locale.getDefault().getLanguage()) ? "ar" : "en";
    }

    public static double[] getLastLocation(Context context) {
        SharedPreferences preferences = preferences(context);
        if (!preferences.contains(KEY_LATITUDE) || !preferences.contains(KEY_LONGITUDE)) {
            return null;
        }
        return new double[]{
                preferences.getFloat(KEY_LATITUDE, 0f),
                preferences.getFloat(KEY_LONGITUDE, 0f)
        };
    }

    public static void saveLocation(Context context, double latitude, double longitude) {
        preferences(context).edit()
                .putFloat(KEY_LATITUDE, (float) latitude)
                .putFloat(KEY_LONGITUDE, (float) longitude)
                .apply();
    }

    private static boolean isCountryCode(String value) {
        return value != null && value.matches("[A-Za-z]{2}");
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
