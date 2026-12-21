package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure local-library rules: sorting, filtering, duplicate detection, subtitle matching and
 * playlists. Kept free of Android types so the behaviour can be unit tested on the JVM.
 */
final class LocalLibrary {
    static final String SORT_DEFAULT = "";
    static final String SORT_NAME = "name";
    static final String SORT_DURATION = "duration";
    static final String SORT_SIZE = "size";
    static final String SORT_ADDED = "added";
    static final String SORT_WATCHED = "watched";
    static final String[] SORTS = {
            SORT_DEFAULT, SORT_NAME, SORT_DURATION, SORT_SIZE, SORT_ADDED, SORT_WATCHED
    };

    static final String FILTER_ALL = "all";
    static final String FILTER_UNWATCHED = "unwatched";
    static final String FILTER_WATCHED = "watched";
    static final String FILTER_RECENT = "recent";
    static final String[] FILTERS = {
            FILTER_ALL, FILTER_UNWATCHED, FILTER_WATCHED, FILTER_RECENT
    };

    static final long RECENT_WINDOW_MS = 30L * 24L * 60L * 60L * 1000L;
    static final String SUBTITLE_OFF = "off";
    static final int MAX_PLAYLISTS = 50;
    static final int MAX_PLAYLIST_ENTRIES = 500;
    static final int MAX_LANGUAGES = 8;

    static final class Watch {
        static final Watch NONE = new Watch(0f, false, 0L);

        final float fraction;
        final boolean watched;
        final long updatedAt;

        Watch(float fraction, boolean watched, long updatedAt) {
            this.fraction = Float.isNaN(fraction) ? 0f : Math.max(0f, Math.min(1f, fraction));
            this.watched = watched;
            this.updatedAt = updatedAt;
        }
    }

    static final class FolderInfo {
        final String key;
        final String label;
        final int count;

        FolderInfo(String key, String label, int count) {
            this.key = key;
            this.label = label;
            this.count = count;
        }
    }

    static final class PlaylistEntry {
        final String videoId;
        final String name;
        final String uri;

        PlaylistEntry(String videoId, String name, String uri) {
            this.videoId = videoId == null ? "" : videoId;
            this.name = name == null ? "" : name;
            this.uri = uri == null ? "" : uri;
        }
    }

    static final class Playlist {
        final String id;
        String name;
        final ArrayList<PlaylistEntry> entries = new ArrayList<>();

        Playlist(String id, String name) {
            this.id = id;
            this.name = name == null ? "" : name;
        }
    }

    private static final String[] SUBTITLE_EXTENSIONS = {
            "srt", "vtt", "ssa", "ass", "sub", "ttml", "dfxp"
    };

    private LocalLibrary() {
    }

    static String normalizeSort(String value) {
        if (value != null) {
            for (String sort : SORTS) {
                if (sort.equals(value)) {
                    return sort;
                }
            }
        }
        return SORT_DEFAULT;
    }

    static String normalizeFilter(String value) {
        if (value != null) {
            for (String filter : FILTERS) {
                if (filter.equals(value)) {
                    return filter;
                }
            }
        }
        return FILTER_ALL;
    }

    static int completionPercent(float fraction) {
        if (Float.isNaN(fraction)) {
            return 0;
        }
        float clamped = Math.max(0f, Math.min(1f, fraction));
        return Math.round(clamped * 100f);
    }

    static String folderKey(LocalVideo video) {
        return video == null || video.folder == null ? "" : video.folder;
    }

    static String folderLabel(String folder) {
        String value = folder == null ? "" : folder.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        int slash = value.lastIndexOf('/');
        return slash >= 0 ? value.substring(slash + 1) : value;
    }

    static List<FolderInfo> folders(List<LocalVideo> videos) {
        if (videos == null) {
            return Collections.emptyList();
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (LocalVideo video : videos) {
            if (video == null) {
                continue;
            }
            String key = folderKey(video);
            Integer current = counts.get(key);
            counts.put(key, current == null ? 1 : current + 1);
        }
        List<FolderInfo> result = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            result.add(new FolderInfo(entry.getKey(), folderLabel(entry.getKey()), entry.getValue()));
        }
        result.sort((a, b) -> {
            int byLabel = a.label.compareToIgnoreCase(b.label);
            return byLabel != 0 ? byLabel : a.key.compareToIgnoreCase(b.key);
        });
        return result;
    }

