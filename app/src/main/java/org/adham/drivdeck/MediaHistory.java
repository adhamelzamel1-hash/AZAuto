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

    public static final class Entry {
        public final String id;
        public final String title;
        public final String subtitle;
        public final String uri;
        public final DeckItem.Kind kind;
        public final float fraction;
        public final long updatedAt;
        public final boolean watched;

        Entry(String id, String title, String subtitle, String uri, DeckItem.Kind kind,
              float fraction, long updatedAt) {
            this(id, title, subtitle, uri, kind, fraction, updatedAt, false);
        }

        Entry(String id, String title, String subtitle, String uri, DeckItem.Kind kind,
              float fraction, long updatedAt, boolean watched) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.uri = uri;
            this.kind = kind;
            this.fraction = fraction;
            this.updatedAt = updatedAt;
            this.watched = watched;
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
                    .put("updatedAt", updatedAt)
                    .put("watched", watched);
        }

        static Entry fromJson(JSONObject json) throws JSONException {
            return new Entry(json.getString("id"), json.getString("title"),
                    json.optString("subtitle", ""), json.getString("uri"),
                    DeckItem.Kind.valueOf(json.getString("kind")),
                    (float) json.optDouble("fraction", 0),
                    json.optLong("updatedAt", 0),
                    json.optBoolean("watched", false));
        }
    }

    private final Context context;
    private final SharedPreferences preferences;
    /** When the current session began, so a two second tap can be recognised as one. */
    private long sessionStartedAt;

    public MediaHistory(Context context) {
        this.context = context.getApplicationContext();
        preferences = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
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
        long now = System.currentTimeMillis();
        sessionStartedAt = now;
        entries.add(0, new Entry(item.id, item.title, item.subtitle, item.uri, item.kind,
                value, now, false));
        save(apply(HistoryPrefs.policy(context), entries));
    }

    public synchronized void updateFraction(String id, float fraction) {
        if (id == null) {
            return;
        }
        float value = clamp(fraction);
        HistoryPolicy policy = HistoryPrefs.policy(context);
        List<Entry> entries = load();
        int index = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id.equals(id)) {
                index = i;
                break;
            }
        }
        if (index < 0) {
            return;
        }
        Entry found = entries.get(index);
        boolean done = policy.isCompleted(value);
        if (!policy.worthRecording(sessionMillis(), value, done)) {
            return;
        }
        // Progress keeps the row where it sits and keeps the moment it was first opened; only
        // starting something again lifts it, which is what the list did before these switches.
        entries.set(index, new Entry(found.id, found.title, found.subtitle, found.uri, found.kind,
                value, found.updatedAt, done));
        save(apply(policy, entries));
    }

    /** Marks a row finished, which drops it from the rows offered to resume. */
    public synchronized void markWatched(String id) {
        setWatched(id, true);
    }

    /** Clears the mark and leaves the position where it was, so the item resumes where it stopped. */
    public synchronized void markUnwatched(String id) {
        setWatched(id, false);
    }

    private synchronized void setWatched(String id, boolean watched) {
        if (id == null) {
            return;
        }
        List<Entry> entries = load();
        boolean changed = false;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (!entry.id.equals(id)) {
                continue;
            }
            // The mark carries the finished state on its own. Overwriting the position here would
            // throw away the place someone stopped at just because they said they were done.
            entries.set(i, new Entry(entry.id, entry.title, entry.subtitle, entry.uri, entry.kind,
                    entry.fraction, System.currentTimeMillis(), watched));
            changed = true;
            break;
        }
        if (changed) {
            save(apply(HistoryPrefs.policy(context), entries));
        }
    }

    /** Finished rows leave when the viewer asked for that, and the tail is cut to the chosen size. */
    private static List<Entry> apply(HistoryPolicy policy, List<Entry> entries) {
        List<Entry> out = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry != null && policy.keeps(entry.watched)) {
                out.add(entry);
            }
        }
        while (out.size() > policy.maxEntries) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    /** A session that began before this process did is treated as long enough to keep. */
    private long sessionMillis() {
        return sessionStartedAt == 0 ? Long.MAX_VALUE
                : System.currentTimeMillis() - sessionStartedAt;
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
