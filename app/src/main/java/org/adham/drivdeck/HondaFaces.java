package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The five dashboard dials. Each one is drawn over the artwork of the reference watches and reads the
 * real clock, the real battery and the weather the app already has, so a dial never shows a time that
 * is not the phone's and never waits on a network call to fill a window.
 *
 * A face is laid out inside a dial of {@link #UNIT} units and scaled to whatever card it lands on, so
 * the same dial stays sharp on a phone preview and on a head unit.
 */
public final class HondaFaces {
    /** Every dial is drawn in this coordinate space, with twelve o'clock at the top and the centre at 0,0. */
    public static final float UNIT = 150f;

    static final int WHITE = 0xFFF5F7FA;
    static final int BLACK = 0xFF08090C;
    static final int HONDA_RED = 0xFFE30918;

    public static final int SILVER_WING = 0;
    public static final int ICE_DIGITAL = 1;
    public static final int WHITE_CLASSIC = 2;
    public static final int POWER_MINIMAL = 3;
    public static final int RED_SPORT = 4;
    public static final int FACE_COUNT = 5;

    /** The dials with hands, then the dials with numbers. The picker labels follow this order. */
    public static final int[] ANALOG_FACES = {WHITE_CLASSIC, RED_SPORT};
    public static final int[] DIGITAL_FACES = {SILVER_WING, ICE_DIGITAL, POWER_MINIMAL};

    /** Bits: 0 top, 1 upper right, 2 lower right, 3 bottom, 4 lower left, 5 upper left, 6 middle. */
    private static final int[] DIGIT_SEGMENTS = {63, 6, 91, 79, 102, 109, 125, 7, 127, 111};
    /** How far the pen moves for one numeral, in dial units. */
    private static final float DIGIT_STEP = 46f;
    /** The gap the colon leaves instead of a whole numeral. */
    private static final float COLON_STEP = 20f;
    /** The numerals are 56 units tall and the block hangs 22 units past its centre. */
    private static final float DIGIT_OVERHANG = 22f;

    private static final int ART_WING = 0;
    private static final int ART_ICE_MARK = 1;
    private static final int ART_DASH_MARK = 2;
    private static final int ART_BADGE = 3;
    private static final int[] ART_RES = {
            R.drawable.honda_wing, R.drawable.honda_wordmark,
            R.drawable.honda_wordmark_alt, R.drawable.honda_badge
    };

    private static final Bitmap[] artCache = new Bitmap[ART_RES.length];
    private static final boolean[] artTried = new boolean[ART_RES.length];
    private static final Map<String, SimpleDateFormat> formats = new HashMap<>();
    /** The dot and honeycomb backgrounds never change, so they are cut once and replayed. */
    private static Path dotGrid;
    private static Path[] hexPaths;
    private static ColorMatrixColorFilter graphite;

    private HondaFaces() {
    }

    // ---------------------------------------------------------------- pure maths

    /** Which of the seven segments a numeral lights, as a bit mask. Anything else lights nothing. */
    public static int segmentsFor(char digit) {
        return digit >= '0' && digit <= '9' ? DIGIT_SEGMENTS[digit - '0'] : 0;
    }

    public static boolean segmentOn(int mask, int index) {
        return index >= 0 && index < 7 && (mask & (1 << index)) != 0;
    }

    /** How wide a run of numerals is before it is scaled, so a face can centre it. */
    public static float segmentsSpan(String text) {
        if (text == null || text.isEmpty()) {
            return 0f;
        }
        return Math.max(0f, text.length() * DIGIT_STEP - DIGIT_OVERHANG);
    }

    /** How much of a gauge is filled, with anything outside the scale held at an end. */
    public static double fraction(double value, double span) {
        if (span <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(1, value / span));
    }

    /** Clock angle for a hand: twelve o'clock is zero and the hand turns with the real time. */
    public static float handAngle(float units, float perTurn) {
        float angle = (units % perTurn) / perTurn * 360f;
        return angle < 0 ? angle + 360f : angle;
    }

    /**
     * The time a dial prints: 24-hour when the phone is set to it, otherwise 12-hour. The hour always
     * holds two cells so the numerals stay the width and the centre the reference dials put them at.
     */
    public static String clockText(Calendar calendar, boolean twentyFour) {
        String minute = two(calendar.get(Calendar.MINUTE));
        int hour = twentyFour ? calendar.get(Calendar.HOUR_OF_DAY) : calendar.get(Calendar.HOUR);
        if (!twentyFour && hour == 0) {
            hour = 12;
        }
        return two(hour) + ":" + minute;
    }

    /** The same time with the running seconds, for the dials that print them. */
    public static String clockWithSeconds(Calendar calendar, boolean twentyFour) {
        return clockText(calendar, twentyFour) + ":" + two(calendar.get(Calendar.SECOND));
    }

    /** Two Latin digits, so a dial never mixes the numerals it segments with another set. */
    public static String two(int value) {
        return String.format(Locale.US, "%02d", Math.max(0, Math.min(99, value)));
    }

    public static String upper(String value) {
        return value == null ? "" : value.toUpperCase(dialLocale());
    }

    /** The battery as the dial shows it, or a dash when the phone has not reported one. */
    public static String power(int battery) {
        return battery >= 0 && battery <= 100 ? battery + "%" : "–";
    }

    // ---------------------------------------------------------------- the dial

    /**
     * Draws one dial. {@code faceId} walks around the list, {@code accent} tints the numbers of the
     * digital faces, and the artwork is only ever read once and kept for the rest of the session.
     */
    public static void drawFace(Context context, Canvas canvas, Paint paint, int faceId,
                                Calendar calendar, float cx, float cy, float radius,
                                WatchData data, boolean twentyFour, int accent) {
        if (context == null || canvas == null || calendar == null || radius <= 0f) {
            return;
        }
        WatchData reading = data == null ? WatchData.EMPTY : data;
        int id = Math.floorMod(faceId, FACE_COUNT);
        float scale = radius / UNIT;
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(scale, scale);
        disc(canvas, paint, 0, 0, UNIT, 0xFF444C55);
        disc(canvas, paint, 0, 0, 147, BLACK);
        Path round = new Path();
        round.addCircle(0, 0, 147, Path.Direction.CW);
        canvas.clipPath(round);
        switch (id) {
            case SILVER_WING:
                silverWing(context, canvas, paint, calendar, reading, twentyFour);
                break;
            case ICE_DIGITAL:
            case POWER_MINIMAL:
                digitalDial(context, canvas, paint, id, calendar, reading, twentyFour, accent);
                break;
            case WHITE_CLASSIC:
                whiteClassic(context, canvas, paint, calendar, reading);
                break;
            case RED_SPORT:
            default:
                redSport(context, canvas, paint, calendar, reading);
                break;
        }
        paint.setColorFilter(null);
        paint.setShader(null);
        canvas.restoreToCount(save);
    }

    /** The wing dial: the date and the running time tilted across the top, the gauge and the weather below. */
    private static void silverWing(Context context, Canvas canvas, Paint paint, Calendar calendar,
                                   WatchData data, boolean twentyFour) {
        disc(canvas, paint, 0, 0, 149, Color.BLACK);
        canvas.save();
        canvas.rotate(-18);
        label(canvas, paint, pattern("EEE dd MMM yyyy", calendar), 0, -106, 14, WHITE);
        line(canvas, paint, -145, -99, 145, -99, 1, WHITE);
        line(canvas, paint, -145, -54, 145, -54, 1, WHITE);
        segments(canvas, paint, clockWithSeconds(calendar, twentyFour), -76, 0.54f, WHITE,
                false, calendar, twentyFour);
        canvas.restore();
        // The wing is cut around its own silhouette so the time and the gauge printed on the photo stay out.
        canvas.save();
        Path wing = new Path();
        wing.moveTo(-96, -4);
        wing.lineTo(93, -92);
        wing.lineTo(83, -51);
        wing.lineTo(46, 36);
        wing.lineTo(106, 42);
        wing.lineTo(108, 78);
        wing.lineTo(-107, 78);
        wing.lineTo(-107, 37);
        wing.lineTo(-78, 34);
        wing.close();
        canvas.clipPath(wing);
        artwork(canvas, paint, context, ART_WING, 40, 55, 260, 228, -110, -95, 220);
        canvas.restore();
        gauge(canvas, paint, 99, 3, 0.58f, false, data.battery);
        label(canvas, paint, upper(data.place), 0, 97, 15, WHITE);
        line(canvas, paint, -105, 103, 105, 103, 1, WHITE);
        label(canvas, paint, data.temperature, 0, 126, 19, WHITE);
    }

    /** The two number-only dials, which share everything but their ticks and their numerals. */
    private static void digitalDial(Context context, Canvas canvas, Paint paint, int faceId,
                                    Calendar calendar, WatchData data, boolean twentyFour,
                                    int accent) {
        fill(canvas, paint, dotGrid(), 0xFF141518);
        if (faceId == ICE_DIGITAL) {
            ticks(canvas, paint, 0xFFADB6BE, 9);
            artwork(canvas, paint, context, ART_ICE_MARK, 170, 194, 368, 245, -93, -103, 186);
        } else {
            canvas.save();
            for (int i = 0; i < 12; i++) {
                line(canvas, paint, 0, -145, 0, -139, 5, WHITE);
                canvas.rotate(30);
            }
            canvas.restore();
            artwork(canvas, paint, context, ART_DASH_MARK, 59, 44, 242, 89, -91, -106, 182);
        }
        boolean ice = faceId == ICE_DIGITAL;
        label(canvas, paint, power(data.battery), 0, -111, 17, accent);
        segments(canvas, paint, clockText(calendar, twentyFour), -4, ice ? 1f : 1.11f, accent,
                !ice, calendar, twentyFour);
        label(canvas, paint, pattern("EEE MMM dd", calendar), 0, 70, 24, accent);
        label(canvas, paint, two(calendar.get(Calendar.SECOND)) + " "
                + context.getString(R.string.clock_seconds_unit), 0, 108, 17, accent);
    }

    /** The white dial: a chrome badge, graphite wordmark, and hands that move with the minute. */
    private static void whiteClassic(Context context, Canvas canvas, Paint paint, Calendar calendar,
                                     WatchData data) {
        disc(canvas, paint, 0, 0, 147, Color.WHITE);
        ticks(canvas, paint, 0xFF48494E, 12);
        badge(canvas, paint, 0, -58);
        paint.setColorFilter(graphite());
        artwork(canvas, paint, context, ART_DASH_MARK, 60, 46, 240, 71, -79, 20, 158);
        paint.setColorFilter(null);
        label(canvas, paint, power(data.battery), -100, 6, 16, BLACK);
        label(canvas, paint, numericDate(calendar), 95, 6, 15, BLACK);
        label(canvas, paint, pattern("EEE", calendar), 0, 110, 17, BLACK);
        hands(canvas, paint, calendar, false);
    }

    /** The red dial: a honeycomb face, the badge at twelve, a gauge at nine and the day in the window. */
    private static void redSport(Context context, Canvas canvas, Paint paint, Calendar calendar,
                                 WatchData data) {
        disc(canvas, paint, 0, 0, 148, HONDA_RED);
        disc(canvas, paint, 0, 0, 135, BLACK);
        Path[] weave = hexWeave();
        fill(canvas, paint, weave[0], 0xFF37393C);
        fill(canvas, paint, weave[1], BLACK);
        ticks(canvas, paint, WHITE, 16);
        artwork(canvas, paint, context, ART_BADGE, 243, 91, 309, 143, -24, -108, 48);
        line(canvas, paint, -85, -70, -35, -70, 3, HONDA_RED);
        line(canvas, paint, 35, -70, 85, -70, 3, HONDA_RED);
        line(canvas, paint, -86, 67, -39, 105, 11, HONDA_RED);
        line(canvas, paint, 86, 67, 39, 105, 11, HONDA_RED);
        gauge(canvas, paint, -80, -4, 1.05f, true, data.battery);
        label(canvas, paint, pattern("EEE", calendar), 81, 28, 17, WHITE);
        disc(canvas, paint, 0, 91, 21, BLACK);
        label(canvas, paint, two(calendar.get(Calendar.DAY_OF_MONTH)), 0, 100, 23, WHITE);
        hands(canvas, paint, calendar, true);
    }

    // ---------------------------------------------------------------- parts

    private static void ticks(Canvas canvas, Paint paint, int color, float length) {
        canvas.save();
        for (int i = 0; i < 60; i++) {
            if (i % 5 == 0) {
                line(canvas, paint, 0, -143, 0, -143 + length, 8, color);
            } else {
                line(canvas, paint, 0, -143, 0, -137, 1.6f, color);
            }
            canvas.rotate(6);
        }
        canvas.restore();
    }

    private static void hand(Canvas canvas, Paint paint, float degrees, float length, float width,
                             int edge, int fill) {
        canvas.save();
        canvas.rotate(degrees);
        line(canvas, paint, 0, 14, 0, -length, width, edge);
        if (width > 4f) {
            line(canvas, paint, 0, 6, 0, -length + 4, width - 5, fill);
        }
        canvas.restore();
    }

    /** Hour, minute and second hands that follow the real clock rather than jumping each minute. */
    private static void hands(Canvas canvas, Paint paint, Calendar calendar, boolean sport) {
        int minute = calendar.get(Calendar.MINUTE);
        int second = calendar.get(Calendar.SECOND);
        int edge = sport ? WHITE : BLACK;
        int inner = sport ? BLACK : WHITE;
        hand(canvas, paint,
                handAngle(calendar.get(Calendar.HOUR) + minute / 60f, 12f), 83, 14, edge, inner);
        hand(canvas, paint, handAngle(minute + second / 60f, 60f), 125, 9, edge, inner);
        hand(canvas, paint, handAngle(second, 60f), 134, 2.5f, sport ? HONDA_RED : 0xFF626472, WHITE);
        disc(canvas, paint, 0, 0, 8, edge);
        disc(canvas, paint, 0, 0, 3, sport ? HONDA_RED : WHITE);
    }

    /** The battery gauge: a quarter turn of empty scale, a red needle, and the number in the middle. */
    private static void gauge(Canvas canvas, Paint paint, float cx, float cy, float scale,
                              boolean sport, int percent) {
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(scale, scale);
        disc(canvas, paint, 0, 0, 43, sport ? HONDA_RED : 0xFFAAAAAA);
        disc(canvas, paint, 0, 0, 40, BLACK);
        for (int i = 0; i <= 10; i++) {
            canvas.save();
            canvas.rotate(-120 + 24 * i);
            line(canvas, paint, 0, -39, 0, -33, 2, i < 2 ? HONDA_RED : WHITE);
            canvas.restore();
        }
        if (percent >= 0 && percent <= 100) {
            hand(canvas, paint, -120 + percent * 2.4f, 31, 3, HONDA_RED, HONDA_RED);
        }
        label(canvas, paint, power(percent), 0, 24, 15, WHITE);
        canvas.restore();
    }

    /** The chrome H of the white dial, traced rather than photographed so it stays sharp at any size. */
    private static void badge(Canvas canvas, Paint paint, float cx, float cy) {
        canvas.save();
        canvas.translate(cx, cy);
        Path shell = new Path();
        shell.moveTo(0, -39);
        shell.cubicTo(48, -39, 51, -37, 49, -5);
        shell.cubicTo(46, 37, 45, 38, 0, 38);
        shell.cubicTo(-45, 38, -46, 37, -49, -5);
        shell.cubicTo(-51, -37, -48, -39, 0, -39);
        shell.close();
        stroke(canvas, paint, shell, 5, 0xFF23232A);
        stroke(canvas, paint, shell, 2, 0xFFAFB0B9);
        Path letter = new Path();
        letter.moveTo(-31, -37);
        letter.lineTo(-23, -37);
        letter.cubicTo(-15, 0, -15, 1, 0, 1);
        letter.cubicTo(15, 1, 15, 0, 23, -37);
        letter.lineTo(31, -37);
        letter.cubicTo(28, -16, 27, 14, 26, 36);
        letter.lineTo(17, 36);
        letter.cubicTo(15, 16, 14, 14, 0, 14);
        letter.cubicTo(-14, 14, -15, 16, -17, 36);
        letter.lineTo(-26, 36);
        letter.cubicTo(-27, 14, -28, -16, -31, -37);
        letter.close();
        stroke(canvas, paint, letter, 2, 0xFF16161E);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, -37, 0, 36,
                new int[]{0xFF62636E, 0xFFEDEDF3, 0xFF6A6B76, 0xFF292933},
                null, Shader.TileMode.CLAMP));
        canvas.drawPath(letter, paint);
        paint.setShader(null);
        canvas.restore();
    }

    /**
     * The segmented numerals from the dash, with the meridiem beside them when the phone runs a
     * 12-hour clock. The pair is shifted so the marker never lands on the hour ticks.
     */
    private static void segments(Canvas canvas, Paint paint, String time, float y, float scale,
                                 int color, boolean slashed, Calendar calendar, boolean twentyFour) {
        float shift = twentyFour ? 0f : 16f * scale;
        canvas.save();
        canvas.translate(-shift, 0);
        float drawn = digital(canvas, paint, time, y, scale, color, slashed);
        if (!twentyFour) {
            label(canvas, paint, pattern("a", calendar), drawn / 2f + 11f * scale,
                    y + 5f * scale, 15f * scale, color);
        }
        canvas.restore();
    }

    private static float digital(Canvas canvas, Paint paint, String time, float y, float scale,
                                int color, boolean slashed) {
        if (time == null || time.isEmpty()) {
            return 0f;
        }
        float width = segmentsSpan(time) * scale;
        canvas.save();
        canvas.translate(0, y);
        canvas.scale(scale, scale);
        canvas.translate(-segmentsSpan(time) / 2f, 0);
        for (int i = 0; i < time.length(); i++) {
            char ch = time.charAt(i);
            if (ch == ':') {
                disc(canvas, paint, 8, -12, 4, color);
                disc(canvas, paint, 8, 12, 4, color);
                canvas.translate(COLON_STEP, 0);
                continue;
            }
            int mask = segmentsFor(ch);
            for (int bit = 0; bit < 7; bit++) {
                if (!segmentOn(mask, bit)) {
                    continue;
                }
                if (bit == 0 || bit == 3 || bit == 6) {
                    float row = bit == 0 ? -26 : bit == 3 ? 26 : 0;
                    line(canvas, paint, 3, row, 31, row, 7, color);
                } else {
                    float column = bit < 3 ? 33 : 1;
                    float away = bit == 1 || bit == 5 ? -1 : 1;
                    line(canvas, paint, column, away * 2, column, away * 25, 7, color);
                }
            }
            if (slashed && ch == '0') {
                line(canvas, paint, 3, 21, 31, -21, 5, color);
            }
            canvas.translate(DIGIT_STEP, 0);
        }
        canvas.restore();
        return width;
    }

    // ---------------------------------------------------------------- brushes

    private static void disc(Canvas canvas, Paint paint, float cx, float cy, float radius, int color) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawCircle(cx, cy, radius, paint);
    }

    private static void line(Canvas canvas, Paint paint, float fromX, float fromY, float toX,
                             float toY, float width, int color) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        canvas.drawLine(fromX, fromY, toX, toY, paint);
    }

    private static void stroke(Canvas canvas, Paint paint, Path path, float width, int color) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }

    private static void fill(Canvas canvas, Paint paint, Path path, int color) {
        if (path == null) {
            return;
        }
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }

    /** Baseline at {@code y}, centred on {@code x}, exactly where the reference dial puts its text. */
    private static void label(Canvas canvas, Paint paint, String value, float x, float y,
                              float size, int color) {
        if (value == null || value.isEmpty()) {
            return;
        }
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(size);
        paint.setColor(color);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        canvas.drawText(value, x, y, paint);
    }

    /** A rectangle cut from the reference artwork, placed on the dial at its own aspect. */
    private static void artwork(Canvas canvas, Paint paint, Context context, int slot,
                                int left, int top, int right, int bottom, float x, float y,
                                float width) {
        Bitmap source = bitmapFor(context, slot);
        if (source == null || right <= left || bottom <= top || width <= 0f) {
            return;
        }
        float height = width * (bottom - top) / (float) (right - left);
        // The filter a face set to recolour the artwork has to survive the draw, so nothing here resets.
        paint.setStyle(Paint.Style.FILL);
        paint.setAntiAlias(true);
        paint.setFilterBitmap(true);
        paint.setStrokeWidth(0f);
        paint.setTextSkewX(0f);
        paint.setColor(WHITE);
        canvas.drawBitmap(source, new Rect(left, top, right, bottom),
                new RectF(x, y, x + width, y + height), paint);
    }

    private static Bitmap bitmapFor(Context context, int slot) {
        if (slot < 0 || slot >= ART_RES.length) {
            return null;
        }
        if (artCache[slot] == null && !artTried[slot]) {
            artTried[slot] = true;
            try {
                artCache[slot] = BitmapFactory.decodeResource(context.getResources(), ART_RES[slot]);
            } catch (Exception ignored) {
                artCache[slot] = null;
            }
        }
        return artCache[slot];
    }

    /** The staggered dots behind the two number dials. */
    private static Path dotGrid() {
        if (dotGrid == null) {
            dotGrid = new Path();
            for (int row = -15; row <= 15; row++) {
                for (int column = -15; column <= 15; column++) {
                    float x = column * 10 + (row % 2) * 5;
                    float y = row * 10;
                    if (x * x + y * y > 147f * 147f) {
                        continue;
                    }
                    dotGrid.addCircle(x, y, 4, Path.Direction.CW);
                }
            }
        }
        return dotGrid;
    }

    /** The honeycomb behind the red dial: the cells and their holes, cut once for every frame after. */
    private static Path[] hexWeave() {
        if (hexPaths == null) {
            Path cells = new Path();
            Path holes = new Path();
            for (int row = -7; row <= 7; row++) {
                for (int column = -8; column <= 8; column++) {
                    float x = column * 13 + (row % 2) * 6;
                    float y = row * 14;
                    if (x * x + y * y >= 11700f) {
                        continue;
                    }
                    cells.addCircle(x, y, 7, Path.Direction.CW);
                    holes.addCircle(x, y, 5, Path.Direction.CW);
                }
            }
            hexPaths = new Path[]{cells, holes};
        }
        return hexPaths;
    }

    private static ColorMatrixColorFilter graphite() {
        if (graphite == null) {
            graphite = new ColorMatrixColorFilter(new float[]{
                    -1, 1, 0, 0, 255,
                    -1, 1, 0, 0, 255,
                    -0.96f, 0.96f, 0, 0, 255,
                    0, 0, 0, 1, 0
            });
        }
        return graphite;
    }

    // ---------------------------------------------------------------- words

    /** The phone's language with Latin numerals, so a dial never shows two sets of digits. */
    private static Locale dialLocale() {
        Locale base = Locale.getDefault();
        try {
            return new Locale.Builder().setLocale(base).setExtension('u', "nu-latn").build();
        } catch (Exception ignored) {
            return base;
        }
    }

    /** A date or a day name in the language the phone is showing, kept as the dial prints it. */
    private static String pattern(String shape, Calendar calendar) {
        Locale locale = dialLocale();
        String cacheKey = shape + '@' + locale;
        SimpleDateFormat format = formats.get(cacheKey);
        if (format == null) {
            format = new SimpleDateFormat(shape, locale);
            formats.put(cacheKey, format);
        }
        format.setTimeZone(calendar.getTimeZone());
        return upper(format.format(calendar.getTime()));
    }

    /** The short numeric date in the order the phone's region writes it, not the order the photo did. */
    private static String numericDate(Calendar calendar) {
        try {
            String shape = android.text.format.DateFormat
                    .getBestDateTimePattern(dialLocale(), "Md");
            return pattern(shape, calendar);
        } catch (Exception ignored) {
            return pattern("MM/dd", calendar);
        }
    }
}
