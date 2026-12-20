package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Parses Xtream "epg_listings" responses (short EPG and simple data table). */
public final class EpgListings {
    private EpgListings() {
    }

    /**
     * Returns valid listings sorted by start time. Titles and descriptions are base64 in the
     * Xtream API; plain text is kept as-is. {@code fallbackChannelId} is used when a listing
     * carries no channel identifier.
     */
    public static List<EpgProgramme> parse(String json, String fallbackChannelId,
                                           long pruneBeforeMillis) {
        List<EpgProgramme> result = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) {
            return result;
        }
        try {
            JSONObject root = new JSONObject(json);
            JSONArray listings = root.optJSONArray("epg_listings");
            if (listings == null) {
                // get_short_epg answers under "programs" on most Xtream panels.
                listings = root.optJSONArray("programs");
            }
            if (listings == null) {
                listings = root.optJSONArray("epg_listing");
            }
            if (listings == null) {
                return result;
            }
            for (int i = 0; i < listings.length(); i++) {
                JSONObject item = listings.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                long start = timestamp(item, "start_timestamp", "start");
                long end = timestamp(item, "stop_timestamp", "end");
                if (start <= 0 || end <= start
                        || (pruneBeforeMillis > 0 && end <= pruneBeforeMillis)) {
                    continue;
                }
                String title = decode(item.optString("title", ""));
                if (title.isEmpty()) {
                    continue;
                }
                String description = decode(item.optString("description", ""));
                String channelId = item.optString("channel_id", "").trim();
                if (channelId.isEmpty()) {
                    channelId = fallbackChannelId == null ? "" : fallbackChannelId;
                }
                result.add(new EpgProgramme(channelId, title, description, start, end));
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        Collections.sort(result);
        return result;
    }

    private static long timestamp(JSONObject item, String epochKey, String textKey) {
        long seconds = item.optLong(epochKey, 0L);
        if (seconds > 0) {
            return seconds > 100_000_000_000L ? seconds : seconds * 1000L;
        }
        String text = item.optString(textKey, "").trim();
        if (text.isEmpty()) {
            return -1;
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date parsed = format.parse(text);
            return parsed == null ? -1 : parsed.getTime();
        } catch (Exception ignored) {
            return -1;
        }
    }

    static String decode(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String decoded = tryDecode(trimmed);
        if (decoded == null) {
            return trimmed;
        }
        return decoded;
    }

    private static String tryDecode(String value) {
        String compact = value.replaceAll("\\s+", "");
        if (compact.isEmpty() || compact.length() % 4 == 1) {
            return null;
        }
        int padding = (4 - compact.length() % 4) % 4;
        StringBuilder padded = new StringBuilder(compact);
        for (int i = 0; i < padding; i++) {
            padded.append('=');
        }
        String candidate = padded.toString();
        for (boolean urlSafe : new boolean[]{false, true}) {
            try {
                Base64.Decoder decoder = urlSafe ? Base64.getUrlDecoder() : Base64.getDecoder();
                String decoded = new String(decoder.decode(candidate), StandardCharsets.UTF_8);
                String cleaned = decoded.replace("\u0000", "").trim();
                if (cleaned.isEmpty() || hasControlChars(cleaned)) {
                    return null;
                }
                return cleaned;
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }

    private static boolean hasControlChars(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 && c != '\n' && c != '\r' && c != '\t') {
                return true;
            }
            if (c == '\uFFFD') {
                return true;
            }
        }
        return false;
    }
}
