package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.View;

import java.util.Random;

public final class WeatherSceneView extends View {
    private static final int RAIN_COUNT = 90;
    private static final int SNOW_COUNT = 60;
    private static final int STAR_COUNT = 55;
    private static final int BIRD_COUNT = 4;
    /** Light rain shows about half the drops, so a drizzle reads thinner than a downpour. */
    private static final int LIGHT_RAIN_COUNT = 48;

    private final Paint photoPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fogPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path birdPath = new Path();
    private final RectF destination = new RectF();
    private final Random random = new Random(23);
    private final Shader fogShader = new LinearGradient(0f, 0f, 0f, 1f,
            new int[]{0x00EAF2FF, 0x33EAF2FF, 0x00EAF2FF},
            new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);

    private final float[] rainX = new float[RAIN_COUNT];
    private final float[] rainY = new float[RAIN_COUNT];
    private final float[] rainSpeed = new float[RAIN_COUNT];
    private final float[] rainLength = new float[RAIN_COUNT];
    private final float[] snowX = new float[SNOW_COUNT];
    private final float[] snowY = new float[SNOW_COUNT];
    private final float[] snowSpeed = new float[SNOW_COUNT];
    private final float[] snowSize = new float[SNOW_COUNT];
    private final float[] snowPhase = new float[SNOW_COUNT];
    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final float[] starPhase = new float[STAR_COUNT];
    private final float[] birdX = new float[BIRD_COUNT];
    private final float[] birdY = new float[BIRD_COUNT];
    private final float[] birdSpeed = new float[BIRD_COUNT];
    private final float[] birdPhase = new float[BIRD_COUNT];
    private final float[] birdSize = new float[BIRD_COUNT];

