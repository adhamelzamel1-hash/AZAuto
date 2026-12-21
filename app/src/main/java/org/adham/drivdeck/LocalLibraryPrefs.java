package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.media3.common.MediaItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Stores the optional local-library preferences: sort, folder flags, playlists and subtitles. */
final class LocalLibraryPrefs {
    private static final String PREFS = "local_library_v1";
    private static final String KEY_SORT = "sort";
    private static final String KEY_FILTER = "filter";
    private static final String KEY_DUPLICATES = "duplicates_only";
    private static final String KEY_HIDDEN = "hidden_folders";
    private static final String KEY_PINNED = "pinned_folders";
    private static final String KEY_FAVOURITE = "favourite_folders";
    private static final String KEY_PLAYLISTS = "playlists_v1";
    private static final String KEY_SUBTITLE_AUTO = "subtitle_auto";
    private static final String KEY_SUBTITLE_LANGUAGES = "subtitle_languages";
    private static final String KEY_SUBTITLE_ASSOC = "subtitle_assoc";
    private static final String DEFAULT_SUBTITLE_LANGUAGES = "ar, en";

    private static final String INDEX_PREFS = "local_media_index_v1";
    private static final String KEY_INDEX_SIGNATURE = "signature";
    private static final String KEY_INDEX_SAVED_AT = "saved_at";
    private static final String KEY_INDEX_VIDEOS = "videos";
    private static final long MAX_INDEX_AGE_MS = 24L * 60L * 60L * 1000L;
    private static final int MAX_CACHED_VIDEOS = 5000;

    private LocalLibraryPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String sort(Context context) {
        return LocalLibrary.normalizeSort(prefs(context).getString(KEY_SORT, ""));
    }

    static void setSort(Context context, String sort) {
        prefs(context).edit().putString(KEY_SORT, LocalLibrary.normalizeSort(sort)).apply();
    }

    static String filter(Context context) {
        return LocalLibrary.normalizeFilter(prefs(context).getString(KEY_FILTER, ""));
    }

    static void setFilter(Context context, String filter) {
        prefs(context).edit().putString(KEY_FILTER, LocalLibrary.normalizeFilter(filter)).apply();
    }

    static boolean duplicatesOnly(Context context) {
        return prefs(context).getBoolean(KEY_DUPLICATES, false);
    }

