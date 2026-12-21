package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The optional automatic cache size limit. Off by default, which keeps the storage behaviour
 * every existing install had; when switched on, the oldest renewable cache files are removed
 * whenever the caches pass the chosen size.
 */
public final class StoragePrefs {
    private static final String PREFS = "azauto_storage_v1";
    private static final String KEY_LIMIT = "cache_limit_mb";

    /** Off, then a few round sizes in megabytes. */
    public static final int[] LIMIT_CHOICES_MB = {0, 50, 100, 200, 500};

    private StoragePrefs() {
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int sanitizeLimit(int megabytes) {
        for (int choice : LIMIT_CHOICES_MB) {
            if (choice == megabytes) {
                return choice;
            }
        }
        return 0;
    }

    /** The chosen limit in megabytes; zero means no automatic trimming. */
    public static int limitMb(Context context) {
        return sanitizeLimit(preferences(context).getInt(KEY_LIMIT, 0));
    }

    public static void setLimitMb(Context context, int megabytes) {
        int clean = sanitizeLimit(megabytes);
        if (clean == 0) {
            preferences(context).edit().remove(KEY_LIMIT).apply();
        } else {
            preferences(context).edit().putInt(KEY_LIMIT, clean).apply();
        }
    }

    /** Applies the chosen limit off the main thread; a no-op while the limit is off. */
    public static void trimInBackground(Context context) {
        final int megabytes = limitMb(context);
        if (megabytes <= 0) {
            return;
        }
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            try {
                StorageAudit.Bucket[] buckets = StorageAudit.buckets(
                        app.getFilesDir(), app.getCacheDir(), app.getExternalFilesDir(null));
                StorageAudit.enforceLimit(buckets, StorageAudit.limitBytes(megabytes));
            } catch (Exception ignored) {
            }
        }, "cache-limit");
        thread.setDaemon(true);
        thread.start();
    }
}
