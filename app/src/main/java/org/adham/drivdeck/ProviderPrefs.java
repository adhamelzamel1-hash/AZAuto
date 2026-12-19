package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/** Per-provider preferences and cached account details. Never stores credentials. */
public final class ProviderPrefs {
    private static final String PREFS = "azauto_provider_prefs_v1";
    private static final String KEY_ACTIVE = "active_source";
    private static final String KEY_SOURCES = "sources";

    private ProviderPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static synchronized JSONObject root(Context context) {
        try {
            return new JSONObject(prefs(context).getString(KEY_SOURCES, "{}"));
        } catch (Exception ignored) {
            return new JSONObject();
        }
    }

    public static String getActiveSourceId(Context context) {
        return prefs(context).getString(KEY_ACTIVE, "");
    }

    public static void setActiveSourceId(Context context, String id) {
        prefs(context).edit().putString(KEY_ACTIVE, id == null ? "" : id).apply();
    }

    public static synchronized JSONObject getSource(Context context, String id) {
        if (id == null) {
            return new JSONObject();
        }
        return root(context).optJSONObject(id) != null
                ? root(context).optJSONObject(id) : new JSONObject();
    }

    public static synchronized void putSource(Context context, String id, JSONObject data) {
        if (id == null) {
            return;
        }
        JSONObject all = root(context);
        try {
            all.put(id, data == null ? new JSONObject() : data);
        } catch (Exception ignored) {
            return;
        }
        prefs(context).edit().putString(KEY_SOURCES, all.toString()).apply();
    }

    public static synchronized void putValue(Context context, String id, String key,
                                             Object value) {
        if (id == null || key == null) {
            return;
        }
        JSONObject data = getSource(context, id);
        try {
            data.put(key, value);
        } catch (Exception ignored) {
            return;
        }
        putSource(context, id, data);
    }

    public static synchronized void removeSource(Context context, String id) {
        if (id == null) {
            return;
        }
        JSONObject all = root(context);
        all.remove(id);
        prefs(context).edit().putString(KEY_SOURCES, all.toString()).apply();
        if (id.equals(getActiveSourceId(context))) {
            setActiveSourceId(context, "");
        }
    }

    public static int getRefreshHours(Context context, String id) {
        return getSource(context, id).optInt("refreshHours", 0);
    }

    public static boolean hasScheduledWork(Context context) {
        JSONObject all = root(context);
        java.util.Iterator<String> keys = all.keys();
        while (keys.hasNext()) {
            JSONObject item = all.optJSONObject(keys.next());
            if (item == null) {
                continue;
            }
            if (item.optInt("refreshHours", 0) > 0 || item.optBoolean("reminders", false)) {
                return true;
            }
        }
        return false;
    }
}
