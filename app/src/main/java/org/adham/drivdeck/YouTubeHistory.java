package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class YouTubeHistory {
    private static final String PREFS = "azauto_youtube_history";
    private static final String KEY = "items_v1";
    private static final int MAX_ITEMS = 50;

    private final SharedPreferences preferences;

    public YouTubeHistory(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized List<Item> load() {
        List<Item> items = new ArrayList<>();
        String raw = preferences.getString(KEY, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                items.add(new Item(object.getString("id"), object.getString("title"),
                        object.optLong("playedAt", 0)));
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        return items;
    }

    public synchronized void record(String videoId, String title) {
        if (videoId == null || videoId.isEmpty()) {
            return;
        }
        String safeTitle = title == null || title.isEmpty() ? "YouTube" : title;
        List<Item> items = load();
        if (!items.isEmpty() && items.get(0).id.equals(videoId)
                && items.get(0).title.equals(safeTitle)) {
            return;
        }
        items.removeIf(item -> item.id.equals(videoId));
        items.add(0, new Item(videoId, safeTitle, System.currentTimeMillis()));
        while (items.size() > MAX_ITEMS) {
            items.remove(items.size() - 1);
        }
        JSONArray array = new JSONArray();
        for (Item item : items) {
            try {
                array.put(new JSONObject()
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("playedAt", item.playedAt));
            } catch (Exception ignored) {
            }
        }
        preferences.edit().putString(KEY, array.toString()).apply();
    }

    public static final class Item {
        public final String id;
        public final String title;
        public final long playedAt;

        public Item(String id, String title, long playedAt) {
            this.id = id;
            this.title = title;
            this.playedAt = playedAt;
        }
    }
}
