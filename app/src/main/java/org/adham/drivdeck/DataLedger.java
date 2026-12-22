package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * Bytes the app pulled for itself, counted per day and per reason. It is not a bill and it does not
 * see playback the driver chose; it is the answer to "what was this app doing on my data?" the next
 * time the phone complains. A day is kept for a week, then dropped.
 */
public final class DataLedger {
    public static final String CATALOG = "catalog";
    public static final String GUIDE = "guide";
    public static final String MAP = "map";
    public static final String NEWS = "news";
    public static final String WEATHER = "weather";
    public static final String UPDATE = "update";

    /** The reasons that get counted, in the order the screen lists them. */
    public static final String[] CATEGORIES = {CATALOG, GUIDE, MAP, NEWS, WEATHER, UPDATE};

    private static final String FILE = "data_ledger";
    private static final String DAY_PATTERN = "yyyy-MM-dd";
    private static final long DAY_MS = 24L * 3_600_000L;
    private static final int KEEP_DAYS = 7;

    private DataLedger() {
    }

    static String key(String category, String day) {
        return day + ":" + category;
    }

    static String dayOf(long epochMillis) {
        return new SimpleDateFormat(DAY_PATTERN, Locale.US).format(new Date(epochMillis));
    }

    public static void add(Context context, String category, long bytes) {
        if (context == null || category == null || bytes <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        SharedPreferences store = store(context);
        String key = key(category, dayOf(now));
        store.edit().putLong(key, store.getLong(key, 0L) + bytes).apply();
        prune(store, now);
    }

    public static long today(Context context, String category) {
        return store(context).getLong(key(category, dayOf(System.currentTimeMillis())), 0L);
    }

    public static long totalToday(Context context) {
        long total = 0;
        for (String category : CATEGORIES) {
            total += today(context, category);
        }
        return total;
    }

    /** A short size the screen can put beside a reason, in the unit that fits. */
    public static String formatBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double value = bytes / 1024.0;
        String[] units = {"KB", "MB", "GB"};
        int unit = 0;
        while (value >= 1024.0 && unit < units.length - 1) {
            value /= 1024.0;
            unit++;
        }
        return String.format(Locale.US, value >= 100.0 ? "%.0f %s" : "%.1f %s",
                value, units[unit]);
    }

    /** Days older than the window go, so a year of driving cannot grow this without limit. */
    private static void prune(SharedPreferences store, long now) {
        String cutoff = dayOf(now - KEEP_DAYS * DAY_MS);
        SharedPreferences.Editor editor = null;
        for (Map.Entry<String, ?> entry : store.getAll().entrySet()) {
            int separator = entry.getKey().indexOf(':');
            if (separator <= 0 || entry.getKey().substring(0, separator).compareTo(cutoff) >= 0) {
                continue;
            }
            if (editor == null) {
                editor = store.edit();
            }
            editor.remove(entry.getKey());
        }
        if (editor != null) {
            editor.apply();
        }
    }

    private static SharedPreferences store(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
