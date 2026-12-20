package org.adham.drivdeck;

import org.json.JSONException;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.Locale;

public final class IptvSource {
    public enum Type {
        M3U,
        XTREAM
    }

    public final String id;
    public final String name;
    public final Type type;
    public final String url;
    public final String username;
    public final String password;
    public final boolean allowHttp;

    public IptvSource(String id, String name, Type type, String url, String username,
                      String password, boolean allowHttp) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.url = url.trim();
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password;
        this.allowHttp = allowHttp;
    }

    public static IptvSource create(String name, Type type, String url, String username,
                                    String password, boolean allowHttp) {
        return new IptvSource(java.util.UUID.randomUUID().toString(), name, type, url,
                username, password, allowHttp);
    }

    public IptvSource withValues(String name, Type type, String url, String username,
                                 String password, boolean allowHttp) {
        return new IptvSource(id, name, type, url, username, password, allowHttp);
    }

    public String liveUrl(String streamId) {
        String base = baseUrl();
        try {
            return base + "/live/" + userPath() + "/" + encodePath(streamId) + ".m3u8";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public String movieUrl(String streamId, String extension) {
        return baseUrl() + "/movie/" + userPath() + "/" + encodedPath(streamId) + "."
                + safeExtension(extension);
    }

    public String movieUrl(String streamId) {
        return movieUrl(streamId, "mp4");
    }

    public String episodeUrl(String episodeId, String extension) {
        return baseUrl() + "/series/" + userPath() + "/" + encodedPath(episodeId) + "."
                + safeExtension(extension);
    }

    /** Xtream timeshift (catch-up) stream for a finished programme. */
    public String timeshiftUrl(String streamId, long durationMinutes, String startText) {
        return baseUrl() + "/timeshift/" + userPath() + "/" + Math.max(1L, durationMinutes) + "/"
                + startText + "/" + encodedPath(streamId) + ".ts";
    }

    private String userPath() {
        try {
            return encodePath(username) + "/" + encodePath(password);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String baseUrl() {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String encodedPath(String value) {
        try {
            return encodePath(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encodePath(String value) throws Exception {
        return URLEncoder.encode(value == null ? "" : value, "UTF-8").replace("+", "%20");
    }

    private static String safeExtension(String extension) {
        if (extension == null || extension.trim().isEmpty()) {
            return "mp4";
        }
        String value = extension.trim().toLowerCase(Locale.US).replaceFirst("^\\.", "");
        return value.matches("[a-z0-9]{1,5}") ? value : "mp4";
    }

    public JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("id", id)
                .put("name", name)
                .put("type", type.name())
                .put("url", url)
                .put("username", username)
                .put("password", password)
                .put("allowHttp", allowHttp);
    }

    public static IptvSource fromJson(JSONObject json) throws JSONException {
        return new IptvSource(
                json.getString("id"),
                json.getString("name"),
                Type.valueOf(json.getString("type").toUpperCase(Locale.US)),
                json.getString("url"),
                json.optString("username", ""),
                json.optString("password", ""),
                json.optBoolean("allowHttp", false));
    }
}
