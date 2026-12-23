package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Calendar;
import java.util.Random;

/**
 * Driving scene for the car home: the Honda ZR-V rolling on a moving road under a sky that
 * follows the live weather code. Everything is drawn on a fixed 460x220 stage that is
 * letterboxed into whatever size the head unit gives the view, so the composition never shifts.
 */
public final class CarSceneView extends View {
    private static final float STAGE_WIDTH = 460f;
    private static final float STAGE_HEIGHT = 220f;
    /** The side profile inside the car atlas, and the wheel axles drawn on top of it. */
    private static final Rect SIDE_VIEW = new Rect(0, 570, 1024, 1009);
    private static final int[] WHEEL_X = {217, 824};
    private static final int WHEEL_Y = 902;
    private static final int WHEEL_RADIUS = 69;
    private static final float CAR_SCALE = 0.19f;
    /** Stage x of the car centre: the home layout keeps the right panel clear, the left is a card. */
    private static final float CAR_ANCHOR = 360f;
    /** Lamps in the side profile: the front cluster points left, the rear one sits at the tail. */
    private static final float HEADLIGHT_X = 78f;
    private static final float HEADLIGHT_Y = 786f;
    private static final float TAILLIGHT_X = 946f;
    private static final float TAILLIGHT_Y = 738f;
    private static final float CAR_TOP = 189f - 990f * CAR_SCALE;
    private static final float BEAM_LEN = 190f;
    /** The sun crosses right to left and peaks above the ridges at local noon. */
    private static final float LUMINARY_RIGHT = 430f;
    private static final float LUMINARY_SPAN = 400f;
    private static final float ARC_BASE = 104f;
    private static final float ARC_LIFT = 70f;
    private static final int FRAME_DELAY_MS = 33;
    /** What the plate says instead of a number, for a car whose GPS has gone quiet. */
    private static final String NO_READING = "—";

    private static final int SUN = 1;
    private static final int RAIN = 2;
    private static final int CLOUD = 3;
    private static final int SNOW = 4;
    private static final int NIGHT = 5;
    private static final int DUST = 6;
    private static final int FOG = 7;
    private static final int STORM = 8;

    /**
     * Road pixels per metre travelled, tuned so a real 100 km/h scrolls exactly the way the fixed
     * cruise used to, which keeps the scene looking the same the moment live driving is switched on.
     */
    private static final float PX_PER_METRE = 126f / 27.8f;
    private static final double CRUISE_KMH = 100.0;
    /** Spacing of the roadside trees, and how much slower they move than the tarmac. */
    private static final float TREE_SPACING = 74f;
    private static final float TREE_PARALLAX = 0.62f;
    private static final int SIGN_X = 424;
    private static final int SIGN_Y = 34;
    private static final int SIGN_RADIUS = 21;
    /** The sign may be moved and resized from the arrangement editor, but never over the road. */
    private static final float SIGN_MAX_RADIUS = 48f;

    /** Passing surprises, so the stage is never the same drive twice. */
    private static final int NOTHING = 0;
    private static final int BIRDS = 1;
    private static final int PLANE = 2;
    private static final int LEAF = 3;
    private static final int BUTTERFLY = 4;
    private static final int BALLOON = 5;
    private static final int METEOR = 6;

    private static final int[] RIDGE_COLORS = {0x66263c52, 0x99506978, 0xff26384c};
    private static final int ROAD = 0xff172334;
    private static final int ROAD_EDGE = 0xff8696a9;

    private static Bitmap carAtlas;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path ridge = new Path();
    private final Path wheel = new Path();
    private final Path beam = new Path();
    private final Path disc = new Path();

    private long epoch = SystemClock.uptimeMillis();
    private int style = SUN;
    private boolean daytime = true;
    private double sceneLatitude = Double.NaN;
    private float dustLevel;
    private int shaderStyle = -1;
    private Shader skyShader;
    private Shader beamShader;
    private Shader lampShader;
    private Shader tailShader;
    private Shader poolShader;
    private Shader tailPoolShader;
    private boolean animate = true;
    private final Random ambientRandom = new Random();
    private int ambientKind = NOTHING;
    private int ambientCount = 1;
    private float ambientStart;
    private float ambientSpan = 1f;
    private float ambientNextAt = 8f;
    private float ambientY;
    private float ambientSeed;
    private float ambientDir = 1f;
    private float effectSpeed = 1f;
    private float effectDensity = 1f;
    private float effectOverlay = 1f;
    private boolean effectsDraw = true;
    private boolean effectsAnimate = true;
    private int forcedStyle = -1;
    private int weatherCode;
    private double weatherDust;

    /**
     * The car's own reading, which the driving monitor hands to the scene. Asking whether the
     * reading is still arriving is what lets the plate admit it has nothing rather than repeat the
     * last number it was given, or the zero it returns for a car it cannot see.
     */
    public interface SpeedSource {
        double kmh();

        default boolean hasFix() {
            return true;
        }
    }

    private boolean live;
    private float travel;
    private long lastFrameAt;
    private double shownKmh = CRUISE_KMH;
    private boolean speedFresh;
    private int speedLimit;
    private boolean showSpeed;
    private boolean overLimit;
    private double sceneLongitude = Double.NaN;
    /** The arrangement editor's slot for the sign, plus the padding that grid is drawn with. */
    private int[] signSlot;
    private int signInset;
    /** Taken off the home by the car editor, which leaves the reading and the warning running. */
    private boolean signHidden;
    private float stageScale = 1f;
    private float stageDx;
    private float stageDy;
    private final int[] signBox = new int[4];
    private final float[] signAt = new float[3];
    /** The plate and its readout as the last frame drew them, in view pixels, ready to be tapped. */
    private Runnable signTap;
    private boolean signDrawn;
    private float signLeft;
    private float signTop;
    private float signRight;
    private float signBottom;

