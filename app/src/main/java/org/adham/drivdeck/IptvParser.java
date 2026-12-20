package org.adham.drivdeck;

import android.util.JsonReader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class IptvParser {
    private static final Pattern ATTRIBUTE = Pattern.compile(
            "([A-Za-z0-9_-]+)=\\\"([^\\\"]*)\\\"|([A-Za-z0-9_-]+)=([^\\s]+)");

    public interface ItemCounter {
        void onItem(int count);

        default void onSnapshot(List<?> items) {
        }
    }

    public static final class Channel {
        public final String id;
        public final String name;
        public final String group;
        public final String logo;
        public final String uri;
        public final String categoryId;
        public final List<String> alternates;
        /** Playlist tvg-id or Xtream epg_channel_id; empty when the provider gives none. */
        public final String epgId;
        /** Xtream live stream id; empty for M3U and non-live items. */
        public final String streamId;
        /** Catch-up archive length in days; 0 when catch-up is not advertised. */
        public final int catchupDays;
        /** M3U catchup-source template; empty when none. */
        public final String catchupSource;
        /** "xtream", an M3U catchup type such as "append", or "". */
        public final String catchupType;

        public Channel(String id, String name, String group, String logo, String uri,
                       String categoryId) {
            this(id, name, group, logo, uri, categoryId, java.util.Collections.emptyList());
        }

        public Channel(String id, String name, String group, String logo, String uri,
                       String categoryId, List<String> alternates) {
            this(id, name, group, logo, uri, categoryId, alternates, "", "", 0, "", "");
        }

        public Channel(String id, String name, String group, String logo, String uri,
                       String categoryId, List<String> alternates, String epgId, String streamId,
                       int catchupDays, String catchupSource, String catchupType) {
            this.id = id;
            this.name = name;
            this.group = group;
            this.logo = logo;
            this.uri = uri;
            this.categoryId = categoryId;
            this.alternates = alternates == null || alternates.isEmpty()
                    ? java.util.Collections.emptyList()
                    : java.util.Collections.unmodifiableList(new ArrayList<>(alternates));
            this.epgId = epgId == null ? "" : epgId;
            this.streamId = streamId == null ? "" : streamId;
            this.catchupDays = Math.max(0, catchupDays);
            this.catchupSource = catchupSource == null ? "" : catchupSource;
            this.catchupType = catchupType == null ? "" : catchupType;
        }

        /** Copy with a new display name or alternates, keeping EPG and catch-up metadata. */
        public Channel withOverrides(String newName, List<String> newAlternates) {
            return new Channel(id, newName == null ? name : newName, group, logo, uri,
                    categoryId, newAlternates, epgId, streamId, catchupDays, catchupSource,
                    catchupType);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public static final class Category {
        public final String id;
        public final String name;

        public Category(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    public static final class Video {
        public final String id;
        public final String name;
        public final String categoryId;
        public final String logo;
        public final String uri;
        public final String extension;
        public final String plot;
        public final String genre;
        public final String rating;

        public Video(String id, String name, String categoryId, String logo, String uri,
                     String extension, String plot, String genre, String rating) {
            this.id = id;
            this.name = name;
            this.categoryId = categoryId;
            this.logo = logo;
            this.uri = uri;
            this.extension = extension;
            this.plot = plot;
            this.genre = genre;
            this.rating = rating;
        }
    }

    public static final class Series {
        public final String id;
        public final String providerId;
        public final String name;
        public final String categoryId;
        public final String logo;
        public final String plot;
        public final String genre;
        public final String rating;

        public Series(String id, String providerId, String name, String categoryId, String logo,
                      String plot, String genre, String rating) {
            this.id = id;
            this.providerId = providerId;
            this.name = name;
            this.categoryId = categoryId;
            this.logo = logo;
            this.plot = plot;
            this.genre = genre;
            this.rating = rating;
        }
    }

    public static final class Episode {
        public final String id;
        public final String title;
        public final String uri;
        public final int season;
        public final int number;
        public final String plot;

        public Episode(String id, String title, String uri, int season, int number, String plot) {
            this.id = id;
            this.title = title;
            this.uri = uri;
            this.season = season;
            this.number = number;
            this.plot = plot;
        }
    }

    public static List<Channel> parseM3u(String content, String playlistUrl, String sourceId) {
        return parseM3u(content, playlistUrl, sourceId, false);
    }

    public static List<Channel> parseM3u(String content, String playlistUrl, String sourceId,
                                         boolean allowHttp) {
        List<Channel> channels = new ArrayList<>();
        String[] lines = content.replace("\r", "").split("\n");
        String name = null;
        String group = "";
        String logo = "";
        String tvgId = "";
        int catchupDays = 0;
        String catchupSource = "";
        String catchupType = "";
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.startsWith("#EXTINF:")) {
                Map<String, String> attributes = parseAttributes(line);
                name = line.substring(line.lastIndexOf(',') + 1).trim();
                group = attributes.getOrDefault("group-title", "");
                logo = attributes.getOrDefault("tvg-logo", "");
                tvgId = attributes.getOrDefault("tvg-id", "").trim();
                catchupSource = attributes.getOrDefault("catchup-source", "").trim();
                catchupType = attributes.getOrDefault("catchup", "").trim();
                catchupDays = parseInt(attributes.get("catchup-days"));
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                if (name == null) {
                    name = line;
                }
                String resolved = resolveUrl(playlistUrl, line);
                validateStreamUrl(resolved, allowHttp);
                String id = stableId(sourceId, tvgId + "|" + name + "|" + resolved);
                channels.add(new Channel(id, name, group, logo, resolved, group,
                        java.util.Collections.<String>emptyList(), tvgId, "",
                        catchupDays, catchupSource, catchupType));
                name = null;
                group = "";
                logo = "";
                tvgId = "";
                catchupDays = 0;
                catchupSource = "";
                catchupType = "";
            }
        }
        return channels;
    }

    public static List<Category> parseXtreamCategories(String content) throws Exception {
        JSONArray array = new JSONArray(content);
        List<Category> categories = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject object = array.getJSONObject(i);
            categories.add(new Category(
                    object.optString("category_id", ""),
                    object.optString("category_name", "")));
        }
        return categories;
    }

    public static List<Channel> parseXtreamChannels(String content, IptvSource source)
            throws Exception {
        JSONArray array = new JSONArray(content);
        List<Channel> channels = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject object = array.getJSONObject(i);
            String streamId = object.optString("stream_id", "");
            if (streamId.isEmpty()) {
                continue;
            }
            String name = object.optString("name", "Channel " + streamId);
            String categoryId = object.optString("category_id", "");
            String logo = object.optString("stream_icon", "");
            String id = stableId(source.id, "live|" + streamId);
            int catchupDays = "1".equals(object.optString("tv_archive", "").trim())
                    ? Math.max(0, parseInt(object.opt("tv_archive_duration"))) : 0;
            channels.add(new Channel(id, name, "", logo,
                    source.liveUrl(streamId), categoryId,
                    java.util.Collections.<String>emptyList(),
                    object.optString("epg_channel_id", "").trim(), streamId, catchupDays, "",
                    catchupDays > 0 ? EpgCatchup.TYPE_XTREAM : ""));
        }
        return channels;
    }

    public static List<Video> parseXtreamVod(String content, IptvSource source)
            throws Exception {
        JSONArray array = new JSONArray(content);
        List<Video> videos = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject object = array.getJSONObject(i);
            String streamId = object.optString("stream_id", "");
            if (streamId.isEmpty()) {
                continue;
            }
            String name = object.optString("name", "Movie " + streamId);
            String categoryId = object.optString("category_id", "");
            String logo = object.optString("stream_icon", "");
            String extension = object.optString("container_extension", "mp4");
            String id = stableId(source.id, "movie|" + streamId);
            videos.add(new Video(id, name, categoryId, logo,
                    source.movieUrl(streamId, extension), extension,
                    object.optString("plot", ""), object.optString("genre", ""),
                    object.optString("rating", "")));
        }
        return videos;
    }

    public static List<Series> parseXtreamSeries(String content, IptvSource source)
            throws Exception {
        JSONArray array = new JSONArray(content);
        List<Series> series = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject object = array.getJSONObject(i);
            String seriesId = object.optString("series_id", "");
            if (seriesId.isEmpty()) {
                continue;
            }
            series.add(new Series(stableId(source.id, "series|" + seriesId), seriesId,
                    object.optString("name", "Series " + seriesId),
                    object.optString("category_id", ""), object.optString("cover", ""),
                    object.optString("plot", ""), object.optString("genre", ""),
                    object.optString("rating", "")));
        }
        return series;
    }

    public static List<Channel> readXtreamChannels(Reader reader, IptvSource source)
            throws Exception {
        return readXtreamChannels(reader, source, null);
    }

    public static List<Channel> readXtreamChannels(Reader reader, IptvSource source,
                                                   ItemCounter counter) throws Exception {
        List<Channel> channels = new ArrayList<>();
        JsonReader json = new JsonReader(reader);
        json.beginArray();
        int count = 0;
        while (json.hasNext()) {
            Map<String, String> row = readRow(json);
            String streamId = rowValue(row, "stream_id");
            if (streamId.isEmpty()) {
                continue;
            }
            int catchupDays = xtreamCatchupDays(row);
            channels.add(new Channel(stableId(source.id, "live|" + streamId),
                    rowValue(row, "name", "Channel " + streamId), "",
                    rowValue(row, "stream_icon"), source.liveUrl(streamId),
                    rowValue(row, "category_id"), java.util.Collections.<String>emptyList(),
                    rowValue(row, "epg_channel_id").trim(), streamId, catchupDays, "",
                    catchupDays > 0 ? EpgCatchup.TYPE_XTREAM : ""));
            if (counter != null && ++count % 250 == 0) {
                counter.onItem(count);
                counter.onSnapshot(channels);
            }
        }
        json.endArray();
        return channels;
    }

    public static List<Video> readXtreamVod(Reader reader, IptvSource source)
            throws Exception {
        return readXtreamVod(reader, source, null);
    }

    public static List<Video> readXtreamVod(Reader reader, IptvSource source,
                                            ItemCounter counter) throws Exception {
        List<Video> videos = new ArrayList<>();
        JsonReader json = new JsonReader(reader);
        json.beginArray();
        int count = 0;
        while (json.hasNext()) {
            Map<String, String> row = readRow(json);
            String streamId = rowValue(row, "stream_id");
            if (streamId.isEmpty()) {
                continue;
            }
            String extension = rowValue(row, "container_extension", "mp4");
            videos.add(new Video(stableId(source.id, "movie|" + streamId),
                    rowValue(row, "name", "Movie " + streamId),
                    rowValue(row, "category_id"), rowValue(row, "stream_icon"),
                    source.movieUrl(streamId, extension), extension,
                    rowValue(row, "plot"), rowValue(row, "genre"),
                    rowValue(row, "rating")));
            if (counter != null && ++count % 250 == 0) {
                counter.onItem(count);
                counter.onSnapshot(videos);
            }
        }
        json.endArray();
        return videos;
    }

    public static List<Series> readXtreamSeries(Reader reader, IptvSource source)
            throws Exception {
        return readXtreamSeries(reader, source, null);
    }

    public static List<Series> readXtreamSeries(Reader reader, IptvSource source,
                                                ItemCounter counter) throws Exception {
        List<Series> seriesList = new ArrayList<>();
        JsonReader json = new JsonReader(reader);
        json.beginArray();
        int count = 0;
        while (json.hasNext()) {
            Map<String, String> row = readRow(json);
            String seriesId = rowValue(row, "series_id");
            if (seriesId.isEmpty()) {
                continue;
            }
            seriesList.add(new Series(stableId(source.id, "series|" + seriesId), seriesId,
                    rowValue(row, "name", "Series " + seriesId),
                    rowValue(row, "category_id"), rowValue(row, "cover"),
                    rowValue(row, "plot"), rowValue(row, "genre"),
                    rowValue(row, "rating")));
            if (counter != null && ++count % 250 == 0) {
                counter.onItem(count);
                counter.onSnapshot(seriesList);
            }
        }
        json.endArray();
        return seriesList;
    }

    private static Map<String, String> readRow(JsonReader json) throws IOException {
        Map<String, String> row = new HashMap<>();
        json.beginObject();
        while (json.hasNext()) {
            String key = json.nextName();
            switch (json.peek()) {
                case STRING:
                case NUMBER:
                    row.put(key, json.nextString());
                    break;
                case BOOLEAN:
                    row.put(key, Boolean.toString(json.nextBoolean()));
                    break;
                default:
                    json.skipValue();
            }
        }
        json.endObject();
        return row;
    }

    private static String rowValue(Map<String, String> row, String key) {
        String value = row.get(key);
        return value == null ? "" : value;
    }

    private static String rowValue(Map<String, String> row, String key, String fallback) {
        String value = row.get(key);
        return value == null || value.isEmpty() ? fallback : value;
    }

    /** Xtream advertises catch-up per channel with tv_archive and tv_archive_duration (days). */
    private static int xtreamCatchupDays(Map<String, String> row) {
        String archive = rowValue(row, "tv_archive").trim();
        if (!archive.equals("1") && !archive.equalsIgnoreCase("true")) {
            return 0;
        }
        return Math.max(0, parseInt(rowValue(row, "tv_archive_duration")));
    }

    public static List<Episode> parseXtreamEpisodes(String content, IptvSource source,
                                                    String seriesId) throws Exception {
        List<Episode> episodes = new ArrayList<>();
        JSONObject root = new JSONObject(content);
        Object rawEpisodes = root.opt("episodes");
        if (rawEpisodes instanceof JSONArray) {
            parseEpisodeArray((JSONArray) rawEpisodes, source, seriesId, 0, episodes);
        } else if (rawEpisodes instanceof JSONObject) {
            JSONObject seasons = (JSONObject) rawEpisodes;
            java.util.Iterator<String> keys = seasons.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = seasons.opt(key);
                int season = parseInt(key);
                if (value instanceof JSONArray) {
                    parseEpisodeArray((JSONArray) value, source, seriesId, season, episodes);
                } else if (value instanceof JSONObject) {
                    addEpisode((JSONObject) value, source, seriesId, season, episodes);
                }
            }
        }
        return episodes;
    }

    private static void parseEpisodeArray(JSONArray array, IptvSource source, String seriesId,
                                          int fallbackSeason, List<Episode> episodes)
            throws Exception {
        for (int i = 0; i < array.length(); i++) {
            Object value = array.opt(i);
            if (value instanceof JSONObject) {
                addEpisode((JSONObject) value, source, seriesId, fallbackSeason, episodes);
            }
        }
    }

    private static void addEpisode(JSONObject object, IptvSource source, String seriesId,
                                   int fallbackSeason, List<Episode> episodes) {
        String episodeId = object.optString("id", "");
        if (episodeId.isEmpty()) {
            return;
        }
        String extension = object.optString("container_extension", "mp4");
        int season = object.has("season") ? parseInt(object.opt("season")) : fallbackSeason;
        int number = parseInt(object.opt("episode_num"));
        String title = object.optString("title", "");
        if (title.isEmpty()) {
            title = "S" + season + " E" + number;
        }
        episodes.add(new Episode(stableId(source.id, "episode|" + seriesId + "|" + episodeId),
                title, source.episodeUrl(episodeId, extension), season, number,
                object.optString("plot", "")));
    }

    private static int parseInt(Object value) {
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static Map<String, String> parseAttributes(String line) {
        Map<String, String> attributes = new LinkedHashMap<>();
        Matcher matcher = ATTRIBUTE.matcher(line);
        while (matcher.find()) {
            String key = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
            String value = matcher.group(2) != null ? matcher.group(2) : matcher.group(4);
            attributes.put(key.toLowerCase(java.util.Locale.US), value);
        }
        return attributes;
    }

    private static void validateStreamUrl(String value, boolean allowHttp) {
        URI uri = URI.create(value);
        String scheme = uri.getScheme();
        if (scheme == null) {
            throw new IllegalArgumentException("Stream URL has no scheme");
        }
        scheme = scheme.toLowerCase(java.util.Locale.US);
        if (scheme.equals("https") || (scheme.equals("http") && allowHttp)) {
            return;
        }
        if (scheme.equals("http")) {
            throw new IllegalArgumentException("HTTP stream is blocked for this source");
        }
        throw new IllegalArgumentException("Only HTTP and HTTPS stream URLs are supported");
    }

    private static String resolveUrl(String baseUrl, String value) {
        try {
            return URI.create(baseUrl).resolve(value).toString();
        } catch (Exception ignored) {
            return value;
        }
    }

    private static String stableId(String sourceId, String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(sourceId).append('-');
            for (int i = 0; i < 8; i++) {
                builder.append(String.format("%02x", bytes[i] & 0xff));
            }
            return builder.toString();
        } catch (Exception e) {
            return sourceId + "-" + Integer.toHexString(value.hashCode());
        }
    }
}