    private Bitmap photo;
    private WeatherCodes.Scene scene = WeatherCodes.Scene.CLOUDS;
    private WeatherCodes.Phase phase = WeatherCodes.Phase.DAY;
    private float dustStrength;
    private Shader tintShader;
    private float tintWidth;
    private float tintHeight;
    private WeatherCodes.Phase tintPhase;
    private float time;
    private long lastFrameNanos;
    private boolean animating;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!animating) {
                return;
            }
            if (lastFrameNanos != 0) {
                float delta = (frameTimeNanos - lastFrameNanos) / 1_000_000_000f;
                time += Math.min(delta, 0.05f);
            }
            lastFrameNanos = frameTimeNanos;
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    public WeatherSceneView(Context context) {
        super(context);
        setAlpha(0f);
        seedParticles();
    }

    /**
     * Puts the card into a weather. The photo comes from {@link WeatherCodes}, the scene says what
     * falls or drifts over it, and the phase paints the light of the moment the day is in.
     */
    public void setScene(int photoResource, WeatherCodes.Scene nextScene,
            WeatherCodes.Phase nextPhase, double dust) {
        Bitmap loaded = WeatherBackdrop.load(getContext(), photoResource);
        if (loaded != null && loaded != photo) {
            photo = loaded;
            invalidate();
        }
        float nextDust = WeatherCodes.dustStrength(dust);
        if (nextScene != scene) {
            scene = nextScene;
            seedParticles();
            invalidate();
        }
        if (nextDust != dustStrength) {
            // The load only thickens the sand that is already falling, so reseeding would jump.
            dustStrength = nextDust;
            invalidate();
        }
        if (nextPhase != phase) {
            phase = nextPhase;
            invalidate();
        }
        if (getAlpha() == 0f) {
            animate().alpha(1f).setDuration(650).start();
        }
        startAnimating();
    }

    private void seedParticles() {
        random.setSeed(31 + scene.ordinal() * 97);
        for (int i = 0; i < RAIN_COUNT; i++) {
            rainX[i] = random.nextFloat() * 1.1f - 0.05f;
            rainY[i] = random.nextFloat();
            rainSpeed[i] = 0.5f + random.nextFloat() * 0.65f;
            rainLength[i] = 0.035f + random.nextFloat() * 0.06f;
        }
        for (int i = 0; i < SNOW_COUNT; i++) {
            snowX[i] = random.nextFloat();
            snowY[i] = random.nextFloat();
            snowSpeed[i] = 0.035f + random.nextFloat() * 0.055f;
            snowSize[i] = 0.9f + random.nextFloat() * 1.6f;
            snowPhase[i] = random.nextFloat() * 6.28f;
        }
        for (int i = 0; i < STAR_COUNT; i++) {
            starX[i] = random.nextFloat();
            starY[i] = random.nextFloat() * 0.62f;
            starPhase[i] = random.nextFloat() * 6.28f;
        }
        for (int i = 0; i < BIRD_COUNT; i++) {
            birdX[i] = random.nextFloat();
            birdY[i] = 0.10f + random.nextFloat() * 0.22f;
            birdSpeed[i] = 0.018f + random.nextFloat() * 0.016f;
            birdPhase[i] = random.nextFloat() * 6.28f;
            birdSize[i] = 7f + random.nextFloat() * 7f;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startAnimating();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimating();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) {
            startAnimating();
        } else {
            stopAnimating();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            startAnimating();
        } else {
            stopAnimating();
        }
    }

    private void startAnimating() {
        if (animating || photo == null || !isShown()) {
            return;
        }
        animating = true;
        lastFrameNanos = 0;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void stopAnimating() {
        if (!animating) {
            return;
        }
        animating = false;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (photo == null) {
            return;
        }
        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) {
            return;
        }
        drawPhoto(canvas, width, height);
        drawSkyTint(canvas, width, height);
        switch (scene) {
            case SUNNY:
                drawBirds(canvas, width, height);
                break;
            case NIGHT:
                drawStars(canvas, width, height, 1f);
                break;
            case CLOUDS:
                drawClouds(canvas, width, height, 1f);
                break;
            case CLOUDY_NIGHT:
                drawClouds(canvas, width, height, 0.7f);
                drawStars(canvas, width, height, 0.5f);
                break;
            case FOG:
                drawFog(canvas, width, height);
                break;
            case DUST:
                drawDust(canvas, width, height);
                break;
            case RAIN_LIGHT:
                drawRain(canvas, width, height, false);
                break;
            case RAIN_HEAVY:
                drawRain(canvas, width, height, true);
                break;
            case SNOW:
                drawSnow(canvas, width, height);
                break;
            case THUNDER:
                drawRain(canvas, width, height, true);
                drawLightning(canvas);
                break;
            default:
                break;
        }
    }

    /** The light of the moment: warm at the two ends of the day, blue once the sun has gone. */
    private void drawSkyTint(Canvas canvas, float width, float height) {
        int[] colors = WeatherCodes.skyTint(phase);
        if (colors == null) {
            return;
        }
        if (tintShader == null || tintPhase != phase
                || tintWidth != width || tintHeight != height) {
            tintShader = new LinearGradient(0f, 0f, 0f, height, colors,
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            tintPhase = phase;
            tintWidth = width;
            tintHeight = height;
        }
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setShader(tintShader);
        canvas.drawRect(0f, 0f, width, height, fillPaint);
        fillPaint.setShader(null);
    }

    private void drawPhoto(Canvas canvas, float width, float height) {
        float sourceWidth = photo.getWidth();
        float sourceHeight = photo.getHeight();
        float cover = Math.max(width / sourceWidth, height / sourceHeight);
        float zoom = 1.05f + 0.025f * (float) Math.sin(time * 0.06f);
        float drawWidth = sourceWidth * cover * zoom;
        float drawHeight = sourceHeight * cover * zoom;
        float panX = (float) Math.sin(time * 0.05f) * drawWidth * 0.008f;
        float panY = (float) Math.cos(time * 0.045f) * drawHeight * 0.006f;
        float left = (width - drawWidth) / 2f + panX;
        float top = (height - drawHeight) / 2f + panY;
        destination.set(left, top, left + drawWidth, top + drawHeight);
        canvas.drawBitmap(photo, null, destination, photoPaint);
    }

    /**
     * Rain, in two weights. A drizzle keeps its drops short and nearly straight; a dense shower
     * leans them into the wind, lengthens them and lets the lean breathe with the gusts.
     */
    private void drawRain(Canvas canvas, float width, float height, boolean heavy) {
        int count = heavy ? RAIN_COUNT : LIGHT_RAIN_COUNT;
        float speed = heavy ? 1.35f : 0.7f;
        float slant = heavy ? 0.42f : 0.2f;
        float gust = heavy ? (float) Math.sin(time * 0.35f) * 0.14f : 0f;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeWidth(Math.max(1f, dp(heavy ? 1.3f : 0.9f)));
        strokePaint.setColor(heavy ? 0x99B9D7FF : 0x66B9D7FF);
        for (int i = 0; i < count; i++) {
            float y = ((rainY[i] + time * rainSpeed[i] * speed) % 1.1f) * height - 0.05f * height;
            float length = rainLength[i] * height * (heavy ? 1.3f : 0.8f);
            float x = rainX[i] * width;
            canvas.drawLine(x, y, x - length * (slant + gust), y + length, strokePaint);
        }
    }

    /**
     * Sand driven sideways. The load the air-quality feed reports decides how thick the veil is and
     * how fast the streaks cross, so a haze drifts and a storm runs.
     */
    private void drawDust(Canvas canvas, float width, float height) {
        float strength = Math.max(0.2f, dustStrength);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.argb((int) (0x18 + 0x50 * strength), 0xC9, 0x98, 0x5D));
        canvas.drawRect(0f, 0f, width, height, fillPaint);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeWidth(Math.max(1f, dp(1.4f)));
        strokePaint.setColor(Color.argb((int) (0x33 + 0x4D * strength), 0xE0, 0xB9, 0x7A));
        for (int i = 0; i < RAIN_COUNT; i++) {
            float drift = time * (0.08f + 0.22f * strength) * (0.6f + rainSpeed[i]);
            float x = ((rainX[i] + drift) % 1.2f) * width - 0.1f * width;
            float y = rainY[i] * height
                    + (float) Math.sin(time * 0.6f + rainLength[i] * 20f) * height * 0.008f;
            float length = rainLength[i] * width * (0.35f + 0.5f * strength);
            canvas.drawLine(x, y, x + length, y - length * 0.06f, strokePaint);
        }
    }

    private void drawSnow(Canvas canvas, float width, float height) {
        fillPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < SNOW_COUNT; i++) {
            float y = ((snowY[i] + time * snowSpeed[i]) % 1.08f) * height - 0.04f * height;
            float x = (snowX[i] + (float) Math.sin(time * 0.5f + snowPhase[i]) * 0.015f)
                    * width;
            int alpha = 150 + (int) (90 * (0.5f + 0.5f * Math.sin(time * 1.1f + snowPhase[i])));
            fillPaint.setColor(Color.argb(Math.min(240, alpha), 245, 249, 255));
            canvas.drawCircle(x, y, Math.max(1f, snowSize[i] * dp(1f)), fillPaint);
        }
    }

    private void drawStars(Canvas canvas, float width, float height, float dim) {
        fillPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < STAR_COUNT; i++) {
            float twinkle = (float) Math.abs(Math.sin(time * 0.9f + starPhase[i]));
            int alpha = (int) ((50 + 170 * twinkle) * dim);
            fillPaint.setColor(Color.argb(Math.min(220, alpha), 235, 242, 255));
            canvas.drawCircle(starX[i] * width, starY[i] * height,
                    Math.max(1f, dp(1.1f)), fillPaint);
        }
    }

    private void drawClouds(Canvas canvas, float width, float height, float dim) {
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.argb((int) (0x16 * dim), 255, 255, 255));
        for (int band = 0; band < 3; band++) {
            float speed = 0.004f + band * 0.0018f;
            float centerX = ((0.1f + band * 0.33f + time * speed) % 1.3f - 0.15f) * width;
            float centerY = (0.16f + band * 0.11f) * height;
            float radius = height * (0.20f + band * 0.05f);
            canvas.drawCircle(centerX, centerY, radius, fillPaint);
            canvas.drawCircle(centerX + radius * 0.7f, centerY + radius * 0.12f,
                    radius * 0.7f, fillPaint);
            canvas.drawCircle(centerX - radius * 0.7f, centerY + radius * 0.16f,
                    radius * 0.6f, fillPaint);
        }
    }

    private void drawFog(Canvas canvas, float width, float height) {
        fogPaint.setShader(fogShader);
        float bandHeight = height * 0.18f;
        for (int band = 0; band < 3; band++) {
            float drift = (time * (0.010f + band * 0.004f) + band * 0.37f) % 1f;
            float shift = (drift - 0.5f) * width * 0.5f;
            float centerY = height * (0.28f + band * 0.2f)
                    + (float) Math.sin(time * 0.12f + band) * height * 0.012f;
            canvas.save();
            canvas.translate(shift, centerY - bandHeight / 2f);
            canvas.scale(1f, bandHeight);
            canvas.drawRect(-width, 0f, width * 2f, 1f, fogPaint);
            canvas.restore();
        }
        fogPaint.setShader(null);
    }

    private void drawBirds(Canvas canvas, float width, float height) {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeWidth(Math.max(1f, dp(1.6f)));
        strokePaint.setColor(0xA61A2433);
        for (int i = 0; i < BIRD_COUNT; i++) {
            float x = ((birdX[i] + time * birdSpeed[i]) % 1.3f - 0.15f) * width;
            float y = (birdY[i]
                    + (float) Math.sin(time * 0.45f + birdPhase[i]) * 0.025f) * height;
            float span = birdSize[i] * dp(1f);
            float flap = (float) Math.sin(time * 6.5f + birdPhase[i]);
            float lift = span * (0.18f + 0.34f * flap);
            birdPath.reset();
            birdPath.moveTo(x - span, y + lift * 0.5f);
            birdPath.quadTo(x - span * 0.5f, y - lift, x, y);
            birdPath.quadTo(x + span * 0.5f, y - lift, x + span, y + lift * 0.5f);
            canvas.drawPath(birdPath, strokePaint);
        }
    }

    private void drawLightning(Canvas canvas) {
        float period = 7.5f;
        float phase = (time + 2.2f) % period;
        float intensity = 0f;
        if (phase < 0.07f) {
            intensity = 1f - phase / 0.07f;
        } else if (phase > 0.13f && phase < 0.22f) {
            intensity = 1f - (phase - 0.13f) / 0.09f;
        }
        if (intensity > 0f) {
            canvas.drawColor(Color.argb((int) (intensity * 84f), 255, 255, 255));
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