    public CarSceneView(Context context) {
        super(context);
        scheduleAmbient();
    }

    /**
     * Chooses the sky from a WMO weather code, whether it is daytime and the airborne dust.
     * The place puts the sun and the moon where they really are, if the scene is following the car.
     */
    public void setWeather(int code, boolean isDay, double dust, double latitude,
                           double longitude) {
        daytime = isDay;
        sceneLatitude = latitude;
        sceneLongitude = longitude;
        dustLevel = WeatherCodes.dustStrength(dust);
        weatherCode = code;
        weatherDust = dust;
        applyStyle();
        invalidate();
    }

    /**
     * How the weather should be painted here, taken from the same numbers the phone card uses. The
     * road keeps its own motion: these sliders are about the sky, not about how far the car has gone.
     */
    public void apply(WeatherSettings.Presentation next) {
        if (next == null) {
            return;
        }
        effectSpeed = next.speed;
        effectDensity = next.density;
        effectOverlay = next.overlay;
        effectsDraw = next.particles;
        effectsAnimate = next.animate;
        forcedStyle = next.scene == null ? -1 : styleFor(next.scene, daytime);
        applyStyle();
        invalidate();
    }

    /** The sky the weather says, unless the user named one, in which case the weather waits. */
    private void applyStyle() {
        int next = forcedStyle >= 0 ? forcedStyle : styleFor(weatherCode, daytime, weatherDust);
        if (next == style) {
            return;
        }
        style = next;
        epoch = SystemClock.uptimeMillis();
        ambientKind = NOTHING;
        scheduleAmbient();
    }

    /** The scene a hand-picked weather of the user's is drawn as. */
    static int styleFor(WeatherCodes.Scene scene, boolean isDay) {
        switch (scene) {
            case SUNNY:
                return isDay ? SUN : NIGHT;
            case CLOUDS:
            case CLOUDY_NIGHT:
                return CLOUD;
            case NIGHT:
                return NIGHT;
            case FOG:
                return FOG;
            case DUST:
                return DUST;
            case RAIN_LIGHT:
            case RAIN_HEAVY:
                return RAIN;
            case SNOW:
                return SNOW;
            case THUNDER:
                return STORM;
            default:
                return isDay ? SUN : NIGHT;
        }
    }

    /** Scene seconds for the sky, with the user's speed in them and none at all when it is held still. */
    private float weatherTime(float t) {
        return !effectsDraw || !effectsAnimate ? 0f : t * effectSpeed;
    }

    /** How much of a weather layer is left once the user has moved the opacity. */
    private int veil(int color) {
        int alpha = Math.round(Color.alpha(color) * effectOverlay);
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    /** A count of falling or drifting things, thinned but never emptied by the density slider. */
    private int scaled(int base) {
        return Math.max(1, Math.min(base, Math.round(base * effectDensity)));
    }

    /** Stops the frame loop while the head unit is showing another screen. */
    public void setAnimated(boolean animated) {
        animate = animated;
        lastFrameAt = 0;
        invalidate();
    }

    /**
     * Turns the scene onto the real car: the road, the wheels and the trees move by the metres the
     * car has covered, the sky is placed by the actual sun, and the lamps come on at dusk. The
     * reading itself arrives from outside, because a head unit that has stopped drawing this view
     * is still a car that is moving.
     */
    public void setLive(boolean live) {
        this.live = live;
        this.lastFrameAt = 0;
        if (!live) {
            speedFresh = false;
            shownKmh = CRUISE_KMH;
            overLimit = false;
        }
        invalidate();
    }

    /** The latest reading, and whether it is fresh enough to be worth printing as a number. */
    public void setSpeedReading(double kmh, boolean fresh) {
        shownKmh = kmh;
        speedFresh = fresh;
        invalidate();
    }

    /** Whether the car is over its limit right now, which is what turns the sign red. */
    public void setOverLimit(boolean over) {
        if (overLimit == over) {
            return;
        }
        overLimit = over;
        invalidate();
    }

    /** The limit plate and the speed readout that hangs under it. */
    public void setSpeed(int limitKmh, boolean readout) {
        speedLimit = limitKmh;
        showSpeed = readout;
        invalidate();
    }

    /** Where the arranged home wants the sign, in grid cells, or null for the place it has always had. */
    void setSignSlot(int[] rect, int inset) {
        int[] next = rect == null ? null : rect.clone();
        if (java.util.Arrays.equals(next, signSlot) && inset == signInset) {
            return;
        }
        signSlot = next;
        signInset = inset;
        invalidate();
    }

    /**
     * Hands the plate to the host: tapping it on the head unit is how the limit gets changed while
     * the car is moving, so the scene keeps the box it last drew the sign in.
     */
    void setOnSignTap(Runnable action) {
        signTap = action;
    }

    /**
     * Takes the plate off the home without touching the reading behind it: the speed keeps being
     * watched and the warning still sounds, only the sign the arrangement made room for is gone.
     */
    void setSignHidden(boolean hidden) {
        if (signHidden == hidden) {
            return;
        }
        signHidden = hidden;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent event) {
        if (signTap == null || !signDrawn) {
            return false;
        }
        float x = event.getX();
        float y = event.getY();
        boolean inside = x >= signLeft && x <= signRight && y >= signTop && y <= signBottom;
        int action = event.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) {
            return inside;
        }
        if (action != android.view.MotionEvent.ACTION_UP || !inside) {
            return false;
        }
        performClick();
        signTap.run();
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    static int styleFor(int code, boolean isDay, double dust) {
        if (dust >= WeatherCodes.DUST_ONSET) {
            return DUST;
        }
        if (code == 45 || code == 48) {
            return FOG;
        }
        if (code == 3) {
            return CLOUD;
        }
        if (code >= 95) {
            return STORM;
        }
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
            return RAIN;
        }
        if (code == 71 || code == 73 || code == 75 || code == 77
                || code == 85 || code == 86) {
            return SNOW;
        }
        return isDay ? SUN : NIGHT;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float scale = Math.min(getWidth() / STAGE_WIDTH, getHeight() / STAGE_HEIGHT);
        stageScale = scale;
        stageDx = (getWidth() - STAGE_WIDTH * scale) / 2f;
        stageDy = (getHeight() - STAGE_HEIGHT * scale) / 2f;
        canvas.translate(stageDx, stageDy);
        canvas.scale(scale, scale);
        advance();
        drawScene(canvas, animate ? (SystemClock.uptimeMillis() - epoch) * 0.001f : 0f);
        if (animate && isShown()) {
            postInvalidateDelayed(FRAME_DELAY_MS);
        }
    }