    static Set<String> duplicateIds(List<LocalVideo> videos) {
        Set<String> duplicates = new HashSet<>();
        if (videos == null) {
            return duplicates;
        }
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (LocalVideo video : videos) {
            if (video == null) {
                continue;
            }
            String key = duplicateKey(video);
            if (key.isEmpty()) {
                continue;
            }
            List<String> ids = groups.get(key);
            if (ids == null) {
                ids = new ArrayList<>();
                groups.put(key, ids);
            }
            ids.add(video.id);
        }
        for (List<String> ids : groups.values()) {
            if (ids.size() > 1) {
                duplicates.addAll(ids);
            }
        }
        return duplicates;
    }

    private static String duplicateKey(LocalVideo video) {
        String name = video.name == null ? "" : video.name.trim().toLowerCase(Locale.ROOT);
        if (name.isEmpty()) {
            return "";
        }
        if (video.size > 0) {
            return name + "|" + video.size + "|" + Math.max(0L, video.duration);
        }
        if (video.duration > 0) {
            return name + "|" + video.duration;
        }
        return name;
    }

    static List<LocalVideo> view(List<LocalVideo> all, String query, String sort, String filter,
                                 Set<String> hiddenFolders, Set<String> pinnedFolders,
                                 Set<String> favouriteFolders, Map<String, Watch> watch,
                                 boolean duplicatesOnly, Set<String> duplicateIds, long nowMs) {
        List<LocalVideo> result = new ArrayList<>();
        if (all == null) {
            return result;
        }
        String normalizedSort = normalizeSort(sort);
        String normalizedFilter = normalizeFilter(filter);
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Set<String> hidden = hiddenFolders == null ? Collections.emptySet() : hiddenFolders;
        Set<String> duplicates = duplicateIds == null ? Collections.emptySet() : duplicateIds;
        Map<String, Watch> states = watch == null ? Collections.emptyMap() : watch;

        for (LocalVideo video : all) {
            if (video == null) {
                continue;
            }
            String key = folderKey(video);
            if (hidden.contains(key)) {
                continue;
            }
            Watch state = states.get(video.id);
            if (state == null) {
                state = Watch.NONE;
            }
            if (normalizedFilter.equals(FILTER_WATCHED) && !state.watched) {
                continue;
            }
            if (normalizedFilter.equals(FILTER_UNWATCHED) && state.watched) {
                continue;
            }
            if (normalizedFilter.equals(FILTER_RECENT)
                    && (video.addedAt <= 0 || nowMs - video.addedAt > RECENT_WINDOW_MS)) {
                continue;
            }
            if (duplicatesOnly && !duplicates.contains(video.id)) {
                continue;
            }
            if (!needle.isEmpty()) {
                String name = video.name == null ? "" : video.name.toLowerCase(Locale.ROOT);
                String folder = key.toLowerCase(Locale.ROOT);
                if (!name.contains(needle) && !folder.contains(needle)) {
                    continue;
                }
            }
            result.add(video);
        }

        final Map<LocalVideo, Integer> originalOrder = new IdentityHashMap<>();
        for (int i = 0; i < result.size(); i++) {
            originalOrder.put(result.get(i), i);
        }
        final Set<String> pinned = pinnedFolders == null ? Collections.emptySet() : pinnedFolders;
        final Set<String> favourites = favouriteFolders == null
                ? Collections.emptySet() : favouriteFolders;
        Collections.sort(result, (a, b) -> {
            int rankA = folderRank(a, pinned, favourites);
            int rankB = folderRank(b, pinned, favourites);
            if (rankA != rankB) {
                return Integer.compare(rankA, rankB);
            }
            int bySort = compareBySort(a, b, normalizedSort, states);
            if (bySort != 0) {
                return bySort;
            }
            int orderA = originalOrder.getOrDefault(a, 0);
            int orderB = originalOrder.getOrDefault(b, 0);
            return Integer.compare(orderA, orderB);
        });
        return result;
    }

    private static int folderRank(LocalVideo video, Set<String> pinned, Set<String> favourites) {
        String key = folderKey(video);
        if (pinned.contains(key)) {
            return 0;
        }
        if (favourites.contains(key)) {
            return 1;
        }
        return 2;
    }

