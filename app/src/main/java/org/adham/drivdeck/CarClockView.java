package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.View;

import java.util.Calendar;

/**
 * The clock on the car screen. The faces are the ones drawn from the reference dials, and each one
 * runs on the real clock: hands that move with the minute, a date that turns over at midnight, the
 * battery as the phone reports it and the weather the app last saw.
 */
public final class CarClockView extends View {
    private static final int[] THEME_ACCENT = {
            0xFFAEE7F5, 0xFFFFB454, 0xFF5DFF9E, 0xFF4D9BFF,
            0xFFE5E7EB, 0xFFFF6E8F, 0xFFF5C542, 0xFFB388FF,
            0xFF7DE9FF
    };

    /** The dials with hands, then the dials with numbers; FACE_LABELS lists them in the same order. */
    private static final int ANALOG_FACE_COUNT = HondaFaces.ANALOG_FACES.length;
    private static final int DIGITAL_FACE_COUNT = HondaFaces.DIGITAL_FACES.length;
    /** The names a person sees, in the language the phone is set to, in the order of the two lists. */
    private static final int[] FACE_LABELS = {
            R.string.clock_face_classic, R.string.clock_face_sport,
            R.string.clock_face_numeral, R.string.clock_face_ticks, R.string.clock_face_hours,
            R.string.clock_face_bright, R.string.clock_face_ivory,
            R.string.clock_face_pointed_text,
            R.string.clock_face_wing, R.string.clock_face_ice, R.string.clock_face_power,
            R.string.clock_face_plain, R.string.clock_face_stacked, R.string.clock_face_plate,
            R.string.clock_face_minute_bar, R.string.clock_face_split_dot,
            R.string.clock_face_seconds
    };
    private static final int[] THEME_LABELS = {
            R.string.clock_theme_midnight, R.string.clock_theme_ember, R.string.clock_theme_forest,
            R.string.clock_theme_ocean, R.string.clock_theme_mono, R.string.clock_theme_rose,
            R.string.clock_theme_gold, R.string.clock_theme_violet, R.string.clock_theme_clear
    };

    private static final String PREFS = "car_clock";
    private static final String KEY_ANALOG = "analog";
    private static final String KEY_ANALOG_FACE = "analog_face";
    private static final String KEY_DIGITAL_FACE = "digital_face";
    private static final String KEY_THEME = "theme";
    private static final String KEY_VISIBLE = "visible";
    /** Bumped when the faces change, so an old index cannot land on an unrelated new dial. */
    private static final String KEY_FACE_GEN = "face_generation";
    private static final int FACE_GENERATION = 3;

