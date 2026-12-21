package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * One piece of content, whichever screen it came from: a live channel, a movie, an episode, a
 * finished download, a file on the phone or a YouTube video.
 *
 * A reference deliberately holds no stream URL. An Xtream link carries the username and password
 * inside its path, so a library row that stored one would be an unprotected copy of the provider
 * credentials. Anything that needs to play a reference resolves the address again at that moment.
 */
public final class MediaRef {
    /** What the item is, which decides which playback options apply to it. */
    public enum Source {
        LIVE,
        MOVIE,
        SERIES,
        EPISODE,
        DOWNLOAD,
        OFFLINE,
        YOUTUBE
    }

    /** Watching less than this is an accidental tap, not something to offer to resume. */
    public static final long MIN_WATCHED_MILLIS = 15_000L;
    /** Below this share of the runtime an item is still considered unfinished. */
    public static final float DEFAULT_COMPLETION = 0.92f;
    /** Above this share a resume would only replay the tail, so the item starts over instead. */
    public static final float RESUME_CEILING = 0.97f;
    /** Under this share the item was barely opened, so nothing is worth resuming. */
    public static final float RESUME_FLOOR = 0.01f;

    public final Source source;
    public final String providerId;
    public final String mediaId;
    public final String title;
    public final String subtitle;
    public final String thumbnail;
    public final long durationMs;
    public final long positionMs;
    public final long lastWatchedAt;
    public final boolean completed;

    public MediaRef(Source source, String providerId, String mediaId, String title,
                    String subtitle, String thumbnail, long durationMs, long positionMs,
                    long lastWatchedAt, boolean completed) {
        this.source = source;
        this.providerId = providerId == null ? "" : providerId;
        this.mediaId = mediaId == null ? "" : mediaId;
        this.title = title == null ? "" : title;
        this.subtitle = subtitle == null ? "" : subtitle;
        this.thumbnail = thumbnail == null ? "" : thumbnail;
        this.durationMs = Math.max(0L, durationMs);
        this.positionMs = Math.max(0L, positionMs);
        this.lastWatchedAt = Math.max(0L, lastWatchedAt);
        this.completed = completed;
    }

    /** The one identity that survives a provider refresh, a rename and a re-download. */
    public static String keyFor(Source source, String providerId, String mediaId) {
        return source.name() + ":" + (providerId == null ? "" : providerId)
                + ":" + (mediaId == null ? "" : mediaId);
    }

    public String key() {
        return keyFor(source, providerId, mediaId);
    }

