package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The weather the phone shows when somebody asks for detail: the rest of today, the next seven days,
 * and the two moments the sun crosses the horizon. Everything here is read out of one Open-Meteo
 * answer, so a screen can be filled without a second request, and a place where the answer is short
 * simply reports nothing rather than failing the current conditions with it.
 */
public final class WeatherReport {
    /** How many hours of forecast are kept: the phone shows a day, the extras cost nothing. */
    private static final int MAX_HOURS = 24;
    /** How many days are kept, which is the whole answer the provider gives. */
    private static final int MAX_DAYS = 7;

    public static final class Hour {
        public final int minutesOfDay;
        public final double temperature;
        public final int code;
        public final boolean isDay;
        public final int rainChance;

        Hour(int minutesOfDay, double temperature, int code, boolean isDay, int rainChance) {
            this.minutesOfDay = minutesOfDay;
            this.temperature = temperature;
            this.code = code;
            this.isDay = isDay;
            this.rainChance = rainChance;
        }
    }

    public static final class Day {
        public final String isoDate;
        public final boolean today;
        public final double minTemperature;
        public final double maxTemperature;
        public final int code;
        public final int rainChance;
        public final double uvIndex;
        public final int sunriseMinutes;
        public final int sunsetMinutes;

        Day(String isoDate, boolean today, double minTemperature, double maxTemperature, int code,
                int rainChance, double uvIndex, int sunriseMinutes, int sunsetMinutes) {
            this.isoDate = isoDate;
            this.today = today;
            this.minTemperature = minTemperature;
            this.maxTemperature = maxTemperature;
            this.code = code;
            this.rainChance = rainChance;
            this.uvIndex = uvIndex;
            this.sunriseMinutes = sunriseMinutes;
            this.sunsetMinutes = sunsetMinutes;
        }

        /** "Sunday" in the language the app is showing, or the raw date when the day is unreadable. */
        public String dayName(Locale locale) {
            try {
                DayOfWeek day = LocalDate.parse(isoDate).getDayOfWeek();
                return day.getDisplayName(TextStyle.SHORT, locale);
            } catch (Exception error) {
                return isoDate;
            }
        }
    }

    public static final WeatherReport NONE = new WeatherReport(
            0, 0, 0, 0, 0, 0, 0, -1, -1, -1, Collections.<Hour>emptyList(),
            Collections.<Day>emptyList());

    public final double windDirection;
    public final double windGust;
    public final double pressure;
    public final double precipitation;
    public final double cloudCover;
    /** Metres, or zero when the provider had no visibility for this place. */
    public final double visibility;
    public final double uvIndex;
    /** Minutes after local midnight, or -1 when unknown. */
    public final int sunriseMinutes;
    public final int sunsetMinutes;
    /** What the provider calls "now", so a cached answer can still place the day correctly. */
    public final int minutesOfDay;
    public final List<Hour> hours;
    public final List<Day> days;

    private WeatherReport(double windDirection, double windGust, double pressure,
            double precipitation, double cloudCover, double visibility, double uvIndex,
            int sunriseMinutes, int sunsetMinutes, int minutesOfDay,
            List<Hour> hours, List<Day> days) {
        this.windDirection = windDirection;
        this.windGust = windGust;
        this.pressure = pressure;
        this.precipitation = precipitation;
        this.cloudCover = cloudCover;
        this.visibility = visibility;
        this.uvIndex = uvIndex;
        this.sunriseMinutes = sunriseMinutes;
        this.sunsetMinutes = sunsetMinutes;
        this.minutesOfDay = minutesOfDay;
        this.hours = hours;
        this.days = days;
    }

    public boolean hasHours() {
        return !hours.isEmpty();
    }

    public boolean hasDays() {
        return !days.isEmpty();
    }

    /** True when the answer came with a usable sun and a usable list of days. */
    public boolean hasDetail() {
        return sunriseMinutes >= 0 || hasHours() || hasDays();
    }

