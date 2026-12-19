package org.adham.drivdeck;

import java.util.Locale;

/**
 * Conservative quality detection for channel names such as "beIN 1 HD", "MBC 2 FHD",
 * "SSC 1 4K HEVC". Only clear quality tokens at the end of a name are recognised and
 * removed; the remaining base name is used to group duplicate versions.
 */
public final class ChannelQuality {
    public enum Tier { UNKNOWN, SD, HD, FHD, UHD }

    private static final int TOKEN_SD = 1;
    private static final int TOKEN_HD = 2;
    private static final int TOKEN_FHD = 4;
    private static final int TOKEN_UHD = 8;
    private static final int TOKEN_HEVC = 16;
    private static final int TOKEN_AVC = 32;
    private static final int TOKEN_FPS50 = 64;
    private static final int TOKEN_FPS60 = 128;

    public static final class Parsed {
        public final String baseName;
        public final Tier tier;
        public final String label;
        public final String key;

        Parsed(String baseName, Tier tier, String label, String key) {
            this.baseName = baseName;
            this.tier = tier;
            this.label = label;
            this.key = key;
        }

        public boolean grouped() {
            return !key.isEmpty();
        }
    }

    private ChannelQuality() {
    }

    public static Parsed parse(String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            return new Parsed("", Tier.UNKNOWN, "", "");
        }
        int end = name.length();
        int mask = 0;
        int tokens = 0;
        while (true) {
            int e = skipSeparators(name, end);
            if (e == 0) {
                break;
            }
            char last = name.charAt(e - 1);
            boolean bracket = last == ')' || last == ']';
            int tokenEnd = bracket ? e - 1 : e;
            int s = tokenEnd;
            while (s > 0 && isTokenChar(name.charAt(s - 1))) {
                s--;
            }
            if (s == tokenEnd) {
                break;
            }
            String token = name.substring(s, tokenEnd);
            int cls = classify(token);
            int newEnd;
            if (cls == 0 && token.equalsIgnoreCase("FPS")) {
                // "50 FPS" / "60 FPS"
                int pe = skipSeparators(name, s);
                int ps = pe;
                while (ps > 0 && Character.isDigit(name.charAt(ps - 1))) {
                    ps--;
                }
                String number = name.substring(ps, pe);
                if (number.equals("50")) {
                    cls = TOKEN_FPS50;
                } else if (number.equals("60")) {
                    cls = TOKEN_FPS60;
                }
                if (cls != 0) {
                    s = ps;
                }
            } else if (cls == TOKEN_HD) {
                // "FULL HD"
                int pe = skipSeparators(name, s);
                int ps = pe;
                while (ps > 0 && isTokenChar(name.charAt(ps - 1))) {
                    ps--;
                }
                if (name.substring(ps, pe).equalsIgnoreCase("FULL")) {
                    cls = TOKEN_FHD;
                    s = ps;
                }
            }
            if (cls == 0) {
                break;
            }
            if (bracket) {
                int open = s - 1;
                if (open < 0) {
                    break;
                }
                char oc = name.charAt(open);
                if ((last == ')' && oc != '(') || (last == ']' && oc != '[')) {
                    break;
                }
                newEnd = open;
            } else {
                newEnd = s;
            }
            mask |= cls;
            tokens++;
            end = newEnd;
        }
        if (tokens == 0) {
            return new Parsed(name, Tier.UNKNOWN, "", "");
        }
        String base = trimSeparators(name.substring(0, end));
        String key = normalize(base);
        if (base.length() < 2 || key.isEmpty()) {
            return new Parsed(name, Tier.UNKNOWN, "", "");
        }
        Tier tier = tierOf(mask);
        return new Parsed(base, tier, labelOf(mask), key);
    }

    private static Tier tierOf(int mask) {
        if ((mask & TOKEN_UHD) != 0) {
            return Tier.UHD;
        }
        if ((mask & TOKEN_FHD) != 0) {
            return Tier.FHD;
        }
        if ((mask & TOKEN_HD) != 0) {
            return Tier.HD;
        }
        if ((mask & TOKEN_SD) != 0) {
            return Tier.SD;
        }
        return Tier.UNKNOWN;
    }

    private static String labelOf(int mask) {
        StringBuilder builder = new StringBuilder();
        Tier tier = tierOf(mask);
        if (tier != Tier.UNKNOWN) {
            builder.append(tierLabel(tier));
        }
        if ((mask & TOKEN_HEVC) != 0) {
            append(builder, "HEVC");
        } else if ((mask & TOKEN_AVC) != 0) {
            append(builder, "H.264");
        }
        if ((mask & TOKEN_FPS60) != 0) {
            append(builder, "60FPS");
        } else if ((mask & TOKEN_FPS50) != 0) {
            append(builder, "50FPS");
        }
        return builder.toString();
    }

    private static void append(StringBuilder builder, String value) {
        if (builder.length() > 0) {
            builder.append(' ');
        }
        builder.append(value);
    }

    public static String tierLabel(Tier tier) {
        switch (tier) {
            case SD:
                return "SD";
            case HD:
                return "HD";
            case FHD:
                return "FHD";
            case UHD:
                return "4K";
            default:
                return "";
        }
    }

    public static int rank(Tier tier) {
        switch (tier) {
            case SD:
                return 1;
            case HD:
                return 2;
            case FHD:
                return 3;
            case UHD:
                return 4;
            default:
                return 0;
        }
    }

    public static Tier tierForPreference(String preference) {
        if (preference == null) {
            return null;
        }
        switch (preference.toLowerCase(Locale.US)) {
            case "sd":
                return Tier.SD;
            case "hd":
                return Tier.HD;
            case "fhd":
                return Tier.FHD;
            case "uhd":
            case "4k":
                return Tier.UHD;
            default:
                return null;
        }
    }

    public static String normalize(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                if (space && builder.length() > 0) {
                    builder.append(' ');
                }
                builder.append(Character.toLowerCase(c));
                space = false;
            } else {
                space = true;
            }
        }
        return builder.toString().trim();
    }

    private static int classify(String token) {
        String value = token.toUpperCase(Locale.US);
        switch (value) {
            case "SD":
            case "576P":
            case "576I":
            case "480P":
            case "480I":
                return TOKEN_SD;
            case "HD":
            case "720P":
            case "720I":
                return TOKEN_HD;
            case "FHD":
            case "FULLHD":
            case "1080P":
            case "1080I":
                return TOKEN_FHD;
            case "UHD":
            case "4K":
            case "2160P":
                return TOKEN_UHD;
            case "HEVC":
            case "H265":
            case "X265":
            case "H.265":
                return TOKEN_HEVC;
            case "AVC":
            case "H264":
            case "X264":
            case "H.264":
                return TOKEN_AVC;
            case "50FPS":
                return TOKEN_FPS50;
            case "60FPS":
                return TOKEN_FPS60;
            default:
                return 0;
        }
    }

    private static boolean isTokenChar(char c) {
        return Character.isLetterOrDigit(c) || c == '.' || c == '+';
    }

    private static boolean isSeparator(char c) {
        return Character.isWhitespace(c) || c == '-' || c == '_' || c == '|' || c == '/'
                || c == ':' || c == ',';
    }

    private static int skipSeparators(String value, int end) {
        int e = end;
        while (e > 0 && isSeparator(value.charAt(e - 1))) {
            e--;
        }
        return e;
    }

    private static String trimSeparators(String value) {
        return value.trim();
    }
}
