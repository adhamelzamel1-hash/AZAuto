package org.adham.drivdeck;

import java.util.Locale;

/**
 * Pure rules behind the playback options, kept free of Android so each choice can be checked
 * on its own. The defaults reproduce what AZAuto did before the options existed.
 */
public final class PlaybackPolicy {
    public static final int RESUME_YES = 0;
    public static final int RESUME_NO = 1;
    public static final int RESUME_ASK = 2;

    private static final float RESUME_MIN = 0.01f;
    private static final float RESUME_MAX = 0.95f;
    public static final int STANDARD_RETRIES = 3;
    public static final int PATIENT_RETRIES = 5;
    public static final long PATIENT_MAX_DELAY_MS = 15_000L;
    public static final int MIN_SLEEP_MINUTES = 1;
    public static final int MAX_SLEEP_MINUTES = 12 * 60;

    private PlaybackPolicy() {
    }

    /** A saved position only deserves a question when it is neither the start nor the end. */
    public static int resumeDecision(String mode, float fraction) {
        if (Float.isNaN(fraction) || fraction <= RESUME_MIN || fraction >= RESUME_MAX) {
            return RESUME_NO;
        }
        if (PlaybackPrefs.RESUME_ASK.equals(mode)) {
            return RESUME_ASK;
        }
        if (PlaybackPrefs.RESUME_BEGINNING.equals(mode)) {
            return RESUME_NO;
        }
        return RESUME_YES;
    }

    public static int retryCount(String mode) {
        if (PlaybackPrefs.RETRY_OFF.equals(mode)) {
            return 0;
        }
        if (PlaybackPrefs.RETRY_PATIENT.equals(mode)) {
            return PATIENT_RETRIES;
        }
        return STANDARD_RETRIES;
    }

    /**
     * Delay before the retry that follows failure number {@code attempt} (1-based), or -1 when
     * the patient policy has given up. Standard mode leaves the delay to the player's own
     * policy, so it always answers -1 here.
     */
    public static long retryDelayMs(String mode, int attempt) {
        if (!PlaybackPrefs.RETRY_PATIENT.equals(mode)) {
            return -1L;
        }
        if (attempt < 1 || attempt > PATIENT_RETRIES) {
            return -1L;
        }
        long delay = 1000L;
        for (int i = 1; i < attempt && delay < PATIENT_MAX_DELAY_MS; i++) {
            delay <<= 1;
        }
        return Math.min(delay, PATIENT_MAX_DELAY_MS);
    }

    /** How many extra times the service asks the head unit for its sound before it gives up. */
    public static final int FOCUS_RETRIES = 5;

    /**
     * Delay before focus attempt {@code attempt} (1-based), or -1 when the asking is finished.
     * The first wait is short because a head unit commonly still holds the stream for a moment
     * after the session opens; after that the waits double up to twelve seconds in all.
     */
    public static long focusRetryDelayMs(int attempt) {
        if (attempt < 1 || attempt > FOCUS_RETRIES) {
            return -1L;
        }
        return 400L << (attempt - 1);
    }

    /** Where a skip lands: never before the start, never past a known duration. */
    public static long seekTarget(long positionMs, long deltaMs, long durationMs) {
        long target = Math.max(0L, positionMs + deltaMs);
        if (durationMs > 0L) {
            target = Math.min(target, durationMs);
        }
        return target;
    }

    public static long sleepMillis(int minutes) {
        if (minutes < MIN_SLEEP_MINUTES || minutes > MAX_SLEEP_MINUTES) {
            return 0L;
        }
        return minutes * 60_000L;
    }

    /** Remaining sleep time as m:ss, or h:mm:ss past an hour; empty when nothing is left. */
    public static String formatRemaining(long millis) {
        if (millis <= 0L) {
            return "";
        }
        long totalSeconds = (millis + 999L) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }
}
