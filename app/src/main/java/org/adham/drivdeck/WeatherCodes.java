package org.adham.drivdeck;

public final class WeatherCodes {
    private WeatherCodes() {
    }

    public static int descriptionRes(int code) {
        if (code == 0) {
            return R.string.weather_clear;
        }
        if (code == 1) {
            return R.string.weather_mainly_clear;
        }
        if (code == 2) {
            return R.string.weather_partly_cloudy;
        }
        if (code == 3) {
            return R.string.weather_overcast;
        }
        if (code == 45 || code == 48) {
            return R.string.weather_fog;
        }
        if (code >= 51 && code <= 57) {
            return R.string.weather_drizzle;
        }
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) {
            return R.string.weather_rain;
        }
        if (code == 71 || code == 73 || code == 75 || code == 77
                || code == 85 || code == 86) {
            return R.string.weather_snow;
        }
        if (code >= 95 && code <= 99) {
            return R.string.weather_thunderstorm;
        }
        return R.string.weather_unknown;
    }

    public static int backgroundRes(int code, boolean isDay) {
        if (code <= 2) {
            return isDay ? R.drawable.weather_sunny : R.drawable.weather_clear_night;
        }
        if (code == 3) {
            return R.drawable.weather_overcast;
        }
        if (code == 45 || code == 48) {
            return R.drawable.weather_fog;
        }
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
            return R.drawable.weather_rain;
        }
        if (code == 71 || code == 73 || code == 75 || code == 77
                || code == 85 || code == 86) {
            return R.drawable.weather_snow;
        }
        if (code >= 95 && code <= 99) {
            return R.drawable.weather_thunder;
        }
        return R.drawable.weather_overcast;
    }
}
