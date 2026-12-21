package org.adham.drivdeck;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Remembers which audio and subtitle track the viewer picked for a title, by language when the
 * stream names one and by position when it does not. Kept as one small JSON object so a single
 * preference value holds the whole memory and stays easy to cap.
 */
public final class TrackMemory {
    public static final String OFF = "off";
    public static final int MAX_ENTRIES = 300;

    private TrackMemory() {
    }

    /** The lookup key for a track: its language tag when it has one, else its position. */
    public static String keyFor(String language, int indexInType) {
        String tag = PlaybackPrefs.sanitizeLanguage(language);
        return tag.isEmpty() ? "idx:" + indexInType : "lang:" + tag;
    }

    public static String get(String json, String mediaId, boolean audio) {
        if (json == null || json.isEmpty() || mediaId == null || mediaId.isEmpty()) {
            return "";
        }
        try {
            JSONObject entry = new JSONObject(json).optJSONObject(mediaId);
            if (entry == null) {
                return "";
            }
            return entry.optString(audio ? "a" : "t", "");
        } catch (JSONException error) {
            return "";
        }
    }

    public static String put(String json, String mediaId, boolean audio, String key) {
        if (mediaId == null || mediaId.isEmpty()) {
            return json == null ? "" : json;
        }
        JSONObject root;
        try {
            root = json == null || json.isEmpty() ? new JSONObject() : new JSONObject(json);
        } catch (JSONException error) {
            root = new JSONObject();
        }
        try {
            JSONObject entry = root.optJSONObject(mediaId);
            if (entry == null) {
                entry = new JSONObject();
            }
            entry.put(audio ? "a" : "t", key == null ? "" : key);
            root.put(mediaId, entry);
            if (root.length() > MAX_ENTRIES) {
                List<String> stale = new ArrayList<>();
                Iterator<String> keys = root.keys();
                while (keys.hasNext()) {
                    String name = keys.next();
                    if (!name.equals(mediaId) && stale.size() < root.length() - MAX_ENTRIES) {
                        stale.add(name);
                    }
                }
                for (String name : stale) {
                    root.remove(name);
                }
            }
        } catch (JSONException error) {
            return json == null ? "" : json;
        }
        return root.toString();
    }
}
