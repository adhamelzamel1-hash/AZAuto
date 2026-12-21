package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Shelves a viewer builds themselves, holding any mix of live channels, movies, episodes,
 * downloads and YouTube videos side by side.
 *
 * A shelf stores identities only. Emptying one, or deleting it, leaves the favourite, the
 * download and the provider entry exactly where they were; only the list goes away.
 */
public final class MediaCollections {
    public static final int MAX_GROUPS = 40;
    public static final int MAX_KEYS = 500;

    public static final class Group {
        public final String id;
        public final String name;
        public final List<String> keys;

        Group(String id, String name, List<String> keys) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            List<String> copy = new ArrayList<>();
            if (keys != null) {
                for (String key : keys) {
                    if (key != null && !key.isEmpty() && !copy.contains(key)
                            && copy.size() < MAX_KEYS) {
                        copy.add(key);
                    }
                }
            }
            this.keys = Collections.unmodifiableList(copy);
        }
    }

    private MediaCollections() {
    }

    public static String newId() {
        return "c" + UUID.randomUUID().toString().replace("-", "");
    }

    public static List<Group> decode(String value) {
        List<Group> groups = new ArrayList<>();
        if (value == null || value.trim().isEmpty()) {
            return groups;
        }
        try {
            JSONArray array = new JSONArray(value);
            for (int i = 0; i < array.length() && groups.size() < MAX_GROUPS; i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) {
                    continue;
                }
                String id = object.optString("id", "");
                String name = object.optString("name", "").trim();
                if (id.isEmpty() || name.isEmpty() || indexOf(groups, id) >= 0) {
                    continue;
                }
                List<String> keys = new ArrayList<>();
                JSONArray held = object.optJSONArray("keys");
                if (held != null) {
                    for (int k = 0; k < held.length(); k++) {
                        keys.add(held.optString(k, ""));
                    }
                }
                groups.add(new Group(id, name, keys));
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        return groups;
    }

    public static String encode(List<Group> groups) {
        JSONArray array = new JSONArray();
        if (groups == null) {
            return array.toString();
        }
        for (Group group : groups) {
            if (group == null || group.id.isEmpty() || group.name.isEmpty()) {
                continue;
            }
            try {
                array.put(new JSONObject()
                        .put("id", group.id)
                        .put("name", group.name)
                        .put("keys", new JSONArray(group.keys)));
            } catch (Exception ignored) {
                // A shelf that cannot be written is skipped rather than losing the rest.
            }
        }
        return array.toString();
    }

    public static int indexOf(List<Group> groups, String id) {
        if (groups == null || id == null) {
            return -1;
        }
        for (int i = 0; i < groups.size(); i++) {
            Group group = groups.get(i);
            if (group != null && id.equals(group.id)) {
                return i;
            }
        }
        return -1;
    }

    public static Group find(List<Group> groups, String id) {
        int index = indexOf(groups, id);
        return index < 0 ? null : groups.get(index);
    }

    /** A name used twice is one shelf, not two, so the second request is ignored. */
    public static List<Group> create(List<Group> groups, String id, String name) {
        List<Group> out = copy(groups);
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty() || id == null || id.isEmpty() || indexOf(out, id) >= 0
                || findByName(out, trimmed) != null || out.size() >= MAX_GROUPS) {
            return out;
        }
        out.add(new Group(id, trimmed, null));
        return out;
    }

    public static List<Group> rename(List<Group> groups, String id, String name) {
        List<Group> out = copy(groups);
        String trimmed = name == null ? "" : name.trim();
        int index = indexOf(out, id);
        Group taken = findByName(out, trimmed);
        if (index < 0 || trimmed.isEmpty() || (taken != null && !taken.id.equals(id))) {
            return out;
        }
        Group existing = out.get(index);
        out.set(index, new Group(existing.id, trimmed, existing.keys));
        return out;
    }

    /** Deletes the list only. Nothing the list points at is touched. */
    public static List<Group> delete(List<Group> groups, String id) {
        List<Group> out = copy(groups);
        int index = indexOf(out, id);
        if (index >= 0) {
            out.remove(index);
        }
        return out;
    }

    public static List<Group> addKey(List<Group> groups, String groupId, String key) {
        List<Group> out = copy(groups);
        int index = indexOf(out, groupId);
        if (index < 0 || key == null || key.isEmpty()) {
            return out;
        }
        Group existing = out.get(index);
        if (existing.keys.contains(key) || existing.keys.size() >= MAX_KEYS) {
            return out;
        }
        List<String> keys = new ArrayList<>(existing.keys);
        keys.add(key);
        out.set(index, new Group(existing.id, existing.name, keys));
        return out;
    }

    public static List<Group> removeKey(List<Group> groups, String groupId, String key) {
        List<Group> out = copy(groups);
        int index = indexOf(out, groupId);
        if (index < 0 || key == null) {
            return out;
        }
        Group existing = out.get(index);
        if (!existing.keys.contains(key)) {
            return out;
        }
        List<String> keys = new ArrayList<>(existing.keys);
        keys.remove(key);
        out.set(index, new Group(existing.id, existing.name, keys));
        return out;
    }

    /** The same item in another shelf, without leaving the first one behind unless it was there. */
    public static List<Group> moveKey(List<Group> groups, String fromId, String toId, String key) {
        List<Group> out = copy(groups);
        if (fromId == null || toId == null || fromId.equals(toId) || key == null || key.isEmpty()
                || indexOf(out, fromId) < 0 || indexOf(out, toId) < 0) {
            return out;
        }
        return addKey(removeKey(out, fromId, key), toId, key);
    }

    public static List<String> keysOf(List<Group> groups, String id) {
        Group group = find(groups, id);
        return group == null ? new ArrayList<>() : group.keys;
    }

    /** Every shelf an item belongs to, which is what a "in 3 shelves" label needs. */
    public static List<Group> containing(List<Group> groups, String key) {
        List<Group> out = new ArrayList<>();
        if (groups == null || key == null || key.isEmpty()) {
            return out;
        }
        for (Group group : groups) {
            if (group != null && group.keys.contains(key)) {
                out.add(group);
            }
        }
        return out;
    }

    public static boolean holds(List<Group> groups, String groupId, String key) {
        Group group = find(groups, groupId);
        return group != null && key != null && group.keys.contains(key);
    }

    /** Drops an identity that stopped existing from every shelf, leaving the shelves standing. */
    public static List<Group> forget(List<Group> groups, String key) {
        List<Group> out = copy(groups);
        if (key == null || key.isEmpty()) {
            return out;
        }
        for (int i = 0; i < out.size(); i++) {
            Group existing = out.get(i);
            if (existing.keys.contains(key)) {
                List<String> keys = new ArrayList<>(existing.keys);
                keys.remove(key);
                out.set(i, new Group(existing.id, existing.name, keys));
            }
        }
        return out;
    }

    private static Group findByName(List<Group> groups, String name) {
        for (Group group : groups) {
            if (group != null && group.name.equalsIgnoreCase(name)) {
                return group;
            }
        }
        return null;
    }

    private static List<Group> copy(List<Group> groups) {
        return groups == null ? new ArrayList<>() : new ArrayList<>(groups);
    }
}
