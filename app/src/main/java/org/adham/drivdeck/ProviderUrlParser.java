package org.adham.drivdeck;

import java.net.URI;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Extracts provider details from a pasted IPTV link or server address.
 * Handles M3U, M3U Plus, Xtream API links, stream links and bare server:port addresses.
 */
public final class ProviderUrlParser {
    public enum Kind {
        XTREAM,
        M3U,
        SERVER,
        UNKNOWN
    }

    public static final class Result {
        public final Kind kind;
        public final String url;
        public final String username;
        public final String password;
        public final String format;
        public final String host;
        public final String port;

        Result(Kind kind, String url, String username, String password, String format,
               String host, String port) {
            this.kind = kind;
            this.url = url;
            this.username = username == null ? "" : username;
            this.password = password == null ? "" : password;
            this.format = format == null ? "" : format;
            this.host = host == null ? "" : host;
            this.port = port == null ? "" : port;
        }

        public boolean recognized() {
            return kind != Kind.UNKNOWN;
        }

        public IptvSource.Type sourceType() {
            return kind == Kind.M3U ? IptvSource.Type.M3U : IptvSource.Type.XTREAM;
        }

        public boolean hasCredentials() {
            return !username.isEmpty() && !password.isEmpty();
        }
    }

    private static final Result UNKNOWN = new Result(Kind.UNKNOWN, "", "", "", "", "", "");

    private ProviderUrlParser() {
    }

    public static Result parse(String raw) {
        if (raw == null) {
            return UNKNOWN;
        }
        String input = raw.trim();
        if (input.length() >= 2 && ((input.startsWith("\"") && input.endsWith("\""))
                || (input.startsWith("<") && input.endsWith(">")))) {
            input = input.substring(1, input.length() - 1).trim();
        }
        if (input.isEmpty()) {
            return UNKNOWN;
        }
        if (!input.contains("://")) {
            input = "http://" + input;
        }
        URI uri;
        try {
            uri = new URI(input);
        } catch (Exception error) {
            try {
                uri = new URI(input.replace(" ", "%20"));
            } catch (Exception second) {
                return UNKNOWN;
            }
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
        String host = uri.getHost();
        if (host == null || host.isEmpty()
                || (!scheme.equals("http") && !scheme.equals("https"))) {
            return UNKNOWN;
        }
        host = host.toLowerCase(Locale.US);
        int port = uri.getPort();
        String portText = port > 0 ? String.valueOf(port) : "";
        String base = scheme + "://" + host + (port > 0 ? ":" + port : "");
        Map<String, String> query = parseQuery(uri.getRawQuery());
        String user = query.containsKey("username") ? trim(query.get("username")) : "";
        String pass = query.containsKey("password") ? query.get("password") : "";
        String type = lower(query.get("type"));
        String output = lower(query.get("output"));
        String format = !type.isEmpty() ? type : output;

        String rawPath = uri.getRawPath() == null ? "" : uri.getRawPath();
        String[] parts = splitPath(rawPath);
        String last = parts.length == 0 ? "" : lower(parts[parts.length - 1]);
        if (last.equals("get.php") || last.equals("player_api.php") || last.equals("xmltv.php")) {
            return new Result(Kind.XTREAM, base, user, pass, format, host, portText);
        }
        for (int i = 0; i + 2 < parts.length; i++) {
            String seg = lower(parts[i]);
            if (seg.equals("live") || seg.equals("movie") || seg.equals("series")) {
                String pathUser = decode(parts[i + 1]);
                String pathPass = decode(parts[i + 2]);
                if (user.isEmpty()) {
                    user = pathUser;
                }
                if (pass.isEmpty()) {
                    pass = pathPass;
                }
                if (format.isEmpty() && i + 3 < parts.length) {
                    String lastSeg = lower(parts[parts.length - 1]);
                    int dot = lastSeg.lastIndexOf('.');
                    if (dot >= 0) {
                        format = lastSeg.substring(dot + 1);
                    }
                }
                return new Result(Kind.XTREAM, base, user, pass, format, host, portText);
            }
        }
        if (last.endsWith(".m3u") || last.endsWith(".m3u8")
                || (parts.length == 1 && !last.isEmpty())) {
            String full = base + rawPath + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "");
            return new Result(Kind.M3U, full, user, pass, format, host, portText);
        }
        if (parts.length == 0) {
            Kind kind = user.isEmpty() && pass.isEmpty() ? Kind.SERVER : Kind.XTREAM;
            return new Result(kind, base, user, pass, format, host, portText);
        }
        if (parts.length >= 2 && !lower(parts[0]).contains(".")) {
            if (user.isEmpty()) {
                user = decode(parts[0]);
            }
            if (pass.isEmpty()) {
                pass = decode(parts[1]);
            }
            return new Result(Kind.XTREAM, base, user, pass, format, host, portText);
        }
        return UNKNOWN;
    }

    /** Removes query and user-info so the result is safe to display or log. */
    public static String safeDisplay(String url) {
        if (url == null) {
            return "";
        }
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) {
                return "";
            }
            int port = uri.getPort();
            String path = uri.getPath() == null ? "" : uri.getPath();
            return scheme + "://" + host + (port > 0 ? ":" + port : "") + path;
        } catch (Exception ignored) {
            return "";
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> values = new HashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return values;
        }
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String key = eq >= 0 ? pair.substring(0, eq) : pair;
            String value = eq >= 0 ? pair.substring(eq + 1) : "";
            values.put(lower(decode(key)), decode(value));
        }
        return values;
    }

    private static String[] splitPath(String rawPath) {
        String[] raw = rawPath.split("/");
        java.util.List<String> parts = new java.util.ArrayList<>();
        for (String part : raw) {
            if (!part.isEmpty()) {
                parts.add(part);
            }
        }
        return parts.toArray(new String[0]);
    }

    private static String decode(String value) {
        if (value == null) {
            return "";
        }
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (Exception ignored) {
            return value;
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.US);
    }
}
