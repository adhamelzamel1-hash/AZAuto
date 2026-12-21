package org.adham.drivdeck;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import java.util.Calendar;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * The things a watch face shows besides the time: the battery, today's steps and the last weather
 * reading. Everything here is either already on the phone or already in the app's own cache, so the
 * faces never wait on a network call and never ask for anything the weather screen did not fetch.
 */
public final class WatchData {
    public static final int UNKNOWN = -1;
    /** A weather reading older than this is too stale to hang on a watch face. */
    private static final long READING_MAX_AGE_MILLIS = 60 * 60 * 1000L;

    public final int battery;
    public final boolean charging;
    public final int steps;
    public final String place;
    public final String condition;
    public final String temperature;
    public final String sunrise;
    public final String sunset;

    WatchData(int battery, boolean charging, int steps, String place, String condition,
              String temperature, String sunrise, String sunset) {
        this.battery = battery;
        this.charging = charging;
        this.steps = steps;
        this.place = place;
        this.condition = condition;
        this.temperature = temperature;
        this.sunrise = sunrise;
        this.sunset = sunset;
    }

    static final WatchData EMPTY =
            new WatchData(UNKNOWN, false, UNKNOWN, null, null, null, null, null);

    private static volatile WatchData cached = EMPTY;
    private static volatile long weatherAt;
    private static volatile boolean weatherAsked;
    private static Executor reader;

    public static WatchData current() {
        return cached;
    }

    /** Publishes a reading the sensor delivered, keeping every other field as it was. */
    public static void publishSteps(int steps) {
        WatchData old = cached;
        cached = new WatchData(old.battery, old.charging, steps, old.place, old.condition,
                old.temperature, old.sunrise, old.sunset);
    }

    /**
     * Reads the battery on the spot and the weather on another thread. The weather half is what
     * touches the disk and the geocoder, and a watch face redraws once a second.
     */
    public static void refresh(final Context context, final Runnable onArrived) {
        int level = UNKNOWN;
        boolean plugged = false;
        try {
            Intent status =
                    context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (status != null) {
                level = batteryPercent(status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                        status.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                plugged = status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            }
        } catch (Exception ignored) {
        }
        WatchData old = cached;
        cached = new WatchData(level, plugged, old.steps, old.place, old.condition,
                old.temperature, old.sunrise, old.sunset);

        long now = System.currentTimeMillis();
        if (weatherAsked && now - weatherAt < READING_MAX_AGE_MILLIS) {
            return;
        }
        weatherAsked = true;
        weatherAt = now;
        final int battery = level;
        final boolean charging = plugged;
        if (reader == null) {
            reader = Executors.newSingleThreadExecutor();
        }
        reader.execute(() -> {
            WatchData reading = readWeather(context, battery, charging, cached.steps);
            cached = reading;
            if (onArrived != null) {
                onArrived.run();
            }
        });
    }

    /** The last weather the app saw for the place the phone is in, or nothing if it has moved. */
    static WatchData readWeather(Context context, int battery, boolean charging, int steps) {
        String place = null;
        String condition = null;
        String temperature = null;
        String sunrise = null;
        String sunset = null;
        try {
            double[] spot = NewsWeatherStore.getLastLocation(context);
            if (spot != null) {
                place = PhoneLocation.placeName(context, spot[0], spot[1]);
                NewsWeatherRepository.Weather weather = WeatherCache.load(context, spot[0], spot[1]);
                if (weather != null) {
                    condition = WeatherFormat.condition(context, weather);
                    temperature = WeatherFormat.headline(context, weather);
                    WeatherReport report = weather.report;
                    if (report != null) {
                        if (report.sunriseMinutes >= 0) {
                            sunrise = WeatherFormat.clock(report.sunriseMinutes);
                        }
                        if (report.sunsetMinutes >= 0) {
                            sunset = WeatherFormat.clock(report.sunsetMinutes);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (place == null || place.trim().isEmpty()) {
            place = NewsWeatherStore.getCountryName(context, NewsWeatherStore.getCountryIso(context));
        }
        return new WatchData(battery, charging, steps, place, condition, temperature, sunrise, sunset);
    }

    public static int batteryPercent(int level, int scale) {
        if (scale <= 0 || level < 0) {
            return UNKNOWN;
        }
        return Math.max(0, Math.min(100, Math.round(level * 100f / scale)));
    }

    /**
     * The step counter counts from boot, not from midnight, so the day it started is remembered and
     * the reading it carried then is subtracted from the reading it carries now.
     */
    public static int stepsForDay(long counter, long baseline) {
        if (counter < 0) {
            return UNKNOWN;
        }
        if (baseline < 0) {
            return 0;
        }
        return (int) Math.max(0L, counter - baseline);
    }

    public static long epochDay(long millis) {
        return Math.floorDiv(millis, 24L * 60L * 60L * 1000L);
    }

    public static long epochDay(Calendar calendar) {
        return epochDay(calendar.getTimeInMillis());
    }
}
