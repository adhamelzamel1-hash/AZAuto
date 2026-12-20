package org.adham.drivdeck;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Places the car home blocks on the grid the user arranged. Cells are measured from the stage
 * itself, so one arrangement fits any screen it is projected onto, and the leftover pixels are
 * spread across the columns instead of piling up at one edge.
 */
public final class CarHomeStage extends ViewGroup {
    private final Map<String, View> blocks = new HashMap<>();
    private final Map<String, int[]> rects = new HashMap<>();
    private final int[] scratch = new int[4];
    private final float density;
    private int gap;

    public CarHomeStage(Context context) {
        this(context, null);
    }

    public CarHomeStage(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = context.getResources().getDisplayMetrics().density;
        gap = (int) (3 * density);
    }

    public void setGap(int pixels) {
        gap = pixels;
        requestLayout();
    }

    public void addBlock(String key, View child) {
        blocks.put(key, child);
        addView(child);
        requestLayout();
    }

    public View block(String key) {
        return blocks.get(key);
    }

    /** Replaces every rectangle at once; the stage relayouts only when something moved. */
    public void setRects(Map<String, int[]> next) {
        if (next.size() == rects.size() && sameSizes(next)) {
            return;
        }
        rects.clear();
        for (Map.Entry<String, int[]> entry : next.entrySet()) {
            rects.put(entry.getKey(), entry.getValue().clone());
        }
        requestLayout();
    }

    private boolean sameSizes(Map<String, int[]> next) {
        for (Map.Entry<String, int[]> entry : rects.entrySet()) {
            int[] other = next.get(entry.getKey());
            if (other == null || !Arrays.equals(entry.getValue(), other)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = resolveSize((int) (640 * density), widthSpec);
        int height = resolveSize((int) (360 * density), heightSpec);
        setMeasuredDimension(width, height);
        boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        for (Map.Entry<String, View> entry : blocks.entrySet()) {
            View child = entry.getValue();
            if (child.getVisibility() == View.GONE) {
                continue;
            }
            int[] rect = rects.get(entry.getKey());
            if (rect == null) {
                rect = new int[]{0, 0, CarHomeLayout.COLS, CarHomeLayout.ROWS};
            }
            frame(rect, width, height, rtl);
            child.measure(View.MeasureSpec.makeMeasureSpec(
                            Math.max(0, scratch[2] - scratch[0] - gap), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(
                            Math.max(0, scratch[3] - scratch[1] - gap), View.MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int width = right - left;
        int height = bottom - top;
        for (Map.Entry<String, View> entry : blocks.entrySet()) {
            View child = entry.getValue();
            if (child.getVisibility() == View.GONE) {
                continue;
            }
            int[] rect = rects.get(entry.getKey());
            if (rect == null) {
                rect = new int[]{0, 0, CarHomeLayout.COLS, CarHomeLayout.ROWS};
            }
            frame(rect, width, height, rtl);
            child.layout(scratch[0] + gap / 2, scratch[1] + gap / 2,
                    scratch[2] - gap + gap / 2, scratch[3] - gap + gap / 2);
        }
    }

    /** Grid cells to pixels for this stage, written into scratch as {left, top, right, bottom}. */
    private void frame(int[] rect, int width, int height, boolean rtl) {
        int innerW = width - getPaddingLeft() - getPaddingRight();
        int innerH = height - getPaddingTop() - getPaddingBottom();
        int cellW = innerW / CarHomeLayout.COLS;
        int cellH = innerH / CarHomeLayout.ROWS;
        int extraW = innerW - cellW * CarHomeLayout.COLS;
        int extraH = innerH - cellH * CarHomeLayout.ROWS;
        int x = rtl ? CarHomeLayout.mirrorX(rect[0], rect[2]) : rect[0];
        int start = getPaddingLeft() + x * cellW + Math.min(x, extraW);
        int end = getPaddingLeft() + (x + rect[2]) * cellW + Math.min(x + rect[2], extraW);
        int top = getPaddingTop() + rect[1] * cellH + Math.min(rect[1], extraH);
        int bottom = getPaddingTop() + (rect[1] + rect[3]) * cellH
                + Math.min(rect[1] + rect[3], extraH);
        scratch[0] = start;
        scratch[1] = top;
        scratch[2] = end;
        scratch[3] = bottom;
    }
}