    static void setDuplicatesOnly(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_DUPLICATES, value).apply();
    }

    private static Set<String> readSet(Context context, String key) {
        Set<String> stored = prefs(context).getStringSet(key, null);
        return stored == null ? new LinkedHashSet<>() : new LinkedHashSet<>(stored);
    }

    private static void writeSet(Context context, String key, Set<String> values) {
        Set<String> copy = values == null ? new LinkedHashSet<>() : new LinkedHashSet<>(values);
        prefs(context).edit().putStringSet(key, copy).apply();
    }

    static Set<String> hiddenFolders(Context context) {
        return readSet(context, KEY_HIDDEN);
    }

    static void setHiddenFolders(Context context, Set<String> folders) {
        writeSet(context, KEY_HIDDEN, folders);
    }

    static Set<String> pinnedFolders(Context context) {
        return readSet(context, KEY_PINNED);
    }

    static void setPinnedFolders(Context context, Set<String> folders) {
        writeSet(context, KEY_PINNED, folders);
    }

    static Set<String> favouriteFolders(Context context) {
        return readSet(context, KEY_FAVOURITE);
    }

    static void setFavouriteFolders(Context context, Set<String> folders) {
        writeSet(context, KEY_FAVOURITE, folders);
    }

    static List<LocalLibrary.Playlist> playlists(Context context) {
        return LocalLibrary.decodePlaylists(prefs(context).getString(KEY_PLAYLISTS, ""));
    }

    static void savePlaylists(Context context, List<LocalLibrary.Playlist> playlists) {
        prefs(context).edit()
                .putString(KEY_PLAYLISTS, LocalLibrary.encodePlaylists(playlists))
                .apply();
    }

    static boolean subtitleAuto(Context context) {
        return prefs(context).getBoolean(KEY_SUBTITLE_AUTO, false);
    }

    static void setSubtitleAuto(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_SUBTITLE_AUTO, value).apply();
    }

    static List<String> subtitleLanguages(Context context) {
        List<String> parsed = LocalLibrary.parseLanguages(
                prefs(context).getString(KEY_SUBTITLE_LANGUAGES, DEFAULT_SUBTITLE_LANGUAGES));
        return parsed.isEmpty() ? LocalLibrary.parseLanguages(DEFAULT_SUBTITLE_LANGUAGES) : parsed;
    }

    static void setSubtitleLanguages(Context context, String raw) {
        List<String> parsed = LocalLibrary.parseLanguages(raw);
        prefs(context).edit().putString(KEY_SUBTITLE_LANGUAGES,
                parsed.isEmpty() ? "" : LocalLibrary.joinLanguages(parsed)).apply();
    }

    /** Returns the remembered subtitle uri for a video, {@code "off"}, or null for automatic. */
    static String subtitleAssociation(Context context, String videoId) {
        if (videoId == null) {
            return null;
        }
        try {
            JSONObject map = new JSONObject(prefs(context).getString(KEY_SUBTITLE_ASSOC, "{}"));
            if (!map.has(videoId)) {
                return null;
            }
            String value = map.optString(videoId, "");
            return value.isEmpty() ? null : value;
        } catch (Exception ignored) {
            return null;
        }
    }

    static void setSubtitleAssociation(Context context, String videoId, String value) {
        if (videoId == null) {
            return;
        }
        try {
            JSONObject map = new JSONObject(prefs(context).getString(KEY_SUBTITLE_ASSOC, "{}"));
            if (value == null || value.isEmpty()) {
                map.remove(videoId);
            } else {
                map.put(videoId, value);
            }
            prefs(context).edit().putString(KEY_SUBTITLE_ASSOC, map.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static ArrayList<MediaItem.SubtitleConfiguration> subtitleConfigsFor(Context context,
                                                                         LocalVideo video) {
        ArrayList<MediaItem.SubtitleConfiguration> configs = new ArrayList<>();
        if (video == null || video.subtitles.isEmpty()) {
            return configs;
        }
        String association = subtitleAssociation(context, video.id);
        if (LocalLibrary.SUBTITLE_OFF.equals(association)) {
            return configs;
        }
        List<LocalVideo.Subtitle> chosen = new ArrayList<>();
        LocalVideo.Subtitle remembered = LocalLibrary.subtitleByUri(video.subtitles, association);
        if (remembered != null) {
            chosen.add(remembered);
        } else if (subtitleAuto(context)) {
            chosen.addAll(LocalLibrary.orderedSubtitles(video.subtitles,
                    subtitleLanguages(context), 3));
        }
        for (int i = 0; i < chosen.size(); i++) {
            LocalVideo.Subtitle subtitle = chosen.get(i);
            if (subtitle.uri.isEmpty()) {
                continue;
            }
            try {
                MediaItem.SubtitleConfiguration.Builder builder =
                        new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.uri))
                                .setMimeType(LocalLibrary.subtitleMime(subtitle.name))
                                .setLabel(subtitle.name)
                                .setId("local-sub-" + video.id + "-" + i)
                                .setSelectionFlags(0);
                if (!subtitle.language.isEmpty()) {
                    builder.setLanguage(subtitle.language);
                }
                configs.add(builder.build());
            } catch (Exception ignored) {
            }
        }
        return configs;
    }

    // ---- Cached index so the library is not rescanned on every launch ----

    static void saveIndex(Context context, String signature, List<LocalVideo> videos) {
        if (signature == null || videos == null) {
            return;
        }
        try {
            JSONArray array = new JSONArray();
            int count = Math.min(videos.size(), MAX_CACHED_VIDEOS);
            for (int i = 0; i < count; i++) {
                LocalVideo video = videos.get(i);
                if (video == null) {
                    continue;
                }
                JSONObject row = new JSONObject();
                row.put("id", video.id == null ? "" : video.id);
                row.put("name", video.name == null ? "" : video.name);
                row.put("uri", video.uri == null ? "" : video.uri.toString());
                row.put("duration", video.duration);
                row.put("size", video.size);
                row.put("folder", video.folder);
                row.put("addedAt", video.addedAt);
                if (!video.subtitles.isEmpty()) {
                    JSONArray subtitles = new JSONArray();
                    for (LocalVideo.Subtitle subtitle : video.subtitles) {
                        JSONObject item = new JSONObject();
                        item.put("name", subtitle.name);
                        item.put("uri", subtitle.uri);
                        item.put("language", subtitle.language);
                        subtitles.put(item);
                    }
                    row.put("subtitles", subtitles);
                }
                array.put(row);
            }
            context.getSharedPreferences(INDEX_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_INDEX_SIGNATURE, signature)
                    .putLong(KEY_INDEX_SAVED_AT, System.currentTimeMillis())
                    .putString(KEY_INDEX_VIDEOS, array.toString())
                    .apply();
        } catch (Exception ignored) {
        }
    }

    static List<LocalVideo> loadIndex(Context context, String signature) {
        if (signature == null) {
            return null;
        }
        SharedPreferences prefs = context.getSharedPreferences(INDEX_PREFS, Context.MODE_PRIVATE);
        if (!signature.equals(prefs.getString(KEY_INDEX_SIGNATURE, null))) {
            return null;
        }
        long savedAt = prefs.getLong(KEY_INDEX_SAVED_AT, 0L);
        if (savedAt <= 0L || System.currentTimeMillis() - savedAt > MAX_INDEX_AGE_MS) {
            return null;
        }
        String raw = prefs.getString(KEY_INDEX_VIDEOS, null);
        if (raw == null) {
            return null;
        }
        try {
            JSONArray array = new JSONArray(raw);
            List<LocalVideo> videos = new ArrayList<>(array.length());
            for (int i = 0; i < array.length(); i++) {
                JSONObject row = array.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                String id = row.optString("id", "");
                String uriText = row.optString("uri", "");
                if (id.isEmpty() || uriText.isEmpty()) {
                    continue;
                }
                List<LocalVideo.Subtitle> subtitles = Collections.emptyList();
                JSONArray subArray = row.optJSONArray("subtitles");
                if (subArray != null && subArray.length() > 0) {
                    subtitles = new ArrayList<>();
                    for (int j = 0; j < subArray.length(); j++) {
                        JSONObject item = subArray.optJSONObject(j);
                        if (item == null) {
                            continue;
                        }
                        String subUri = item.optString("uri", "");
                        if (subUri.isEmpty()) {
                            continue;
                        }
                        subtitles.add(new LocalVideo.Subtitle(
                                item.optString("name", ""),
                                subUri,
                                item.optString("language", "")));
                    }
                }
                videos.add(new LocalVideo(
                        id,
                        row.optString("name", id),
                        Uri.parse(uriText),
                        row.optLong("duration", 0L),
                        row.optLong("size", 0L),
                        row.optString("folder", ""),
                        row.optLong("addedAt", 0L),
                        subtitles));
            }
            return videos;
        } catch (Exception ignored) {
            return null;
        }
    }
}
