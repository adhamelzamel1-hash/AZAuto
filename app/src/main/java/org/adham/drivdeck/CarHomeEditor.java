package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * The arrangement editor drawn straight over the car's own home screen. Nothing here is a picture
 * of the screen: the cards underneath are the real ones, so pulling a corner resizes what the
 * driver is looking at, and the board is written the moment the finger lifts.
 */
public final class CarHomeEditor extends View {
    /** How far inside a corner a touch still counts as the hide or the size handle. */
    private static final float REACH_DP = 26f;
    /** How wide a band along an edge sizes that one way instead of moving the block. */
    private static final float EDGE_DP = 14f;
    /** The biggest the two corner badges are ever drawn, so a huge card does not get huge dots. */
    private static final float BADGE_DP = 13f;

    /** Everything the overlay needs from the screen it is editing. */
    public interface Host {
        /** The grid as it stands, with a hidden card holding no cells. */
        int[][] board();

        /** Pixel box of one block, indexed the way {@link CarHomeLayout#BLOCKS} is. */
        boolean boxOf(int index, float[] out);

        /** The pixel box the grid itself occupies, so a drag converts to cells the same way. */
        void gridBox(float[] out);

        /** Where the blocks are while a finger is still down. */
        void preview(int[][] next);

        /** The drag ended; keep it. */
        void commit(int[][] next);

        /** The cross was pressed on a block. */
        void hide(int index);

        boolean hasHidden();

        void restoreHidden();
    }