    /** How far through the item the viewer got, or nothing when the runtime is unknown. */
    public static float fractionOf(long positionMs, long durationMs) {
        if (durationMs <= 0L || positionMs <= 0L) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, (float) ((double) positionMs / (double) durationMs)));
    }

    public float fraction() {
        return fractionOf(positionMs, durationMs);
    }

    /** A live stream has no length to resume into, so it always starts from now. */
    public boolean isLive() {
        return source == Source.LIVE;
    }

    public static boolean completedAt(float fraction, float threshold) {
        float limit = threshold <= 0f || threshold > 1f ? DEFAULT_COMPLETION : threshold;
        return fraction >= limit;
    }

    public boolean isResumable() {
        return !isLive() && resumableAt(fraction(), completed);
    }

    public static boolean resumableAt(float fraction, boolean completed) {
        return !completed && fraction > RESUME_FLOOR && fraction < RESUME_CEILING;
    }

    /** Whether a session is long enough to be worth remembering at all. */
    public static boolean worthRecording(long watchedMillis, float fraction, boolean completed) {
        return completed || watchedMillis >= MIN_WATCHED_MILLIS || fraction > RESUME_FLOOR;
    }

    /**
     * The row a finished session leaves behind. The title and artwork stay as they were unless the
     * new session brought a better one, so a row never loses its name to a blank field.
     */
    public static MediaRef after(MediaRef before, Source source, String providerId, String mediaId,
                                 String title, String subtitle, String thumbnail,
                                 long positionMs, long durationMs, long watchedAt,
                                 float completionThreshold) {
        MediaRef incoming = new MediaRef(source, providerId, mediaId, title, subtitle, thumbnail,
                durationMs, positionMs, watchedAt, false);
        if (before == null) {
            return incoming.withCompleted(completedAt(incoming.fraction(), completionThreshold));
        }
        return new MediaRef(before.source, before.providerId, before.mediaId,
                pick(incoming.title, before.title),
                pick(incoming.subtitle, before.subtitle),
                pick(incoming.thumbnail, before.thumbnail),
                incoming.durationMs > 0L ? incoming.durationMs : before.durationMs,
                incoming.positionMs,
                Math.max(incoming.lastWatchedAt, before.lastWatchedAt),
                completedAt(incoming.fraction(), completionThreshold));
    }

    /** Keeps the newer text, falling back to the older one when the new session knows less. */
    private static String pick(String fresh, String held) {
        return fresh == null || fresh.trim().isEmpty() ? held : fresh;
    }

    public MediaRef withCompleted(boolean done) {
        return new MediaRef(source, providerId, mediaId, title, subtitle, thumbnail,
                durationMs, done ? Math.max(positionMs, durationMs) : positionMs,
                lastWatchedAt, done);
    }

    public MediaRef withWatchedAt(long watchedAt) {
        return new MediaRef(source, providerId, mediaId, title, subtitle, thumbnail,
                durationMs, positionMs, watchedAt, completed);
    }

    public MediaRef withPosition(long position, long duration, long watchedAt) {
        return new MediaRef(source, providerId, mediaId, title, subtitle, thumbnail,
                duration, position, watchedAt,
                completedAt(fractionOf(position, duration), DEFAULT_COMPLETION));
    }

    public JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("key", key())
                .put("source", source.name())
                .put("provider", providerId)
                .put("media", mediaId)
                .put("title", title)
                .put("subtitle", subtitle)
                .put("thumb", thumbnail)
                .put("duration", durationMs)
                .put("position", positionMs)
                .put("watchedAt", lastWatchedAt)
                .put("done", completed);
    }

    /** Rows written by an older build are read as-is; anything unusable throws so the caller skips it. */
    public static MediaRef fromJson(JSONObject json) throws JSONException {
        String rawSource = json.optString("source", "");
        String key = json.optString("key", "");
        String provider = json.optString("provider", "");
        String media = json.optString("media", "");
        if (media.isEmpty() && key.contains(":")) {
            String[] parts = key.split(":", 3);
            if (parts.length == 3) {
                if (rawSource.isEmpty()) {
                    rawSource = parts[0];
                }
                provider = parts[1];
                media = parts[2];
            }
        }
        Source source;
        try {
            source = Source.valueOf(rawSource);
        } catch (IllegalArgumentException unknown) {
            source = Source.MOVIE;
        }
        if (media.isEmpty()) {
            throw new JSONException("a row with no media identity is not one to restore");
        }
        return new MediaRef(source, provider, media,
                json.optString("title", ""), json.optString("subtitle", ""),
                json.optString("thumb", ""), json.optLong("duration", 0L),
                json.optLong("position", 0L), json.optLong("watchedAt", 0L),
                json.optBoolean("done", false));
    }

    public static String encode(List<MediaRef> refs) {
        JSONArray array = new JSONArray();
        for (MediaRef ref : refs) {
            try {
                array.put(ref.toJson());
            } catch (JSONException ignored) {
                // A row that cannot be written is dropped rather than losing the rest.
            }
        }
        return array.toString();
    }

    public static List<MediaRef> decode(String value) {
        List<MediaRef> refs = new ArrayList<>();
        if (value == null || value.trim().isEmpty()) {
            return refs;
        }
        try {
            JSONArray array = new JSONArray(value);
            for (int i = 0; i < array.length(); i++) {
                try {
                    refs.add(fromJson(array.getJSONObject(i)));
                } catch (Exception ignored) {
                    // Skip a malformed row instead of failing the whole library.
                }
            }
        } catch (JSONException ignored) {
            return new ArrayList<>();
        }
        return refs;
    }

    /** Newest first, one row per identity, so replaying something lifts it instead of copying it. */
    public static List<MediaRef> sorted(List<MediaRef> refs) {
        List<MediaRef> fresh = new ArrayList<>(refs);
        fresh.sort((a, b) -> Long.compare(b.lastWatchedAt, a.lastWatchedAt));
        List<MediaRef> unique = new ArrayList<>();
        for (MediaRef ref : fresh) {
            if (indexOf(unique, ref.key()) < 0) {
                unique.add(ref);
            }
        }
        return unique;
    }

    public static int indexOf(List<MediaRef> refs, String key) {
        for (int i = 0; i < refs.size(); i++) {
            if (refs.get(i).key().equals(key)) {
                return i;
            }
        }
        return -1;
    }
}
