package org.adham.drivdeck;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

import java.io.File;

final class ShizukuInstallTracker {
    static final long TIMEOUT_MS = 30L * 60L * 1000L;
    private static final String PREFS = "shizuku_install";

    enum Status {
        NONE, WAITING, FINISHED, EXPIRED
    }

    static final class Pending {
        final Status status;
        final boolean repair;
        final int oldVersionCode;

        Pending(Status status, boolean repair, int oldVersionCode) {
            this.status = status;
            this.repair = repair;
            this.oldVersionCode = oldVersionCode;
        }
    }

    static void record(Context context, boolean repair, int oldVersionCode,
                       long oldUpdateTime, Uri uri) {
        prefs(context).edit()
                .putLong("started", System.currentTimeMillis())
                .putLong("update_time", oldUpdateTime)
                .putInt("version", oldVersionCode)
                .putBoolean("repair", repair)
                .putString("uri", uri == null ? null : uri.toString())
                .commit();
    }

    static Pending poll(Context context) {
        SharedPreferences prefs = prefs(context);
        long started = prefs.getLong("started", 0);
        if (started == 0) {
            return new Pending(Status.NONE, false, 0);
        }
        boolean repair = prefs.getBoolean("repair", false);
        int oldVersion = prefs.getInt("version", 0);
        long oldUpdateTime = prefs.getLong("update_time", 0);
        if (System.currentTimeMillis() - started > TIMEOUT_MS) {
            clear(context);
            return new Pending(Status.EXPIRED, repair, oldVersion);
        }
        try {
            PackageInfo current = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            if (current.getLongVersionCode() != oldVersion
                    || (current.lastUpdateTime > 0
                    && current.lastUpdateTime != oldUpdateTime)) {
                clear(context);
                return new Pending(Status.FINISHED, repair, oldVersion);
            }
        } catch (PackageManager.NameNotFoundException missing) {
            clear(context);
            return new Pending(Status.EXPIRED, repair, oldVersion);
        }
        return new Pending(Status.WAITING, repair, oldVersion);
    }

    static void clear(Context context) {
        SharedPreferences prefs = prefs(context);
        String uri = prefs.getString("uri", null);
        boolean repair = prefs.getBoolean("repair", false);
        prefs.edit().clear().apply();
        if (uri != null) {
            try {
                context.revokeUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (RuntimeException ignored) {
            }
        }
        if (repair) {
            File directory = AzApkProvider.directory(context, true);
            File[] files = directory.listFiles();
            if (files != null) {
                for (File file : files) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private ShizukuInstallTracker() {
    }
}
