package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Pure-Java custom favourite groups. A group holds a stable id, a display name and
 * membership keys ("sourceId|mediaId"). Groups never own, move or delete favourites:
 * deleting a group only drops its membership list.
 */
public final class FavouriteGroups {
    public static final String PREFIX = "grp:";

    public static final class Group {
        public final String id;
        public final String name;
        public final List<String> keys;

        public Group(String id, String name, List<String> keys) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            List<String> copy = new ArrayList<>();
            if (keys != null) {
                for (String key : keys) {
                    if (key != null && !key.isEmpty() && !copy.contains(key)) {
                        copy.add(key);
                    }
                }
            }
            this.keys = Collections.unmodifiableList(copy);
        }
    }

    private FavouriteGroups() {
    }

    public static String newId() {
        return "g" + UUID.randomUUID().toString().replace("-", "");
    }

    public static List<Group> decode(String json) {
        List<Group> groups = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) {
            return groups;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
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
                JSONArray keyArray = object.optJSONArray("keys");
                if (keyArray != null) {
                    for (int k = 0; k < keyArray.length(); k++) {
                        keys.add(keyArray.optString(k, ""));
                    }
                }
                groups.add(new Group(id, name, keys));
            }
        } catch (Exception ignored) {
        }
        return groups;
    }

    public static String encode(List<Group> groups) {
        JSONArray array = new JSONArray();
        if (groups != null) {
            for (Group group : groups) {
                if (group == null || group.id.isEmpty() || group.name.isEmpty()) {
                    continue;
                }
                try {
                    JSONObject object = new JSONObject();
                    object.put("id", group.id);
                    object.put("name", group.name);
                    JSONArray keys = new JSONArray();
                    for (String key : group.keys) {
                        keys.put(key);
                    }
                    object.put("keys", keys);
                    array.put(object);
                } catch (Exception ignored) {
                }
            }
        }
        return array.toString();
    }

    public static Group find(List<Group> groups, String id) {
        int index = indexOf(groups, id);
        return index < 0 ? null : groups.get(index);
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

    public static List<Group> create(List<Group> groups, String id, String name) {
        List<Group> out = copy(groups);
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty() || id == null || id.isEmpty() || indexOf(out, id) >= 0) {
            return out;
        }
        out.add(new Group(id, trimmed, null));
        return out;
    }

    public static List<Group> rename(List<Group> groups, String id, String name) {
        List<Group> out = copy(groups);
        String trimmed = name == null ? "" : name.trim();
        int index = indexOf(out, id);
        if (index < 0 || trimmed.isEmpty()) {
            return out;
        }
        Group existing = out.get(index);
        out.set(index, new Group(existing.id, trimmed, existing.keys));
        return out;
    }

    /** Removes the group only; favourites and other groups are untouched. */
    public static List<Group> delete(List<Group> groups, String id) {
        List<Group> out = copy(groups);
        int index = indexOf(out, id);
        if (index >= 0) {
            out.remove(index);
        }
        return out;
    }

    public static List<Group> move(List<Group> groups, String id, int delta) {
        List<Group> out = copy(groups);
        int index = indexOf(out, id);
        if (index < 0 || delta == 0) {
            return out;
        }
        int target = Math.max(0, Math.min(out.size() - 1, index + delta));
        if (target == index) {
            return out;
        }
        Group group = out.remove(index);
        out.add(target, group);
        return out;
    }

    public static List<Group> addKey(List<Group> groups, String groupId, String key) {
        List<Group> out = copy(groups);
        int index = indexOf(out, groupId);
        if (index < 0 || key == null || key.isEmpty()) {
            return out;
        }
        Group existing = out.get(index);
        if (existing.keys.contains(key)) {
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
        if (index < 0 || key == null || key.isEmpty()) {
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

    /** Removes a favourite key from the source group and adds it to the target group. */
    public static List<Group> moveKey(List<Group> groups, String fromId, String toId,
                                      String key) {
        List<Group> out = copy(groups);
        if (fromId == null || toId == null || fromId.equals(toId) || key == null
                || key.isEmpty() || indexOf(out, fromId) < 0 || indexOf(out, toId) < 0) {
            return out;
        }
        return addKey(removeKey(out, fromId, key), toId, key);
    }

    /** Drops a removed favourite's key from every group. */
    public static List<Group> removeKeyEverywhere(List<Group> groups, String key) {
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

    public static List<String> keysOf(List<Group> groups, String id) {
        Group group = find(groups, id);
        return group == null ? new ArrayList<>() : group.keys;
    }

    public static List<Group> groupsContaining(List<Group> groups, String key) {
        List<Group> out = new ArrayList<>();
        if (groups == null || key == null) {
            return out;
        }
        for (Group group : groups) {
            if (group != null && group.keys.contains(key)) {
                out.add(group);
            }
        }
        return out;
    }

    /** Favourites belonging to the given group keys, keeping the original favourites order. */
    public static List<IptvRepository.Favourite> members(
            List<IptvRepository.Favourite> favourites, Collection<String> keys) {
        List<IptvRepository.Favourite> out = new ArrayList<>();
        if (favourites == null || keys == null || keys.isEmpty()) {
            return out;
        }
        for (IptvRepository.Favourite favourite : favourites) {
            if (favourite != null && keys.contains(favourite.key())) {
                out.add(favourite);
            }
        }
        return out;
    }

    private static List<Group> copy(List<Group> groups) {
        return groups == null ? new ArrayList<>() : new ArrayList<>(groups);
    }
}
