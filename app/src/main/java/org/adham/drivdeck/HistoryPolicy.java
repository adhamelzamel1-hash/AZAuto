package org.adham.drivdeck;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules a viewer can change about what the app remembers, held as values instead of
 * preferences so the same maths runs in a test and on the phone.
 *
 * Every default matches what the app already did before these options existed: thirty rows, every
 * session kept however brief, ninety two percent before an item is finished, finished items kept,
 * and the car rolling on to the next episode in the list the way its queue always has.
 */
public final class HistoryPolicy {
    public static final int DEFAULT_MAX_ENTRIES = 30;
    public static final int SMALLEST_HISTORY = 5;
    public static final int LARGEST_HISTORY = 200;
    /** Zero means nothing is ever thrown away for being short, which is how it always worked. */
    public static final long DEFAULT_MIN_WATCHED_MS = 0L;
    /** What the switch offers when a viewer decides a two second tap is not a session. */
    public static final long SUGGESTED_MIN_WATCHED_MS = MediaRef.MIN_WATCHED_MILLIS;
    public static final float DEFAULT_COMPLETION = MediaRef.DEFAULT_COMPLETION;

    public final int maxEntries;
    public final long minWatchedMs;
    public final float completion;
    public final boolean dropCompleted;
    public final boolean autoAdvance;

    private static final HistoryPolicy STANDARD = new HistoryPolicy(DEFAULT_MAX_ENTRIES,
            DEFAULT_MIN_WATCHED_MS, DEFAULT_COMPLETION, false, true);

    private HistoryPolicy(int maxEntries, long minWatchedMs, float completion,
                          boolean dropCompleted, boolean autoAdvance) {
        this.maxEntries = maxEntries;
        this.minWatchedMs = minWatchedMs;
        this.completion = completion;
        this.dropCompleted = dropCompleted;
        this.autoAdvance = autoAdvance;
    }

    public static HistoryPolicy standard() {
        return STANDARD;
    }

    /** Anything the picker cannot express is pulled back to the nearest rule that works. */
    public static HistoryPolicy of(int maxEntries, long minWatchedMs, float completion,
                                   boolean dropCompleted, boolean autoAdvance) {
        int rows = maxEntries < SMALLEST_HISTORY ? SMALLEST_HISTORY
                : Math.min(maxEntries, LARGEST_HISTORY);
        long watch = Math.max(0L, minWatchedMs);
        float limit = completion <= 0f || completion > 1f || Float.isNaN(completion)
                ? DEFAULT_COMPLETION : completion;
        return new HistoryPolicy(rows, watch, limit, dropCompleted, autoAdvance);
    }

    public boolean isStandard() {
        HistoryPolicy base = standard();
        return maxEntries == base.maxEntries && minWatchedMs == base.minWatchedMs
                && Math.abs(completion - base.completion) < 0.001f
                && dropCompleted == base.dropCompleted && autoAdvance == base.autoAdvance;
    }

    /** A tap that lasted two seconds is a mistake, not something to offer to resume. */
    public boolean worthRecording(long watchedMs, float fraction, boolean completed) {
        return completed || watchedMs >= minWatchedMs || fraction > MediaRef.RESUME_FLOOR;
    }

    public boolean isCompleted(float fraction) {
        return MediaRef.completedAt(fraction, completion);
    }

    /** Whether a row that has been finished still belongs in the list. */
    public boolean keeps(boolean completed) {
        return !dropCompleted || !completed;
    }

    /**
     * The library as it looks after one finished session: the item lifted to the front, its
     * neighbours left alone, and only as many rows kept as the viewer asked for.
     */
    public List<MediaRef> touched(List<MediaRef> rows, MediaRef incoming) {
        List<MediaRef> out = new ArrayList<>();
        if (incoming != null) {
            out.add(incoming.withCompleted(isCompleted(incoming.fraction())));
        }
        if (rows != null) {
            for (MediaRef row : rows) {
                if (row == null || (incoming != null && row.key().equals(incoming.key()))) {
                    continue;
                }
                out.add(row);
            }
        }
        return kept(out);
    }

    /** Order and membership after a change, with finished rows dropped when asked and the tail cut. */
    public List<MediaRef> kept(List<MediaRef> rows) {
        List<MediaRef> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (MediaRef row : rows) {
            if (row == null || (dropCompleted && row.completed)) {
                continue;
            }
            out.add(row);
        }
        while (out.size() > maxEntries) {
            out.remove(out.size() - 1);
        }
        return out;
    }
}
