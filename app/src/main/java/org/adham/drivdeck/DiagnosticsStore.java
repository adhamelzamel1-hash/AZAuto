package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What the diagnostic screen knows beyond the live values: when the car service was last bound and
 * for how long, the Android Auto app version when the phone shows it, and the sanitized error lines
 * of the run log. Only timestamps and the run log are kept; nothing here can hold credentials.
 */
public final class DiagnosticsStore {
    private static final String PREFS = "azauto_diagnostics_v1";
    private static final String KEY_LAST_CONNECTED = "last_connected_at";
    private static final String KEY_CONNECTED_SINCE = "connected_since";
    private static final String KEY_LAST_DURATION = "last_connection_duration";
    private static final String AA_PACKAGE = "com.google.android.projection.gearhead";

    private DiagnosticsStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The car service was bound: remember when, unless a session is already being timed. */
    public static synchronized void noteBound(Context context) {
        SharedPreferences preferences = prefs(context);
        if (preferences.getLong(KEY_CONNECTED_SINCE, 0) > 0) {
            return;
        }
        long now = System.currentTimeMillis();
        preferences.edit()
                .putLong(KEY_CONNECTED_SINCE, now)
                .putLong(KEY_LAST_CONNECTED, now)
                .apply();
    }

    /** The car service let go: keep how long the session lasted and stop the clock. */
    public static synchronized void noteUnbound(Context context) {
        SharedPreferences preferences = prefs(context);
        long since = preferences.getLong(KEY_CONNECTED_SINCE, 0);
        if (since <= 0) {
            return;
        }
        long duration = Math.max(0, System.currentTimeMillis() - since);
        preferences.edit()
                .remove(KEY_CONNECTED_SINCE)
                .putLong(KEY_LAST_DURATION, duration)
                .apply();
    }

    public static long lastConnectedAt(Context context) {
        return prefs(context).getLong(KEY_LAST_CONNECTED, 0);
    }

    /** Milliseconds connected for the live session, or of the last finished one; -1 when unknown. */
    public static long connectionDurationMs(Context context) {
        SharedPreferences preferences = prefs(context);
        long since = preferences.getLong(KEY_CONNECTED_SINCE, 0);
        if (since > 0) {
            return Math.max(0, System.currentTimeMillis() - since);
        }
        return preferences.contains(KEY_LAST_DURATION)
                ? preferences.getLong(KEY_LAST_DURATION, -1) : -1;
    }

    /** The Android Auto app's version name, or null when the phone does not expose it. */
    public static String androidAutoVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(AA_PACKAGE, 0);
            return info.versionName;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** Recent error-looking lines from the run log, already sanitized. */
    public static List<String> recentErrors(Context context) {
        File file = CarDiagnostics.logFile(context);
        List<String> lines = new ArrayList<>();
        if (file == null || !file.exists()) {
            return lines;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        return DiagnosticsReport.recentErrors(lines);
    }

    /** Forgets connection history and the run log; settings, providers and downloads stay. */
    public static void clearHistory(Context context) {
        prefs(context).edit().clear().apply();
        CarDiagnostics.clear(context);
    }
}
