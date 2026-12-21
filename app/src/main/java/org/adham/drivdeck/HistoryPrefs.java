package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Where the viewer's own library rules live, and nowhere else. Every key is absent until it is set,
 * so an install that never opened these switches keeps the behaviour it has always had.
 */
public final class HistoryPrefs {
    public static final String PREFS = "history_prefs_v1";
    private static final String ROWS = "history_rows";
    private static final String IGNORE_SECONDS = "ignore_shorter_than_s";
    private static final String DONE_PERCENT = "completion_percent";
    private static final String DROP_DONE = "drop_completed";
    private static final String NEXT_EPISODE = "next_episode";

    private HistoryPrefs() {
    }

    public static HistoryPolicy policy(Context context) {
        SharedPreferences preferences = preferences(context);
        return HistoryPolicy.of(preferences.getInt(ROWS, HistoryPolicy.DEFAULT_MAX_ENTRIES),
                preferences.getInt(IGNORE_SECONDS, 0) * 1_000L,
                preferences.getInt(DONE_PERCENT, 92) / 100f,
                preferences.getBoolean(DROP_DONE, false),
                preferences.getBoolean(NEXT_EPISODE, true));
    }

    public static void setMaxEntries(Context context, int rows) {
        preferences(context).edit().putInt(ROWS, rows).apply();
    }

    /** Seconds of playback a session must reach before it is remembered; zero keeps all of them. */
    public static int ignoreSeconds(Context context) {
        return preferences(context).getInt(IGNORE_SECONDS, 0);
    }

    public static void setIgnoreSeconds(Context context, int seconds) {
        preferences(context).edit().putInt(IGNORE_SECONDS, Math.max(0, seconds)).apply();
    }

    /** Percent watched that counts as finished. */
    public static int completionPercent(Context context) {
        return preferences(context).getInt(DONE_PERCENT, 92);
    }

    public static void setCompletionPercent(Context context, int percent) {
        preferences(context).edit()
                .putInt(DONE_PERCENT, Math.max(50, Math.min(100, percent))).apply();
    }

    public static boolean dropsCompleted(Context context) {
        return preferences(context).getBoolean(DROP_DONE, false);
    }

    public static void setDropsCompleted(Context context, boolean drops) {
        preferences(context).edit().putBoolean(DROP_DONE, drops).apply();
    }

    /** The car has always queued the episodes of a series, so the switch starts on. */
    public static boolean continuesToNextEpisode(Context context) {
        return preferences(context).getBoolean(NEXT_EPISODE, true);
    }

    public static void setContinuesToNextEpisode(Context context, boolean continues) {
        preferences(context).edit().putBoolean(NEXT_EPISODE, continues).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