    /**
     * Meters the car has covered since the scene started. With live driving on, this is the real
     * speed integrated, so everything bolted to the road stops the moment the car does.
     */
    private void advance() {
        long now = SystemClock.uptimeMillis();
        float dt = lastFrameAt == 0 ? 0f : Math.min(0.25f, (now - lastFrameAt) * 0.001f);
        lastFrameAt = now;
        if (!animate) {
            return;
        }
        // A reading that has gone quiet stops the road rather than invent a speed for it.
        double kmh = live ? (speedFresh ? shownKmh : 0) : CRUISE_KMH;
        travel += (float) (kmh / 3.6) * PX_PER_METRE * dt;
    }

    private void drawScene(Canvas canvas, float t) {
        float wt = weatherTime(t);
        updateAmbient(wt);
        canvas.save();
        canvas.clipRect(0, 0, STAGE_WIDTH, STAGE_HEIGHT);
        drawSky(canvas);
        drawClouds(canvas, wt);
        drawSkyTravellers(canvas, wt);
        drawRidges(canvas);
        drawTrees(canvas);
        drawDust(canvas, wt);
        drawFog(canvas, wt);
        drawRoad(canvas);
        drawCar(canvas);
        if (lampsOn()) {
            drawLamps(canvas);
        }
        drawVeil(canvas);
        drawFall(canvas, wt);
        drawRoadside(canvas, t);
        drawLightning(canvas, wt);
        drawSpeedSign(canvas, t);
        canvas.restore();
    }

    private void drawSky(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        if (shaderStyle != style) {
            shaderStyle = style;
            int light = style == SUN ? 0xffffca75 : style == NIGHT ? 0xff4263ab
                    : style == RAIN ? 0xff556e8b : style == STORM ? 0xff3f4a63
                    : style == DUST ? 0xffc89a66 : style == FOG ? 0xffb9c4cc : 0xffb4c9d4;
            skyShader = new LinearGradient(0, 0, 0, STAGE_HEIGHT,
                    new int[]{style == STORM ? 0xff070d18 : 0xff0b172a, light, 0xff101b2a},
                    new float[]{0f, 0.63f, 1f},
                    Shader.TileMode.CLAMP);
        }
        paint.setShader(skyShader);
        canvas.drawRect(0, 0, STAGE_WIDTH, STAGE_HEIGHT, paint);
        paint.setShader(null);
        if (style != SUN && style != NIGHT) {
            return;
        }
        float arc = arcProgress();
        float lift = (float) Math.sin(arc * Math.PI);
        float radius = style == SUN ? 26 : 14;
        SkyPosition.Body body = live && !Double.isNaN(sceneLatitude)
                && !Double.isNaN(sceneLongitude) ? currentLuminary() : null;
        if (body != null && body.altitude > 0) {
            arc = (float) body.crossing();
            lift = (float) Math.sin(Math.toRadians(Math.min(90, body.altitude)));
        }
        float x = LUMINARY_RIGHT - LUMINARY_SPAN * arc;
        float y = ARC_BASE - ARC_LIFT * lift;
        // Fading at both horizon ends hides the moment the next crossing starts.
        int glow = (int) (255 * Math.min(1f, lift * 1.8f));
        paint.setColor(argb(glow, style == SUN ? 0xffedbf : 0xc9edff));
        canvas.drawCircle(x, y, radius, paint);
        if (style == NIGHT) {
            if (body != null) {
                drawMoonPhase(canvas, x, y, radius, glow, body);
            } else {
                paint.setColor(argb(glow, 0x263c64));
                canvas.drawCircle(x - 6, y - 4, 12, paint);
            }
        }
    }

    /** The sun by day and the moon by night, at the place and moment the scene is showing. */
    private SkyPosition.Body currentLuminary() {
        long now = System.currentTimeMillis();
        return style == NIGHT
                ? SkyPosition.moon(now, sceneLatitude, sceneLongitude)
                : SkyPosition.sun(now, sceneLatitude, sceneLongitude);
    }

