package org.adham.drivdeck;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure helpers behind the connection diagnostic screen: turning live values and the run log into a
 * short report that never carries provider passwords, tokens or complete stream links. Kept free of
 * Android types so the redaction rules are proven by plain JVM tests.
 */
public final class DiagnosticsReport {
    /** The word the screen shows for anything it could not read. */
    public static final String UNAVAILABLE = "unavailable";
    public static final int MAX_ERROR_LINES = 15;
    public static final int MAX_LINE_CHARS = 220;

    private static final Pattern URL = Pattern.compile("(?i)\\b[a-z][a-z0-9+.-]*://[^\\s\"'<>]+");
    private static final Pattern USERINFO = Pattern.compile("^([a-z][a-z0-9+.-]*://)[^/@]*@");
    private static final Pattern BEARER = Pattern.compile("(?i)\\b(bearer\\s+)[A-Za-z0-9._~+/=-]+");
    private static final Pattern SECRET_PAIR = Pattern.compile(
            "(?i)([\"']?(?:username|user|password|passwd|pwd|pass|token|access_token"
                    + "|refresh_token|secret|auth|authorization|api[_-]?key)[\"']?\\s*[=:]\\s*[\"']?)"
                    + "([^\\s&,;\"'}\\]]+)");
    private static final String[] ERROR_WORDS = {
            "error", "fail", "exception", "unavailable", "denied", "refused",
            "timeout", "crash", "fatal", "unable", "no internet"};

    private DiagnosticsReport() {
    }

    // ── redaction ─────────────────────────────────────────────────────────────────────────────

    /**
     * Drops credentials from a log line or title: every link shrinks to scheme://host/…, bearer
     * tokens and key=value secrets become ***. Text that was already ordinary is left alone.
     */
    public static String sanitize(String text) {
        if (text == null) {
            return "";
        }
        String out = replaceUrls(text);
        out = BEARER.matcher(out).replaceAll("$1***");
        out = SECRET_PAIR.matcher(out).replaceAll("$1***");
        return out;
    }

    private static String replaceUrls(String text) {
        Matcher matcher = URL.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(shortUrl(matcher.group())));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    /** scheme://host/… with any user:pass@ and every path, query and fragment dropped. */
    static String shortUrl(String url) {
        String clean = url;
        int cut = indexOfAny(clean, '?', '#');
        if (cut >= 0) {
            clean = clean.substring(0, cut);
        }
        clean = USERINFO.matcher(clean).replaceFirst("$1");
        int scheme = clean.indexOf("://");
        if (scheme < 0) {
            return "…";
        }
        String prefix = clean.substring(0, scheme + 3);
        String rest = clean.substring(scheme + 3);
        int slash = rest.indexOf('/');
        String host = slash >= 0 ? rest.substring(0, slash) : rest;
        return prefix + host + (slash >= 0 ? "/…" : "");
    }

    private static int indexOfAny(String text, char a, char b) {
        int first = text.indexOf(a);
        int second = text.indexOf(b);
        if (first < 0) {
            return second;
        }
        if (second < 0) {
            return first;
        }
        return Math.min(first, second);
    }

    // ── errors ────────────────────────────────────────────────────────────────────────────────

    /** True when a run-log line reads like something went wrong. */
    public static boolean isErrorLine(String line) {
        if (line == null) {
            return false;
        }
        String lower = line.toLowerCase(Locale.US);
        for (String word : ERROR_WORDS) {
            if (lower.contains(word)) {
                return true;
            }
        }
        return false;
    }

    /** The newest error-looking lines of the run log, sanitized and capped. */
    public static List<String> recentErrors(List<String> lines) {
        List<String> out = new ArrayList<>();
        if (lines == null) {
            return out;
        }
        for (int i = lines.size() - 1; i >= 0 && out.size() < MAX_ERROR_LINES; i--) {
            String line = lines.get(i);
            if (!isErrorLine(line)) {
                continue;
            }
            String clean = sanitize(line);
            if (clean.length() > MAX_LINE_CHARS) {
                clean = clean.substring(0, MAX_LINE_CHARS - 1) + "…";
            }
            out.add(0, clean);
        }
        return out;
    }

    // ── live values ───────────────────────────────────────────────────────────────────────────

    /** Durations the way a person reads them: "45 s", "12 min", "1 h 05 min". */
    public static String formatDuration(long millis) {
        if (millis < 0) {
            return "";
        }
        long seconds = millis / 1000L;
        if (seconds < 60) {
            return seconds + " s";
        }
        long minutes = seconds / 60L;
        if (minutes < 60) {
            return minutes + " min";
        }
        return minutes / 60L + " h " + String.format(Locale.US, "%02d", minutes % 60L) + " min";
    }

    /** "yyyy-MM-dd HH:mm" for a stored timestamp, or empty when there is none. */
    public static String formatTimestamp(long millis) {
        if (millis <= 0) {
            return "";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(millis));
    }

    /**
     * A stable key for the playback state using Media3's state numbers (1 idle, 2 buffering,
     * 3 ready, 4 ended), so the screen can localize it. Returns {@link #UNAVAILABLE} when the
     * player was never running.
     */
    public static String playbackKey(int playbackState, boolean playing) {
        if (playbackState <= 0) {
            return UNAVAILABLE;
        }
        if (playing) {
            return "playing";
        }
        if (playbackState == 2) {
            return "buffering";
        }
        if (playbackState == 3) {
            return "paused";
        }
        if (playbackState == 4) {
            return "ended";
        }
        return "idle";
    }

    /** A stable key for the active network transport, localized by the screen. */
    public static String networkKey(boolean wifi, boolean ethernet, boolean usb, boolean cellular,
                                    boolean other) {
        if (wifi) {
            return "wifi";
        }
        if (ethernet) {
            return "ethernet";
        }
        if (usb) {
            return "usb";
        }
        if (cellular) {
            return "cellular";
        }
        return other ? "other" : "none";
    }

    // ── report text ───────────────────────────────────────────────────────────────────────────

    /** Plain-text report: heading, one line per value, then the sanitized errors. */
    public static String report(String heading, String generated, List<String[]> rows,
                                String errorsHeading, List<String> errors, String noneLabel) {
        StringBuilder out = new StringBuilder();
        out.append(heading).append('\n');
        if (generated != null && !generated.isEmpty()) {
            out.append(generated).append('\n');
        }
        if (rows != null) {
            for (String[] row : rows) {
                if (row == null || row.length < 2) {
                    continue;
                }
                out.append(sanitize(row[0])).append(": ").append(sanitize(row[1])).append('\n');
            }
        }
        out.append('\n').append(errorsHeading).append('\n');
        if (errors == null || errors.isEmpty()) {
            out.append(noneLabel).append('\n');
        } else {
            for (String error : errors) {
                out.append("- ").append(sanitize(error)).append('\n');
            }
        }
        return out.toString();
    }
}