    /** What the head unit shows where the clock lives. */
    public static final int STYLE_HIDDEN = 0;
    public static final int STYLE_ANALOG = 1;
    public static final int STYLE_DIGITAL = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Calendar calendar = Calendar.getInstance();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SharedPreferences prefs;
    private final float density;
    private final StepTracker steps;
    private boolean analog = true;
    private int analogFace;
    private int digitalFace;
    private int theme;
    private boolean ticking;
    private boolean twentyFour;
    /** Set only by the preview: a clock format that has been chosen but not saved yet. */
    private Boolean previewTwentyFour;
    /** Off in the phone preview, which draws the dial without asking the sensors anything. */
    private boolean liveSensors = true;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            calendar.setTimeInMillis(System.currentTimeMillis());
            if (liveSensors && calendar.get(Calendar.SECOND) == 0) {
                WatchData.refresh(getContext(), CarClockView.this::postInvalidate);
            }
            scheduleNext();
        }
    };

    public CarClockView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        migrate(prefs);
        steps = new StepTracker(context, this::postInvalidate);
        twentyFour = CarDisplayPrefs.use24Hour(context);
        analog = prefs.getBoolean(KEY_ANALOG, true);
        analogFace = Math.floorMod(prefs.getInt(KEY_ANALOG_FACE, 0), ANALOG_FACE_COUNT);
        digitalFace = Math.floorMod(prefs.getInt(KEY_DIGITAL_FACE, 0), DIGITAL_FACE_COUNT);
        theme = Math.floorMod(prefs.getInt(KEY_THEME, 0), THEME_ACCENT.length);
        setClickable(true);
        setOnClickListener(v -> nextFace());
    }

    /**
     * The faces are a different set from the ones that shipped first, so the index somebody saved
     * means nothing until it is placed on this list.
     */
    private static void migrate(SharedPreferences prefs) {
        if (prefs.getInt(KEY_FACE_GEN, 1) == FACE_GENERATION) {
            return;
        }
        prefs.edit()
                .putInt(KEY_ANALOG_FACE, 0)
                .putInt(KEY_DIGITAL_FACE, 0)
                .putInt(KEY_FACE_GEN, FACE_GENERATION)
                .apply();
    }

    /** The phone menu writes the same keys, so the head unit follows it without a restart. */
    private final SharedPreferences.OnSharedPreferenceChangeListener sync =
            (source, key) -> reload();

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        prefs.registerOnSharedPreferenceChangeListener(sync);
        ticking = true;
        if (liveSensors) {
            steps.start(getContext());
            WatchData.refresh(getContext(), this::postInvalidate);
        }
        scheduleNext();
    }

    @Override
    protected void onDetachedFromWindow() {
        prefs.unregisterOnSharedPreferenceChangeListener(sync);
        ticking = false;
        steps.stop();
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void reload() {
        migrate(prefs);
        twentyFour = CarDisplayPrefs.use24Hour(getContext());
        analog = prefs.getBoolean(KEY_ANALOG, true);
        analogFace = Math.floorMod(prefs.getInt(KEY_ANALOG_FACE, 0), ANALOG_FACE_COUNT);
        digitalFace = Math.floorMod(prefs.getInt(KEY_DIGITAL_FACE, 0), DIGITAL_FACE_COUNT);
        theme = Math.floorMod(prefs.getInt(KEY_THEME, 0), THEME_ACCENT.length);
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

    private static int faceCount(int style) {
        return style == STYLE_DIGITAL ? DIGITAL_FACE_COUNT : ANALOG_FACE_COUNT;
    }

    /** The dial names for the picker, in the language the phone is showing. */
    public static String[] faceLabels(Context context, int style) {
        int first = style == STYLE_DIGITAL ? ANALOG_FACE_COUNT : 0;
        String[] labels = new String[faceCount(style)];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = context.getString(FACE_LABELS[first + i]);
        }
        return labels;
    }

    public static int faceIndex(Context context, int style) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        migrate(prefs);
        return Math.floorMod(prefs.getInt(style == STYLE_DIGITAL
                ? KEY_DIGITAL_FACE : KEY_ANALOG_FACE, 0), faceCount(style));
    }

    public static void setFaceIndex(Context context, int style, int index) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(style == STYLE_DIGITAL ? KEY_DIGITAL_FACE : KEY_ANALOG_FACE,
                        Math.max(0, Math.min(faceCount(style) - 1, index)))
                .apply();
    }

    /** The theme names for the picker, in the language the phone is showing. */
    public static String[] themeLabels(Context context) {
        String[] labels = new String[THEME_LABELS.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = context.getString(THEME_LABELS[i]);
        }
        return labels;
    }

    public static int themeIndex(Context context) {
        return Math.floorMod(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .getInt(KEY_THEME, 0), THEME_ACCENT.length);
    }

    public static void setThemeIndex(Context context, int index) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_THEME, Math.max(0, Math.min(THEME_ACCENT.length - 1, index)))
                .apply();
    }

    /**
     * Draws the dial in a style that has only been chosen, not saved, for the screen that previews
     * the dashboard. A real change to the stored keys still takes over the moment it arrives.
     */
    public void previewStyle(int style) {
        if (style == STYLE_ANALOG || style == STYLE_DIGITAL) {
            analog = style == STYLE_ANALOG;
            changed();
        }
    }

    /** Draws the dial in a format that has only been chosen, for the dashboard preview. */
    public void previewClockFormat(String format) {
        if (CarDisplayPrefs.CLOCK_12.equals(format)) {
            previewTwentyFour = Boolean.FALSE;
        } else if (CarDisplayPrefs.CLOCK_24.equals(format)) {
            previewTwentyFour = Boolean.TRUE;
        } else {
            previewTwentyFour = null;
        }
        changed();
    }

    /**
     * The phone preview draws the dial but does not wake the sensors for it: what the car's steps
     * and battery are is the head unit's business, and a preview has no reason to ask.
     */
    public void setLiveSensors(boolean live) {
        liveSensors = live;
        if (!live) {
            steps.stop();
        }
        invalidate();
    }

    /** Tapping the dial on the head unit walks through the dials of the current style. */
    public void nextFace() {        if (analog) {
            analogFace = (analogFace + 1) % ANALOG_FACE_COUNT;
        } else {
            digitalFace = (digitalFace + 1) % DIGITAL_FACE_COUNT;
        }
        persist();
        changed();
    }

    private void changed() {
        invalidate();
    }

    private void persist() {
        prefs.edit()
                .putBoolean(KEY_ANALOG, analog)
                .putInt(KEY_ANALOG_FACE, analogFace)
                .putInt(KEY_DIGITAL_FACE, digitalFace)
                .putInt(KEY_THEME, theme)
                .putInt(KEY_FACE_GEN, FACE_GENERATION)
                .apply();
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

    /** The colour the digital panels light up with; the analog dials keep their own. */
    private int accent() {
        return THEME_ACCENT[theme];
    }

    @Override
    protected void onDraw(Canvas canvas) {
        calendar.setTimeInMillis(System.currentTimeMillis());
        twentyFour = previewTwentyFour != null
                ? previewTwentyFour : CarDisplayPrefs.use24Hour(getContext());
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float cx = w / 2f;
        float cy = h / 2f;
        float dial = Math.min(w, h) / 2f - dp(4);
        if (dial <= 0) {
            return;
        }
        int save = canvas.save();
        Path clip = new Path();
        clip.addCircle(cx, cy, dial, Path.Direction.CW);
        canvas.clipPath(clip);
        int[] ids = analog ? HondaFaces.ANALOG_FACES : HondaFaces.DIGITAL_FACES;
        int face = ids[Math.floorMod(analog ? analogFace : digitalFace, ids.length)];
        HondaFaces.drawFace(getContext(), canvas, paint, face, calendar, cx, cy, dial,
                WatchData.current(), twentyFour, accent());
        canvas.restoreToCount(save);
    }
}
