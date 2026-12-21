package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/**
 * The last few names typed into the universal search box, newest first. Only what the viewer
 * typed is kept: never a stream URL, a provider address or an account name.
 */
public final class SearchHistory {
    public static final int MAX = 20;
    private static final String PREFS = "azauto_search_v1";
    private static final String KEY = "queries";

    private SearchHistory() {
    }

    public static List<String> decode(String raw) {
        List<String> items = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return items;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length() && items.size() < MAX; i++) {
                String value = array.optString(i, "").trim();
                if (!value.isEmpty() && indexFolded(items, value) < 0) {
                    items.add(value);
                }
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        return items;
    }

    public static String encode(List<String> items) {
        JSONArray array = new JSONArray();
        if (items != null) {
            for (String item : items) {
                if (item != null && !item.trim().isEmpty()) {
                    array.put(item.trim());
                }
            }
        }
        return array.toString();
    }

    /** Puts the query on top, dropping an earlier spelling that folds to the same name. */
    public static List<String> add(List<String> current, String query) {
        List<String> next = new ArrayList<>();
        String trimmed = query == null ? "" : query.trim();
        if (!trimmed.isEmpty()) {
            next.add(trimmed);
        }
        if (current != null) {
            for (String item : current) {
                if (item == null) {
                    continue;
                }
                String value = item.trim();
                if (value.isEmpty() || indexFolded(next, value) >= 0) {
                    continue;
                }
                if (next.size() >= MAX) {
                    break;
                }
                next.add(value);
            }
        }
        return next;
    }

    public static List<String> load(Context context) {
        return decode(prefs(context).getString(KEY, "[]"));
    }

    public static void save(Context context, List<String> items) {
        prefs(context).edit().putString(KEY, encode(items)).apply();
    }

    public static void clear(Context context) {
        prefs(context).edit().remove(KEY).apply();
    }

    private static int indexFolded(List<String> items, String value) {
        String folded = SearchText.fold(value);
        for (int i = 0; i < items.size(); i++) {
            if (SearchText.fold(items.get(i)).equals(folded)) {
                return i;
            }
        }
        return -1;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
