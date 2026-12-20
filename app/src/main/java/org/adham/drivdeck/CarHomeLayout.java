package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Where the car home blocks sit. Everything here is arithmetic on a 24x12 grid so the phone
 * editor, the head unit and the tests can share one model.
 *
 * <p>The arrangement stays off until the user turns it on, which keeps the home screen the
 * stacked layout every existing user left behind.
 */
public final class CarHomeLayout {
    public static final String PREFS = "car_home_layout_v1";
    public static final int COLS = 24;
    public static final int ROWS = 12;

    public static final String CLOCK = "clock";
    public static final String HERO = "hero";
    public static final String TICKER = "ticker";
    public static final String WEATHER = "weather";
    /** The order the editor walks when nothing is selected yet. */
    public static final String[] BLOCKS = {WEATHER, TICKER, HERO, CLOCK};

    /** {x, y, w, h} in grid cells, matching the stacked layout the app shipped with. */
    private static final int[][] DEFAULT_RECTS = {
            {0, 0, 5, 1},
            {5, 0, 19, 1},
            {0, 1, 13, 11},
            {13, 1, 11, 11},
    };
    /** {min width, min height} per block, so nothing can be shrunk past its content. */
    private static final int[][] MIN_SIZE = {
            {3, 1},
            {6, 1},
            {6, 4},
            {4, 3},
    };

    private CarHomeLayout() {
    }

    public static int indexFor(String key) {
        for (int i = 0; i < BLOCKS.length; i++) {
            if (BLOCKS[i].equals(key)) {
                return i;
            }
        }
        return -1;
    }

    public static boolean enabled(Context context) {
        return preferences(context).getBoolean("enabled", false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean("enabled", enabled).apply();
    }

    public static int[] rect(Context context, String key) {
        int index = indexFor(key);
        if (index < 0) {
            return DEFAULT_RECTS[0].clone();
        }
        int[] saved = decode(preferences(context).getString(key, null));
        return saved == null ? DEFAULT_RECTS[index].clone() : clamp(index, saved);
    }

    public static void setRect(Context context, String key, int[] rect) {
        int index = indexFor(key);
        if (index < 0) {
            return;
        }
        preferences(context).edit().putString(key, encode(clamp(index, rect))).apply();
    }

    public static void reset(Context context) {
        SharedPreferences.Editor editor = preferences(context).edit();
        for (String key : BLOCKS) {
            editor.remove(key);
        }
        editor.apply();
    }

    /** True when two blocks cover the same cell, which the editor refuses to save. */
    public static boolean collides(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2]
                && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    public static boolean collidesAny(int[] rect, int[] others) {
        for (int i = 0; i < others.length; i += 4) {
            if (collides(rect, new int[]{others[i], others[i + 1], others[i + 2], others[i + 3]})) {
                return true;
            }
        }
        return false;
    }

    /** Mirrors a column for right-to-left screens, keeping the width where it is. */
    public static int mirrorX(int x, int width) {
        return COLS - x - width;
    }

    /** What a drag on the editor does to a block. */
    public static final int DRAG_MOVE = 0;
    public static final int DRAG_GROW = 1;
    public static final int DRAG_WIDTH = 2;
    public static final int DRAG_HEIGHT = 3;

    /**
     * Where a drag leaves a block: slid or stretched by whole cells, kept inside the grid and
     * never on top of a neighbour. Null means the finger is holding it somewhere it cannot go.
     */
    static int[] dragged(int index, int[] from, int dx, int dy, int mode, int[][] others) {
        int[] next = from.clone();
        if (mode == DRAG_MOVE) {
            next[0] += dx;
            next[1] += dy;
        } else {
            if (mode != DRAG_HEIGHT) {
                next[2] += dx;
            }
            if (mode != DRAG_WIDTH) {
                next[3] += dy;
            }
        }
        int[] clamped = clamp(index, next);
        for (int[] other : others) {
            if (other != null && collides(clamped, other)) {
                return null;
            }
        }
        return clamped;
    }

    static int[] defaultRect(int index) {
        return DEFAULT_RECTS[index].clone();
    }

    static int[] clamp(int index, int[] rect) {
        int minWidth = MIN_SIZE[index][0];
        int minHeight = MIN_SIZE[index][1];
        int width = Math.max(minWidth, Math.min(COLS, rect[2]));
        int height = Math.max(minHeight, Math.min(ROWS, rect[3]));
        int x = Math.max(0, Math.min(COLS - width, rect[0]));
        int y = Math.max(0, Math.min(ROWS - height, rect[1]));
        return new int[]{x, y, width, height};
    }

    static String encode(int[] rect) {
        return rect[0] + "," + rect[1] + "," + rect[2] + "," + rect[3];
    }

    /** Returns null for anything unreadable, so a damaged entry falls back to the default. */
    static int[] decode(String value) {
        if (value == null) {
            return null;
        }
        String[] parts = value.split(",");
        if (parts.length != 4) {
            return null;
        }
        int[] rect = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                rect[i] = Integer.parseInt(parts[i].trim());
            } catch (NumberFormatException error) {
                return null;
            }
        }
        return rect;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
