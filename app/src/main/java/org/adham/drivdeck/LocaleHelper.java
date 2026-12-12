package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.Locale;

public final class LocaleHelper {
    private static final String PREFS = "azauto_language";
    private static final String KEY = "selected_language";
    private static volatile int generation;

    public static final String ENGLISH = "en";
    public static final String ARABIC = "ar";
    public static final String GERMAN = "de";

    private LocaleHelper() {
    }

    public static Context wrap(Context context) {
        Locale locale = new Locale(getLanguage(context));
        Locale.setDefault(locale);
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.setLocale(locale);
        configuration.setLayoutDirection(locale);
        return context.createConfigurationContext(configuration);
    }

    public static String getLanguage(Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String selected = preferences.getString(KEY, "");
        if (isSupported(selected)) {
            return selected;
        }
        String system = Locale.getDefault().getLanguage();
        return isSupported(system) ? system : ENGLISH;
    }

    public static void setLanguage(Context context, String language) {
        if (!isSupported(language)) {
            return;
        }
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, language).commit();
        Locale.setDefault(new Locale(language));
        generation++;
    }

    public static int getGeneration() {
        return generation;
    }

    private static boolean isSupported(String language) {
        return ENGLISH.equals(language) || ARABIC.equals(language) || GERMAN.equals(language);
    }
}
