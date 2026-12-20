package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public final class CarClockView extends View {
    public interface Listener {
        void onClockChanged();
    }

    private static final String[] THEME_NAMES = {
            "Midnight", "Ember", "Forest", "Ocean", "Mono", "Rose", "Gold", "Violet", "Clear"
    };
    private static final int THEME_CLEAR = 8;
    private static final int[] THEME_BG_TOP = {
            0xFF0B1220, 0xFF201305, 0xFF0B1B10, 0xFF081625,
            0xFF161616, 0xFF1F0A14, 0xFF1C1606, 0xFF150C24,
            0x00000000
    };
    private static final int[] THEME_BG_BOTTOM = {
            0xFF060A13, 0xFF0C0703, 0xFF050D07, 0xFF040B14,
            0xFF0A0A0A, 0xFF0D0408, 0xFF0D0A03, 0xFF090512,
            0x00000000
    };
    private static final int[] THEME_ACCENT = {
            0xFF3DDCFF, 0xFFFFB454, 0xFF5DFF9E, 0xFF4D9BFF,
            0xFFE5E7EB, 0xFFFF6E8F, 0xFFF5C542, 0xFFB388FF,
            0xFF7DE9FF
    };
    private static final int[] THEME_TEXT = {
            0xFFE8F2FF, 0xFFFFF2E0, 0xFFE6FFF0, 0xFFE6F0FF,
            0xFFF5F5F5, 0xFFFFE8EE, 0xFFFFF7DF, 0xFFF1E9FF,
            0xFFFFFFFF
    };
    private static final int[] THEME_MUTED = {
            0xFF7A8CA6, 0xFF9A7A55, 0xFF6E937A, 0xFF5F7BA6,
            0xFF8A8A8A, 0xFF9E6577, 0xFF9C8355, 0xFF8770A8,
            0xFFC3CFDD
    };

    private static final int[] DAY_BG_TOP = {
            0xFFF7FAFF, 0xFFFFF8EF, 0xFFF4FBF5, 0xFFF5F9FF,
            0xFFFCFCFC, 0xFFFFF7F9, 0xFFFFFCF2, 0xFFF9F6FF,
            0x00000000
    };
    private static final int[] DAY_BG_BOTTOM = {
            0xFFE3EDF9, 0xFFFBE8D3, 0xFFDDF0E1, 0xFFDEEAFA,
            0xFFE8E8E8, 0xFFFADDE4, 0xFFF6ECC9, 0xFFECE4FB,
            0x00000000
    };
    private static final int[] DAY_ACCENT = {
            0xFF0369A1, 0xFFB45309, 0xFF047857, 0xFF1D4ED8,
            0xFF111827, 0xFFBE123C, 0xFFA16207, 0xFF6D28D9,
            0xFF0369A1
    };
    private static final int DAY_TEXT = 0xFF0B1220;
    private static final int DAY_MUTED = 0xFF47576E;

    private static final String[] ANALOG_FACES = {
            "Classic", "Minimal", "Roman", "Pilot", "Rings", "Neon",
            "Baton", "Sunburst", "24 Hour", "Sector"
    };
    private static final String[] DIGITAL_FACES = {
            "Bold", "Minimal", "Seconds", "Stacked",
            "Terminal", "Wide", "Day Arc", "Column"
    };
    /** The only face that needs a software layer, because a shadow layer cannot be GPU drawn. */
    private static final int NEON_FACE = 5;
    private static final int TWENTY_FOUR_FACE = 8;
    private static final int SECTOR_FACE = 9;

    private static final String PREFS = "car_clock";
    private static final String KEY_ANALOG = "analog";
    private static final String KEY_ANALOG_FACE = "analog_face";
    private static final String KEY_DIGITAL_FACE = "digital_face";
    private static final String KEY_THEME = "theme";
    private static final String KEY_VISIBLE = "visible";

    /** What the head unit shows where the clock lives. */
    public static final int STYLE_HIDDEN = 0;
    public static final int STYLE_ANALOG = 1;
    public static final int STYLE_DIGITAL = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Calendar calendar = Calendar.getInstance();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("EEE d MMM", Locale.getDefault());
    private final SharedPreferences prefs;
    private final float density;
    private Listener listener;
    private boolean analog = true;
    private int analogFace;
    private int digitalFace;
    private int theme;
    private boolean ticking;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            scheduleNext();
        }
    };

    public CarClockView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        analog = prefs.getBoolean(KEY_ANALOG, true);
        analogFace = Math.floorMod(prefs.getInt(KEY_ANALOG_FACE, 0), ANALOG_FACES.length);
        digitalFace = Math.floorMod(prefs.getInt(KEY_DIGITAL_FACE, 0), DIGITAL_FACES.length);
        theme = Math.floorMod(prefs.getInt(KEY_THEME, 0), THEME_NAMES.length);
        setClickable(true);
        setOnClickListener(v -> nextFace());
        refreshLayerType();
    }

    /** The phone menu writes the same keys, so the head unit follows it without a restart. */
    private final SharedPreferences.OnSharedPreferenceChangeListener sync =
            (source, key) -> reload();

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        prefs.registerOnSharedPreferenceChangeListener(sync);
        ticking = true;
        scheduleNext();
    }

    @Override
    protected void onDetachedFromWindow() {
        prefs.unregisterOnSharedPreferenceChangeListener(sync);
        ticking = false;
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void reload() {
        boolean wasAnalog = analog;
        analog = prefs.getBoolean(KEY_ANALOG, true);
        analogFace = Math.floorMod(prefs.getInt(KEY_ANALOG_FACE, 0), ANALOG_FACES.length);
        digitalFace = Math.floorMod(prefs.getInt(KEY_DIGITAL_FACE, 0), DIGITAL_FACES.length);
        theme = Math.floorMod(prefs.getInt(KEY_THEME, 0), THEME_NAMES.length);
        if (wasAnalog != analog) {
            refreshLayerType();
        }
        changed();
    }

    public static int style(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_VISIBLE, true)) {
            return STYLE_HIDDEN;
        }
        return prefs.getBoolean(KEY_ANALOG, true) ? STYLE_ANALOG : STYLE_DIGITAL;
    }

    public static void setStyle(Context context, int style) {
        SharedPreferences.Editor editor =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putBoolean(KEY_VISIBLE, style != STYLE_HIDDEN);
        if (style == STYLE_ANALOG) {
            editor.putBoolean(KEY_ANALOG, true);
        } else if (style == STYLE_DIGITAL) {
            editor.putBoolean(KEY_ANALOG, false);
        }
        editor.apply();
    }

    /**
     * Hiding the clock touches only the visibility key, so the face it had before comes back when
     * the arrangement screen shows it again.
     */
    public static void setVisible(Context context, boolean visible) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_VISIBLE, visible).apply();
    }

    public static String[] facesFor(int style) {        return style == STYLE_DIGITAL ? DIGITAL_FACES : ANALOG_FACES;
    }

    public static int faceIndex(Context context, int style) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String[] faces = facesFor(style);
        return Math.floorMod(prefs.getInt(style == STYLE_DIGITAL
                ? KEY_DIGITAL_FACE : KEY_ANALOG_FACE, 0), faces.length);
    }

    public static void setFaceIndex(Context context, int style, int index) {
        String[] faces = facesFor(style);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(style == STYLE_DIGITAL ? KEY_DIGITAL_FACE : KEY_ANALOG_FACE,
                        Math.max(0, Math.min(faces.length - 1, index)))
                .apply();
    }

    public static String[] themes() {
        return THEME_NAMES.clone();
    }

    public static int themeIndex(Context context) {
        return Math.floorMod(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .getInt(KEY_THEME, 0), THEME_NAMES.length);
    }

    public static void setThemeIndex(Context context, int index) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_THEME, Math.max(0, Math.min(THEME_NAMES.length - 1, index)))
                .apply();
    }

    /** The colour a theme is drawn with in the phone menu, so the rows read as swatches. */
    public static int themeSwatch(Context context, int index) {
        int i = Math.max(0, Math.min(THEME_NAMES.length - 1, index));
        return Theme.isDark(context) ? THEME_ACCENT[i] : DAY_ACCENT[i];
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean isAnalog() {
        return analog;
    }

    public String modeLabel() {
        return getContext().getString(analog
                ? R.string.car_clock_analog : R.string.car_clock_digital);
    }

    public String faceName() {
        return analog ? ANALOG_FACES[analogFace] : DIGITAL_FACES[digitalFace];
    }

    public String themeName() {
        return THEME_NAMES[theme];
    }

    public void toggleMode() {
        analog = !analog;
        persist();
        changed();
    }

    public void nextFace() {
        if (analog) {
            analogFace = (analogFace + 1) % ANALOG_FACES.length;
        } else {
            digitalFace = (digitalFace + 1) % DIGITAL_FACES.length;
        }
        persist();
        refreshLayerType();
        changed();
    }

    public void nextTheme() {
        theme = (theme + 1) % THEME_NAMES.length;
        persist();
        changed();
    }

    private void changed() {
        invalidate();
        if (listener != null) {
            listener.onClockChanged();
        }
    }

    private void persist() {
        prefs.edit()
                .putBoolean(KEY_ANALOG, analog)
                .putInt(KEY_ANALOG_FACE, analogFace)
                .putInt(KEY_DIGITAL_FACE, digitalFace)
                .putInt(KEY_THEME, theme)
                .apply();
    }

    private void refreshLayerType() {
        setLayerType(analog && analogFace == NEON_FACE ? LAYER_TYPE_SOFTWARE : LAYER_TYPE_HARDWARE, null);
    }

    private void scheduleNext() {
        if (!ticking) {
            return;
        }
        long now = System.currentTimeMillis();
        handler.postDelayed(tick, 1000L - now % 1000L);
    }

    private float dp(float value) {
        return value * density;
    }

    private int accent() {
        return Theme.isDark(getContext()) ? THEME_ACCENT[theme] : DAY_ACCENT[theme];
    }

    private int textColor() {
        return Theme.isDark(getContext()) ? THEME_TEXT[theme] : DAY_TEXT;
    }

    private int muted() {
        return Theme.isDark(getContext()) ? THEME_MUTED[theme] : DAY_MUTED;
    }

    private int bgTop() {
        if (theme == THEME_CLEAR) {
            return 0x00000000;
        }
        return Theme.isDark(getContext())
                ? withAlpha(THEME_BG_TOP[theme], 0xE8) : withAlpha(DAY_BG_TOP[theme], 0xF0);
    }

    private int bgBottom() {
        if (theme == THEME_CLEAR) {
            return 0x00000000;
        }
        return Theme.isDark(getContext())
                ? withAlpha(THEME_BG_BOTTOM[theme], 0xE8) : withAlpha(DAY_BG_BOTTOM[theme], 0xF0);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        calendar.setTimeInMillis(System.currentTimeMillis());
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        RectF bounds = new RectF(0, 0, w, h);
        float radius = dp(16);
        paint.reset();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, h,
                bgTop(), bgBottom(), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bounds, radius, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(withAlpha(accent(), 0x38));
        canvas.drawRoundRect(new RectF(dp(0.5f), dp(0.5f), w - dp(0.5f), h - dp(0.5f)),
                radius, radius, paint);
        if (analog) {
            drawAnalog(canvas, w, h);
        } else {
            drawDigital(canvas, w, h);
        }
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private void drawAnalog(Canvas canvas, float w, float h) {
        float cx = w / 2f;
        float cy = h / 2f;
        float radius = Math.min(w, h) / 2f - dp(14);
        int hour = calendar.get(Calendar.HOUR);
        int minute = calendar.get(Calendar.MINUTE);
        int second = calendar.get(Calendar.SECOND);
        float secondFloat = second + calendar.get(Calendar.MILLISECOND) / 1000f;

        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.2f));
        paint.setColor(withAlpha(accent(), 0x44));
        canvas.drawCircle(cx, cy, radius, paint);

        switch (analogFace) {
            case 1:
                drawMinimalDial(canvas, cx, cy, radius);
                break;
            case 2:
                drawRomanDial(canvas, cx, cy, radius);
                break;
            case 3:
                drawPilotDial(canvas, cx, cy, radius);
                break;
            case 4:
                drawRingsDial(canvas, cx, cy, radius);
                break;
            case 5:
                drawNeonDial(canvas, cx, cy, radius);
                break;
            case 6:
                drawBatonDial(canvas, cx, cy, radius);
                break;
            case 7:
                drawSunburstDial(canvas, cx, cy, radius);
                break;
            case 8:
                drawDayNightDial(canvas, cx, cy, radius);
                break;
            case 9:
                drawSectorDial(canvas, cx, cy, radius, secondFloat);
                break;
            case 0:
            default:
                drawClassicDial(canvas, cx, cy, radius);
                break;
        }

        boolean neon = analogFace == NEON_FACE;
        boolean sector = analogFace == SECTOR_FACE;

        float hourAngle = analogFace == TWENTY_FOUR_FACE
                ? (calendar.get(Calendar.HOUR_OF_DAY) + minute / 60f) * 15f
                : (hour + minute / 60f) * 30f;
        float minuteAngle = (minute + second / 60f) * 6f;
        float secondAngle = secondFloat * 6f;

        if (neon) {
            paint.setShadowLayer(dp(7), 0, 0, withAlpha(accent(), 0xCC));
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(textColor());
        paint.setStrokeWidth(dp(6.5f));
        canvas.drawLine(cx, cy, cx + (float) Math.sin(Math.toRadians(hourAngle)) * radius * 0.48f,
                cy - (float) Math.cos(Math.toRadians(hourAngle)) * radius * 0.48f, paint);
        paint.setStrokeWidth(dp(4.2f));
        paint.setColor(neon ? accent() : textColor());
        canvas.drawLine(cx, cy, cx + (float) Math.sin(Math.toRadians(minuteAngle)) * radius * 0.70f,
                cy - (float) Math.cos(Math.toRadians(minuteAngle)) * radius * 0.70f, paint);
        if (!sector) {
            paint.setStrokeWidth(dp(1.8f));
            paint.setColor(accent());
            float tail = radius * 0.16f;
            canvas.drawLine(cx - (float) Math.sin(Math.toRadians(secondAngle)) * tail,
                    cy + (float) Math.cos(Math.toRadians(secondAngle)) * tail,
                    cx + (float) Math.sin(Math.toRadians(secondAngle)) * radius * 0.82f,
                    cy - (float) Math.cos(Math.toRadians(secondAngle)) * radius * 0.82f, paint);
        }
        paint.setShadowLayer(0, 0, 0, 0);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent());
        canvas.drawCircle(cx, cy, dp(3.6f), paint);
        paint.setColor(withAlpha(0xFF000000, 0x66));
        canvas.drawCircle(cx, cy, dp(1.6f), paint);
    }

    private void drawClassicDial(Canvas canvas, float cx, float cy, float radius) {
        for (int i = 0; i < 60; i++) {
            boolean major = i % 5 == 0;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(major ? dp(2.4f) : dp(1f));
            paint.setColor(major
                    ? (i % 15 == 0 ? accent() : withAlpha(textColor(), 0xCC))
                    : withAlpha(muted(), 0x77));
            float angle = (float) Math.toRadians(i * 6);
            float inner = radius - (major ? dp(11) : dp(6));
            float outer = radius - dp(2.5f);
            canvas.drawLine(cx + (float) Math.sin(angle) * inner,
                    cy - (float) Math.cos(angle) * inner,
                    cx + (float) Math.sin(angle) * outer,
                    cy - (float) Math.cos(angle) * outer, paint);
        }
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(textColor(), 0xCC));
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(radius * 0.11f);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int n = 1; n <= 12; n++) {
            float angle = (float) Math.toRadians(n * 30);
            float r = radius * 0.78f;
            float x = cx + (float) Math.sin(angle) * r;
            float y = cy - (float) Math.cos(angle) * r + radius * 0.037f;
            canvas.drawText(String.valueOf(n), x, y, paint);
        }
    }

    private void drawMinimalDial(Canvas canvas, float cx, float cy, float radius) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 12; i++) {
            float angle = (float) Math.toRadians(i * 30);
            float r = radius - dp(6);
            boolean cardinal = i % 3 == 0;
            paint.setColor(cardinal ? accent() : withAlpha(muted(), 0x99));
            canvas.drawCircle(cx + (float) Math.sin(angle) * r,
                    cy - (float) Math.cos(angle) * r,
                    cardinal ? dp(3.2f) : dp(1.8f), paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(withAlpha(muted(), 0x44));
        canvas.drawCircle(cx, cy, radius * 0.86f, paint);
    }

    private void drawRomanDial(Canvas canvas, float cx, float cy, float radius) {
        String[] numerals = {"XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI"};
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create("serif", Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 12; i++) {
            float angle = (float) Math.toRadians(i * 30);
            float r = radius * 0.74f;
            float x = cx + (float) Math.sin(angle) * r;
            float y = cy - (float) Math.cos(angle) * r;
            boolean big = i % 3 == 0;
            paint.setTextSize(radius * (big ? 0.15f : 0.10f));
            paint.setColor(big ? accent() : withAlpha(textColor(), 0xBB));
            canvas.drawText(numerals[i], x, y + paint.getTextSize() * 0.34f, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(withAlpha(accent(), 0x55));
        canvas.drawCircle(cx, cy, radius * 0.88f, paint);
    }

    private void drawPilotDial(Canvas canvas, float cx, float cy, float radius) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 60; i++) {
            boolean major = i % 5 == 0;
            if (!major && i % 5 != 2 && i % 5 != 3) {
                continue;
            }
            paint.setStrokeWidth(major ? dp(2.6f) : dp(1.2f));
            paint.setColor(major ? withAlpha(textColor(), 0xDD) : withAlpha(muted(), 0x88));
            float angle = (float) Math.toRadians(i * 6);
            float inner = radius - dp(major ? 12 : 7);
            float outer = radius - dp(3);
            canvas.drawLine(cx + (float) Math.sin(angle) * inner,
                    cy - (float) Math.cos(angle) * inner,
                    cx + (float) Math.sin(angle) * outer,
                    cy - (float) Math.cos(angle) * outer, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent());
        float r = radius * 0.80f;
        float top = cy - r;
        android.graphics.Path marker = new android.graphics.Path();
        marker.moveTo(cx, top - dp(4));
        marker.lineTo(cx - dp(6), top + dp(6));
        marker.lineTo(cx + dp(6), top + dp(6));
        marker.close();
        canvas.drawPath(marker, paint);
        paint.setColor(withAlpha(accent(), 0x99));
        canvas.drawCircle(cx - dp(4), cy + r, dp(1.6f), paint);
        canvas.drawCircle(cx + dp(4), cy + r, dp(1.6f), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.4f));
        paint.setColor(withAlpha(textColor(), 0x33));
        canvas.drawCircle(cx, cy, radius * 0.6f, paint);
    }

    private void drawRingsDial(Canvas canvas, float cx, float cy, float radius) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        RectF arc = new RectF(cx - radius + dp(4), cy - radius + dp(4),
                cx + radius - dp(4), cy + radius - dp(4));
        paint.setStrokeWidth(dp(2));
        paint.setColor(withAlpha(accent(), 0x66));
        canvas.drawArc(arc, -90f, 120f, false, paint);
        paint.setColor(withAlpha(muted(), 0x55));
        canvas.drawArc(arc, 45f, 150f, false, paint);
        paint.setStrokeWidth(dp(1.2f));
        RectF inner = new RectF(cx - radius * 0.8f, cy - radius * 0.8f,
                cx + radius * 0.8f, cy + radius * 0.8f);
        paint.setColor(withAlpha(textColor(), 0x33));
        canvas.drawCircle(cx, cy, radius * 0.8f, paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 12; i++) {
            float angle = (float) Math.toRadians(i * 30);
            float r = radius * 0.74f;
            boolean cardinal = i % 3 == 0;
            paint.setColor(cardinal ? accent() : withAlpha(muted(), 0xAA));
            canvas.drawCircle(cx + (float) Math.sin(angle) * r,
                    cy - (float) Math.cos(angle) * r,
                    cardinal ? dp(2.8f) : dp(1.6f), paint);
        }
    }

    private void drawNeonDial(Canvas canvas, float cx, float cy, float radius) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int ring = 0; ring < 2; ring++) {
            paint.setShadowLayer(dp(8), 0, 0, withAlpha(accent(), 0xAA));
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(withAlpha(accent(), ring == 0 ? 0xCC : 0x66));
            canvas.drawCircle(cx, cy, radius - dp(2 + ring * 6), paint);
        }
        paint.setShadowLayer(dp(5), 0, 0, withAlpha(accent(), 0x99));
        paint.setStrokeWidth(dp(2));
        for (int i = 0; i < 12; i++) {
            float angle = (float) Math.toRadians(i * 30);
            float inner = radius - dp(12);
            float outer = radius - dp(7);
            paint.setColor(i % 3 == 0 ? accent() : withAlpha(accent(), 0x88));
            canvas.drawLine(cx + (float) Math.sin(angle) * inner,
                    cy - (float) Math.cos(angle) * inner,
                    cx + (float) Math.sin(angle) * outer,
                    cy - (float) Math.cos(angle) * outer, paint);
        }
        paint.setShadowLayer(0, 0, 0, 0);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(radius * 0.10f);
        paint.setColor(withAlpha(accent(), 0xCC));
        canvas.drawText(String.format(Locale.US, "%02d:%02d",
                calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE)),
                cx, cy + radius * 0.55f, paint);
    }

    /** Applied markers: solid batons, heaviest at the cardinals. */
    private void drawBatonDial(Canvas canvas, float cx, float cy, float radius) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 12; i++) {
            boolean cardinal = i % 3 == 0;
            float length = radius * (cardinal ? 0.20f : 0.11f);
            float width = dp(cardinal ? 4.4f : 2.2f);
            float mid = radius - length / 2f - dp(2.5f);
            paint.setColor(cardinal ? accent() : withAlpha(textColor(), 0xA8));
            canvas.save();
            canvas.rotate(i * 30f, cx, cy);
            canvas.drawRoundRect(new RectF(cx - width / 2f, cy - mid - length / 2f,
                            cx + width / 2f, cy - mid + length / 2f),
                    width / 2f, width / 2f, paint);
            canvas.restore();
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(withAlpha(muted(), 0x55));
        canvas.drawCircle(cx, cy, radius * 0.90f, paint);
    }

    /** Fine spokes fanning from the middle, longest every quarter hour. */
    private void drawSunburstDial(Canvas canvas, float cx, float cy, float radius) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 60; i++) {
            boolean cardinal = i % 15 == 0;
            boolean five = i % 5 == 0;
            float angle = (float) Math.toRadians(i * 6);
            float inner = radius * (cardinal ? 0.22f : five ? 0.56f : 0.74f);
            float outer = radius - dp(3);
            paint.setStrokeWidth(dp(cardinal ? 2.4f : five ? 1.2f : 0.6f));
            paint.setColor(cardinal ? withAlpha(accent(), 0xD8)
                    : five ? withAlpha(textColor(), 0x99) : withAlpha(muted(), 0x55));
            canvas.drawLine(cx + (float) Math.sin(angle) * inner,
                    cy - (float) Math.cos(angle) * inner,
                    cx + (float) Math.sin(angle) * outer,
                    cy - (float) Math.cos(angle) * outer, paint);
        }
    }

    /** A 24-hour scale, so the hour hand takes a whole day to come round. */
    private void drawDayNightDial(Canvas canvas, float cx, float cy, float radius) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 24; i++) {
            boolean major = i % 6 == 0;
            float angle = (float) Math.toRadians(i * 15);
            paint.setStrokeWidth(dp(major ? 2.6f : i % 2 == 0 ? 1.2f : 0.7f));
            paint.setColor(major ? accent()
                    : withAlpha(muted(), i % 2 == 0 ? 0xAA : 0x55));
            float inner = radius - dp(major ? 11 : 6);
            float outer = radius - dp(2.5f);
            canvas.drawLine(cx + (float) Math.sin(angle) * inner,
                    cy - (float) Math.cos(angle) * inner,
                    cx + (float) Math.sin(angle) * outer,
                    cy - (float) Math.cos(angle) * outer, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(radius * 0.085f);
        paint.setColor(withAlpha(textColor(), 0xCC));
        for (int n = 0; n < 24; n += 6) {
            float angle = (float) Math.toRadians(n * 15);
            float r = radius * 0.78f;
            canvas.drawText(String.format(Locale.US, "%02d", n),
                    cx + (float) Math.sin(angle) * r,
                    cy - (float) Math.cos(angle) * r + radius * 0.03f, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.4f));
        RectF arc = new RectF(cx - radius * 0.6f, cy - radius * 0.6f,
                cx + radius * 0.6f, cy + radius * 0.6f);
        paint.setColor(withAlpha(accent(), 0x66));
        canvas.drawArc(arc, 180f, 180f, false, paint);
        paint.setColor(withAlpha(muted(), 0x55));
        canvas.drawArc(arc, 0f, 180f, false, paint);
    }

    /** Three rings: how far the day, the hour and the minute have run. */
    private void drawSectorDial(Canvas canvas, float cx, float cy, float radius,
                                float secondFloat) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        int dayMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
        float[] progress = {
                dayMinutes / 1440f,
                (calendar.get(Calendar.MINUTE) + secondFloat / 60f) / 60f,
                secondFloat / 60f
        };
        float[] rings = {1f, 0.85f, 0.70f};
        float[] widths = {dp(4.5f), dp(3f), dp(1.8f)};
        int[] colors = {withAlpha(accent(), 0xE0), withAlpha(textColor(), 0x88),
                withAlpha(muted(), 0x99)};
        for (int i = 0; i < 3; i++) {
            float r = radius * rings[i] - widths[i] / 2f;
            RectF ring = new RectF(cx - r, cy - r, cx + r, cy + r);
            paint.setStrokeWidth(widths[i]);
            paint.setColor(withAlpha(muted(), 0x22));
            canvas.drawArc(ring, 0f, 360f, false, paint);
            paint.setColor(colors[i]);
            canvas.drawArc(ring, -90f, progress[i] * 360f, false, paint);
        }
    }

    private void drawDigital(Canvas canvas, float w, float h) {
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        int minute = calendar.get(Calendar.MINUTE);
        int second = calendar.get(Calendar.SECOND);
        String hh = String.format(Locale.US, "%02d", hour);
        String mm = String.format(Locale.US, "%02d", minute);
        String ss = String.format(Locale.US, "%02d", second);
        String date = dateFormat.format(calendar.getTime());
        float cx = w / 2f;

        paint.reset();
        paint.setAntiAlias(true);
        paint.setTextAlign(Paint.Align.CENTER);

        switch (digitalFace) {
            case 1: {
                paint.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
                paint.setTextSize(Math.min(w, h) * 0.26f);
                paint.setColor(textColor());
                canvas.drawText(hh + ":" + mm, cx, h / 2f, paint);
                paint.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
                paint.setTextSize(Math.min(w, h) * 0.075f);
                paint.setColor(withAlpha(muted(), 0xDD));
                canvas.drawText(date, cx, h / 2f + Math.min(w, h) * 0.16f, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlpha(accent(), 0x77));
                canvas.drawCircle(cx, h * 0.22f, dp(2.2f), paint);
                break;
            }
            case 2: {
                paint.setTypeface(Typeface.MONOSPACE);
                paint.setTextSize(Math.min(w, h) * 0.185f);
                paint.setColor(textColor());
                String sep = second % 2 == 0 ? ":" : " ";
                String line = hh + sep + mm + sep + ss;
                canvas.drawText(line, cx, h / 2f, paint);
                paint.setTextSize(Math.min(w, h) * 0.062f);
                paint.setColor(withAlpha(accent(), 0xCC));
                canvas.drawText(date.toUpperCase(Locale.getDefault()), cx,
                        h / 2f + Math.min(w, h) * 0.145f, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlpha(accent(), 0x55));
                canvas.drawRoundRect(new RectF(cx - w * 0.22f, h / 2f - Math.min(w, h) * 0.10f,
                        cx + w * 0.22f, h / 2f - Math.min(w, h) * 0.095f),
                        dp(1), dp(1), paint);
                break;
            }
            case 3: {
                paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                paint.setTextSize(Math.min(w, h) * 0.30f);
                paint.setColor(textColor());
                canvas.drawText(hh, cx, h * 0.40f, paint);
                paint.setColor(accent());
                canvas.drawText(mm, cx, h * 0.40f + Math.min(w, h) * 0.30f, paint);
                paint.setTypeface(Typeface.MONOSPACE);
                paint.setTextSize(Math.min(w, h) * 0.07f);
                paint.setColor(withAlpha(muted(), 0xEE));
                canvas.drawText(ss + "  ·  " + date, cx,
                        h * 0.40f + Math.min(w, h) * 0.30f + Math.min(w, h) * 0.115f, paint);
                break;
            }
            case 4: {
                float unit = Math.min(w, h);
                paint.setTypeface(Typeface.MONOSPACE);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlpha(accent(), 0x14));
                canvas.drawRoundRect(new RectF(w * 0.08f, h * 0.18f, w * 0.92f, h * 0.82f),
                        dp(9), dp(9), paint);
                paint.setTextSize(unit * 0.20f);
                paint.setColor(textColor());
                canvas.drawText(hh + (second % 2 == 0 ? ":" : "\u00B7") + mm, cx, h * 0.48f, paint);
                paint.setTextSize(unit * 0.072f);
                paint.setColor(withAlpha(accent(), 0xDD));
                String stamp = date.toUpperCase(Locale.getDefault()) + " " + ss;
                float stampWidth = paint.measureText(stamp);
                canvas.drawText(stamp, cx, h * 0.68f, paint);
                if (second % 2 == 0) {
                    paint.setColor(withAlpha(accent(), 0xAA));
                    canvas.drawRect(cx + stampWidth / 2f + dp(3), h * 0.635f,
                            cx + stampWidth / 2f + dp(3) + unit * 0.045f, h * 0.685f, paint);
                }
                break;
            }
            case 5: {
                float size = Math.min(h * 0.40f, w * 0.20f);
                String line = hh + ":" + mm;
                paint.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
                paint.setTextSize(size);
                float limit = w * 0.86f;
                float measured = paint.measureText(line);
                if (measured > limit) {
                    paint.setTextSize(size * limit / measured);
                }
                paint.setColor(textColor());
                canvas.drawText(line, cx, h * 0.50f, paint);
                float bar = w * 0.58f;
                float barTop = h * 0.62f;
                paint.setColor(withAlpha(muted(), 0x33));
                canvas.drawRoundRect(new RectF(cx - bar / 2f, barTop, cx + bar / 2f, barTop + dp(3)),
                        dp(1.5f), dp(1.5f), paint);
                paint.setColor(accent());
                float reached = cx - bar / 2f + bar * second / 60f;
                canvas.drawRoundRect(new RectF(cx - bar / 2f, barTop, Math.max(cx - bar / 2f + dp(1),
                        reached), barTop + dp(3)), dp(1.5f), dp(1.5f), paint);
                paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                paint.setTextSize(Math.min(w, h) * 0.072f);
                paint.setColor(withAlpha(muted(), 0xEE));
                canvas.drawText(date, cx, h * 0.78f, paint);
                break;
            }
            case 6: {
                float dayMinutes = hour * 60 + minute + second / 60f;
                float progress = dayMinutes / 1440f;
                float r = Math.min(w * 0.36f, h * 0.44f);
                RectF arc = new RectF(cx - r, h * 0.56f - r, cx + r, h * 0.56f + r);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(dp(3.2f));
                paint.setColor(withAlpha(muted(), 0x33));
                canvas.drawArc(arc, 180f, 180f, false, paint);
                paint.setColor(accent());
                canvas.drawArc(arc, 180f, 180f * progress, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                paint.setTextSize(Math.min(w, h) * 0.22f);
                paint.setColor(textColor());
                canvas.drawText(hh + ":" + mm, cx, h * 0.50f, paint);
                paint.setTextSize(Math.min(w, h) * 0.065f);
                paint.setColor(withAlpha(accent(), 0xCC));
                canvas.drawText(Math.round(progress * 100) + "%", cx, h * 0.62f, paint);
                paint.setColor(withAlpha(muted(), 0xEE));
                canvas.drawText(date, cx, h * 0.76f, paint);
                break;
            }
            case 7: {
                float unit = Math.min(w, h);
                String[] parts = {hh, mm, ss};
                String[] labels = {"HRS", "MIN", "SEC"};
                float column = w / 3f;
                for (int i = 0; i < 3; i++) {
                    float x = column * (i + 0.5f);
                    paint.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
                    paint.setTextSize(unit * 0.23f);
                    paint.setColor(i == 2 ? accent() : textColor());
                    canvas.drawText(parts[i], x, h * 0.48f, paint);
                    paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                    paint.setTextSize(unit * 0.055f);
                    paint.setColor(withAlpha(muted(), 0xCC));
                    canvas.drawText(labels[i], x, h * 0.62f, paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                paint.setColor(withAlpha(muted(), 0x33));
                for (int i = 1; i < 3; i++) {
                    canvas.drawLine(column * i, h * 0.28f, column * i, h * 0.66f, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setTextSize(unit * 0.062f);
                paint.setColor(withAlpha(accent(), 0xCC));
                canvas.drawText(date, cx, h * 0.80f, paint);
                break;
            }
            case 0:
            default: {
                paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                paint.setTextSize(Math.min(w, h) * 0.30f);
                paint.setColor(textColor());
                canvas.drawText(hh + ":" + mm, cx, h * 0.44f, paint);
                paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                paint.setTextSize(Math.min(w, h) * 0.08f);
                paint.setColor(withAlpha(accent(), 0xDD));
                canvas.drawText(ss + "  ·  " + date, cx, h * 0.44f + Math.min(w, h) * 0.12f, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(accent());
                canvas.drawRoundRect(new RectF(cx - w * 0.18f, h * 0.44f + Math.min(w, h) * 0.16f,
                        cx + w * 0.18f, h * 0.44f + Math.min(w, h) * 0.175f),
                        dp(2), dp(2), paint);
                break;
            }
        }
    }
}
