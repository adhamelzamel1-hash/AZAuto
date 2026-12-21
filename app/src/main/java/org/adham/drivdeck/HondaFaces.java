package org.adham.drivdeck;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Calendar;
import java.util.Locale;

/**
 * The watch faces on the car screen. Each one is drawn rather than photographed, so it follows the
 * real clock, the real battery and the weather the app already has, and stays sharp at any card size.
 */
public final class HondaFaces {
    static final int RED = 0xFFE10613;
    static final int CARBON = 0xFF0A0C0E;
    static final int WEAVE = 0xFF171B1F;
    static final int CHROME = 0xFFD7DDE4;
    static final int INK = 0xFF141719;
    static final int PAPER = 0xFFFAFBFC;
    /** Segment indices: 0 top, 1 upper-left, 2 upper-right, 3 middle, 4 lower-left, 5 lower-right, 6 bottom. */
    private static final int[] DIGIT_SEGMENTS = {
            0b0111111, 0b0000110, 0b1011011, 0b1001111, 0b1100110,
            0b1101101, 0b1111101, 0b0001111, 0b1111111, 0b1101111
    };

    private static Bitmap carbonTile;
    private static Bitmap hexTile;

    private HondaFaces() {
    }

    // ---------------------------------------------------------------- pure maths

    /** Which of the seven segments a digit lights, as a bit mask. */
    public static int segmentsFor(char digit) {
        return digit >= '0' && digit <= '9' ? DIGIT_SEGMENTS[digit - '0'] : 0;
    }

