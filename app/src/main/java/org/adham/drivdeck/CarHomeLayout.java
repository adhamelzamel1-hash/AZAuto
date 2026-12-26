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
    /** The limit sign, which floats over the sky instead of taking cells of its own. */
    public static final String SIGN = "sign";
    /** The order the editor walks when nothing is selected yet. */
    public static final String[] BLOCKS = {WEATHER, TICKER, HERO, CLOCK, SIGN};
    /** The blocks that tile the grid. Everything else only borrows space from them. */
    public static final String[] CARDS = {WEATHER, TICKER, HERO, CLOCK};

    /** {x, y, w, h} in grid cells, matching the stacked layout the app shipped with. */
    private static final int[][] DEFAULT_RECTS = {
            {0, 0, 5, 1},
            {5, 0, 19, 1},
            {0, 1, 13, 11},
            {13, 1, 11, 11},
            {21, 0, 2, 4},
    };
    /** {min width, min height} per block, so nothing can be shrunk past its content. */
    private static final int[][] MIN_SIZE = {
            {3, 1},
            {6, 1},
            {6, 4},
            {4, 3},
            {1, 2},
    };
    /** The sign is a badge over the cards, so its slot stops being useful past this size. */
    private static final int[] SIGN_MAX_SIZE = {6, 6};
    /** Whether the plate is on the screen at all, which is a separate wish from the limit itself. */
    private static final String SIGN_SHOWN = "sign_shown";
    /** The blocks this screen's own cross took away, which is a different wish from a phone switch. */
    private static final String CAR_HIDDEN = "car_hidden";

    private CarHomeLayout() {
    }

    /** The sign may rest on a card: it blocks nothing, and nothing gives way for it. */
    static boolean floating(int index) {
        return BLOCKS[index].equals(SIGN);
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

    /**
     * Whether the plate is on the screen. The car editor's cross takes it away on its own, so that
     * the speed can keep being watched and warned about while nothing is drawn over the sky.
     */
    public static boolean signShown(Context context) {
        return preferences(context).getBoolean(SIGN_SHOWN, true);
    }

    public static void setSignShown(Context context, boolean shown) {
        preferences(context).edit().putBoolean(SIGN_SHOWN, shown).apply();
    }

    /** True when it was the car's own cross that took this block away, not a switch on the phone. */
    public static boolean hiddenOnCar(Context context, String key) {
        return listed(preferences(context).getString(CAR_HIDDEN, ""), key);
    }

    public static void setHiddenOnCar(Context context, String key, boolean hidden) {
        SharedPreferences prefs = preferences(context);
        prefs.edit().putString(CAR_HIDDEN, listing(prefs.getString(CAR_HIDDEN, ""), key, hidden))
                .apply();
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
        editor.remove(SIGN_SHOWN);
        editor.remove(CAR_HIDDEN);
        editor.apply();
    }

    /** Every block as one board, indexed the way {@link #BLOCKS} is. */
    public static int[][] board(Context context) {
        int[][] board = new int[BLOCKS.length][];
        for (int i = 0; i < BLOCKS.length; i++) {
            board[i] = rect(context, BLOCKS[i]);
        }
        return board;
    }

    public static void setBoard(Context context, int[][] board) {
        SharedPreferences.Editor editor = preferences(context).edit();
        for (int i = 0; i < BLOCKS.length && i < board.length; i++) {
            if (board[i] != null) {
                editor.putString(BLOCKS[i], encode(clamp(i, board[i])));
            }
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

    /**
     * Slides a block across the board. A tiled board has no free cells to slide into, so a move
     * that lands on a neighbour trades the two rectangles instead, which keeps every block the
     * size it was and the board overlap-free. Null when neither move is possible.
     */
    static int[][] slide(int index, int[][] board, int dx, int dy) {
        int[][] next = copyOf(board);
        int[] block = next[index];
        if (block == null) {
            return null;
        }
        int[] moved = dragged(index, block, dx, dy, DRAG_MOVE, others(next, index));
        if (moved != null) {
            next[index] = moved;
            return next;
        }
        int[] target = clamp(index, new int[]{block[0] + dx, block[1] + dy, block[2], block[3]});
        int hit = covering(next, index, target);
        if (hit < 0) {
            return null;
        }
        int[] other = next[hit];
        if (other[2] < MIN_SIZE[index][0] || other[3] < MIN_SIZE[index][1]
                || block[2] < MIN_SIZE[hit][0] || block[3] < MIN_SIZE[hit][1]) {
            return null;
        }
        next[hit] = block;
        next[index] = other;
        return next;
    }

    /** The neighbour the dragged block is sitting on, judged by where its centre lands. */
    private static int covering(int[][] board, int index, int[] rect) {
        int x = rect[0] + rect[2] / 2;
        int y = rect[1] + rect[3] / 2;
        for (int i = 0; i < board.length; i++) {
            if (i == index || board[i] == null || floating(i)) {
                continue;
            }
            int[] other = board[i];
            if (x >= other[0] && x < other[0] + other[2]
                    && y >= other[1] && y < other[1] + other[3]) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Pulls one border of a block and takes the neighbours leaning on that border with it, which is
     * what makes a tiled grid resizable at all: the block grows by exactly what the next one gives
     * up, and shrinking one hands the space back. Null when the border cannot reach that far.
     */
    static int[][] stretch(int index, int[][] board, int dx, int dy, int mode) {
        int[][] next = copyOf(board);
        int[] block = next[index];
        if (block == null) {
            return null;
        }
        if (mode != DRAG_HEIGHT) {
            int from = block[0] + block[2];
            int to = Math.max(block[0] + MIN_SIZE[index][0], Math.min(COLS, from + dx));
            if (!push(next, index, from, to, true)) {
                return null;
            }
            block[2] = to - block[0];
        }
        if (mode != DRAG_WIDTH) {
            int from = block[1] + block[3];
            int to = Math.max(block[1] + MIN_SIZE[index][1], Math.min(ROWS, from + dy));
            if (!push(next, index, from, to, false)) {
                return null;
            }
            block[3] = to - block[1];
        }
        if (floating(index)) {
            // The border maths above knows the grid, not the badge ceiling of a floating block.
            next[index] = clamp(index, block);
        }
        return next;
    }

    /**
     * Moves every block that rests on the border to the border's new place. A block that would fall
     * under its own minimum refuses the drag, so the finger simply stops there. The sign is not
     * part of the tiling, so it neither pushes anything nor is pushed.
     */
    private static boolean push(int[][] board, int index, int from, int to, boolean vertical) {
        if (from == to || floating(index)) {
            return true;
        }
        int[] block = board[index];
        int lo = vertical ? block[1] : block[0];
        int hi = lo + (vertical ? block[3] : block[2]);
        int low = Math.min(from, to);
        int high = Math.max(from, to);
        for (int i = 0; i < board.length; i++) {
            if (i == index || board[i] == null || floating(i)) {
                continue;
            }
            int[] other = board[i];
            int otherLo = vertical ? other[1] : other[0];
            int otherHi = otherLo + (vertical ? other[3] : other[2]);
            if (otherLo >= hi || lo >= otherHi) {
                continue;                       // alongside it, never on this border
            }
            int start = vertical ? other[0] : other[1];
            int end = start + (vertical ? other[2] : other[3]);
            if (start < low || start > high) {
                continue;
            }
            int min = vertical ? MIN_SIZE[i][0] : MIN_SIZE[i][1];
            if (to > end - min) {
                return false;
            }
            if (vertical) {
                other[0] = to;
                other[2] = end - to;
            } else {
                other[1] = to;
                other[3] = end - to;
            }
        }
        return true;
    }

    /** What a finger landing on a block means to the editor. */
    public static final int ZONE_OUTSIDE = 0;
    public static final int ZONE_BODY = 1;
    public static final int ZONE_CLOSE = 2;
    public static final int ZONE_GROW = 3;
    public static final int ZONE_WIDTH = 4;
    public static final int ZONE_HEIGHT = 5;

    /**
     * The hide and size corners never eat more of a block than it can spare, or a one row strip
     * would be nothing but handles and could not be moved at all.
     */
    public static float cornerReach(float width, float height, float reach) {
        return Math.max(0f, Math.min(reach, Math.min(width, height) * 0.45f));
    }

    /**
     * Which part of a block a touch landed on, all in pixels. The two corners are quarter discs at
     * the top-right and bottom-right, and whichever is nearer wins, so a short block still has both.
     * Past them a band along an edge sizes that one way and the middle moves the whole block.
     */
    public static int zoneAt(float x, float y, float left, float top, float right, float bottom,
                             float reach, float edge) {
        if (x < left || x > right || y < top || y > bottom) {
            return ZONE_OUTSIDE;
        }
        float corner = cornerReach(right - left, bottom - top, reach);
        if (corner > 0f && x >= right - corner) {
            float toTop = (float) Math.hypot(x - right, y - top);
            float toBottom = (float) Math.hypot(x - right, y - bottom);
            if (toTop <= corner || toBottom <= corner) {
                return toTop <= toBottom ? ZONE_CLOSE : ZONE_GROW;
            }
        }
        boolean wide = right - left > edge * 3f;
        boolean tall = bottom - top > edge * 3f;
        if (wide && x >= right - edge) {
            return ZONE_WIDTH;
        }
        if (tall && y >= bottom - edge) {
            return ZONE_HEIGHT;
        }
        return ZONE_BODY;
    }

    static int[][] copyOf(int[][] board) {
        int[][] out = new int[board.length][];
        for (int i = 0; i < board.length; i++) {
            out[i] = board[i] == null ? null : board[i].clone();
        }
        return out;
    }

    /** The board minus one block, which is what a drag has to leave alone. */
    static int[][] others(int[][] board, int index) {
        int[][] out = new int[board.length][];
        if (floating(index)) {
            return out;
        }
        for (int i = 0; i < board.length; i++) {
            out[i] = i == index || floating(i) ? null : board[i];
        }
        return out;
    }

    /**
     * Where a block can go once the cards that are switched off have given their cells back: the
     * place it wants, else the same size somewhere else, else as much of that size as is free.
     * Null when the board has nothing left to give, which is when a card stays hidden.
     */
    static int[] firstFit(int index, int[][] board, int[] wanted) {
        int[] want = clamp(index, wanted);
        if (fits(board, index, want)) {
            return want;
        }
        for (int h = want[3]; h >= MIN_SIZE[index][1]; h--) {
            for (int w = want[2]; w >= MIN_SIZE[index][0]; w--) {
                for (int y = 0; y + h <= ROWS; y++) {
                    for (int x = 0; x + w <= COLS; x++) {
                        int[] rect = new int[]{x, y, w, h};
                        if (fits(board, index, rect)) {
                            return rect;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** True when a rectangle lands entirely on cells no other block is holding. */
    static boolean fits(int[][] board, int index, int[] rect) {
        for (int i = 0; i < board.length; i++) {
            if (i == index || board[i] == null || floating(i)) {
                continue;
            }
            if (collides(rect, board[i])) {
                return false;
            }
        }
        return true;
    }

    /**
     * Grid cells to pixels, written into out as {left, top, right, bottom} of the block. The
     * leftover pixels are spread across the first columns and rows rather than piling up at one
     * edge, so one arrangement fits any screen it is projected onto.
     */
    static void box(int[] rect, int innerW, int innerH, int offX, int offY, int[] out) {
        int cellW = innerW / COLS;
        int cellH = innerH / ROWS;
        int extraW = innerW - cellW * COLS;
        int extraH = innerH - cellH * ROWS;
        out[0] = offX + rect[0] * cellW + Math.min(rect[0], extraW);
        out[1] = offY + rect[1] * cellH + Math.min(rect[1], extraH);
        out[2] = offX + (rect[0] + rect[2]) * cellW + Math.min(rect[0] + rect[2], extraW);
        out[3] = offY + (rect[1] + rect[3]) * cellH + Math.min(rect[1] + rect[3], extraH);
    }

    static int[] clamp(int index, int[] rect) {
        int minWidth = MIN_SIZE[index][0];
        int minHeight = MIN_SIZE[index][1];
        int width = Math.max(minWidth, Math.min(COLS, rect[2]));
        int height = Math.max(minHeight, Math.min(ROWS, rect[3]));
        if (floating(index)) {
            // Past a badge size the slot would only be empty air lying over the cards.
            width = Math.min(width, SIGN_MAX_SIZE[0]);
            height = Math.min(height, SIGN_MAX_SIZE[1]);
        }
        int x = Math.max(0, Math.min(COLS - width, rect[0]));
        int y = Math.max(0, Math.min(ROWS - height, rect[1]));
        return new int[]{x, y, width, height};
    }

    static String encode(int[] rect) {
        return rect[0] + "," + rect[1] + "," + rect[2] + "," + rect[3];
    }

    /** True when a key is one of the comma separated names, an empty or missing list holding none. */
    static boolean listed(String csv, String key) {
        if (csv == null || key == null || key.isEmpty()) {
            return false;
        }
        for (String part : csv.split(",")) {
            if (part.equals(key)) {
                return true;
            }
        }
        return false;
    }

    /** The list with one name put in or taken out, keeping the order the rest were saved in. */
    static String listing(String csv, String key, boolean wanted) {
        StringBuilder kept = new StringBuilder();
        if (csv != null && key != null) {
            for (String part : csv.split(",")) {
                if (!part.isEmpty() && !part.equals(key)) {
                    kept.append(kept.length() == 0 ? part : "," + part);
                }
            }
        }
        if (wanted && key != null && !key.isEmpty()) {
            kept.append(kept.length() == 0 ? key : "," + key);
        }
        return kept.toString();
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