    private static int compareBySort(LocalVideo a, LocalVideo b, String sort,
                                     Map<String, Watch> states) {
        switch (sort) {
            case SORT_NAME:
                return compareNames(a, b);
            case SORT_DURATION: {
                int byValue = Long.compare(b.duration, a.duration);
                return byValue != 0 ? byValue : compareNames(a, b);
            }
            case SORT_SIZE: {
                int byValue = Long.compare(b.size, a.size);
                return byValue != 0 ? byValue : compareNames(a, b);
            }
            case SORT_ADDED: {
                int byValue = Long.compare(b.addedAt, a.addedAt);
                return byValue != 0 ? byValue : compareNames(a, b);
            }
            case SORT_WATCHED: {
                Watch wa = states.get(a.id);
                Watch wb = states.get(b.id);
                long ta = wa == null ? 0L : wa.updatedAt;
                long tb = wb == null ? 0L : wb.updatedAt;
                int byValue = Long.compare(tb, ta);
                return byValue != 0 ? byValue : compareNames(a, b);
            }
            default:
                return 0;
        }
    }

    private static int compareNames(LocalVideo a, LocalVideo b) {
        String na = a.name == null ? "" : a.name;
        String nb = b.name == null ? "" : b.name;
        int byName = na.compareToIgnoreCase(nb);
        return byName != 0 ? byName : na.compareTo(nb);
    }

    static List<LocalVideo> applyVisibility(List<LocalVideo> all, Set<String> hiddenFolders) {
        List<LocalVideo> result = new ArrayList<>();
        if (all == null) {
            return result;
        }
        Set<String> hidden = hiddenFolders == null ? Collections.emptySet() : hiddenFolders;
        for (LocalVideo video : all) {
            if (video != null && !hidden.contains(folderKey(video))) {
                result.add(video);
            }
        }
        return result;
    }

    static boolean isSubtitleFile(String name, String mimeType) {
        if (mimeType != null) {
            String mime = mimeType.toLowerCase(Locale.ROOT);
            if (mime.equals("application/x-subrip") || mime.equals("text/vtt")
                    || mime.equals("text/x-ssa") || mime.equals("application/ttml+xml")
                    || mime.equals("application/ttml+xml+dc") || mime.equals("application/ttml+xml;")
                    || mime.equals("text/x-subrip") || mime.equals("application/ttml")) {
                return true;
            }
        }
        String base = baseName(name);
        if (base.isEmpty() || name == null) {
            return false;
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return false;
        }
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        for (String candidate : SUBTITLE_EXTENSIONS) {
            if (candidate.equals(extension)) {
                return true;
            }
        }
        return false;
    }

    static String subtitleMime(String name) {
        String extension = extensionOf(name);
        switch (extension) {
            case "vtt":
                return "text/vtt";
            case "ass":
            case "ssa":
                return "text/x-ssa";
            case "ttml":
            case "dfxp":
                return "application/ttml+xml";
            case "sub":
                return "text/plain";
            case "srt":
            default:
                return "application/x-subrip";
        }
    }

