package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Optional playback choices for the car player. Every default is the behaviour AZAuto had
 * before the options existed: resume automatically, skip by 10 seconds, and leave stream
 * recovery to the player's own bounded retry. Nothing here touches audio focus, routing or
 * the queue; only the player reads these values.
 */
public final class PlaybackPrefs {
    public static final String PREFS = "azauto_playback_v1";

    public static final String RESUME_AUTO = "auto";
    public static final String RESUME_ASK = "ask";
    public static final String RESUME_BEGINNING = "beginning";

    public static final int DEFAULT_SEEK_SECONDS = 10;
    public static final int[] SEEK_CHOICES = new int[]{5, 10, 15, 30, 60};

    public static final String RETRY_STANDARD = "standard";
    public static final String RETRY_PATIENT = "patient";
    public static final String RETRY_OFF = "off";

    private static final String KEY_RESUME = "resume_mode";
    private static final String KEY_SEEK = "seek_seconds";
    private static final String KEY_RETRY = "retry_mode";

    private PlaybackPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String sanitizeResume(String mode) {
        if (RESUME_ASK.equals(mode) || RESUME_BEGINNING.equals(mode) || RESUME_AUTO.equals(mode)) {
            return mode;
        }
        return RESUME_AUTO;
    }

    public static int sanitizeSeek(int seconds) {
        for (int choice : SEEK_CHOICES) {
            if (choice == seconds) {
                return seconds;
            }
        }
        return DEFAULT_SEEK_SECONDS;
    }

    public static String sanitizeRetry(String mode) {
        if (RETRY_PATIENT.equals(mode) || RETRY_OFF.equals(mode) || RETRY_STANDARD.equals(mode)) {
            return mode;
        }
        return RETRY_STANDARD;
    }

    /** Trimmed, lowercased ISO 639-1/2 tag such as "ar" or "eng"; anything else is "". */
    public static String sanitizeLanguage(String value) {
        if (value == null) {
            return "";
        }
        String tag = value.trim().toLowerCase(Locale.US);
        return tag.matches("[a-z]{2,3}") ? tag : "";
    }

    public static String resumeMode(Context context) {
        return sanitizeResume(prefs(context).getString(KEY_RESUME, RESUME_AUTO));
    }

    public static void setResumeMode(Context context, String mode) {
        String clean = sanitizeResume(mode);
        if (RESUME_AUTO.equals(clean)) {
            prefs(context).edit().remove(KEY_RESUME).apply();
        } else {
            prefs(context).edit().putString(KEY_RESUME, clean).apply();
        }
    }

    public static int seekSeconds(Context context) {
        return sanitizeSeek(prefs(context).getInt(KEY_SEEK, DEFAULT_SEEK_SECONDS));
    }

    public static void setSeekSeconds(Context context, int seconds) {
        int clean = sanitizeSeek(seconds);
        if (clean == DEFAULT_SEEK_SECONDS) {
            prefs(context).edit().remove(KEY_SEEK).apply();
        } else {
            prefs(context).edit().putInt(KEY_SEEK, clean).apply();
        }
    }

    public static String retryMode(Context context) {
        return sanitizeRetry(prefs(context).getString(KEY_RETRY, RETRY_STANDARD));
    }

    public static void setRetryMode(Context context, String mode) {
        String clean = sanitizeRetry(mode);
        if (RETRY_STANDARD.equals(clean)) {
            prefs(context).edit().remove(KEY_RETRY).apply();
        } else {
            prefs(context).edit().putString(KEY_RETRY, clean).apply();
        }
    }
}
