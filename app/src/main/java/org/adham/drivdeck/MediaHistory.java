package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Small capped playback history used by Continue Watching and Recently Played.
 * Entries never contain credentials; rejected entries are dropped silently.
 */
public final class MediaHistory {
    private static final String PREFS = "azauto_history_v1";
    private static final String KEY = "entries";
    private static final int MAX_ENTRIES = 30;

    public static final class Entry {
        public final String id;
        public final String title;
        public final String subtitle;
        public final String uri;
        public final DeckItem.Kind kind;
        public final float fraction;
        public final long updatedAt;

        Entry(String id, String title, String subtitle, String uri, DeckItem.Kind kind,
              float fraction, long updatedAt) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.uri = uri;
            this.kind = kind;
            this.fraction = fraction;
            this.updatedAt = updatedAt;
        }

        public DeckItem toDeckItem() {
            return new DeckItem(id, title, subtitle, uri, kind);
        }

        public JSONObject toJson() throws JSONException {
            return new JSONObject()
                    .put("id", id)
                    .put("title", title)
                    .put("subtitle", subtitle)
                    .put("uri", uri)
                    .put("kind", kind.name())
                    .put("fraction", fraction)
                    .put("updatedAt", updatedAt);
        }

        static Entry fromJson(JSONObject json) throws JSONException {
            return new Entry(json.getString("id"), json.getString("title"),
                    json.optString("subtitle", ""), json.getString("uri"),
                    DeckItem.Kind.valueOf(json.getString("kind")),
                    (float) json.optDouble("fraction", 0),
                    json.optLong("updatedAt", 0));
        }
    }

    private final SharedPreferences preferences;

    public MediaHistory(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized List<Entry> load() {
        List<Entry> entries = new ArrayList<>();
        String value = preferences.getString(KEY, null);
        if (value == null) {
            return entries;
        }
        try {
            JSONArray array = new JSONArray(value);
            for (int i = 0; i < array.length(); i++) {
                try {
                    entries.add(Entry.fromJson(array.getJSONObject(i)));
                } catch (Exception ignored) {
                    // Skip malformed rows instead of failing the whole history.
                }
            }
        } catch (JSONException ignored) {
            return new ArrayList<>();
        }
        return entries;
    }

    public synchronized void record(DeckItem item, float fraction) {
        if (item == null || item.kind == DeckItem.Kind.DEMO || item.uri == null) {
            return;
        }
        List<Entry> entries = load();
        float value = clamp(fraction);
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).id.equals(item.id)) {
                if (value <= 0f) {
                    value = entries.get(i).fraction;
                }
                entries.remove(i);
            }
        }
        entries.add(0, new Entry(item.id, item.title, item.subtitle, item.uri, item.kind,
                value, System.currentTimeMillis()));
        while (entries.size() > MAX_ENTRIES) {
            entries.remove(entries.size() - 1);
        }
        save(entries);
    }

    public synchronized void updateFraction(String id, float fraction) {
        if (id == null) {
            return;
        }
        List<Entry> entries = load();
        boolean changed = false;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.id.equals(id)) {
                entries.set(i, new Entry(entry.id, entry.title, entry.subtitle, entry.uri,
                        entry.kind, clamp(fraction), entry.updatedAt));
                changed = true;
                break;
            }
        }
        if (changed) {
            save(entries);
        }
    }

    public synchronized float fractionFor(String id) {
        if (id == null) {
            return 0f;
        }
        for (Entry entry : load()) {
            if (entry.id.equals(id)) {
                return entry.fraction;
            }
        }
        return 0f;
    }

    public synchronized void remove(String id) {
        List<Entry> entries = load();
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).id.equals(id)) {
                entries.remove(i);
            }
        }
        save(entries);
    }

    public synchronized void clear() {
        preferences.edit().remove(KEY).apply();
    }

    private void save(List<Entry> entries) {
        JSONArray array = new JSONArray();
        for (Entry entry : entries) {
            try {
                array.put(entry.toJson());
            } catch (JSONException ignored) {
                // Entry cannot be serialized; skip it.
            }
        }
        preferences.edit().putString(KEY, array.toString()).apply();
    }

    private static float clamp(float fraction) {
        if (Float.isNaN(fraction)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, fraction));
    }
}
