package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-provider channel organisation and quality preferences. Stores channel/category
 * identifiers, custom names and quality choices only; never stream URLs or credentials.
 */
public final class LibraryPrefs {
    public static final String PREFS = "azauto_library_prefs_v1";
    private static final String KEY_SOURCES = "sources";
    private static final String KEY_FALLBACK = "quality_fallback";
    private static final String KEY_FAV_GROUPS = "fav_groups";
    /** Public so a screen showing shelves can refresh the moment the phone edits one. */
    public static final String KEY_COLLECTIONS = "media_collections";
    private static final String KEY_EPG_REMINDERS = "epg_reminders";

    private LibraryPrefs() {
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

    private static synchronized JSONObject source(Context context, String id) {
        if (id == null || id.isEmpty()) {
            return new JSONObject();
        }
        JSONObject data = root(context).optJSONObject(id);
        return data == null ? new JSONObject() : data;
    }

    private static synchronized void store(Context context, String id, JSONObject data) {
        if (id == null || id.isEmpty()) {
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

    public static ChannelOrganizer.Options loadOptions(Context context, String id) {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        JSONObject data = source(context, id);
        if (data.length() == 0) {
            return options;
        }
        options.groupDuplicates = data.optBoolean("groupDuplicates", false);
        options.preferredQuality = data.optString("preferredQuality",
                ChannelOrganizer.PREF_DEFAULT);
        options.hiddenIds = readSet(data, "hidden");
        options.renames = readMap(data, "renames");
        options.pinnedIds = readList(data, "pinned");
        options.customOrder = readList(data, "order");
        options.hiddenCategories = readSet(data, "hiddenCategories");
        options.categoryRenames = readMap(data, "categoryRenames");
        options.categoryOrder = readList(data, "categoryOrder");
        options.channelQuality = readMap(data, "channelQuality");
        return options;
    }

    public static boolean isGroupDuplicates(Context context, String id) {
        return source(context, id).optBoolean("groupDuplicates", false);
    }

    public static String getPreferredQuality(Context context, String id) {
        return source(context, id).optString("preferredQuality",
                ChannelOrganizer.PREF_DEFAULT);
    }

    public static void setGroupDuplicates(Context context, String id, boolean enabled) {
        JSONObject data = source(context, id);
        try {
            if (enabled) {
                data.put("groupDuplicates", true);
            } else {
                data.remove("groupDuplicates");
            }
        } catch (Exception ignored) {
        }
        store(context, id, data);
    }

    public static void setPreferredQuality(Context context, String id, String preference) {
        JSONObject data = source(context, id);
        try {
            if (preference == null || preference.isEmpty()
                    || ChannelOrganizer.PREF_DEFAULT.equals(preference)) {
                data.remove("preferredQuality");
            } else {
                data.put("preferredQuality", preference);
            }
        } catch (Exception ignored) {
        }
        store(context, id, data);
    }

    public static void setChannelHidden(Context context, String id, String channelId,
                                        boolean hidden) {
        mutateSet(context, id, "hidden", channelId, hidden);
    }

    public static void setChannelsHidden(Context context, String id, List<String> channelIds,
                                         boolean hidden) {
        if (id == null || id.isEmpty() || channelIds == null || channelIds.isEmpty()) {
            return;
        }
        JSONObject data = source(context, id);
        Set<String> set = readSet(data, "hidden");
        for (String channelId : channelIds) {
            if (channelId == null || channelId.isEmpty()) {
                continue;
            }
            if (hidden) {
                set.add(channelId);
            } else {
                set.remove(channelId);
            }
        }
        writeList(data, "hidden", new ArrayList<>(set));
        store(context, id, data);
    }

    public static void setCategoryHidden(Context context, String id, String categoryId,
                                         boolean hidden) {
        mutateSet(context, id, "hiddenCategories", categoryId, hidden);
    }

    public static void setCategoriesHidden(Context context, String id, List<String> categoryIds,
                                           boolean hidden) {
        if (id == null || id.isEmpty() || categoryIds == null || categoryIds.isEmpty()) {
            return;
        }
        JSONObject data = source(context, id);
        Set<String> set = readSet(data, "hiddenCategories");
        for (String categoryId : categoryIds) {
            if (categoryId == null || categoryId.isEmpty()) {
                continue;
            }
            if (hidden) {
                set.add(categoryId);
            } else {
                set.remove(categoryId);
            }
        }
        writeList(data, "hiddenCategories", new ArrayList<>(set));
        store(context, id, data);
    }

    public static void setChannelRename(Context context, String id, String channelId,
                                        String name) {
        mutateMap(context, id, "renames", channelId, name);
    }

    public static void setCategoryRename(Context context, String id, String categoryId,
                                         String name) {
        mutateMap(context, id, "categoryRenames", categoryId, name);
    }

    public static void setChannelQuality(Context context, String id, String groupKey,
                                         String preference) {
        mutateMap(context, id, "channelQuality", groupKey, preference);
    }

    public static boolean isPinned(Context context, String id, String channelId) {
        return readList(source(context, id), "pinned").contains(channelId);
    }

    public static void setPinned(Context context, String id, String channelId, boolean pinned) {
        if (channelId == null || channelId.isEmpty()) {
            return;
        }
        JSONObject data = source(context, id);
        List<String> list = readList(data, "pinned");
        list.remove(channelId);
        if (pinned) {
            list.add(channelId);
        }
        writeList(data, "pinned", list);
        store(context, id, data);
    }

    public static void setPinned(Context context, String id, List<String> channelIds,
                                 boolean pinned) {
        if (id == null || id.isEmpty() || channelIds == null || channelIds.isEmpty()) {
            return;
        }
        JSONObject data = source(context, id);
        List<String> list = readList(data, "pinned");
        for (String channelId : channelIds) {
            if (channelId == null || channelId.isEmpty()) {
                continue;
            }
            list.remove(channelId);
            if (pinned) {
                list.add(channelId);
            }
        }
        writeList(data, "pinned", list);
        store(context, id, data);
    }

    public static void setOrder(Context context, String id, List<String> channelIds) {
        JSONObject data = source(context, id);
        writeList(data, "order", channelIds == null ? new ArrayList<>() : channelIds);
        store(context, id, data);
    }

    public static void setCategoryOrder(Context context, String id, List<String> categoryIds) {
        JSONObject data = source(context, id);
        writeList(data, "categoryOrder", categoryIds == null ? new ArrayList<>() : categoryIds);
        store(context, id, data);
    }

    /** Restores original names, visibility, pins, ordering and per-channel quality choices. */
    public static void resetChannelChanges(Context context, String id) {
        JSONObject data = source(context, id);
        data.remove("hidden");
        data.remove("renames");
        data.remove("pinned");
        data.remove("order");
        data.remove("hiddenCategories");
        data.remove("categoryRenames");
        data.remove("categoryOrder");
        data.remove("channelQuality");
        store(context, id, data);
    }

    public static void clearSource(Context context, String id) {
        JSONObject all = root(context);
        all.remove(id);
        prefs(context).edit().putString(KEY_SOURCES, all.toString()).apply();
    }

    /** Providers that have any stored organisation or visibility choice. */
    public static List<String> sourceIds(Context context) {
        List<String> ids = new ArrayList<>();
        Iterator<String> keys = root(context).keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (key != null && !key.isEmpty()) {
                ids.add(key);
            }
        }
        return ids;
    }

    /** Replaces only the hidden-channel and hidden-category lists of one provider. */
    public static synchronized void replaceHidden(Context context, String id,
                                                 List<String> channelIds,
                                                 List<String> categoryIds) {
        if (id == null || id.isEmpty()) {
            return;
        }
        JSONObject data = source(context, id);
        writeList(data, "hidden", channelIds);
        writeList(data, "hiddenCategories", categoryIds);
        if (data.length() == 0) {
            JSONObject all = root(context);
            all.remove(id);
            prefs(context).edit().putString(KEY_SOURCES, all.toString()).apply();
            return;
        }
        store(context, id, data);
    }

    /**
     * All organisation rows for backup export. The caller filters to the organisation keys; the
     * raw file also holds EPG settings, which backups leave alone.
     */
    public static synchronized JSONObject exportSources(Context context) {
        return root(context);
    }

    /**
     * Writes the given organisation rows while keeping every EPG entry that shares this file.
     * A provider listed in neither the current data nor the replacement keeps only its EPG entry.
     */
    public static synchronized void replaceSources(Context context, JSONObject sources) {
        JSONObject current = root(context);
        Set<String> ids = new java.util.LinkedHashSet<>(sourceIds(context));
        if (sources != null) {
            Iterator<String> keys = sources.keys();
            while (keys.hasNext()) {
                String id = keys.next();
                if (id != null && !id.isEmpty()) {
                    ids.add(id);
                }
            }
        }
        JSONObject next = new JSONObject();
        for (String id : ids) {
            JSONObject kept = new JSONObject();
            JSONObject existing = current.optJSONObject(id);
            if (existing != null) {
                Iterator<String> keys = existing.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    if (!BackupFormat.SOURCE_KEYS.contains(key)) {
                        try {
                            kept.put(key, existing.get(key));
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            JSONObject incoming = sources == null ? null : sources.optJSONObject(id);
            if (incoming != null) {
                Iterator<String> keys = incoming.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    if (BackupFormat.SOURCE_KEYS.contains(key)) {
                        try {
                            kept.put(key, incoming.get(key));
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            if (kept.length() > 0) {
                try {
                    next.put(id, kept);
                } catch (Exception ignored) {
                }
            }
        }
        prefs(context).edit().putString(KEY_SOURCES, next.toString()).apply();
    }

    public static boolean isFallbackEnabled(Context context) {
        return prefs(context).getBoolean(KEY_FALLBACK, false);
    }

    public static void setFallbackEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_FALLBACK, enabled).apply();
    }

    /** Custom favourite group names and membership keys only; never stream URLs. */
    public static List<FavouriteGroups.Group> loadFavouriteGroups(Context context) {
        return FavouriteGroups.decode(prefs(context).getString(KEY_FAV_GROUPS, "[]"));
    }

    public static void saveFavouriteGroups(Context context, List<FavouriteGroups.Group> groups) {
        prefs(context).edit().putString(KEY_FAV_GROUPS, FavouriteGroups.encode(groups)).apply();
    }

    public static List<String> favouriteGroupKeys(Context context, String groupId) {
        return FavouriteGroups.keysOf(loadFavouriteGroups(context), groupId);
    }

    /** Viewer-built shelves: names and media identities only, never stream URLs. */
    public static List<MediaCollections.Group> loadCollections(Context context) {
        return MediaCollections.decode(prefs(context).getString(KEY_COLLECTIONS, "[]"));
    }

    public static void saveCollections(Context context, List<MediaCollections.Group> groups) {
        prefs(context).edit().putString(KEY_COLLECTIONS, MediaCollections.encode(groups)).apply();
    }

    /** Manual EPG time offset in minutes for a provider; 0 means no correction. */
    public static int getEpgOffsetMinutes(Context context, String id) {
        return source(context, id).optInt("epgOffset", 0);
    }

    public static void setEpgOffsetMinutes(Context context, String id, int minutes) {
        JSONObject data = source(context, id);
        try {
            if (minutes == 0) {
                data.remove("epgOffset");
            } else {
                data.put("epgOffset", Math.max(-780, Math.min(780, minutes)));
            }
        } catch (Exception ignored) {
        }
        store(context, id, data);
    }

    public static boolean isEpgAutoRefresh(Context context, String id) {
        return source(context, id).optBoolean("epgAutoRefresh", false);
    }

    public static void setEpgAutoRefresh(Context context, String id, boolean enabled) {
        JSONObject data = source(context, id);
        try {
            if (enabled) {
                data.put("epgAutoRefresh", true);
            } else {
                data.remove("epgAutoRefresh");
            }
        } catch (Exception ignored) {
        }
        store(context, id, data);
    }

    /** Manual channel id to EPG channel id mapping; identifiers only. */
    public static Map<String, String> loadEpgMappings(Context context, String id) {
        return readMap(source(context, id), "epgMap");
    }

    public static void setEpgMapping(Context context, String id, String channelId, String epgId) {
        mutateMap(context, id, "epgMap", channelId, epgId);
    }

    /** Programme reminder; stores names and times only, never stream URLs. */
    public static final class EpgReminder {
        public final String sourceId;
        public final String channelId;
        public final String channelName;
        public final String title;
        public final long startMillis;
        public final long endMillis;

        public EpgReminder(String sourceId, String channelId, String channelName, String title,
                           long startMillis, long endMillis) {
            this.sourceId = sourceId == null ? "" : sourceId;
            this.channelId = channelId == null ? "" : channelId;
            this.channelName = channelName == null ? "" : channelName;
            this.title = title == null ? "" : title;
            this.startMillis = startMillis;
            this.endMillis = endMillis;
        }

        public String key() {
            return sourceId + "|" + channelId + "|" + startMillis;
        }
    }

    public static List<EpgReminder> loadEpgReminders(Context context) {
        List<EpgReminder> reminders = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(KEY_EPG_REMINDERS, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                EpgReminder reminder = new EpgReminder(item.optString("sourceId", ""),
                        item.optString("channelId", ""), item.optString("channelName", ""),
                        item.optString("title", ""), item.optLong("start", 0),
                        item.optLong("end", 0));
                if (!reminder.title.isEmpty() && reminder.startMillis > 0) {
                    reminders.add(reminder);
                }
            }
        } catch (Exception ignored) {
        }
        return reminders;
    }

    public static void saveEpgReminders(Context context, List<EpgReminder> reminders) {
        JSONArray array = new JSONArray();
        if (reminders != null) {
            for (EpgReminder reminder : reminders) {
                if (reminder == null) {
                    continue;
                }
                try {
                    array.put(new JSONObject()
                            .put("sourceId", reminder.sourceId)
                            .put("channelId", reminder.channelId)
                            .put("channelName", reminder.channelName)
                            .put("title", reminder.title)
                            .put("start", reminder.startMillis)
                            .put("end", reminder.endMillis));
                } catch (Exception ignored) {
                }
            }
        }
        prefs(context).edit().putString(KEY_EPG_REMINDERS, array.toString()).apply();
    }

    public static void removeEpgReminder(Context context, String key) {
        List<EpgReminder> reminders = loadEpgReminders(context);
        List<EpgReminder> kept = new ArrayList<>();
        for (EpgReminder reminder : reminders) {
            if (!reminder.key().equals(key)) {
                kept.add(reminder);
            }
        }
        saveEpgReminders(context, kept);
    }

    /** Drops reminders of a deleted provider. */
    public static void clearEpgReminders(Context context, String sourceId) {
        List<EpgReminder> kept = new ArrayList<>();
        for (EpgReminder reminder : loadEpgReminders(context)) {
            if (!reminder.sourceId.equals(sourceId)) {
                kept.add(reminder);
            }
        }
        saveEpgReminders(context, kept);
    }

    private static void mutateSet(Context context, String id, String key, String value,
                                  boolean present) {
        if (value == null || value.isEmpty()) {
            return;
        }
        JSONObject data = source(context, id);
        Set<String> set = readSet(data, key);
        if (present) {
            set.add(value);
        } else {
            set.remove(value);
        }
        writeList(data, key, new ArrayList<>(set));
        store(context, id, data);
    }

    private static void mutateMap(Context context, String id, String key, String mapKey,
                                  String value) {
        if (mapKey == null || mapKey.isEmpty()) {
            return;
        }
        JSONObject data = source(context, id);
        Map<String, String> map = readMap(data, key);
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            map.remove(mapKey);
        } else {
            map.put(mapKey, trimmed);
        }
        try {
            JSONObject object = new JSONObject();
            for (Map.Entry<String, String> entry : map.entrySet()) {
                object.put(entry.getKey(), entry.getValue());
            }
            if (object.length() == 0) {
                data.remove(key);
            } else {
                data.put(key, object);
            }
        } catch (Exception ignored) {
        }
        store(context, id, data);
    }

    private static List<String> readList(JSONObject data, String key) {
        List<String> list = new ArrayList<>();
        JSONArray array = data.optJSONArray(key);
        if (array == null) {
            return list;
        }
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i, "");
            if (!value.isEmpty() && !list.contains(value)) {
                list.add(value);
            }
        }
        return list;
    }

    private static void writeList(JSONObject data, String key, List<String> list) {
        try {
            if (list == null || list.isEmpty()) {
                data.remove(key);
                return;
            }
            JSONArray array = new JSONArray();
            for (String value : list) {
                if (value != null && !value.isEmpty()) {
                    array.put(value);
                }
            }
            if (array.length() == 0) {
                data.remove(key);
            } else {
                data.put(key, array);
            }
        } catch (Exception ignored) {
        }
    }

    private static Set<String> readSet(JSONObject data, String key) {
        return new HashSet<>(readList(data, key));
    }

    private static Map<String, String> readMap(JSONObject data, String key) {
        Map<String, String> map = new HashMap<>();
        JSONObject object = data.optJSONObject(key);
        if (object == null) {
            return map;
        }
        Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String name = keys.next();
            String value = object.optString(name, "");
            if (!value.isEmpty()) {
                map.put(name, value);
            }
        }
        return map;
    }
}
