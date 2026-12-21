package org.adham.drivdeck;

import android.content.Context;

import java.util.Locale;

public final class WeatherFormat {
    private WeatherFormat() {
    }

    /** A temperature in the unit the user reads, with the degree sign the cards already carry. */
    public static String temperature(Context context, double celsius) {
        return temperature(WeatherSettings.fahrenheit(context), celsius);
    }

    /** The same reading in the unit a preview has picked, before anybody has saved it. */
    public static String temperature(boolean fahrenheit, double celsius) {
        return String.format(Locale.getDefault(), "%.0f\u00B0",
                WeatherSettings.convert(celsius, fahrenheit));
    }

    /** The number a card leads with: the air, or what it feels like when that is what was asked. */
    public static String headline(Context context, NewsWeatherRepository.Weather weather) {
        return headline(context, weather, WeatherSettings.fahrenheit(context));
    }

    /** The number a preview leads with: the stored feels-like switch, the draft's own unit. */
    public static String headline(Context context, NewsWeatherRepository.Weather weather,
            boolean fahrenheit) {
        return temperature(fahrenheit,
                WeatherSettings.feelsLike(context) ? weather.feelsLike : weather.temperature);
    }

    public static String condition(Context context, NewsWeatherRepository.Weather weather) {
        return context.getString(WeatherCodes.descriptionRes(weather.code, weather.dust));
    }

    public static String details(Context context, NewsWeatherRepository.Weather weather) {
        return context.getString(R.string.weather_details,
                WeatherSettings.convert(weather.feelsLike, WeatherSettings.fahrenheit(context)),
                weather.humidity, weather.windSpeed);
    }

    /** How old a cached reading is, in the fewest words that say it. */
    public static String ageNote(Context context, NewsWeatherRepository.Weather weather) {
        long minutes = weather.ageMinutes(System.currentTimeMillis());
        return minutes < 60
                ? context.getString(R.string.weather_age_minutes, (int) Math.max(1, minutes))
                : context.getString(R.string.weather_age_hours, (int) (minutes / 60));
    }

    /**
     * Everything the card can say in one line: what it feels like, then the extras the provider
     * volunteered, then how old the reading is when it came from the cache rather than the network.
     */
    public static String summary(Context context, NewsWeatherRepository.Weather weather) {
        StringBuilder text = new StringBuilder(details(context, weather));
        String extras = extras(context, weather);
        if (!extras.isEmpty()) {
            append(context, text, extras);
        }
        if (weather.savedAtMillis > 0) {
            append(context, text, ageNote(context, weather));
        }
        return text.toString();
    }

    /** The extras the provider sent: direction and gust for the wind, plus what the air is doing. */
    public static String extras(Context context, NewsWeatherRepository.Weather weather) {
        WeatherReport report = weather.report;
        if (report == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        if (report.windDirection > 0) {
            append(context, text, context.getString(R.string.weather_wind_from,
                    compassPoint(context, report.windDirection)));
        }
        if (report.windGust > 0) {
            append(context, text, context.getString(R.string.weather_gust,
                    Math.round(report.windGust)));
        }
        if (report.pressure > 0) {
            append(context, text, context.getString(R.string.weather_pressure,
                    Math.round(report.pressure)));
        }
        if (report.visibility > 0) {
            append(context, text, context.getString(R.string.weather_visibility,
                    Math.round(report.visibility / 100) / 10f));
        }
        if (report.uvIndex > 0) {
            append(context, text, context.getString(R.string.weather_uv,
                    Math.round(report.uvIndex)));
        }
        if (report.cloudCover > 0) {
            append(context, text, context.getString(R.string.weather_cloud_cover,
                    Math.round(report.cloudCover)));
        }
        if (report.sunriseMinutes >= 0) {
            append(context, text, context.getString(R.string.weather_sunrise,
                    clock(report.sunriseMinutes)));
        }
        if (report.sunsetMinutes >= 0) {
            append(context, text, context.getString(R.string.weather_sunset,
                    clock(report.sunsetMinutes)));
        }
        return text.toString();
    }

    /** "06:42" from the minutes after midnight, in the two-digit form the cards already use. */
    public static String clock(int minutesOfDay) {
        return String.format(Locale.getDefault(), "%02d:%02d",
                minutesOfDay / 60, minutesOfDay % 60);
    }

    /** The wind's origin as the point it comes from, in the language the app is showing. */
    private static String compassPoint(Context context, double degrees) {
        int[] labels = {R.string.compass_n, R.string.compass_ne, R.string.compass_e,
                R.string.compass_se, R.string.compass_s, R.string.compass_sw, R.string.compass_w,
                R.string.compass_nw};
        int index = (int) Math.floor(((degrees % 360) + 22.5) / 45) % labels.length;
        return context.getString(labels[index]);
    }

    private static void append(Context context, StringBuilder text, String part) {
        if (text.length() > 0) {
            text.append(context.getString(R.string.weather_detail_separator));
        }
        text.append(part);
    }
}
