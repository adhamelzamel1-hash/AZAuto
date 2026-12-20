package org.adham.drivdeck;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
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

/**
 * Phone-side editor for the car home: tap a block to pick it, drag it where you want it, pull the
 * corner to size it, and switch the cards you do not want off the screen from the same place. What
 * is drawn here is the grid the head unit lays the same cards out on.
 */
public final class CarHomeLayoutActivity extends LocaleActivity {
    /** The two cards that live inside the hero column and have no block of their own. */
    private static final String[] EXTRA_CARDS = {CarHomeCards.CONTINUE, CarHomeCards.RECENT};
    private static final int[] EXTRA_LABELS = {
            R.string.car_continue_watching, R.string.car_recently_watched};

    private final SharedPreferences.OnSharedPreferenceChangeListener follow =
            (source, key) -> buildCards();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int[][] board;
    private StageEditor editor;
    private TextView selectedLabel;
    private TextView note;
    private LinearLayout chips;
    private LinearLayout cardRows;
    private Button apply;
    private SharedPreferences cardPrefs;
    private int selected = CarHomeLayout.indexFor(CarHomeLayout.HERO);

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
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 230)));
        root.addView(card, UiKit.fullWidth(this));

        selectedLabel = UiKit.text(this, "", 14, Theme.color(this, R.color.deck_accent), true);
        selectedLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelParams = UiKit.fullWidth(this);
        labelParams.topMargin = UiKit.dp(this, 14);
        labelParams.bottomMargin = UiKit.dp(this, 4);
        root.addView(selectedLabel, labelParams);

        chips = UiKit.row(this);
        for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
            chips.addView(pickChip(i), UiKit.weighted(this));
        }
        root.addView(chips, UiKit.fullWidth(this));

        LinearLayout shown = UiKit.card(this);
        shown.addView(UiKit.section(this, getString(R.string.car_home_shown_title)),
                UiKit.fullWidth(this));
        shown.addView(UiKit.muted(this, getString(R.string.home_cards_note)),
                UiKit.fullWidth(this));
        cardRows = new LinearLayout(this);
        cardRows.setOrientation(LinearLayout.VERTICAL);
        shown.addView(cardRows, UiKit.fullWidth(this));
        LinearLayout.LayoutParams shownParams = UiKit.fullWidth(this);
        shownParams.topMargin = UiKit.dp(this, 16);
        root.addView(shown, shownParams);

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

        Button driving = UiKit.button(this, getString(R.string.speed_open),
                UiKit.ButtonStyle.SECONDARY);
        driving.setOnClickListener(v -> startActivity(new Intent(this, CarSpeedActivity.class)));
        LinearLayout.LayoutParams drivingParams = UiKit.fullWidth(this);
        drivingParams.topMargin = UiKit.dp(this, 10);
        root.addView(driving, drivingParams);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        cardPrefs = getSharedPreferences(CarHomeCards.PREFS, MODE_PRIVATE);
        load();
        buildCards();
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        cardPrefs.registerOnSharedPreferenceChangeListener(follow);
        getSharedPreferences("car_clock", MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(follow);
        buildCards();
        editor.invalidate();
    }

    @Override
    protected void onPause() {
        cardPrefs.unregisterOnSharedPreferenceChangeListener(follow);
        getSharedPreferences("car_clock", MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(follow);
        super.onPause();
    }

    /** The same cells the head unit uses, drawn the way the head unit shows them. */
    private void load() {
        board = CarHomeLayout.board(this);
        if (editor != null) {
            editor.invalidate();
        }
    }

    private void refresh() {
        boolean on = CarHomeLayout.enabled(this);
        selectedLabel.setText(getString(blockLabel(selected)));
        note.setText(getString(on ? R.string.car_home_layout_note : R.string.car_home_layout_off));
        apply.setText(getString(on
                ? R.string.car_home_layout_stop : R.string.car_home_layout_apply));
        for (int i = 0; i < chips.getChildCount(); i++) {
            styleChip(chips.getChildAt(i), i == selected);
        }
        if (editor != null) {
            editor.invalidate();
        }
    }

    /** The show-and-hide rows, rebuilt whenever the phone or the car changes them. */
    private void buildCards() {
        if (cardRows == null) {
            return;
        }
        cardRows.removeAllViews();
        for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
            if (i > 0) {
                cardRows.addView(UiKit.divider(this), UiKit.fullWidth(this));
            }
            final int index = i;
            cardRows.addView(cardRow(getString(blockLabel(i)), i), UiKit.fullWidth(this));
            cardRows.getChildAt(cardRows.getChildCount() - 1).setOnClickListener(v -> {
                selected = index;
                refresh();
            });
        }
        for (int i = 0; i < EXTRA_CARDS.length; i++) {
            final String key = EXTRA_CARDS[i];
            cardRows.addView(UiKit.divider(this), UiKit.fullWidth(this));
            cardRows.addView(toggleRow(getString(EXTRA_LABELS[i]),
                    CarHomeCards.shown(this, key),
                    shown -> CarHomeCards.setShown(this, key, shown)),
                    UiKit.fullWidth(this));
        }
    }

    /** A block row whose chip hides the card, and whose body picks the block for dragging. */
    private View cardRow(String label, int index) {
        return toggleRow(label, blockShown(index), on -> setBlockShown(index, on));
    }

    private View toggleRow(String label, boolean shown,
                           java.util.function.Consumer<Boolean> set) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));

        TextView name = UiKit.text(this, label, 15,
                Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(name, UiKit.weighted(this));

        TextView chip = UiKit.text(this,
                getString(shown ? R.string.home_card_showing : R.string.home_card_hidden),
                13, tint(shown), shown);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(UiKit.dp(this, 40));
        chip.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        chip.setBackground(UiKit.ripple(UiKit.withAlpha(tint(shown), shown ? 46 : 26),
                Theme.color(this, R.color.deck_border), UiKit.dp(this, 12), tint(shown),
                UiKit.dp(this, 1)));
        chip.setOnClickListener(v -> set.accept(!shown));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.setMarginStart(UiKit.dp(this, 10));
        line.addView(chip, chipParams);
        return line;
    }

    private int tint(boolean shown) {
        return Theme.color(this, shown ? R.color.deck_accent : R.color.deck_muted);
    }

    private boolean blockShown(int index) {
        String key = CarHomeLayout.BLOCKS[index];
        if (CarHomeLayout.CLOCK.equals(key)) {
            return CarClockView.style(this) != CarClockView.STYLE_HIDDEN;
        }
        return CarHomeCards.shown(this, cardKey(key));
    }

    private void setBlockShown(int index, boolean shown) {
        String key = CarHomeLayout.BLOCKS[index];
        if (CarHomeLayout.CLOCK.equals(key)) {
            CarClockView.setVisible(this, shown);
        } else {
            CarHomeCards.setShown(this, cardKey(key), shown);
        }
    }

    private static String cardKey(String block) {
        if (CarHomeLayout.TICKER.equals(block)) {
            return CarHomeCards.NEWS;
        }
        if (CarHomeLayout.WEATHER.equals(block)) {
            return CarHomeCards.WEATHER;
        }
        return CarHomeCards.HERO;
    }

    private TextView pickChip(int index) {
        TextView chip = UiKit.text(this, getString(blockLabel(index)), 12,
                Theme.color(this, R.color.deck_text), false);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setMinHeight(UiKit.dp(this, 44));
        chip.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 6),
                UiKit.dp(this, 4), UiKit.dp(this, 6));
        styleChip(chip, false);
        chip.setOnClickListener(v -> {
            selected = index;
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

    private int blockLabel(int index) {
        String key = CarHomeLayout.BLOCKS[index];
        if (CarHomeLayout.CLOCK.equals(key)) {
            return R.string.clock_title;
        }
        if (CarHomeLayout.TICKER.equals(key)) {
            return R.string.home_card_news;
        }
        if (CarHomeLayout.WEATHER.equals(key)) {
            return R.string.home_card_weather;
        }
        return R.string.home_card_hero;
    }

    /** Draws the grid and takes the drags; the whole board is written when the finger lifts. */
    private final class StageEditor extends View {
        /** How close to the corner a touch has to be to count as grabbing the handle. */
        private static final int GRIP_DP = 30;
        /** How far inside the corner the handle sits, so it never falls off a block at the edge. */
        private static final int HANDLE_IN_DP = 11;
        /** How wide a band along an edge resizes instead of moving. */
        private static final int EDGE_DP = 14;
        private static final int NONE = 0;
        private static final int MOVE = 1;
        private static final int GROW = 2;
        private static final int WIDTH = 3;
        private static final int HEIGHT = 4;

        private final float[] grip = new float[2];
        private final DashPathEffect off = new DashPathEffect(
                new float[]{UiKit.dp(getContext(), 4), UiKit.dp(getContext(), 3)}, 0);
        private int mode = NONE;
        private float downX;
        private float downY;
        private int[][] downBoard;
        private int[][] lastBoard;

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
            if (board == null) {
                return;
            }
            for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
                int[] rect = board[i];
                if (rect == null) {
                    continue;
                }
                cellRect(rect, box);
                boolean on = i == selected;
                boolean live = blockShown(i);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(UiKit.withAlpha(accent, on ? 0x4D : live ? 0x26 : 0x10));
                canvas.drawRoundRect(box, UiKit.dp(getContext(), 8),
                        UiKit.dp(getContext(), 8), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(UiKit.dp(getContext(), on ? 2 : 1));
                paint.setColor(on ? accent : UiKit.withAlpha(text, live ? 0x55 : 0x33));
                paint.setPathEffect(live ? null : off);
                canvas.drawRoundRect(box, UiKit.dp(getContext(), 8),
                        UiKit.dp(getContext(), 8), paint);
                paint.setPathEffect(null);
                paint.setStyle(Paint.Style.FILL);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(UiKit.dp(getContext(), 11));
                paint.setColor(UiKit.withAlpha(text, live ? 0xFF : 0x80));
                String label = getString(blockLabel(i));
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

        /** Grid cells to pixels, the same columns the head unit lays the cards out on. */
        private void cellRect(int[] rect, RectF out) {
            float w = getWidth();
            float h = getHeight();
            out.set(rect[0] * w / CarHomeLayout.COLS, rect[1] * h / CarHomeLayout.ROWS,
                    (rect[0] + rect[2]) * w / CarHomeLayout.COLS,
                    (rect[1] + rect[3]) * h / CarHomeLayout.ROWS);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (board == null) {
                return false;
            }
            if (action == MotionEvent.ACTION_DOWN) {
                float x = event.getX();
                float y = event.getY();
                RectF box = new RectF();
                int hit = gripNear(x, y, box) ? selected : -1;
                if (hit < 0) {
                    hit = blockAt(x, y, box);
                }
                if (hit < 0) {
                    return false;
                }
                // The editor sits in a scroll view; without this the page eats every vertical drag.
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                selected = hit;
                downX = x;
                downY = y;
                downBoard = CarHomeLayout.copyOf(board);
                lastBoard = downBoard;
                cellRect(board[hit], box);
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
                int[][] next = mode == MOVE
                        ? CarHomeLayout.slide(selected, downBoard, dx, dy)
                        : CarHomeLayout.stretch(selected, downBoard, dx, dy, dragMode());
                if (next != null) {
                    lastBoard = next;
                }
                board = CarHomeLayout.copyOf(lastBoard);
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mode = NONE;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                CarHomeLayout.setBoard(CarHomeLayoutActivity.this, board);
                refresh();
                return true;
            }
            return true;
        }

        /** True when the touch lands on the selected block's grip. */
        private boolean gripNear(float x, float y, RectF out) {
            if (selected < 0 || selected >= board.length || board[selected] == null) {
                return false;
            }
            cellRect(board[selected], out);
            handleCenter(out, grip);
            return Math.hypot(x - grip[0], y - grip[1]) <= gripRadius(out);
        }

        /**
         * A one-row strip gets a grip no wider than itself, so its corner stays the only thing a
         * thumb can grab there instead of the whole block turning into a resize.
         */
        private float gripRadius(RectF box) {
            float reach = UiKit.dp(getContext(), GRIP_DP);
            float small = Math.min(box.width(), box.height()) * 0.5f
                    + UiKit.dp(getContext(), 10);
            return Math.max(UiKit.dp(getContext(), 18), Math.min(reach, small));
        }

        /** The corner grows both ways, an edge one way, the middle moves. */
        private int modeFor(float x, float y, RectF box) {
            handleCenter(box, grip);
            if (Math.hypot(x - grip[0], y - grip[1]) <= gripRadius(box)) {
                return GROW;
            }
            int edge = UiKit.dp(getContext(), EDGE_DP);
            boolean right = x >= box.right - edge;
            boolean bottom = y >= box.bottom - edge;
            if (right && box.width() > edge * 3) {
                return bottom && box.height() > edge * 3 ? GROW : WIDTH;
            }
            return bottom && box.height() > edge * 3 ? HEIGHT : MOVE;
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

        private int blockAt(float x, float y, RectF out) {
            for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
                int[] rect = board[i];
                if (rect == null) {
                    continue;
                }
                cellRect(rect, out);
                if (x >= out.left && x <= out.right && y >= out.top && y <= out.bottom) {
                    return i;
                }
            }
            return -1;
        }
    }
}
