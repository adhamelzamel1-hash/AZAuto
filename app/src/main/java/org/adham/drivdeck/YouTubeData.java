package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class YouTubeData {
    static final class AuthExpiredException extends Exception {
    }

    static final class QuotaException extends Exception {
    }

    static final class Subscription {
        final String channelId;
        final String title;

        Subscription(String channelId, String title) {
            this.channelId = channelId;
            this.title = title;
        }
    }

    static final class Video {
        final String videoId;
        final String title;
        final String channel;

        Video(String videoId, String title, String channel) {
            this.videoId = videoId;
            this.title = title;
            this.channel = channel;
        }
    }

    static final class Page<T> {
        final List<T> items;
        final String nextPageToken;

        Page(List<T> items, String nextPageToken) {
            this.items = items;
            this.nextPageToken = nextPageToken == null ? "" : nextPageToken;
        }
    }

    static Page<Subscription> subscriptions(String token, String pageToken)
            throws Exception {
        StringBuilder url = new StringBuilder(
                "https://www.googleapis.com/youtube/v3/subscriptions")
                .append("?part=snippet&mine=true&maxResults=50");
        if (pageToken != null && !pageToken.isEmpty()) {
            url.append("&pageToken=").append(YouTubeAuth.encode(pageToken));
        }
        JSONObject json = getJson(url.toString(), token);
        List<Subscription> items = new ArrayList<>();
        JSONArray array = json.optJSONArray("items");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject snippet = array.optJSONObject(i).optJSONObject("snippet");
                if (snippet == null) {
                    continue;
                }
                String channelId = snippet.optJSONObject("resourceId") == null ? ""
                        : snippet.optJSONObject("resourceId").optString("channelId", "");
                String title = snippet.optString("title", "");
                if (!channelId.isEmpty() && !title.isEmpty()) {
                    items.add(new Subscription(channelId, title));
                }
            }
        }
        return new Page<>(items, json.optString("nextPageToken", ""));
    }

    static Page<Video> uploads(String token, String channelId) throws Exception {
        JSONObject channel = getJson("https://www.googleapis.com/youtube/v3/channels"
                + "?part=contentDetails&id=" + YouTubeAuth.encode(channelId), token);
        JSONArray channels = channel.optJSONArray("items");
        String uploads = "";
        if (channels != null && channels.length() > 0) {
            JSONObject content = channels.optJSONObject(0).optJSONObject("contentDetails");
            JSONObject playlists = content == null ? null
                    : content.optJSONObject("relatedPlaylists");
            uploads = playlists == null ? "" : playlists.optString("uploads", "");
        }
        List<Video> items = new ArrayList<>();
        if (uploads.isEmpty()) {
            return new Page<>(items, "");
        }
        JSONObject json = getJson("https://www.googleapis.com/youtube/v3/playlistItems"
                + "?part=snippet&maxResults=50&playlistId=" + YouTubeAuth.encode(uploads), token);
        JSONArray array = json.optJSONArray("items");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject snippet = array.optJSONObject(i).optJSONObject("snippet");
                if (snippet == null) {
                    continue;
                }
                JSONObject resource = snippet.optJSONObject("resourceId");
                String videoId = resource == null ? "" : resource.optString("videoId", "");
                String title = snippet.optString("title", "");
                String owner = snippet.optString("videoOwnerChannelTitle",
                        snippet.optString("channelTitle", ""));
                if (!videoId.isEmpty() && !title.isEmpty()) {
                    items.add(new Video(videoId, title, owner));
                }
            }
        }
        return new Page<>(items, json.optString("nextPageToken", ""));
    }

    static JSONObject getJson(String url, String token) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(20_000);
            connection.setReadTimeout(20_000);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "application/json");
            int status = connection.getResponseCode();
            InputStream input = status / 100 == 2
                    ? connection.getInputStream() : connection.getErrorStream();
            String body = readAll(input);
            if (status == 401) {
                throw new AuthExpiredException();
            }
            if (status == 403) {
                String reason = "";
                try {
                    JSONObject error = new JSONObject(body).optJSONObject("error");
                    JSONArray errors = error == null ? null : error.optJSONArray("errors");
                    if (errors != null && errors.length() > 0) {
                        reason = errors.optJSONObject(0).optString("reason", "");
                    }
                } catch (Exception ignored) {
                }
                if (reason.equals("quotaExceeded") || reason.equals("dailyLimitExceeded")
                        || reason.equals("rateLimitExceeded")) {
                    throw new QuotaException();
                }
                throw new IOException("YouTube API HTTP 403" + (reason.isEmpty()
                        ? "" : ": " + reason));
            }
            if (status / 100 != 2) {
                throw new IOException("YouTube API HTTP " + status);
            }
            return new JSONObject(body);
        } finally {
            connection.disconnect();
        }
    }

    private static String readAll(InputStream input) throws IOException {
        if (input == null) {
            return "";
        }
        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16384];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                if (output.size() > 8 * 1024 * 1024) {
                    break;
                }
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