    private final Host host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] box = new float[4];
    private final float[] grid = new float[4];
    private final RectF shape = new RectF();
    private final RectF restoreHit = new RectF();
    private final DashPathEffect dashes;
    private final DashPathEffect fine;
    private final float reach;
    private final float edge;
    private final float radius;
    private final float badgeMax;
    private final float hintSize;
    private final float labelSize;

    private int dragging = -1;
    private int dragZone;
    private float downX;
    private float downY;
    private int[][] base;
    private int[][] last;
    private boolean restoreShown;

    public CarHomeEditor(Context context, Host host) {
        super(context);
        this.host = host;
        float density = context.getResources().getDisplayMetrics().density;
        reach = REACH_DP * density;
        edge = EDGE_DP * density;
        radius = 8f * density;
        badgeMax = BADGE_DP * density;
        hintSize = 12f * density;
        labelSize = 13f * density;
        dashes = new DashPathEffect(new float[]{5f * density, 4f * density}, 0f);
        fine = new DashPathEffect(new float[]{3f * density, 3f * density}, 0f);
    }

    /** Called whenever the screen underneath moves, so the overlay never shows a stale board. */
    public void follow() {
        dragging = -1;
        base = null;
        last = null;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int accent = Theme.color(getContext(), R.color.deck_accent);
        int danger = Theme.color(getContext(), R.color.deck_danger);
        int text = Theme.color(getContext(), R.color.deck_text);
        host.gridBox(grid);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(UiKit.withAlpha(Theme.color(getContext(), R.color.deck_background), 0x99));
        canvas.drawRect(grid[0], grid[1], grid[2], grid[3], paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(UiKit.withAlpha(text, 0x22));
        paint.setPathEffect(fine);
        for (int i = 1; i < CarHomeLayout.COLS; i++) {
            float x = grid[0] + i * (grid[2] - grid[0]) / CarHomeLayout.COLS;
            canvas.drawLine(x, grid[1], x, grid[3], paint);
        }
        for (int i = 1; i < CarHomeLayout.ROWS; i++) {
            float y = grid[1] + i * (grid[3] - grid[1]) / CarHomeLayout.ROWS;
            canvas.drawLine(grid[0], y, grid[2], y, paint);
        }
        paint.setPathEffect(null);

        int[][] board = host.board();
        for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
            if (board[i] == null || !host.boxOf(i, box)) {
                continue;
            }
            drawBlock(canvas, i, accent, danger, text);
        }
        drawHint(canvas, text);
        drawRestore(canvas, accent, danger, text);
    }

    /** The outline, the cross and the grip of one block. */
    private void drawBlock(Canvas canvas, int index, int accent, int danger, int text) {
        float w = box[2] - box[0];
        float h = box[3] - box[1];
        boolean sign = CarHomeLayout.BLOCKS[index].equals(CarHomeLayout.SIGN);
        float corner = CarHomeLayout.cornerReach(w, h, reach);
        shape.set(box[0], box[1], box[2], box[3]);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(index == dragging ? 3f : 2f);
        paint.setColor(UiKit.withAlpha(accent, index == dragging ? 0xFF : 0xB0));
        if (sign) {
            paint.setPathEffect(dashes);
            canvas.drawOval(shape, paint);
            paint.setPathEffect(null);
        } else {
            canvas.drawRoundRect(shape, radius, radius, paint);
        }
        float inset = corner * 0.62f;
        float badge = Math.min(corner * 0.52f, badgeMax);
        if (badge <= 0f) {
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(danger);
        canvas.drawCircle(box[2] - inset, box[1] + inset, badge, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, badge * 0.22f));
        paint.setColor(0xFFFFFFFF);
        float arm = badge * 0.46f;
        canvas.drawLine(box[2] - inset - arm, box[1] + inset - arm,
                box[2] - inset + arm, box[1] + inset + arm, paint);
        canvas.drawLine(box[2] - inset - arm, box[1] + inset + arm,
                box[2] - inset + arm, box[1] + inset - arm, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        canvas.drawRoundRect(box[2] - inset - badge, box[3] - inset - badge,
                box[2] - inset + badge, box[3] - inset + badge, badge * 0.5f, badge * 0.5f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, badge * 0.2f));
        paint.setColor(UiKit.withAlpha(text, 0x33));
        canvas.drawLine(box[2] - inset - arm, box[3] - inset + arm,
                box[2] - inset + arm, box[3] - inset - arm, paint);
    }

    private void drawHint(Canvas canvas, int text) {
        String hint = getContext().getString(R.string.car_edit_hint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(hintSize);
        paint.setTextAlign(Paint.Align.CENTER);
        float width = paint.measureText(hint) + hintSize * 2f;
        float cx = (grid[0] + grid[2]) / 2f;
        float top = Math.max(0f, grid[1] - hintSize * 2.4f);
        paint.setColor(UiKit.withAlpha(Theme.color(getContext(), R.color.deck_surface_elevated),
                0xF0));
        canvas.drawRoundRect(cx - width / 2f, top, cx + width / 2f, top + hintSize * 2f,
                hintSize * 0.7f, hintSize * 0.7f, paint);
        paint.setColor(UiKit.withAlpha(text, 0xE6));
        canvas.drawText(hint, cx, top + hintSize * 1.32f, paint);
    }

    /** The only way back for a card hidden here, so the screen can never be left empty by accident. */
    private void drawRestore(Canvas canvas, int accent, int danger, int text) {
        restoreShown = host.hasHidden();
        restoreHit.setEmpty();
        if (!restoreShown) {
            return;
        }
        String label = getContext().getString(R.string.car_edit_restore);
        paint.setTextSize(labelSize);
        paint.setTextAlign(Paint.Align.LEFT);
        float pad = labelSize * 1.1f;
        float height = labelSize * 2.4f;
        float left = grid[0];
        float top = grid[3] - height;
        restoreHit.set(left, top, left + paint.measureText(label) + pad * 2f, grid[3]);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(UiKit.withAlpha(Theme.color(getContext(), R.color.deck_surface_elevated),
                0xF2));
        canvas.drawRoundRect(restoreHit, height * 0.4f, height * 0.4f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(UiKit.withAlpha(accent, 0xAA));
        canvas.drawRoundRect(restoreHit, height * 0.4f, height * 0.4f, paint);
        float dotX = left + pad * 0.62f;
        float dotY = top + height / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(danger);
        canvas.drawCircle(dotX, dotY, labelSize * 0.42f, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("+", dotX, dotY + labelSize * 0.16f, paint);
        paint.setColor(UiKit.withAlpha(text, 0xF0));
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(label, left + pad, top + height * 0.66f, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            return press(event.getX(), event.getY());
        }
        if (dragging < 0) {
            return action == MotionEvent.ACTION_UP;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            slide(event.getX(), event.getY());
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (last != null) {
                host.commit(last);
            }
            dragging = -1;
            base = null;
            last = null;
            invalidate();
            return true;
        }
        return true;
    }

    private boolean press(float x, float y) {
        if (restoreShown && restoreHit.contains(x, y)) {
            host.restoreHidden();
            follow();
            return true;
        }
        int index = pick(x, y);
        if (index < 0) {
            return true;                     // sky: swallow the tap rather than waking a card
        }
        int zone = CarHomeLayout.zoneAt(x, y, box[0], box[1], box[2], box[3], reach, edge);
        if (CarHomeLayout.BLOCKS[index].equals(CarHomeLayout.SIGN)
                && (zone == CarHomeLayout.ZONE_WIDTH || zone == CarHomeLayout.ZONE_HEIGHT)) {
            zone = CarHomeLayout.ZONE_GROW;  // the plate is one circle, it only ever grows evenly
        }
        if (zone == CarHomeLayout.ZONE_CLOSE) {
            host.hide(index);
            follow();
            return true;
        }
        if (zone == CarHomeLayout.ZONE_OUTSIDE) {
            return true;
        }
        dragging = index;
        dragZone = zone;
        downX = x;
        downY = y;
        base = CarHomeLayout.copyOf(host.board());
        last = base;
        invalidate();
        return true;
    }

    private void slide(float x, float y) {
        host.gridBox(grid);
        int dx = Math.round((x - downX) * CarHomeLayout.COLS / Math.max(1f, grid[2] - grid[0]));
        int dy = Math.round((y - downY) * CarHomeLayout.ROWS / Math.max(1f, grid[3] - grid[1]));
        int[][] next = dragZone == CarHomeLayout.ZONE_BODY
                ? CarHomeLayout.slide(dragging, base, dx, dy)
                : CarHomeLayout.stretch(dragging, base, dx, dy, dragMode());
        if (next != null) {
            last = next;
            host.preview(next);
        }
        invalidate();
    }

    private int dragMode() {
        if (dragZone == CarHomeLayout.ZONE_WIDTH) {
            return CarHomeLayout.DRAG_WIDTH;
        }
        if (dragZone == CarHomeLayout.ZONE_HEIGHT) {
            return CarHomeLayout.DRAG_HEIGHT;
        }
        return CarHomeLayout.DRAG_GROW;
    }

    /**
     * The sign is picked first: it lies over the cards, so its pixels come before theirs. A block
     * the board has no cells for is skipped even though it still has a box — an emptied clock card
     * and a plate that is switched off answer to nothing until they are brought back.
     */
    private int pick(float x, float y) {
        int[][] board = host.board();
        int sign = CarHomeLayout.indexFor(CarHomeLayout.SIGN);
        if (board[sign] != null && host.boxOf(sign, box) && zoneInside(x, y)) {
            return sign;
        }
        for (int i = 0; i < CarHomeLayout.CARDS.length; i++) {
            if (board[i] != null && host.boxOf(i, box) && zoneInside(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private boolean zoneInside(float x, float y) {
        return CarHomeLayout.zoneAt(x, y, box[0], box[1], box[2], box[3], reach, edge)
                != CarHomeLayout.ZONE_OUTSIDE;
    }
}
