package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Account information returned by an Xtream player_api.php call. */
public final class XtreamAccount {
    private static final long DAY_MILLIS = 86_400_000L;

    public final boolean parsed;
    public final boolean authorized;
    public final String status;
    public final long expiryMillis;
    public final int maxConnections;
    public final int activeConnections;
    public final List<String> formats;
    public final String timezone;

    XtreamAccount(boolean parsed, boolean authorized, String status, long expiryMillis,
                  int maxConnections, int activeConnections, List<String> formats,
                  String timezone) {
        this.parsed = parsed;
        this.authorized = authorized;
        this.status = status == null ? "" : status;
        this.expiryMillis = expiryMillis;
        this.maxConnections = maxConnections;
        this.activeConnections = activeConnections;
        this.formats = formats == null ? Collections.emptyList() : formats;
        this.timezone = timezone == null ? "" : timezone;
    }

    public static XtreamAccount unparsed() {
        return new XtreamAccount(false, false, "", 0, -1, -1,
                Collections.emptyList(), "");
    }

    public static XtreamAccount parse(String json) {
        if (json == null || json.trim().isEmpty()) {
            return unparsed();
        }
        try {
            JSONObject root = new JSONObject(json);
            JSONObject user = root.optJSONObject("user_info");
            if (user == null) {
                return unparsed();
            }
            String status = value(user, "status");
            boolean auth = !"0".equals(value(user, "auth"));
            boolean activeStatus = status.isEmpty()
                    || status.equalsIgnoreCase("Active")
                    || status.equalsIgnoreCase("Trial");
            long expiry = 0;
            String exp = value(user, "exp_date");
            if (!exp.isEmpty() && !exp.equalsIgnoreCase("null")) {
                try {
                    long seconds = Long.parseLong(exp);
                    if (seconds > 0) {
                        expiry = seconds * 1000L;
                    }
                } catch (NumberFormatException ignored) {
                    expiry = 0;
                }
            }
            int maxConnections = parseInt(value(user, "max_connections"));
            int activeConnections = parseInt(value(user, "active_cons"));
            List<String> formats = new ArrayList<>();
            JSONArray array = user.optJSONArray("allowed_output_formats");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    String item = array.optString(i, "").trim();
                    if (!item.isEmpty()) {
                        formats.add(item);
                    }
                }
            }
            String timezone = "";
            JSONObject server = root.optJSONObject("server_info");
            if (server != null) {
                timezone = value(server, "timezone");
            }
            return new XtreamAccount(true, auth && activeStatus, status, expiry,
                    maxConnections, activeConnections, formats, timezone);
        } catch (Exception ignored) {
            return unparsed();
        }
    }

    /** Days until the subscription expires, 0 when it has expired, -1 when unknown. */
    public int remainingDays(long nowMillis) {
        if (expiryMillis <= 0) {
            return -1;
        }
        long diff = expiryMillis - nowMillis;
        if (diff <= 0) {
            return 0;
        }
        return (int) ((diff + DAY_MILLIS - 1) / DAY_MILLIS);
    }

    private static String value(JSONObject object, String key) {
        Object raw = object.opt(key);
        return raw == null || raw == JSONObject.NULL ? "" : raw.toString().trim();
    }

    private static int parseInt(String value) {
        if (value == null || value.isEmpty() || value.equalsIgnoreCase("null")) {
            return -1;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }
}
