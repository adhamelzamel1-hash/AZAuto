package org.adham.drivdeck;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

public final class LanguageManager {
    private static final String PREFERENCES = "azauto_settings";
    private static final String LANGUAGE_KEY = "app_language";
    private static final String[] LANGUAGES = {"ar", "en", "de"};

    private LanguageManager() {
    }

    public static Context wrap(Context base) {
        String selected = preferences(base).getString(LANGUAGE_KEY, null);
        if (!isSupported(selected)) {
            return base;
        }
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        Locale locale = Locale.forLanguageTag(selected);
        configuration.setLocale(locale);
        configuration.setLayoutDirection(locale);
        return base.createConfigurationContext(configuration);
    }

    public static String getLanguage(Context context) {
        String selected = preferences(context).getString(LANGUAGE_KEY, null);
        return isSupported(selected) ? selected : resolveLanguage(Locale.getDefault());
    }

    public static Locale getLocale(Context context) {
        return Locale.forLanguageTag(getLanguage(context));
    }

    public static void setLanguage(Context context, String language) {
        if (!isSupported(language)) {
            throw new IllegalArgumentException("Unsupported language");
        }
        preferences(context).edit().putString(LANGUAGE_KEY, language).apply();
    }

    static int selectedIndex(Context context) {
        String language = getLanguage(context);
        for (int i = 0; i < LANGUAGES.length; i++) {
            if (LANGUAGES[i].equals(language)) {
                return i;
            }
        }
        return 1;
    }

    static String languageAt(int index) {
        if (index < 0 || index >= LANGUAGES.length) {
            throw new IllegalArgumentException("Unsupported language index");
        }
        return LANGUAGES[index];
    }

    static String resolveLanguage(Locale locale) {
        String language = locale.getLanguage();
        if ("ar".equalsIgnoreCase(language)) {
            return "ar";
        }
        if ("de".equalsIgnoreCase(language)) {
            return "de";
        }
        return "en";
    }

    private static boolean isSupported(String language) {
        for (String supported : LANGUAGES) {
            if (supported.equals(language)) {
                return true;
            }
        }
        return false;
    }

    private static android.content.SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
