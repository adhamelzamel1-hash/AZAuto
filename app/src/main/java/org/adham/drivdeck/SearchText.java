package org.adham.drivdeck;

import java.util.ArrayList;
import java.util.List;

/**
 * The folding both sides of a search go through, so a title typed the way people type it still
 * finds the name a provider wrote down. Arabic and Latin share one path: letters are lowercased,
 * diacritics and tatweel fall away, the alef and hamza seatings collapse to their bare letters,
 * and Arabic-Indic digits read as the Latin ones beside them.
 */
public final class SearchText {
    private SearchText() {
    }

    /** The canonical form of a title or a query; never null, single spaces, trimmed. */
    public static String fold(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length());
        boolean gap = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (isDropped(c)) {
                continue;
            }
            char mapped = map(c);
            if (mapped == 0) {
                continue;
            }
            if (Character.isWhitespace(mapped)) {
                gap = out.length() > 0;
                continue;
            }
            if (gap) {
                out.append(' ');
                gap = false;
            }
            out.append(Character.toLowerCase(mapped));
        }
        return out.toString();
    }

    /** The folded query split on spaces; an empty or blank query yields an empty list. */
    public static List<String> tokens(String query) {
        List<String> tokens = new ArrayList<>();
        String folded = fold(query);
        if (folded.isEmpty()) {
            return tokens;
        }
        for (String part : folded.split(" ")) {
            if (!part.isEmpty()) {
                tokens.add(part);
            }
        }
        return tokens;
    }

    /** Every token has to appear somewhere in the folded title, in any order. */
    public static boolean matches(String foldedTitle, List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return false;
        }
        if (foldedTitle == null || foldedTitle.isEmpty()) {
            return false;
        }
        for (String token : tokens) {
            if (!foldedTitle.contains(token)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isDropped(char c) {
        return (c >= '\u064B' && c <= '\u0655')      // harakat, tanwin, shadda, sukun, madda marks
                || c == '\u0670'                      // superscript alef
                || c == '\u0640'                      // tatweel
                || c == '\u0621'                      // a lone hamza carries no letter sound to match
                || (c >= '\u200B' && c <= '\u200F')   // zero-width joiners and direction marks
                || c == '\uFEFF';
    }

    private static char map(char c) {
        switch (c) {
            case '\u0622':                            // آ
            case '\u0623':                            // أ
            case '\u0625':                            // إ
            case '\u0671':                            // ٱ
                return '\u0627';                      // ا
            case '\u0649':                            // ى
            case '\u0626':                            // ئ
                return '\u064A';                      // ي
            case '\u0624':                            // ؤ
                return '\u0648';                      // و
            case '\u0629':                            // ة
                return '\u0647';                      // ه
            default:
                break;
        }
        if (c >= '\u0660' && c <= '\u0669') {         // Arabic-Indic digits
            return (char) ('0' + (c - '\u0660'));
        }
        if (c >= '\u06F0' && c <= '\u06F9') {         // Extended Arabic-Indic digits
            return (char) ('0' + (c - '\u06F0'));
        }
        return c;
    }
}
