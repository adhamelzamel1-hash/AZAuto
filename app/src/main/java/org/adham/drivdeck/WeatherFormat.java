package org.adham.drivdeck;

import android.content.Context;

import java.util.Locale;

public final class WeatherFormat {
    private WeatherFormat() {
    }

    public static String temperature(Context context, double celsius) {
        return String.format(Locale.getDefault(), "%.0f°", celsius);
    }

    public static String condition(Context context, NewsWeatherRepository.Weather weather) {
        return context.getString(WeatherCodes.descriptionRes(weather.code));
    }

    public static String details(Context context, NewsWeatherRepository.Weather weather) {
        return context.getString(R.string.weather_details,
                weather.feelsLike, weather.humidity, weather.windSpeed);
    }
}
