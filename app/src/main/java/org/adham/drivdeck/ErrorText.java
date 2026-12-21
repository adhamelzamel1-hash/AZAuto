package org.adham.drivdeck;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a failure into text that is safe to put on a screen, in a diagnostic, or in a log.
 *
 * <p>A provider address carries the username and the password inside it, and the network stack
 * quotes that whole address back in the message of the exception it throws. Telling the driver why
 * the load failed is worth something; telling them with the credential they typed is worth nothing
 * and leaves it sitting on a shared head unit. So the reason is kept and the secret is not.
 */
public final class ErrorText {
    /** Long enough to say something useful, short enough that a header dump cannot fill a label. */
    static final int MAX_LENGTH = 160;
    private static final Pattern URL =
            Pattern.compile("[a-zA-Z][a-zA-Z0-9+.\\-]{1,15}://[^\\s\"'<>,;)\\]}]+");
    /** A name that implies a secret, the separator, and whatever value follows it. */
    private static final Pattern SECRET = Pattern.compile(
            "(?i)\\b(author(?:ization)?|user(?:name)?|pass(?:word|wd)?|pwd|token|secret"
                    + "|api[_ -]?key|key|sid|session|cookie)\\b(\\s*[=:]\\s*)"
                    + "((?:bearer\\s+)?\\S+)");
    private static final String REDACTED = "***";

    private ErrorText() {
    }

    /** What to show for an exception: never null, never a credential. */
    public static String of(Exception error) {
        if (error == null) {
            return "";
        }
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return sanitize(message);
    }

    /** The same for a message that arrived from somewhere other than an exception. */
    public static String sanitize(String message) {
        if (message == null) {
            return "";
        }
        String text = keepHostOnly(message);
        text = SECRET.matcher(text).replaceAll("$1$2" + REDACTED);
        text = text.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
        text = text.replaceAll(" {2,}", " ").trim();
        return text.length() <= MAX_LENGTH
                ? text : text.substring(0, MAX_LENGTH - 3) + "...";
    }

    /** An address becomes the part a user can act on; anything with no host keeps its path. */
    private static String keepHostOnly(String text) {
        Matcher matcher = URL.matcher(text);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(hostOf(matcher.group())));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String hostOf(String url) {
        int body = url.indexOf("://") + 3;
        String rest = url.substring(body);
        int cut = firstIndexOf(rest, '/', '?', '#');
        String authority = cut < 0 ? rest : rest.substring(0, cut);
        if (authority.isEmpty()) {
            int query = firstIndexOf(rest, '?', '#');
            return query < 0 ? url : url.substring(0, body + query);
        }
        int at = authority.lastIndexOf('@');
        return at < 0 ? authority : authority.substring(at + 1);
    }

    private static int firstIndexOf(String text, char... marks) {
        int best = -1;
        for (char mark : marks) {
            int at = text.indexOf(mark);
            if (at >= 0 && (best < 0 || at < best)) {
                best = at;
            }
        }
        return best;
    }
}