    private static String extensionOf(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        return dot < 0 || dot == name.length() - 1
                ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static String baseName(String fileName) {
        if (fileName == null) {
            return "";
        }
        int slash = Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\'));
        String name = slash >= 0 ? fileName.substring(slash + 1) : fileName;
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? name : name.substring(0, dot);
    }

    static boolean subtitleBaseMatches(String videoName, String subtitleName) {
        String videoBase = baseName(videoName).toLowerCase(Locale.ROOT);
        if (videoBase.isEmpty()) {
            return false;
        }
        String subBase = baseName(subtitleName).toLowerCase(Locale.ROOT);
        return subBase.equals(videoBase) || subBase.startsWith(videoBase + ".");
    }

    static String subtitleLanguage(String subtitleName, String videoBase) {
        if (subtitleName == null) {
            return "";
        }
        String base = baseName(subtitleName);
        String cleanVideoBase = baseName(videoBase == null ? "" : videoBase);
        if (cleanVideoBase.isEmpty()) {
            return "";
        }
        if (base.length() <= cleanVideoBase.length()
                || !base.regionMatches(true, 0, cleanVideoBase, 0, cleanVideoBase.length())
                || base.charAt(cleanVideoBase.length()) != '.') {
            return "";
        }
        String rest = base.substring(cleanVideoBase.length() + 1);
        for (String token : rest.split("[._\\s]+")) {
            String language = normalizeLanguageToken(token);
            if (!language.isEmpty()) {
                return language;
            }
        }
        return "";
    }

    static String normalizeLanguageToken(String token) {
        if (token == null) {
            return "";
        }
        String lower = token.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        switch (lower) {
            case "arabic":
            case "arabe":
                return "ar";
            case "english":
                return "en";
            case "french":
            case "francais":
            case "français":
                return "fr";
            case "german":
            case "deutsch":
                return "de";
            case "spanish":
            case "espanol":
            case "español":
                return "es";
            case "turkish":
            case "turkce":
            case "türkçe":
                return "tr";
            case "italian":
            case "italiano":
                return "it";
            case "russian":
                return "ru";
            case "hindi":
                return "hi";
            case "urdu":
                return "ur";
            case "portuguese":
                return "pt";
            case "forced":
            case "default":
            case "cc":
            case "sdh":
            case "full":
            case "sub":
                return "";
            default:
                break;
        }
        if (lower.matches("[a-z]{2,3}")) {
            return lower;
        }
        if (lower.matches("[a-z]{2,3}(-[a-z]{4})?(-([a-z]{2}|[0-9]{3}))?")) {
            return lower;
        }
        int dash = lower.indexOf('-');
        if (dash >= 2 && dash <= 3 && lower.substring(0, dash).matches("[a-z]{2,3}")
                && lower.substring(dash + 1).matches("[a-z]+")) {
            // Handles suffixes such as "ar-forced" that are not part of a language tag.
            return lower.substring(0, dash);
        }
        return "";
    }

    static boolean languageMatches(String tag, String preference) {
        if (tag == null || preference == null) {
            return false;
        }
        String cleanTag = tag.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        String cleanPref = preference.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        if (cleanPref.isEmpty() || cleanTag.isEmpty()) {
            return false;
        }
        return cleanTag.equals(cleanPref) || cleanTag.startsWith(cleanPref + "-");
    }

    static LocalVideo.Subtitle pickSubtitle(List<LocalVideo.Subtitle> subtitles,
                                            List<String> languages) {
        if (subtitles == null || languages == null) {
            return null;
        }
        for (String language : languages) {
            for (LocalVideo.Subtitle subtitle : subtitles) {
                if (subtitle != null && languageMatches(subtitle.language, language)) {
                    return subtitle;
                }
            }
        }
        return null;
    }

    static List<LocalVideo.Subtitle> orderedSubtitles(List<LocalVideo.Subtitle> subtitles,
                                                      List<String> languages, int limit) {
        List<LocalVideo.Subtitle> result = new ArrayList<>();
        if (subtitles == null || languages == null || limit <= 0) {
            return result;
        }
        Set<String> used = new HashSet<>();
        for (String language : languages) {
            for (LocalVideo.Subtitle subtitle : subtitles) {
                if (subtitle == null || used.contains(subtitle.uri)) {
                    continue;
                }
                if (languageMatches(subtitle.language, language)) {
                    used.add(subtitle.uri);
                    result.add(subtitle);
                    if (result.size() >= limit) {
                        return result;
                    }
                    break;
                }
            }
        }
        return result;
    }

    static List<String> parseLanguages(String raw) {
        List<String> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        for (String part : raw.split("[,\\s;]+")) {
            String language = normalizeLanguageToken(part);
            if (!language.isEmpty() && !result.contains(language)) {
                result.add(language);
                if (result.size() >= MAX_LANGUAGES) {
                    break;
                }
            }
        }
        return result;
    }

    static String joinLanguages(List<String> languages) {
        if (languages == null || languages.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String language : languages) {
            if (language == null || language.isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(language);
        }
        return builder.toString();
    }

    static LocalVideo.Subtitle subtitleByUri(List<LocalVideo.Subtitle> subtitles, String uri) {
        if (subtitles == null || uri == null || uri.isEmpty()) {
            return null;
        }
        for (LocalVideo.Subtitle subtitle : subtitles) {
            if (subtitle != null && uri.equals(subtitle.uri)) {
                return subtitle;
            }
        }
        return null;
    }

    static Playlist newPlaylist(String id, String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.length() > 80) {
            clean = clean.substring(0, 80);
        }
        return new Playlist(id, clean);
    }

    static Playlist findPlaylist(List<Playlist> playlists, String id) {
        if (playlists == null || id == null) {
            return null;
        }
        for (Playlist playlist : playlists) {
            if (playlist != null && id.equals(playlist.id)) {
                return playlist;
            }
        }
        return null;
    }

    /** Returns false when the video is already in the playlist or the playlist is full. */
    static boolean addToPlaylist(Playlist playlist, LocalVideo video) {
        if (playlist == null || video == null || video.id == null) {
            return false;
        }
        for (PlaylistEntry entry : playlist.entries) {
            if (video.id.equals(entry.videoId)) {
                return false;
            }
        }
        if (playlist.entries.size() >= MAX_PLAYLIST_ENTRIES) {
            return false;
        }
        playlist.entries.add(new PlaylistEntry(video.id, video.name,
                video.uri == null ? "" : video.uri.toString()));
        return true;
    }

    static boolean removeFromPlaylist(Playlist playlist, String videoId) {
        if (playlist == null || videoId == null) {
            return false;
        }
        for (int i = playlist.entries.size() - 1; i >= 0; i--) {
            if (videoId.equals(playlist.entries.get(i).videoId)) {
                playlist.entries.remove(i);
                return true;
            }
        }
        return false;
    }

    static List<PlaylistEntry> missingEntries(Playlist playlist, Set<String> availableIds) {
        List<PlaylistEntry> missing = new ArrayList<>();
        if (playlist == null) {
            return missing;
        }
        Set<String> available = availableIds == null ? Collections.emptySet() : availableIds;
        for (PlaylistEntry entry : playlist.entries) {
            if (!available.contains(entry.videoId)) {
                missing.add(entry);
            }
        }
        return missing;
    }

    static String encodePlaylists(List<Playlist> playlists) {
        JSONArray array = new JSONArray();
        if (playlists != null) {
            for (Playlist playlist : playlists) {
                if (playlist == null) {
                    continue;
                }
                try {
                    JSONObject row = new JSONObject();
                    row.put("id", playlist.id == null ? "" : playlist.id);
                    row.put("name", playlist.name == null ? "" : playlist.name);
                    JSONArray entries = new JSONArray();
                    for (PlaylistEntry entry : playlist.entries) {
                        JSONObject item = new JSONObject();
                        item.put("videoId", entry.videoId);
                        item.put("name", entry.name);
                        item.put("uri", entry.uri);
                        entries.put(item);
                    }
                    row.put("entries", entries);
                    array.put(row);
                } catch (Exception ignored) {
                }
            }
        }
        return array.toString();
    }

    static List<Playlist> decodePlaylists(String json) {
        List<Playlist> result = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) {
            return result;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length() && result.size() < MAX_PLAYLISTS; i++) {
                JSONObject row = array.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                String id = row.optString("id", "").trim();
                String name = row.optString("name", "").trim();
                if (id.isEmpty() || name.isEmpty() || findPlaylist(result, id) != null) {
                    continue;
                }
                if (name.length() > 80) {
                    name = name.substring(0, 80);
                }
                Playlist playlist = new Playlist(id, name);
                JSONArray entries = row.optJSONArray("entries");
                if (entries != null) {
                    Set<String> seen = new LinkedHashSet<>();
                    for (int j = 0; j < entries.length()
                            && playlist.entries.size() < MAX_PLAYLIST_ENTRIES; j++) {
                        JSONObject item = entries.optJSONObject(j);
                        if (item == null) {
                            continue;
                        }
                        String videoId = item.optString("videoId", "").trim();
                        if (videoId.isEmpty() || !seen.add(videoId)) {
                            continue;
                        }
                        String entryName = item.optString("name", "");
                        if (entryName.length() > 300) {
                            entryName = entryName.substring(0, 300);
                        }
                        String uri = item.optString("uri", "");
                        if (uri.length() > 2000) {
                            uri = "";
                        }
                        playlist.entries.add(new PlaylistEntry(videoId, entryName, uri));
                    }
                }
                result.add(playlist);
            }
        } catch (Exception ignored) {
        }
        return result;
    }
}