    /**
     * Reads the detail out of a forecast answer. Never throws: the current conditions are worth more
     * than the extras, and a provider that stops sending the daily block must not blank the card.
     */
    public static WeatherReport parse(String json) {
        try {
            JSONObject root = new JSONObject(json);
            JSONObject current = root.optJSONObject("current");
            String now = current == null ? "" : current.optString("time", "");
            JSONObject hourly = root.optJSONObject("hourly");
            JSONObject daily = root.optJSONObject("daily");
            JSONArray hourTimes = hourly == null ? null : hourly.optJSONArray("time");
            int start = hourStart(hourTimes, now);
            return new WeatherReport(
                    number(current, "wind_direction_10m"),
                    number(current, "wind_gusts_10m"),
                    number(current, "pressure_msl"),
                    number(current, "precipitation"),
                    number(current, "cloud_cover"),
                    at(hourly, "visibility", start),
                    at(hourly, "uv_index", start),
                    minutesAt(daily, "sunrise", 0),
                    minutesAt(daily, "sunset", 0),
                    minutesOf(now),
                    readHours(hourly, start),
                    readDays(daily));
        } catch (Exception error) {
            return NONE;
        }
    }

    private static List<Hour> readHours(JSONObject hourly, int start) {
        List<Hour> hours = new ArrayList<>();
        JSONArray times = hourly == null ? null : hourly.optJSONArray("time");
        if (times == null) {
            return hours;
        }
        for (int i = start; i < times.length() && hours.size() < MAX_HOURS; i++) {
            int minute = minutesOf(times.optString(i, ""));
            if (minute < 0) {
                continue;
            }
            hours.add(new Hour(minute,
                    at(hourly, "temperature_2m", i),
                    (int) at(hourly, "weather_code", i, -1),
                    at(hourly, "is_day", i, 1) >= 0.5,
                    (int) at(hourly, "precipitation_probability", i)));
        }
        return hours;
    }

    private static List<Day> readDays(JSONObject daily) {
        List<Day> days = new ArrayList<>();
        JSONArray times = daily == null ? null : daily.optJSONArray("time");
        if (times == null) {
            return days;
        }
        for (int i = 0; i < times.length() && days.size() < MAX_DAYS; i++) {
            days.add(new Day(times.optString(i, ""), days.isEmpty(),
                    at(daily, "temperature_2m_min", i),
                    at(daily, "temperature_2m_max", i),
                    (int) at(daily, "weather_code", i, -1),
                    (int) at(daily, "precipitation_probability_max", i),
                    at(daily, "uv_index_max", i),
                    minutesAt(daily, "sunrise", i),
                    minutesAt(daily, "sunset", i)));
        }
        return days;
    }

    /** The first hour the answer calls "now", falling back to the start of today. */
    private static int hourStart(JSONArray times, String now) {
        if (times == null || now.length() < 13) {
            return 0;
        }
        String hour = now.substring(0, 13);
        for (int i = 0; i < times.length(); i++) {
            if (times.optString(i, "").startsWith(hour)) {
                return i;
            }
        }
        return 0;
    }

    private static double number(JSONObject object, String key) {
        return object == null ? 0 : object.optDouble(key, 0);
    }

    private static double at(JSONObject series, String key, int index) {
        return at(series, key, index, 0);
    }

    private static double at(JSONObject series, String key, int index, double fallback) {
        JSONArray values = series == null ? null : series.optJSONArray(key);
        if (values == null || index < 0 || index >= values.length()) {
            return fallback;
        }
        double value = values.optDouble(index, Double.NaN);
        return Double.isNaN(value) ? fallback : value;
    }

    private static int minutesAt(JSONObject series, String key, int index) {
        JSONArray values = series == null ? null : series.optJSONArray(key);
        if (values == null || index < 0 || index >= values.length()) {
            return -1;
        }
        return minutesOf(values.optString(index, ""));
    }

    /** "2026-12-21T06:42" to the minutes after local midnight, which is all the app needs. */
    static int minutesOf(String isoLocal) {
        if (isoLocal == null || isoLocal.length() < 16) {
            return -1;
        }
        try {
            int hour = Integer.parseInt(isoLocal.substring(11, 13));
            int minute = Integer.parseInt(isoLocal.substring(14, 16));
            return hour < 0 || hour > 23 || minute < 0 || minute > 59 ? -1 : hour * 60 + minute;
        } catch (NumberFormatException error) {
            return -1;
        }
    }
}