    public static boolean segmentOn(int mask, int index) {
        return index >= 0 && index < 7 && (mask & (1 << index)) != 0;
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

    /** The time a face shows: 24-hour when the phone is set to it, otherwise 12-hour without a zero. */
    public static String clockText(Calendar calendar, boolean twentyFour) {
        String minute = String.format(Locale.US, "%02d", calendar.get(Calendar.MINUTE));
        if (twentyFour) {
            return String.format(Locale.US, "%02d:%s", calendar.get(Calendar.HOUR_OF_DAY), minute);
        }
        int hour = calendar.get(Calendar.HOUR);
        return (hour == 0 ? 12 : hour) + ":" + minute;
    }

    // ---------------------------------------------------------------- textures

    private static Bitmap carbon() {
        if (carbonTile != null) {
            return carbonTile;
        }
        int size = 12;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(CARBON);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 2; col++) {
                boolean alt = (row + col) % 2 == 0;
                paint.setColor(alt ? WEAVE : 0xFF111417);
                float x = col * 6;
                float y = row * 6;
                Path cell = new Path();
                if (alt) {
                    cell.moveTo(x, y + 6);
                    cell.lineTo(x + 6, y);
                    cell.lineTo(x + 6, y + 2);
                    cell.lineTo(x + 2, y + 6);
                    cell.close();
                    cell.moveTo(x, y + 2);
                    cell.lineTo(x + 2, y);
                    cell.lineTo(x + 6, y);
                    cell.lineTo(x, y + 6);
                    cell.close();
                } else {
                    cell.moveTo(x, y);
                    cell.lineTo(x + 6, y + 6);
                    cell.lineTo(x + 4, y + 6);
                    cell.lineTo(x, y + 2);
                    cell.close();
                    cell.moveTo(x + 4, y);
                    cell.lineTo(x + 6, y + 2);
                    cell.lineTo(x + 6, y + 6);
                    cell.lineTo(x, y);
                    cell.close();
                }
                canvas.drawPath(cell, paint);
            }
        }
        carbonTile = bitmap;
        return bitmap;
    }

    /** A seamless honeycomb tile, drawn wide enough that the lattice period lands on the edges. */
    private static Bitmap honeycomb() {
        if (hexTile != null) {
            return hexTile;
        }
        float a = 7f;
        float row = (float) (Math.sqrt(3) * a);
        int width = Math.round(3 * a);
        int height = Math.round(row);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xFF05070A);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(0xFF23282D);
        for (int col = -1; col <= 2; col++) {
            for (int r = -1; r <= 1; r++) {
                float cx = col * 1.5f * a;
                float cy = r * row + (col % 2 != 0 ? row / 2f : 0f);
                if (col < 0) {
                    cy = r * row + (Math.abs(col) % 2 != 0 ? row / 2f : 0f);
                }
                canvas.drawPath(hexagon(cx, cy, a), paint);
            }
        }
        hexTile = bitmap;
        return bitmap;
    }

    private static Path hexagon(float cx, float cy, float a) {
        Path path = new Path();
        for (int i = 0; i < 6; i++) {
            double angle = Math.toRadians(60 * i);
            float x = cx + (float) Math.cos(angle) * a;
            float y = cy + (float) Math.sin(angle) * a;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
        return path;
    }

    private static void fillCarbon(Canvas canvas, Paint paint, float cx, float cy, float r) {
        int save = canvas.save();
        Path circle = new Path();
        circle.addCircle(cx, cy, r, Path.Direction.CW);
        canvas.clipPath(circle);
        paint.reset();
        paint.setAntiAlias(false);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new android.graphics.BitmapShader(carbon(), Shader.TileMode.REPEAT,
                Shader.TileMode.REPEAT));
        canvas.drawRect(cx - r, cy - r, cx + r, cy + r, paint);
        canvas.restoreToCount(save);
        paint.setShader(null);
        paint.setAntiAlias(true);
    }

    // ---------------------------------------------------------------- brand mark

    /** The winged H plate from the mocks, drawn as a shape so it stays crisp at any size. */
    static void drawBadge(Canvas canvas, Paint paint, float cx, float cy, float height,
                          int shell, int inner) {
        float w = height * 1.18f;
        float h = height;
        float topInset = w * 0.10f;
        float bottomInset = w * 0.22f;
        float stroke = h * 0.14f;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(shell);
        Path plate = new Path();
        plate.moveTo(cx - w / 2f + topInset, cy - h / 2f);
        plate.lineTo(cx + w / 2f - topInset, cy - h / 2f);
        plate.quadTo(cx + w / 2f, cy - h / 2f, cx + w / 2f - bottomInset * 0.4f, cy - h * 0.18f);
        plate.lineTo(cx + w / 2f - bottomInset, cy + h / 2f);
        plate.lineTo(cx - w / 2f + bottomInset, cy + h / 2f);
        plate.lineTo(cx - w / 2f + bottomInset * 0.4f, cy - h * 0.18f);
        plate.quadTo(cx - w / 2f, cy - h / 2f, cx - w / 2f + topInset, cy - h / 2f);
        plate.close();
        canvas.drawPath(plate, paint);

        paint.setColor(inner);
        float iw = w - stroke * 2.6f;
        float ih = h - stroke * 2.2f;
        float iTop = iw * 0.10f;
        float iBottom = iw * 0.22f;
        Path hole = new Path();
        hole.moveTo(cx - iw / 2f + iTop, cy - ih / 2f);
        hole.lineTo(cx + iw / 2f - iTop, cy - ih / 2f);
        hole.lineTo(cx + iw / 2f - iBottom, cy + ih / 2f);
        hole.lineTo(cx - iw / 2f + iBottom, cy + ih / 2f);
        hole.close();
        canvas.drawPath(hole, paint);

        // The H itself: two legs that widen towards the top, joined by a bar.
        paint.setColor(shell);
        float legW = iw * 0.16f;
        float barH = ih * 0.20f;
        Path legs = new Path();
        addLeg(legs, cx - iw * 0.24f, cy, iw, ih, legW, true);
        addLeg(legs, cx + iw * 0.24f, cy, iw, ih, legW, false);
        canvas.drawPath(legs, paint);
        canvas.drawRect(cx - iw * 0.24f, cy - barH / 2f, cx + iw * 0.24f, cy + barH / 2f, paint);
    }

    private static void addLeg(Path path, float center, float cy, float iw, float ih,
                               float legW, boolean left) {
        float top = cy - ih * 0.42f;
        float bottom = cy + ih * 0.42f;
        float lean = iw * 0.03f;
        path.moveTo(center - legW / 2f - lean, top);
        path.lineTo(center + legW / 2f + lean, top);
        path.lineTo(center + legW / 2f, bottom);
        path.lineTo(center - legW / 2f, bottom);
        path.close();
    }

    static void drawWordmark(Canvas canvas, Paint paint, float cx, float cy, float unit,
                             int brand, int tagline) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        paint.setLetterSpacing(0.14f);
        paint.setTextSize(unit * 0.30f);
        paint.setColor(brand);
        canvas.drawText("HONDA", cx, cy, paint);
        paint.setLetterSpacing(0.02f);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setTextSize(unit * 0.115f);
        paint.setColor(tagline);
        canvas.drawText("The Power of Dreams", cx, cy + unit * 0.19f, paint);
    }

    // ---------------------------------------------------------------- segments

    private static void bar(Canvas canvas, Paint paint, float x, float y, float length,
                            boolean horizontal, float thickness) {
        float half = thickness / 2f;
        Path path = new Path();
        if (horizontal) {
            path.moveTo(x, y);
            path.lineTo(x + half, y - half);
            path.lineTo(x + length - half, y - half);
            path.lineTo(x + length, y);
            path.lineTo(x + length - half, y + half);
            path.lineTo(x + half, y + half);
        } else {
            path.moveTo(x, y);
            path.lineTo(x - half, y + half);
            path.lineTo(x - half, y + length - half);
            path.lineTo(x, y + length);
            path.lineTo(x + half, y + length - half);
            path.lineTo(x + half, y + half);
        }
        path.close();
        canvas.drawPath(path, paint);
    }

    /** Shrinks a glyph height until a segmented string fits the chord of the dial it sits on. */
    private static float fit(float wanted, float widest, float measured) {
        return measured <= widest || measured <= 0 ? wanted : wanted * widest / measured;
    }

    /** Width of a segmented string at a given glyph height, so a face can fit it to the dial. */
    public static float segmentsWidth(String text, float height, float gap) {        float digit = height * 0.58f;
        float dot = height * 0.20f;
        float width = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            width += c == ':' ? dot : c == ' ' ? digit * 0.5f : digit;
            if (i < text.length() - 1) {
                width += gap;
            }
        }
        return width;
    }

    /**
     * Segmented digits with the unlit segments left faintly showing, which is what makes a real
     * panel look like a panel instead of a font.
     */
    static float drawSegments(Canvas canvas, Paint paint, String text, float left, float top,
                              float height, int lit, int ghost) {
        float thickness = height * 0.16f;
        float digitWidth = height * 0.58f;
        float gap = height * 0.10f;
        float x = left;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ':') {
                float dot = thickness * 0.9f;
                float cx = x + dot;
                canvas.drawRect(cx - dot / 2f, top + height * 0.28f, cx + dot / 2f,
                        top + height * 0.28f + dot, paint);
                canvas.drawRect(cx - dot / 2f, top + height * 0.62f, cx + dot / 2f,
                        top + height * 0.62f + dot, paint);
                paint.setColor(lit);
                canvas.drawRect(cx - dot / 2f, top + height * 0.28f, cx + dot / 2f,
                        top + height * 0.28f + dot, paint);
                canvas.drawRect(cx - dot / 2f, top + height * 0.62f, cx + dot / 2f,
                        top + height * 0.62f + dot, paint);
                x += dot * 2f + gap;
                continue;
            }
            if (c == ' ') {
                x += digitWidth * 0.5f + gap;
                continue;
            }
            int mask = segmentsFor(c);
            for (int segment = 0; segment < 7; segment++) {
                paint.setColor(segmentOn(mask, segment) ? lit : ghost);
                switch (segment) {
                    case 0:
                        bar(canvas, paint, x, top + thickness / 2f, digitWidth, true, thickness);
                        break;
                    case 1:
                        bar(canvas, paint, x + thickness / 2f, top + thickness * 0.9f,
                                height / 2f - thickness * 1.4f, false, thickness);
                        break;
                    case 2:
                        bar(canvas, paint, x + digitWidth - thickness / 2f, top + thickness * 0.9f,
                                height / 2f - thickness * 1.4f, false, thickness);
                        break;
                    case 3:
                        bar(canvas, paint, x, top + height / 2f, digitWidth, true, thickness);
                        break;
                    case 4:
                        bar(canvas, paint, x + thickness / 2f, top + height / 2f + thickness * 0.5f,
                                height / 2f - thickness * 1.4f, false, thickness);
                        break;
                    case 5:
                        bar(canvas, paint, x + digitWidth - thickness / 2f,
                                top + height / 2f + thickness * 0.5f,
                                height / 2f - thickness * 1.4f, false, thickness);
                        break;
                    case 6:
                    default:
                        bar(canvas, paint, x, top + height - thickness / 2f, digitWidth, true,
                                thickness);
                        break;
                }
            }
            x += digitWidth + gap;
        }
        return x - left;
    }

    static float drawSegmentsCentered(Canvas canvas, Paint paint, String text, float cx, float top,
                                      float height, int lit, int ghost) {
        float width = segmentsWidth(text, height, height * 0.10f);
        return drawSegments(canvas, paint, text, cx - width / 2f, top, height, lit, ghost);
    }

    // ---------------------------------------------------------------- hands

    private static void hand(Canvas canvas, Paint paint, float cx, float cy, float angle,
                             float length, float tail, float width, int color, boolean pointed) {
        canvas.save();
        canvas.rotate(angle, cx, cy);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        Path path = new Path();
        if (pointed) {
            path.moveTo(cx - width / 2f, cy + tail);
            path.lineTo(cx - width * 0.32f, cy - length * 0.82f);
            path.lineTo(cx, cy - length);
            path.lineTo(cx + width * 0.32f, cy - length * 0.82f);
            path.lineTo(cx + width / 2f, cy + tail);
        } else {
            path.addRect(cx - width / 2f, cy - length, cx + width / 2f, cy + tail,
                    Path.Direction.CW);
        }
        path.close();
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    /** A needle that pivots on the middle of a gauge rather than on the dial. */
    private static void needle(Canvas canvas, Paint paint, float cx, float cy, float angle,
                               float length, float tail, float width, int color) {
        canvas.save();
        canvas.rotate(angle, cx, cy);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        Path path = new Path();
        path.moveTo(cx - width, cy + tail);
        path.lineTo(cx - width * 0.35f, cy - length);
        path.lineTo(cx + width * 0.35f, cy - length);
        path.lineTo(cx + width, cy + tail);
        path.close();
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    private static void triangle(Canvas canvas, Paint paint, float cx, float cy, float size,
                                 float angle, int color) {
        canvas.save();
        canvas.rotate(angle, cx, cy);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        Path path = new Path();
        path.moveTo(cx, cy + size);
        path.lineTo(cx - size * 0.75f, cy - size * 0.7f);
        path.lineTo(cx + size * 0.75f, cy - size * 0.7f);
        path.close();
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    private static void text(Canvas canvas, Paint paint, String value, float cx, float cy,
                             float size, int color, Typeface typeface, float spacing) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(size);
        paint.setColor(color);
        paint.setTypeface(typeface);
        paint.setLetterSpacing(spacing);
        canvas.drawText(value, cx, cy + size * 0.35f, paint);
        paint.setLetterSpacing(0f);
    }

    // ---------------------------------------------------------------- faces

    /**
     * The segmented panel from the mock: battery at the top, the brand under it, the time across the
     * middle, then the day and today's steps.
     */
    static void drawDash(Canvas canvas, Paint paint, float cx, float cy, float r,
                         Calendar calendar, WatchData data, boolean twentyFour, int accent) {
        fillCarbon(canvas, paint, cx, cy, r);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.012f);
        paint.setColor(0xFF05070A);
        canvas.drawCircle(cx, cy, r * 0.988f, paint);
        for (int i = 0; i < 12; i++) {
            double angle = Math.toRadians(i * 30);
            float x = cx + (float) Math.sin(angle) * r * 0.94f;
            float y = cy - (float) Math.cos(angle) * r * 0.94f;
            triangle(canvas, paint, x, y, r * 0.035f, (float) (i * 30), 0xFFE8EDF2);
        }

        text(canvas, paint, batteryLabel(data), cx, cy - r * 0.74f, r * 0.11f, accent,
                Typeface.create("sans-serif-medium", Typeface.BOLD), 0.04f);
        drawWordmark(canvas, paint, cx, cy - r * 0.46f, r * 0.62f, RED, 0xFF9AA6B2);

        String time = clockText(calendar, twentyFour);
        float height = fit(r * 0.40f, r * 1.24f, segmentsWidth(time, r * 0.40f, r * 0.04f));
        drawSegmentsCentered(canvas, paint, time, cx, cy - r * 0.26f, height,
                accent, withAlpha(accent, 0x1E));

        String day = upper(new java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault())
                .format(calendar.getTime()));
        text(canvas, paint, day, cx, cy + r * 0.34f, r * 0.115f, withAlpha(accent, 0xD8),
                Typeface.create("sans-serif-condensed", Typeface.BOLD), 0.10f);

        if (data.steps >= 0) {
            text(canvas, paint, String.valueOf(data.steps), cx, cy + r * 0.60f, r * 0.14f,
                    withAlpha(CHROME, 0xCC), Typeface.create("sans-serif-medium", Typeface.NORMAL),
                    0.06f);
        }
    }

    /**
     * The richer panel: a date band, the time down to the second, the two moments the sun crosses
     * the horizon, the brand, a gauge for the battery and the weather along the bottom.
     */
    static void drawField(Canvas canvas, Paint paint, float cx, float cy, float r,
                          Calendar calendar, WatchData data, boolean twentyFour, int accent) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF04060A);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        for (int ring = 0; ring < 3; ring++) {
            paint.setStrokeWidth(r * 0.006f);
            paint.setColor(withAlpha(CHROME, 0x30 - ring * 8));
            canvas.drawCircle(cx, cy, r * (0.99f - ring * 0.02f), paint);
        }

        String day = upper(new java.text.SimpleDateFormat("EEEE d MMMM", Locale.getDefault())
                .format(calendar.getTime()));
        text(canvas, paint, day, cx, cy - r * 0.72f, r * 0.085f, 0xFFB7C2CD,
                Typeface.create("sans-serif-condensed", Typeface.BOLD), 0.08f);
        if (data.steps >= 0) {
            text(canvas, paint, "STEPS " + data.steps, cx, cy - r * 0.54f,
                    r * 0.08f, withAlpha(accent, 0xCC),
                    Typeface.create("sans-serif-medium", Typeface.NORMAL), 0.04f);
        }

        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        int minute = calendar.get(Calendar.MINUTE);
        int second = calendar.get(Calendar.SECOND);
        String clock = twentyFour
                ? String.format(Locale.US, "%02d:%02d:%02d", hour, minute, second)
                : String.format(Locale.US, "%d:%02d:%02d", hour % 12 == 0 ? 12 : hour % 12,
                        minute, second);
        float height = fit(r * 0.28f, r * 1.50f, segmentsWidth(clock, r * 0.28f, r * 0.028f));
        drawSegmentsCentered(canvas, paint, clock, cx, cy - r * 0.40f, height, accent,
                withAlpha(accent, 0x1A));

        if (data.sunrise != null || data.sunset != null) {
            String sun = (data.sunrise == null ? "--:--" : data.sunrise)
                    + "   /   " + (data.sunset == null ? "--:--" : data.sunset);
            text(canvas, paint, sun, cx, cy + r * 0.06f, r * 0.12f, 0xFFDCE4EC,
                    Typeface.create("sans-serif-medium", Typeface.NORMAL), 0.04f);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFC94D);
            canvas.drawCircle(cx - r * 0.46f, cy + r * 0.105f, r * 0.042f, paint);
            paint.setColor(0xFF8FB7E8);
            canvas.drawCircle(cx + r * 0.44f, cy + r * 0.105f, r * 0.042f, paint);
        }

        drawBadge(canvas, paint, cx, cy + r * 0.32f, r * 0.18f, CHROME, 0xFF04060A);
        text(canvas, paint, "HONDA", cx, cy + r * 0.52f, r * 0.105f, RED,
                Typeface.create("sans-serif-condensed", Typeface.BOLD), 0.16f);

        if (data.battery >= 0) {
            gauge(canvas, paint, cx - r * 0.60f, cy + r * 0.28f, r * 0.19f,
                    data.battery / 100.0, "BATT", String.valueOf(data.battery) + "%", accent);
        }

        String sky = weatherLine(data);
        if (sky != null) {
            text(canvas, paint, sky, cx, cy + r * 0.74f, r * 0.095f, 0xFFDCE4EC,
                    Typeface.create("sans-serif-condensed", Typeface.BOLD), 0.06f);
        }
    }

    /** Place, sky and temperature on one line, so the bottom of the dial stays inside its chord. */
    private static String weatherLine(WatchData data) {
        StringBuilder line = new StringBuilder();
        appendWeather(line, data.place);
        appendWeather(line, data.condition);
        appendWeather(line, data.temperature);
        return line.length() == 0 ? null : line.toString();
    }

    private static void appendWeather(StringBuilder line, String part) {
        if (part == null || part.trim().isEmpty()) {
            return;
        }
        if (line.length() > 0) {
            line.append("  ·  ");
        }
        line.append(part.trim());
    }

    /** The white dial: a knurled bezel with minute numbers, triangle markers and the plate at 12. */
    static void drawTrack(Canvas canvas, Paint paint, float cx, float cy, float r,
                          Calendar calendar, WatchData data) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF22262A);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setColor(PAPER);
        canvas.drawCircle(cx, cy, r * 0.80f, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.006f);
        paint.setColor(0xFF9AA3AD);
        canvas.drawCircle(cx, cy, r * 0.995f, paint);
        canvas.drawCircle(cx, cy, r * 0.80f, paint);
        for (int i = 0; i < 60; i++) {
            double angle = Math.toRadians(i * 6);
            boolean five = i % 5 == 0;
            if (five) {
                triangle(canvas, paint, cx + (float) Math.sin(angle) * r * 0.955f,
                        cy - (float) Math.cos(angle) * r * 0.955f, r * 0.024f, i * 6,
                        i == 0 ? RED : 0xFFB8C1CB);
            } else {
                paint.reset();
                paint.setAntiAlias(true);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(r * 0.006f);
                paint.setColor(0xFF7A828B);
                canvas.drawLine(cx + (float) Math.sin(angle) * r * 0.945f,
                        cy - (float) Math.cos(angle) * r * 0.945f,
                        cx + (float) Math.sin(angle) * r * 0.985f,
                        cy - (float) Math.cos(angle) * r * 0.985f, paint);
            }
        }
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(r * 0.072f);
        paint.setColor(0xFFE4E9EE);
        for (int n = 5; n <= 55; n += 5) {
            if (n == 30) {
                continue;
            }
            double angle = Math.toRadians(n * 6);
            canvas.drawText(String.valueOf(n),
                    cx + (float) Math.sin(angle) * r * 0.885f,
                    cy - (float) Math.cos(angle) * r * 0.885f + r * 0.025f, paint);
        }

        for (int i = 0; i < 12; i++) {
            double angle = Math.toRadians(i * 30);
            triangle(canvas, paint, cx + (float) Math.sin(angle) * r * 0.70f,
                    cy - (float) Math.cos(angle) * r * 0.70f, r * 0.030f, i * 30, INK);
        }

        drawBadge(canvas, paint, cx, cy - r * 0.34f, r * 0.26f, 0xFFB9C2CB, PAPER);
        text(canvas, paint, "HONDA", cx, cy - r * 0.10f, r * 0.15f, INK,
                Typeface.create("sans-serif-condensed", Typeface.BOLD), 0.18f);
        if (data.battery >= 0) {
            text(canvas, paint, data.battery + "%", cx - r * 0.46f, cy + r * 0.06f, r * 0.09f,
                    0xFF3A4148, Typeface.create("sans-serif-medium", Typeface.NORMAL), 0.02f);
        }
        text(canvas, paint, new java.text.SimpleDateFormat("M/d", Locale.getDefault())
                .format(calendar.getTime()), cx + r * 0.46f, cy + r * 0.06f, r * 0.09f,
                0xFF3A4148, Typeface.create("sans-serif-medium", Typeface.NORMAL), 0.02f);
        if (data.steps >= 0) {
            text(canvas, paint, String.valueOf(data.steps), cx, cy + r * 0.58f, r * 0.10f,
                    0xFF3A4148, Typeface.create("sans-serif-medium", Typeface.NORMAL), 0.06f);
        }

        float hourAngle = handAngle(calendar.get(Calendar.HOUR)
                + calendar.get(Calendar.MINUTE) / 60f, 12f);
        float minuteAngle = handAngle(calendar.get(Calendar.MINUTE)
                + calendar.get(Calendar.SECOND) / 60f, 60f);
        float secondAngle = handAngle(calendar.get(Calendar.SECOND), 60f);
        hand(canvas, paint, cx, cy, hourAngle, r * 0.42f, r * 0.07f, r * 0.055f, INK, true);
        hand(canvas, paint, cx, cy, minuteAngle, r * 0.62f, r * 0.08f, r * 0.036f, INK, true);
        hand(canvas, paint, cx, cy, secondAngle, r * 0.66f, r * 0.14f, r * 0.012f, RED, false);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(INK);
        canvas.drawCircle(cx, cy, r * 0.045f, paint);
        paint.setColor(PAPER);
        canvas.drawCircle(cx, cy, r * 0.018f, paint);
    }

    /** The sport dial: a red scale, honeycomb centre, block markers, a battery gauge and seconds. */
    static void drawSport(Canvas canvas, Paint paint, float cx, float cy, float r,
                          Calendar calendar, WatchData data) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF06080A);
        canvas.drawCircle(cx, cy, r, paint);

        paint.setShader(new android.graphics.BitmapShader(honeycomb(), Shader.TileMode.REPEAT,
                Shader.TileMode.REPEAT));
        canvas.drawCircle(cx, cy, r * 0.80f, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.055f);
        paint.setColor(RED);
        canvas.drawCircle(cx, cy, r * 0.9725f, paint);
        for (int i = 0; i < 60; i++) {
            boolean five = i % 5 == 0;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(r * (five ? 0.012f : 0.006f));
            paint.setColor(five ? 0xFFE8EDF2 : withAlpha(RED, 0xBB));
            double angle = Math.toRadians(i * 6);
            canvas.drawLine(cx + (float) Math.sin(angle) * r * 0.885f,
                    cy - (float) Math.cos(angle) * r * 0.885f,
                    cx + (float) Math.sin(angle) * r * (five ? 0.940f : 0.922f),
                    cy - (float) Math.cos(angle) * r * (five ? 0.940f : 0.922f), paint);
        }

        for (int i = 0; i < 12; i++) {
            if (i == 0) {
                continue;
            }
            double angle = Math.toRadians(i * 30);
            canvas.save();
            canvas.rotate((float) (i * 30), cx, cy);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(i % 3 == 0 ? 0xFFF2F5F8 : withAlpha(0xFFF2F5F8, 0xDD));
            float w = r * (i % 3 == 0 ? 0.055f : 0.035f);
            float len = r * (i % 3 == 0 ? 0.115f : 0.085f);
            canvas.drawRoundRect(new RectF(cx - w / 2f, cy - r * 0.86f, cx + w / 2f,
                    cy - r * 0.86f + len), w / 3f, w / 3f, paint);
            canvas.restore();
        }

        drawBadge(canvas, paint, cx, cy - r * 0.60f, r * 0.20f, RED, 0xFF06080A);

        if (data.battery >= 0) {
            subDial(canvas, paint, cx - r * 0.52f, cy - r * 0.05f, r * 0.26f, data.battery);
        }

        int second = calendar.get(Calendar.SECOND);
        text(canvas, paint, upper(new java.text.SimpleDateFormat("EEE", Locale.getDefault())
                .format(calendar.getTime())), cx + r * 0.52f, cy - r * 0.02f, r * 0.11f,
                0xFFE8EDF2, Typeface.create("sans-serif-condensed", Typeface.BOLD), 0.10f);
        text(canvas, paint, new java.text.SimpleDateFormat("d/M", Locale.getDefault())
                .format(calendar.getTime()), cx + r * 0.52f, cy + r * 0.16f, r * 0.09f,
                withAlpha(CHROME, 0xAA), Typeface.create("sans-serif-medium", Typeface.NORMAL),
                0.06f);
        text(canvas, paint, String.format(Locale.US, "%02d", second), cx, cy + r * 0.66f,
                r * 0.15f, 0xFFE8EDF2, Typeface.create("sans-serif-medium", Typeface.NORMAL),
                0.08f);

        float hourAngle = handAngle(calendar.get(Calendar.HOUR)
                + calendar.get(Calendar.MINUTE) / 60f, 12f);
        float minuteAngle = handAngle(calendar.get(Calendar.MINUTE)
                + calendar.get(Calendar.SECOND) / 60f, 60f);
        skeleton(canvas, paint, cx, cy, hourAngle, r * 0.46f, r * 0.075f, 0xFFF2F5F8);
        skeleton(canvas, paint, cx, cy, minuteAngle, r * 0.70f, r * 0.062f, 0xFFF2F5F8);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFE8EDF2);
        canvas.drawCircle(cx, cy, r * 0.055f, paint);
        paint.setColor(INK);
        canvas.drawCircle(cx, cy, r * 0.022f, paint);
    }

    /** The wide baton hands the sport dial uses: a body with a slot cut along it. */
    private static void skeleton(Canvas canvas, Paint paint, float cx, float cy, float angle,
                                 float length, float width, int color) {
        canvas.save();
        canvas.rotate(angle, cx, cy);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        RectF body = new RectF(cx - width / 2f, cy - length, cx + width / 2f, cy + width * 0.9f);
        Path path = new Path();
        path.addRoundRect(body, width * 0.35f, width * 0.35f, Path.Direction.CW);
        Path slot = new Path();
        slot.addRoundRect(new RectF(cx - width * 0.16f, cy - length * 0.78f,
                cx + width * 0.16f, cy - length * 0.18f), width * 0.16f, width * 0.16f,
                Path.Direction.CW);
        path.op(slot, Path.Op.DIFFERENCE);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    /** The 0-100 dial on the left of the sport face, which carries the battery here. */
    private static void subDial(Canvas canvas, Paint paint, float cx, float cy, float r,
                                int percent) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF0A0D10);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.10f);
        paint.setColor(RED);
        RectF arc = new RectF(cx - r * 0.86f, cy - r * 0.86f, cx + r * 0.86f, cy + r * 0.86f);
        canvas.drawArc(arc, 120f, 300f, false, paint);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setTextSize(r * 0.24f);
        paint.setColor(0xFFC9D2DB);
        for (int value = 0; value <= 100; value += 20) {
            float angle = 120f + 300f * value / 100f;
            double radians = Math.toRadians(angle);
            canvas.drawText(String.valueOf(value),
                    cx + (float) Math.cos(radians) * r * 0.62f,
                    cy + (float) Math.sin(radians) * r * 0.62f + r * 0.08f, paint);
        }
        needle(canvas, paint, cx, cy, 120f + 300f * (float) fraction(percent, 100),
                r * 0.78f, r * 0.18f, r * 0.06f, RED);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFE8EDF2);
        canvas.drawCircle(cx, cy, r * 0.10f, paint);
    }

    /** The round gauge on the field face: a sweep for the battery and the number inside it. */
    private static void gauge(Canvas canvas, Paint paint, float cx, float cy, float r,
                              double level, String caption, String value, int accent) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.10f);
        paint.setColor(withAlpha(CHROME, 0x2A));
        RectF arc = new RectF(cx - r, cy - r, cx + r, cy + r);
        canvas.drawArc(arc, 135f, 270f, false, paint);
        paint.setColor(accent);
        canvas.drawArc(arc, 135f, 270f * (float) level, false, paint);
        text(canvas, paint, value, cx, cy + r * 0.05f, r * 0.42f, 0xFFE8EDF2,
                Typeface.create("sans-serif-medium", Typeface.NORMAL), 0f);
        text(canvas, paint, caption, cx, cy + r * 0.62f, r * 0.26f, withAlpha(CHROME, 0x99),
                Typeface.create("sans-serif", Typeface.NORMAL), 0.08f);
    }

    private static String batteryLabel(WatchData data) {
        if (data.battery < 0) {
            return data.charging ? "…" : "";
        }
        return data.battery + "%";
    }

    static String upper(String value) {
        return value == null ? "" : value.toUpperCase(Locale.getDefault());
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }
}