    /**
     * The unlit half of the moon, swung to the side the sun is not on. A full moon gets no shadow
     * at all and a new one is barely a disc, which is what the sky actually shows.
     */
    private void drawMoonPhase(Canvas canvas, float x, float y, float radius, int glow,
                               SkyPosition.Body moon) {
        float shift = radius * 2 * (float) moon.illumination;
        float centre = x + (moon.waxing ? radius - shift : shift - radius);
        disc.reset();
        disc.addCircle(x, y, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(disc);
        paint.setColor(argb(glow, 0x1b2a44));
        canvas.drawCircle(centre, y, radius, paint);
        canvas.restore();
    }

    /**
     * Where the sun or the moon sits along its arc right now, as a fraction of the crossing: the
     * sun runs sunrise to sunset, the moon takes the night between sunset and the next sunrise.
     * Read from the wall clock, so a paused or re-shown screen never snaps back to sunrise.
     */
    private float arcProgress() {
        Calendar now = Calendar.getInstance();
        double hour = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0;
        double[] times = sunTimes(now.get(Calendar.DAY_OF_YEAR));
        double rise = times[0];
        double set = times[1];
        if (daytime) {
            return (float) clamp01((hour - rise) / Math.max(0.5, set - rise));
        }
        double since = hour - set;
        if (since < 0) {
            since += 24;
        }
        return (float) clamp01(since / Math.max(0.5, 24 - (set - rise)));
    }

    /** Sunrise and sunset as local hours, from the declination that matches the day of the year. */
    private double[] sunTimes(int dayOfYear) {
        if (Double.isNaN(sceneLatitude)) {
            return new double[]{6, 18};
        }
        double declination = Math.toRadians(23.44 * Math.sin(
                Math.toRadians((dayOfYear - 81) * 360.0 / 365.0)));
        double angle = Math.max(-1, Math.min(1,
                -Math.tan(Math.toRadians(sceneLatitude)) * Math.tan(declination)));
        double halfDay = Math.toDegrees(Math.acos(angle)) / 15.0;
        return new double[]{12 - halfDay, 12 + halfDay};
    }

    private static double clamp01(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private void drawClouds(Canvas canvas, float t) {
        if (style != RAIN && style != CLOUD && style != SNOW && style != STORM) {
            return;
        }
        boolean storm = style == STORM;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(veil(storm ? 0x7a2a3644 : 0x45dbe9fa));
        float speed = storm ? 11 : 4;
        int bands = scaled(12);
        for (int j = 0; j < bands; j++) {
            float x = (j * 71 + t * speed) % 570 - 55;
            float y = 24 + j % 4 * 13;
            canvas.drawOval(x - 45, y - 10, x + 45, y + 10, paint);
        }
    }

    /**
     * One surprise at a time, picked from what the weather allows, then a gap of several seconds
     * before the next one. The schedule lives in scene time so a re-shown screen keeps its place.
     */
    private void updateAmbient(float t) {
        if (ambientKind != NOTHING) {
            if (t - ambientStart < ambientSpan) {
                return;
            }
            ambientKind = NOTHING;
        }
        if (t < ambientNextAt) {
            return;
        }
        int kind = pickAmbient();
        ambientStart = t;
        ambientSeed = ambientRandom.nextFloat();
        ambientDir = ambientRandom.nextBoolean() ? 1f : -1f;
        ambientKind = kind;
        switch (kind) {
            case BIRDS:
                ambientSpan = 9f;
                ambientCount = scaled(3 + ambientRandom.nextInt(3));
                ambientY = 30 + ambientRandom.nextInt(34);
                break;
            case PLANE:
                ambientSpan = 12f;
                ambientCount = 1;
                ambientY = 20 + ambientRandom.nextInt(18);
                break;
            case LEAF:
                ambientSpan = 5f;
                ambientCount = scaled(1 + ambientRandom.nextInt(2));
                ambientY = 196 + ambientRandom.nextInt(14);
                break;
            case BUTTERFLY:
                ambientSpan = 8f;
                ambientCount = 1;
                ambientY = 148 + ambientRandom.nextInt(26);
                break;
            case BALLOON:
                ambientSpan = 22f;
                ambientCount = 1;
                ambientY = 34 + ambientRandom.nextInt(26);
                break;
            case METEOR:
                ambientSpan = 1.7f;
                ambientCount = 1;
                ambientY = 14 + ambientRandom.nextInt(40);
                break;
            default:
                ambientSpan = 1f;
                ambientCount = 0;
                break;
        }
        ambientNextAt = t + ambientSpan + 9f + ambientRandom.nextInt(16);
    }

    /** Storms, fog and dust keep the sky to themselves; nothing else flies in them. */
    private int pickAmbient() {
        int[] pool;
        if (style == SUN) {
            pool = new int[]{BIRDS, BIRDS, PLANE, PLANE, LEAF, BUTTERFLY, BALLOON};
        } else if (style == CLOUD) {
            pool = new int[]{BIRDS, BIRDS, PLANE, LEAF, BUTTERFLY, BALLOON};
        } else if (style == NIGHT) {
            pool = new int[]{METEOR, METEOR, PLANE, LEAF};
        } else if (style == RAIN || style == SNOW) {
            pool = new int[]{LEAF, LEAF, PLANE};
        } else {
            return NOTHING;
        }
        return pool[ambientRandom.nextInt(pool.length)];
    }

    private void scheduleAmbient() {
        ambientNextAt = 7f + ambientRandom.nextInt(11);
    }

    /** Fraction of the way through the running event, allowed to overshoot by a frame. */
    private float ambientProgress(float t) {
        return (t - ambientStart) / Math.max(0.001f, ambientSpan);
    }

    /** Where a crossing body sits, entering and leaving past the stage edges so nothing pops. */
    private float ambientX(float progress, float pad) {
        float from = ambientDir > 0 ? -pad : STAGE_WIDTH + pad;
        return from + ambientDir * progress * (STAGE_WIDTH + pad * 2);
    }

    private void drawSkyTravellers(Canvas canvas, float t) {
        if (ambientKind != BIRDS && ambientKind != PLANE && ambientKind != BALLOON
                && ambientKind != METEOR) {
            return;
        }
        float p = ambientProgress(t);
        if (ambientKind == BIRDS) {
            drawBirdFlock(canvas, t, p);
        } else if (ambientKind == PLANE) {
            drawPlane(canvas, t, p);
        } else if (ambientKind == BALLOON) {
            drawBalloon(canvas, p);
        } else {
            drawMeteor(canvas, p);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawRoadside(Canvas canvas, float t) {
        if (ambientKind != LEAF && ambientKind != BUTTERFLY) {
            return;
        }
        float p = ambientProgress(t);
        if (ambientKind == LEAF) {
            drawLeaves(canvas, t, p);
        } else {
            drawButterfly(canvas, t, p);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    /** A loose V of birds whose wings beat out of step with each other. */
    private void drawBirdFlock(Canvas canvas, float t, float p) {
        float x = ambientX(p, 34f);
        float y = ambientY + (float) Math.sin(p * Math.PI * 2.5) * 5;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(1.4f);
        paint.setColor(argb(0xB4, 0x1d2b3a));
        for (int i = 0; i < ambientCount; i++) {
            float bx = x - ambientDir * i * 12f;
            float by = y + ((i & 1) == 0 ? 1f : -1f) * (3f + i * 2.2f);
            float lift = (float) Math.sin(t * 8.5f + i * 1.9f) * 3.4f;
            canvas.drawLine(bx - 5.5f, by - lift, bx, by, paint);
            canvas.drawLine(bx, by, bx + 5.5f, by - lift, paint);
        }
    }

    /** Small enough to stay in the sky rather than loom over the ridges, with a fading contrail. */
    private void drawPlane(Canvas canvas, float t, float p) {
        float x = ambientX(p, 48f);
        float y = ambientY + (float) Math.sin(p * Math.PI) * 2.5f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 7; i++) {
            paint.setStrokeWidth(2.4f - i * 0.22f);
            paint.setColor(argb(0x4d - i * 7, 0xf2f7ff));
            canvas.drawLine(x - ambientDir * (10 + i * 11), y + i * 0.4f,
                    x - ambientDir * (10 + (i + 1) * 11), y + (i + 1) * 0.4f, paint);
        }
        paint.setColor(argb(0xE0, daytime ? 0x2b3a4d : 0x101a2b));
        paint.setStrokeWidth(2.8f);
        canvas.drawLine(x - 8 * ambientDir, y, x + 9 * ambientDir, y, paint);
        paint.setStrokeWidth(1.6f);
        canvas.drawLine(x + ambientDir, y - 1f, x - 5 * ambientDir, y + 4f, paint);
        paint.setStrokeWidth(1.4f);
        canvas.drawLine(x - 8 * ambientDir, y, x - 11 * ambientDir, y - 3.4f, paint);
        if (!daytime) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(argb(((int) (t * 2)) % 2 == 0 ? 0xE6 : 0x26, 0xff5a4a));
            canvas.drawCircle(x + 9 * ambientDir, y, 1.7f, paint);
        }
    }

    private void drawBalloon(Canvas canvas, float p) {
        float x = ambientX(p, 28f);
        float y = ambientY + (float) Math.sin(p * Math.PI * 2) * 3f;
        int[] envelope = {0xC8503F, 0x2E7D8F, 0xC98A22};
        int tint = envelope[(int) (ambientSeed * envelope.length) % envelope.length];
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(argb(0xE8, tint));
        canvas.drawOval(x - 10, y - 14, x + 10, y + 8, paint);
        paint.setColor(argb(0xE0, 0xF4E7CF));
        canvas.drawOval(x - 3.6f, y - 14, x + 3.6f, y + 8, paint);
        paint.setColor(argb(0xE8, tint));
        canvas.drawRect(x - 3f, y + 7, x + 3f, y + 10, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.7f);
        paint.setColor(argb(0xAA, 0x3a2c1f));
        canvas.drawLine(x - 3f, y + 10, x - 2.4f, y + 14, paint);
        canvas.drawLine(x + 3f, y + 10, x + 2.4f, y + 14, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(argb(0xE6, 0x6b4a2a));
        canvas.drawRect(x - 3.2f, y + 14, x + 3.2f, y + 18, paint);
    }

    private void drawMeteor(Canvas canvas, float p) {
        float x = STAGE_WIDTH * (0.35f + ambientSeed * 0.55f) - p * 120;
        float y = ambientY + p * 62;
        float fade = 1f - p;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 6; i++) {
            paint.setStrokeWidth(Math.max(0.4f, 2.2f - i * 0.3f));
            paint.setColor(argb((int) (205 * fade) - i * 24, 0xdff0ff));
            canvas.drawLine(x + i * 9f, y - i * 4.5f, x + (i + 1) * 9f, y - (i + 1) * 4.5f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(argb((int) (235 * fade), 0xffffff));
        canvas.drawCircle(x, y, 1.8f, paint);
    }

    /** Wind-blown leaves tumble along the tarmac, faster than the road so they read as loose. */
    private void drawLeaves(Canvas canvas, float t, float p) {
        float x = ambientX(p, 16f);
        float y = ambientY - (float) Math.abs(Math.sin(p * Math.PI * 2.5)) * 15;
        int[] palette = {0x8a5a2b, 0xb5762c, 0xd99a3a, 0x6f8f4a};
        int tint = palette[(int) (ambientSeed * palette.length) % palette.length];
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < ambientCount; i++) {
            canvas.save();
            canvas.translate(x - ambientDir * i * 22f, y + i * 5f);
            canvas.rotate((t - ambientStart) * 250f * ambientDir + i * 40f);
            paint.setColor(argb(0xDC, tint));
            canvas.drawOval(-5f, -2.6f, 5f, 2.6f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.7f);
            paint.setColor(argb(0x99, 0x3d2712));
            canvas.drawLine(-4f, 0, 4f, 0, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.restore();
        }
    }

    /** Two wing pairs meeting at a dark body; the breathing spread is what makes it read. */
    private void drawButterfly(Canvas canvas, float t, float p) {
        float x = ambientX(p, 20f);
        float y = ambientY + (float) Math.sin(p * Math.PI * 4) * 11
                - (float) Math.sin(p * Math.PI) * 9;
        float spread = 2.4f + Math.abs((float) Math.sin(t * 13f)) * 4.6f;
        int tint = ambientSeed < 0.5f ? 0xE8A33D : 0x6FA8DC;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(argb(0xEC, tint));
        canvas.drawOval(x - spread - 1.2f, y - 5f, x + 0.8f, y + 1.2f, paint);
        canvas.drawOval(x - 0.8f, y - 5f, x + spread + 1.2f, y + 1.2f, paint);
        paint.setColor(argb(0xC8, tint));
        canvas.drawOval(x - spread * 0.7f - 0.6f, y + 0.4f, x + 0.6f, y + 5.2f, paint);
        canvas.drawOval(x - 0.6f, y + 0.4f, x + spread * 0.7f + 0.6f, y + 5.2f, paint);
        paint.setColor(argb(0xF2, 0x26221e));
        canvas.drawOval(x - 1.1f, y - 4.6f, x + 1.1f, y + 5.4f, paint);
    }

    private void drawRidges(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 3; i++) {
            ridge.reset();
            ridge.moveTo(0, 174);
            for (int j = 0; j < 18; j++) {
                ridge.lineTo(j * 28, (float) (99 + i * 22 + 18 * Math.sin(j * 1.3 + i * 3)));
            }
            ridge.lineTo(480, 174);
            paint.setColor(RIDGE_COLORS[i]);
            canvas.drawPath(ridge, paint);
        }
    }

    /** Saltated sand: a tan veil over the hills plus grains driven along by the wind. */
    private void drawDust(Canvas canvas, float t) {
        if (style != DUST) {
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(veil(argb(0x33 + (int) (0x33 * dustLevel), 0xc9985d)));
        canvas.drawRect(0, 0, STAGE_WIDTH, 164, paint);
        paint.setColor(veil(argb(0x66, 0xefce9a)));
        int streaks = scaled(28);
        for (int j = 0; j < streaks; j++) {
            float x = (j * 83 + t * (55 + 45 * dustLevel)) % 510 - 25;
            float y = 15 + (j * 37) % 145;
            canvas.drawOval(x, y, x + 18 + (j % 3) * 7, y + 2, paint);
        }
    }

    private void drawFog(Canvas canvas, float t) {
        if (style != FOG) {
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(veil(argb(0x59, 0xcbd6dd)));
        canvas.drawRect(0, 0, STAGE_WIDTH, STAGE_HEIGHT, paint);
        paint.setColor(veil(argb(0x77, 0xe6eef3)));
        int bands = scaled(7);
        for (int j = 0; j < bands; j++) {
            float x = (j * 137 + t * (7 + j * 3)) % 640 - 90;
            float y = 92 + j * 17;
            canvas.drawOval(x, y, x + 190, y + 13, paint);
        }
    }

    /** Heavy storms put a film of sand-free murk over the whole stage; dust gets a tan one. */
    private void drawVeil(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        if (style == DUST && dustLevel > 0.05f) {
            paint.setColor(veil(argb((int) (0x1a + 0x26 * dustLevel), 0xd8a86a)));
            canvas.drawRect(0, 150, STAGE_WIDTH, STAGE_HEIGHT, paint);
        } else if (style == FOG) {
            paint.setColor(veil(argb(0x40, 0xdfe7ec)));
            canvas.drawRect(0, 150, STAGE_WIDTH, STAGE_HEIGHT, paint);
        }
    }

    /** The verge slides past at its own rate, so the trees move with the car and stop with it. */
    private void drawTrees(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(daytime ? 0xff274234 : 0xff13202e);
        drawTreeRow(canvas, 160f, 0.55f, 96f, TREE_PARALLAX * 0.7f, 0);
        drawTreeRow(canvas, 168f, 0.95f, TREE_SPACING, TREE_PARALLAX, 1);
    }

    private void drawTreeRow(Canvas canvas, float base, float scale, float spacing,
                             float parallax, int salt) {
        // The car faces left, so the tarmac and the verge both slide to the right.
        float shift = travel * parallax;
        int first = (int) Math.floor((-shift - 30f) / spacing);
        int last = (int) Math.ceil((STAGE_WIDTH - shift + 30f) / spacing);
        for (int index = first; index <= last; index++) {
            float x = index * spacing + shift;
            if (x < -30 || x > STAGE_WIDTH + 30) {
                continue;
            }
            float height = 46 * scale * (0.65f + 0.5f * seeded(index, salt));
            float trunk = 3.4f * scale;
            float crown = 17 * scale * (0.75f + 0.4f * seeded(index, salt + 2));
            canvas.drawRect(x - trunk / 2, base - height * 0.42f, x + trunk / 2, base, paint);
            canvas.drawOval(x - crown, base - height, x + crown, base - height * 0.3f, paint);
        }
    }

    /** Same tree every time it comes round, so a row does not shuffle as it scrolls. */
    private static float seeded(int index, int salt) {
        int hash = index * 374761393 + salt * 668265263;
        hash = (hash ^ (hash >>> 13)) * 1274126177;
        return ((hash ^ (hash >>> 16)) & 0x7fffffff) / (float) 0x7fffffff;
    }

    /**
     * The limit plate and the speed the car is doing. Crossing the limit turns the sign red and
     * makes it breathe, which reads at a glance without covering the road ahead. The arrangement
     * editor can move it and size it; left alone it stays exactly where it has always been drawn.
     */
    private void drawSpeedSign(Canvas canvas, float t) {
        if (!live || signHidden || (speedLimit <= 0 && !showSpeed)) {
            signDrawn = false;
            return;
        }
        float cx = SIGN_X;
        float cy = SIGN_Y;
        float r = SIGN_RADIUS;
        if (signStageBox(signAt)) {
            cx = signAt[0];
            cy = signAt[1];
            r = signAt[2];
            float s = r / SIGN_RADIUS;
            // The km/h plate hangs under the sign, so the sign stops short of the bottom edge.
            cy = Math.min(cy, STAGE_HEIGHT - r
                    - (showSpeed && speedLimit > 0 ? 26f * s : 0f));
        }
        // The tap box is the sign plus the readout under it, widened so a moving car's thumb lands.
        signLeft = stageDx + (cx - r * 1.8f) * stageScale;
        signTop = stageDy + (cy - r * 1.8f) * stageScale;
        signRight = stageDx + (cx + r * 1.8f) * stageScale;
        signBottom = stageDy + (cy + r * 2.2f) * stageScale;
        signDrawn = true;
        float s = r / SIGN_RADIUS;
        boolean red = overLimit;
        if (speedLimit > 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(red ? argb(0xff, 0xd8382c) : 0xfff6f7fa);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((red ? 3f : 5f) * s);
            paint.setColor(red ? 0xffffffff : 0xffd0342a);
            canvas.drawCircle(cx, cy, r - (red ? 1.5f : 2.5f) * s, paint);
            if (red) {
                float pulse = 0.35f + 0.65f * Math.abs((float) Math.sin(t * 4.5f));
                paint.setStrokeWidth(2f * s);
                paint.setColor(argb((int) (180 * pulse), 0xff6a5a));
                canvas.drawCircle(cx, cy, r + (4f + 3f * pulse) * s, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(15f * s);
            paint.setColor(red ? 0xffffffff : 0xff16202e);
            canvas.drawText(String.valueOf(speedLimit), cx, cy + 5.4f * s, paint);
        }
        if (!showSpeed) {
            return;
        }
        String label = live && !speedFresh ? NO_READING : Math.round(shownKmh) + " km/h";
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(13f * s);
        paint.setTextAlign(Paint.Align.CENTER);
        float half = paint.measureText(label) / 2 + 7f * s;
        float plateY = speedLimit > 0 ? cy + r + 13f * s : cy;
        paint.setColor(argb(red ? 0xe6 : 0xb3, 0x0b1524));
        canvas.drawRoundRect(cx - half, plateY - 10f * s, cx + half, plateY + 10f * s,
                8f * s, 8f * s, paint);
        paint.setColor(red ? 0xffffd7d2 : 0xffe8f0fb);
        canvas.drawText(label, cx, plateY + 4.6f * s, paint);
    }

    /**
     * The sign's slot in stage units: the grid box the editor drew, mapped through the same
     * letterbox the sky uses. False while there is no arrangement to follow.
     */
    private boolean signStageBox(float[] out) {
        if (signSlot == null || getWidth() <= 0 || getHeight() <= 0) {
            return false;
        }
        CarHomeLayout.box(signSlot, getWidth() - signInset * 2, getHeight() - signInset * 2,
                signInset, signInset, signBox);
        float radius = Math.min(signBox[2] - signBox[0], signBox[3] - signBox[1])
                / 2f / stageScale;
        if (radius <= 0f) {
            return false;
        }
        out[0] = ((signBox[0] + signBox[2]) / 2f - stageDx) / stageScale;
        out[1] = ((signBox[1] + signBox[3]) / 2f - stageDy) / stageScale;
        out[2] = Math.min(SIGN_MAX_RADIUS, radius);
        return true;
    }

    /**
     * The square the arrangement gave the sign, as the circle it is drawn in, in this view's own
     * pixels. The edit overlay needs it whether or not a plate is showing right now.
     */
    boolean signEditBox(float[] out) {
        if (signSlot == null || getWidth() <= 0 || getHeight() <= 0) {
            return false;
        }
        CarHomeLayout.box(signSlot, getWidth() - signInset * 2, getHeight() - signInset * 2,
                signInset, signInset, signBox);
        float side = Math.min(signBox[2] - signBox[0], signBox[3] - signBox[1]);
        if (side <= 0f) {
            return false;
        }
        float cx = (signBox[0] + signBox[2]) / 2f;
        float cy = (signBox[1] + signBox[3]) / 2f;
        out[0] = cx - side / 2f;
        out[1] = cy - side / 2f;
        out[2] = cx + side / 2f;
        out[3] = cy + side / 2f;
        return true;
    }

    private void drawRoad(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ROAD);
        canvas.drawRect(0, 164, STAGE_WIDTH, STAGE_HEIGHT, paint);
        paint.setColor(ROAD_EDGE);
        canvas.drawRect(0, 165, STAGE_WIDTH, 167, paint);
        float offset = travel % 130;
        for (int i = -1; i < 5; i++) {
            canvas.drawRect(i * 130 + offset, 204, i * 130 + offset + 68, 207, paint);
        }
    }

    /** The car holds one spot on the stage; only the road and the rims move. */
    private void drawCar(Canvas canvas) {
        Bitmap atlas = atlas();
        if (atlas == null) {
            return;
        }
        float x = CAR_ANCHOR - 510 * CAR_SCALE;
        paint.setStyle(Paint.Style.FILL);
        canvas.save();
        canvas.translate(x, 189 - 990 * CAR_SCALE);
        canvas.scale(CAR_SCALE, CAR_SCALE);
        paint.setColor(0xaa020917);
        canvas.drawOval(45, 936, 977, 1002, paint);
        paint.setColor(Color.WHITE);
        canvas.clipRect(SIDE_VIEW);
        canvas.drawBitmap(atlas, 0, 0, paint);
        canvas.restore();
        // The rims are cut out of the same atlas and spun about their own axle.
        canvas.save();
        canvas.translate(x, 189 - 990 * CAR_SCALE);
        canvas.scale(CAR_SCALE, CAR_SCALE);
        for (int cx : WHEEL_X) {
            canvas.save();
            wheel.reset();
            wheel.addCircle(cx, WHEEL_Y, WHEEL_RADIUS, Path.Direction.CW);
            canvas.clipPath(wheel);
            canvas.rotate(-travel / (87 * CAR_SCALE) * 57.29578f, cx, WHEEL_Y);
            canvas.drawBitmap(atlas, 0, 0, paint);
            canvas.restore();
        }
        canvas.restore();
    }

    /** Night, fog, storms and heavy dust: the lamps come on whenever the road is hard to see. */
    private boolean lampsOn() {
        return !daytime || style == STORM || style == FOG || (style == DUST && dustLevel > 0.4f)
                || (live && sunAltitude() < SkyPosition.LAMPS_AT);
    }

    /** The real sun height, so the beams start at dusk rather than when the clock says night. */
    private double sunAltitude() {
        if (Double.isNaN(sceneLatitude) || Double.isNaN(sceneLongitude)) {
            return 90;
        }
        return SkyPosition.sun(System.currentTimeMillis(), sceneLatitude, sceneLongitude).altitude;
    }

    /** The front cluster throws a cone onto the tarmac ahead; the rear one glows red behind. */
    private void drawLamps(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        float carX = CAR_ANCHOR - 510 * CAR_SCALE;
        float headX = carX + HEADLIGHT_X * CAR_SCALE;
        float headY = CAR_TOP + HEADLIGHT_Y * CAR_SCALE;
        float tailX = carX + TAILLIGHT_X * CAR_SCALE;
        float tailY = CAR_TOP + TAILLIGHT_Y * CAR_SCALE;
        if (beamShader == null) {
            beamShader = new LinearGradient(0, 0, -BEAM_LEN, 30,
                    new int[]{0x73ffe7bb, 0x33cfe2ff, 0x00ffffff},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
            lampShader = new RadialGradient(0, 0, 15,
                    new int[]{0xf2ffffff, 0x73ffe4ad, 0x00ffe4ad},
                    new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP);
            tailShader = new RadialGradient(0, 0, 13,
                    new int[]{0xd9ff4436, 0x59ff2a1e, 0x00ff2a1e},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
            poolShader = new RadialGradient(0, 0, 100,
                    new int[]{0x66ffe6b4, 0x33ffd9a0, 0x00ffd9a0},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
            tailPoolShader = new RadialGradient(0, 0, 100,
                    new int[]{0x4dff4436, 0x26ff2a1e, 0x00ff2a1e},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        }
        canvas.save();
        canvas.translate(headX, headY);
        beam.reset();
        beam.moveTo(0, -7);
        beam.lineTo(-BEAM_LEN, 14);
        beam.lineTo(-BEAM_LEN, 58);
        beam.lineTo(0, 7);
        beam.close();
        paint.setShader(beamShader);
        canvas.drawPath(beam, paint);
        paint.setShader(lampShader);
        canvas.drawCircle(0, 0, 15, paint);
        paint.setShader(null);
        canvas.restore();
        drawPool(canvas, poolShader, headX - 96, 191, 108, 24);
        drawPool(canvas, poolShader, headX - 58, 182, 66, 15);
        canvas.save();
        canvas.translate(tailX, tailY);
        paint.setShader(tailShader);
        canvas.drawCircle(0, 0, 13, paint);
        paint.setShader(null);
        canvas.restore();
        drawPool(canvas, tailPoolShader, tailX + 4, 185, 26, 11);
    }

    /** A lamp pool is one unit radial gradient stretched into the ellipse of the tarmac it hits. */
    private void drawPool(Canvas canvas, Shader shader, float cx, float cy, float rx, float ry) {
        paint.setStyle(Paint.Style.FILL);
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(rx / 100f, ry / 100f);
        paint.setShader(shader);
        canvas.drawCircle(0, 0, 100, paint);
        paint.setShader(null);
        canvas.restore();
    }

    private void drawFall(Canvas canvas, float t) {
        if (style != RAIN && style != SNOW && style != STORM) {
            return;
        }
        boolean snow = style == SNOW;
        paint.setStyle(snow ? Paint.Style.FILL : Paint.Style.STROKE);
        paint.setColor(veil(snow ? 0xa0e5f5ff : 0x80d5e8f5));
        float speed = style == STORM ? 330 : style == RAIN ? 255 : 42;
        float slant = style == STORM ? 10 : 4;
        int drops = scaled(75);
        for (int i = 1; i <= drops; i++) {
            float x = (i * 103 + t * (style == STORM ? 62 : 23)) % STAGE_WIDTH;
            float y = (i * 37 + t * speed) % 230;
            if (snow) {
                canvas.drawCircle(x, y, 1 + i % 2, paint);
            } else {
                canvas.drawLine(x, y, x - slant, y + 12, paint);
            }
        }
    }

    /** A double flash every seven seconds, so the sky never strobes on a tidy tick. */
    private void drawLightning(Canvas canvas, float t) {
        if (style != STORM) {
            return;
        }
        float phase = t % 7f;
        float glow = phase < 0.09f ? 1f : phase < 0.22f ? 0.4f : 0f;
        if (glow <= 0) {
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(veil(argb((int) (120 * glow), 0xe8f4ff)));
        canvas.drawRect(0, 0, STAGE_WIDTH, STAGE_HEIGHT, paint);
    }

    private static int argb(int alpha, int rgb) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | rgb;
    }

    private Bitmap atlas() {
        if (carAtlas == null || carAtlas.isRecycled()) {
            carAtlas = BitmapFactory.decodeResource(getResources(), R.drawable.car_atlas_zrv);
        }
        return carAtlas;
    }
}
