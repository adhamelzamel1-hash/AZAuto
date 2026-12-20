package org.adham.drivdeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * Phone-side editor for the car home: tap a block to pick it, drag it where you want it, pull the
 * corner to size it. What is drawn here is the grid the head unit lays the same cards out on.
 */
public final class CarHomeLayoutActivity extends LocaleActivity {
    private final Map<String, int[]> rects = new HashMap<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private StageEditor editor;
    private TextView selectedLabel;
    private TextView note;
    private LinearLayout chips;
    private Button apply;
    private String selected = CarHomeLayout.HERO;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = UiKit.dp(this, 16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.car_home_layout_title)));
        note = UiKit.muted(this, getString(R.string.car_home_layout_note));
        LinearLayout.LayoutParams noteParams = UiKit.fullWidth(this);
        noteParams.bottomMargin = UiKit.dp(this, 14);
        root.addView(note, noteParams);

        LinearLayout card = UiKit.card(this);
        editor = new StageEditor(this);
        card.addView(editor, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 190)));
        root.addView(card, UiKit.fullWidth(this));

        selectedLabel = UiKit.text(this, "", 14, Theme.color(this, R.color.deck_accent), true);
        selectedLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelParams = UiKit.fullWidth(this);
        labelParams.topMargin = UiKit.dp(this, 14);
        labelParams.bottomMargin = UiKit.dp(this, 4);
        root.addView(selectedLabel, labelParams);

        chips = UiKit.row(this);
        for (String key : CarHomeLayout.BLOCKS) {
            chips.addView(pickChip(key), UiKit.weighted(this));
        }
        root.addView(chips, UiKit.fullWidth(this));

        LinearLayout actions = UiKit.row(this);
        LinearLayout.LayoutParams resetParams = UiKit.weighted(this);
        Button reset = UiKit.button(this, getString(R.string.car_home_layout_reset),
                UiKit.ButtonStyle.SECONDARY);
        reset.setOnClickListener(v -> {
            CarHomeLayout.reset(this);
            load();
            refresh();
        });
        actions.addView(reset, resetParams);
        LinearLayout.LayoutParams applyParams = UiKit.weighted(this);
        applyParams.setMarginStart(UiKit.dp(this, 8));
        apply = UiKit.button(this, getString(R.string.car_home_layout_apply),
                UiKit.ButtonStyle.PRIMARY);
        apply.setOnClickListener(v -> {
            CarHomeLayout.setEnabled(this, !CarHomeLayout.enabled(this));
            refresh();
        });
        actions.addView(apply, applyParams);
        LinearLayout.LayoutParams actionParams = UiKit.fullWidth(this);
        actionParams.topMargin = UiKit.dp(this, 16);
        root.addView(actions, actionParams);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        load();
        refresh();
    }

    private void load() {
        rects.clear();
        for (String key : CarHomeLayout.BLOCKS) {
            rects.put(key, CarHomeLayout.rect(this, key));
        }
        editor.invalidate();
    }

    private void refresh() {
        boolean on = CarHomeLayout.enabled(this);
        selectedLabel.setText(blockLabel(selected));
        note.setText(getString(on ? R.string.car_home_layout_note : R.string.car_home_layout_off));
        apply.setText(getString(on
                ? R.string.car_home_layout_stop : R.string.car_home_layout_apply));
        for (int i = 0; i < chips.getChildCount(); i++) {
            styleChip(chips.getChildAt(i), selected.equals(chips.getChildAt(i).getTag()));
        }
        editor.invalidate();
    }

    private TextView pickChip(String key) {
        TextView chip = UiKit.text(this, blockLabel(key), 12,
                Theme.color(this, R.color.deck_text), false);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setMinHeight(UiKit.dp(this, 44));
        chip.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 6),
                UiKit.dp(this, 4), UiKit.dp(this, 6));
        chip.setTag(key);
        styleChip(chip, false);
        chip.setOnClickListener(v -> {
            selected = (String) v.getTag();
            refresh();
        });
        return chip;
    }

    private void styleChip(View chip, boolean on) {
        int accent = Theme.color(this, R.color.deck_accent);
        chip.setBackground(UiKit.ripple(
                UiKit.withAlpha(accent, on ? 46 : 0),
                Theme.color(this, R.color.deck_surface_elevated), UiKit.dp(this, 12),
                Theme.color(this, R.color.deck_border), UiKit.dp(this, 1)));
    }

    private String blockLabel(String key) {
        int label;
        if (CarHomeLayout.CLOCK.equals(key)) {
            label = R.string.clock_title;
        } else if (CarHomeLayout.TICKER.equals(key)) {
            label = R.string.home_card_news;
        } else if (CarHomeLayout.WEATHER.equals(key)) {
            label = R.string.home_card_weather;
        } else {
            label = R.string.home_card_hero;
        }
        return getString(label);
    }



    /** Draws the grid and takes the drags; a move or a resize is written when the finger lifts. */
    private final class StageEditor extends View {
        /** How close to the corner a touch has to be to count as grabbing the handle. */
        private static final int GRIP_DP = 30;
        /** How far inside the corner the handle sits, so it never falls off a block at the edge. */
        private static final int HANDLE_IN_DP = 11;
        private static final int NONE = 0;
        private static final int MOVE = 1;
        private static final int GROW = 2;
        private static final int WIDTH = 3;
        private static final int HEIGHT = 4;

        private final float[] grip = new float[2];
        private int mode = NONE;
        private float downX;
        private float downY;
        private int[] downRect;
        private int[] lastValid;

        StageEditor(android.content.Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(heightSpec) : width * 9 / 16;
            setMeasuredDimension(width, Math.max(UiKit.dp(getContext(), 140), height));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            int radius = UiKit.dp(getContext(), 10);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(UiKit.withAlpha(Theme.color(getContext(), R.color.deck_muted), 0x18));
            canvas.drawRoundRect(new RectF(0, 0, w, h), radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(UiKit.dp(getContext(), 1));
            paint.setColor(UiKit.withAlpha(Theme.color(getContext(), R.color.deck_border), 0x55));
            for (int i = 1; i < CarHomeLayout.COLS; i++) {
                float x = i * w / CarHomeLayout.COLS;
                canvas.drawLine(x, 0, x, h, paint);
            }
            for (int i = 1; i < CarHomeLayout.ROWS; i++) {
                float y = i * h / CarHomeLayout.ROWS;
                canvas.drawLine(0, y, w, y, paint);
            }
            int accent = Theme.color(getContext(), R.color.deck_accent);
            int text = Theme.color(getContext(), R.color.deck_text);
            RectF box = new RectF();
            for (String key : CarHomeLayout.BLOCKS) {
                int[] rect = rects.get(key);
                if (rect == null) {
                    continue;
                }
                cellRect(rect, box);
                boolean on = key.equals(selected);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(UiKit.withAlpha(accent, on ? 0x4D : 0x26));
                canvas.drawRoundRect(box, UiKit.dp(getContext(), 8),
                        UiKit.dp(getContext(), 8), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(UiKit.dp(getContext(), on ? 2 : 1));
                paint.setColor(on ? accent : UiKit.withAlpha(text, 0x55));
                canvas.drawRoundRect(box, UiKit.dp(getContext(), 8),
                        UiKit.dp(getContext(), 8), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(UiKit.dp(getContext(), 11));
                paint.setColor(text);
                String label = blockLabel(key);
                if (paint.measureText(label) > box.width() - UiKit.dp(getContext(), 12)) {
                    label = label.substring(0, 1);
                }
                canvas.drawText(label, box.centerX(),
                        box.centerY() + paint.getTextSize() * 0.35f, paint);
                if (on) {
                    drawHandle(canvas, box, accent);
                }
            }
        }

        /** The resize grip, kept inside the block so a thumb can always reach it. */
        private void drawHandle(Canvas canvas, RectF box, int accent) {
            handleCenter(box, grip);
            float half = UiKit.dp(getContext(), 9);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(accent);
            canvas.drawRoundRect(new RectF(grip[0] - half, grip[1] - half,
                    grip[0] + half, grip[1] + half), half * 0.6f, half * 0.6f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(UiKit.dp(getContext(), 2));
            paint.setColor(Theme.color(getContext(), R.color.deck_background));
            canvas.drawLine(grip[0] - half * 0.42f, grip[1] + half * 0.42f,
                    grip[0] + half * 0.42f, grip[1] - half * 0.42f, paint);
        }

        private void handleCenter(RectF box, float[] out) {
            int in = UiKit.dp(getContext(), HANDLE_IN_DP);
            out[0] = box.right - in;
            out[1] = box.bottom - in;
        }

        /** Maps grid cells to pixels, mirrored the way the head unit mirrors them. */
        private void cellRect(int[] rect, RectF out) {
            float w = getWidth();
            float h = getHeight();
            int x = rtl() ? CarHomeLayout.mirrorX(rect[0], rect[2]) : rect[0];
            out.set(x * w / CarHomeLayout.COLS, rect[1] * h / CarHomeLayout.ROWS,
                    (x + rect[2]) * w / CarHomeLayout.COLS,
                    (rect[1] + rect[3]) * h / CarHomeLayout.ROWS);
        }

        private boolean rtl() {
            return getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                float x = event.getX();
                float y = event.getY();
                RectF box = new RectF();
                String hit = handleAt(x, y, box) != null ? selected : null;
                if (hit == null) {
                    hit = blockAt(x, y, box);
                }
                if (hit == null) {
                    return false;
                }
                // The editor sits in a scroll view; without this the page eats every vertical drag.
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                selected = hit;
                downX = x;
                downY = y;
                downRect = rects.get(hit).clone();
                lastValid = downRect.clone();
                cellRect(downRect, box);
                mode = modeFor(x, y, box);
                refresh();
                return true;
            }
            if (mode == NONE) {
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                int dx = Math.round((event.getX() - downX) * CarHomeLayout.COLS / getWidth());
                int dy = Math.round((event.getY() - downY) * CarHomeLayout.ROWS / getHeight());
                if (rtl()) {
                    dx = -dx;
                }
                int[] next = CarHomeLayout.dragged(CarHomeLayout.indexFor(selected), downRect,
                        dx, dy, dragMode(), neighbours());
                if (next != null) {
                    lastValid = next;
                }
                rects.put(selected, lastValid.clone());
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mode = NONE;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                CarHomeLayout.setRect(CarHomeLayoutActivity.this, selected, lastValid);
                refresh();
                return true;
            }
            return true;
        }

        /** The selected block's grip, which reaches past the block's edge so it stays grabbable. */
        private String handleAt(float x, float y, RectF out) {
            int[] rect = rects.get(selected);
            if (rect == null) {
                return null;
            }
            cellRect(rect, out);
            handleCenter(out, grip);
            float slop = UiKit.dp(getContext(), GRIP_DP);
            return Math.hypot(x - grip[0], y - grip[1]) <= slop ? selected : null;
        }

        /**
         * Edges resize, the middle moves. A block too short for both bands only ever moves, so a
         * one-row strip cannot get stuck at its minimum height.
         */
        private int modeFor(float x, float y, RectF box) {
            handleCenter(box, grip);
            float slop = UiKit.dp(getContext(), GRIP_DP);
            if (Math.hypot(x - grip[0], y - grip[1]) <= slop) {
                return GROW;
            }
            int edge = UiKit.dp(getContext(), 14);
            boolean right = x >= box.right - edge;
            boolean bottom = y >= box.bottom - edge;
            if (right && box.width() > slop * 2) {
                return bottom && box.height() > slop * 2 ? GROW : WIDTH;
            }
            return bottom && box.height() > slop * 2 ? HEIGHT : MOVE;
        }

        private int dragMode() {
            if (mode == GROW) {
                return CarHomeLayout.DRAG_GROW;
            }
            if (mode == WIDTH) {
                return CarHomeLayout.DRAG_WIDTH;
            }
            if (mode == HEIGHT) {
                return CarHomeLayout.DRAG_HEIGHT;
            }
            return CarHomeLayout.DRAG_MOVE;
        }

        private String blockAt(float x, float y, RectF out) {
            for (String key : CarHomeLayout.BLOCKS) {
                int[] rect = rects.get(key);
                if (rect == null) {
                    continue;
                }
                cellRect(rect, out);
                if (x >= out.left && x <= out.right && y >= out.top && y <= out.bottom) {
                    return key;
                }
            }
            return null;
        }

        /** The other blocks, which the dragged one is not allowed to land on. */
        private int[][] neighbours() {
            int[][] others = new int[CarHomeLayout.BLOCKS.length][];
            for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
                String key = CarHomeLayout.BLOCKS[i];
                others[i] = key.equals(selected) ? null : rects.get(key);
            }
            return others;
        }
    }
}
