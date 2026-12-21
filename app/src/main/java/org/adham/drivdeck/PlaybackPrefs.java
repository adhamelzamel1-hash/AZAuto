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

    public static final float DEFAULT_SPEED = 1f;
    public static final float[] SPEED_CHOICES = {0.75f, 1f, 1.25f, 1.5f, 2f};

    private static final String KEY_RESUME = "resume_mode";
    private static final String KEY_SEEK = "seek_seconds";
    private static final String KEY_RETRY = "retry_mode";
    private static final String KEY_AUDIO_LANG = "audio_language";
    private static final String KEY_TEXT_LANG = "text_language";
    private static final String KEY_SPEED = "playback_speed";
    private static final String KEY_FILL = "remember_fill";
    private static final String KEY_FILL_VALUE = "fill_value";
    private static final String KEY_AUTO_NEXT = "auto_next";
    private static final String KEY_COUNTDOWN = "next_countdown";
    private static final String KEY_TRACKS = "remembered_tracks";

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

    public static float sanitizeSpeed(float speed) {
        for (float choice : SPEED_CHOICES) {
            if (Math.abs(choice - speed) < 0.001f) {
                return choice;
            }
        }
        return DEFAULT_SPEED;
    }

    public static String audioLanguage(Context context) {
        return sanitizeLanguage(prefs(context).getString(KEY_AUDIO_LANG, ""));
    }

    public static void setAudioLanguage(Context context, String tag) {
        String clean = sanitizeLanguage(tag);
        if (clean.isEmpty()) {
            prefs(context).edit().remove(KEY_AUDIO_LANG).apply();
        } else {
            prefs(context).edit().putString(KEY_AUDIO_LANG, clean).apply();
        }
    }

    public static String textLanguage(Context context) {
        return sanitizeLanguage(prefs(context).getString(KEY_TEXT_LANG, ""));
    }

    public static void setTextLanguage(Context context, String tag) {
        String clean = sanitizeLanguage(tag);
        if (clean.isEmpty()) {
            prefs(context).edit().remove(KEY_TEXT_LANG).apply();
        } else {
            prefs(context).edit().putString(KEY_TEXT_LANG, clean).apply();
        }
    }

    public static float playbackSpeed(Context context) {
        return sanitizeSpeed(prefs(context).getFloat(KEY_SPEED, DEFAULT_SPEED));
    }

    public static void setPlaybackSpeed(Context context, float speed) {
        float clean = sanitizeSpeed(speed);
        if (clean == DEFAULT_SPEED) {
            prefs(context).edit().remove(KEY_SPEED).apply();
        } else {
            prefs(context).edit().putFloat(KEY_SPEED, clean).apply();
        }
    }

    /** Whether the viewer's fit/fill pick should carry over to the next video. Off by default. */
    public static boolean rememberFill(Context context) {
        return prefs(context).getBoolean(KEY_FILL, false);
    }

    public static void setRememberFill(Context context, boolean remember) {
        if (remember) {
            prefs(context).edit().putBoolean(KEY_FILL, true).apply();
        } else {
            prefs(context).edit().remove(KEY_FILL).apply();
        }
    }

    /** The fit/fill pick itself, kept only while remembering is on. False is plain fit. */
    public static boolean fillValue(Context context) {
        return prefs(context).getBoolean(KEY_FILL_VALUE, false);
    }

    public static void setFillValue(Context context, boolean fill) {
        if (fill) {
            prefs(context).edit().putBoolean(KEY_FILL_VALUE, true).apply();
        } else {
            prefs(context).edit().remove(KEY_FILL_VALUE).apply();
        }
    }

    public static boolean autoNext(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_NEXT, true);
    }

    public static void setAutoNext(Context context, boolean enabled) {
        if (enabled) {
            prefs(context).edit().remove(KEY_AUTO_NEXT).apply();
        } else {
            prefs(context).edit().putBoolean(KEY_AUTO_NEXT, false).apply();
        }
    }

    public static boolean nextCountdown(Context context) {
        return prefs(context).getBoolean(KEY_COUNTDOWN, false);
    }

    public static void setNextCountdown(Context context, boolean enabled) {
        if (enabled) {
            prefs(context).edit().putBoolean(KEY_COUNTDOWN, true).apply();
        } else {
            prefs(context).edit().remove(KEY_COUNTDOWN).apply();
        }
    }

    public static String rememberedTracksJson(Context context) {
        return prefs(context).getString(KEY_TRACKS, "");
    }

    public static String rememberedTrack(Context context, String mediaId, boolean audio) {
        return TrackMemory.get(rememberedTracksJson(context), mediaId, audio);
    }

    public static void rememberTrack(Context context, String mediaId, boolean audio, String key) {
        String next = TrackMemory.put(rememberedTracksJson(context), mediaId, audio, key);
        if (next.isEmpty()) {
            prefs(context).edit().remove(KEY_TRACKS).apply();
        } else {
            prefs(context).edit().putString(KEY_TRACKS, next).apply();
        }
    }
}
