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
    public enum Style {
        SUNNY,
        NIGHT,
        CLOUDS,
        FOG,
        RAIN,
        SNOW,
        THUNDER
    }

    private static final int RAIN_COUNT = 90;
    private static final int SNOW_COUNT = 60;
    private static final int STAR_COUNT = 55;
    private static final int BIRD_COUNT = 4;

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
    private Style style = Style.CLOUDS;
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

    public void setScene(int photoResource, int code, boolean isDay) {
        Bitmap loaded = WeatherBackdrop.load(getContext(), photoResource);
        if (loaded != null && loaded != photo) {
            photo = loaded;
            invalidate();
        }
        Style next = styleFor(code, isDay);
        if (next != style) {
            style = next;
            seedParticles();
            invalidate();
        }
        if (getAlpha() == 0f) {
            animate().alpha(1f).setDuration(650).start();
        }
        startAnimating();
    }

    public static Style styleFor(int code, boolean isDay) {
        if (code <= 2) {
            return isDay ? Style.SUNNY : Style.NIGHT;
        }
        if (code == 3) {
            return Style.CLOUDS;
        }
        if (code == 45 || code == 48) {
            return Style.FOG;
        }
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
            return Style.RAIN;
        }
        if (code == 71 || code == 73 || code == 75 || code == 77
                || code == 85 || code == 86) {
            return Style.SNOW;
        }
        if (code >= 95 && code <= 99) {
            return Style.THUNDER;
        }
        return Style.CLOUDS;
    }

    private void seedParticles() {
        random.setSeed(31 + style.ordinal() * 97);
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
        switch (style) {
            case SUNNY:
                drawBirds(canvas, width, height);
                break;
            case NIGHT:
                drawStars(canvas, width, height);
                break;
            case CLOUDS:
                drawClouds(canvas, width, height);
                break;
            case FOG:
                drawFog(canvas, width, height);
                break;
            case RAIN:
                drawRain(canvas, width, height);
                break;
            case SNOW:
                drawSnow(canvas, width, height);
                break;
            case THUNDER:
                drawRain(canvas, width, height);
                drawLightning(canvas);
                break;
            default:
                break;
        }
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

    private void drawRain(Canvas canvas, float width, float height) {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeWidth(Math.max(1f, dp(1.1f)));
        strokePaint.setColor(0x80B9D7FF);
        for (int i = 0; i < RAIN_COUNT; i++) {
            float y = ((rainY[i] + time * rainSpeed[i]) % 1.1f) * height - 0.05f * height;
            float length = rainLength[i] * height;
            float x = rainX[i] * width;
            canvas.drawLine(x, y, x - length * 0.28f, y + length, strokePaint);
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

    private void drawStars(Canvas canvas, float width, float height) {
        fillPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < STAR_COUNT; i++) {
            float twinkle = (float) Math.abs(Math.sin(time * 0.9f + starPhase[i]));
            int alpha = 50 + (int) (170 * twinkle);
            fillPaint.setColor(Color.argb(alpha, 235, 242, 255));
            canvas.drawCircle(starX[i] * width, starY[i] * height,
                    Math.max(1f, dp(1.1f)), fillPaint);
        }
    }

    private void drawClouds(Canvas canvas, float width, float height) {
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(0x16FFFFFF);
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
