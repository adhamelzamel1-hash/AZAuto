package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The speed limit, changed where the driver is already looking. Tapping the plate on the car screen
 * opens this, so a new number is a thumb-width away instead of a keyboard, a phone in a pocket and
 * a stop at the side of the road. Everything here writes into the same preferences the phone screen
 * uses, so the two never disagree.
 */
public final class CarLimitPanel extends LinearLayout {
    /** Where the panel is hosted, so its close button can take it away. */
    public interface Host {
        void closeLimitPanel();
    }

    private final Context app;
    private TextView plate;
    private TextView plateCaption;
    private final TextView[] presetChips = new TextView[CarSpeedPrefs.CAR_PRESETS.length];
    private TextView offChip;
    private TextView liveChip;
    private TextView autoChip;
    private TextView takenChip;

    public CarLimitPanel(Context context, Host host) {
        super(context);
        this.app = context;
        setOrientation(VERTICAL);
        setBackground(UiKit.shape(Theme.color(context, R.color.deck_surface),
                UiKit.dp(context, 18), Theme.color(context, R.color.deck_border),
                UiKit.dp(context, 1)));
        int inset = UiKit.dp(context, 16);
        setPadding(inset, inset, inset, inset);

        addView(titleRow(host), UiKit.fullWidth(context));
        addView(stepperRow(), UiKit.fullWidth(context));
        addView(fineRow(), UiKit.fullWidth(context));
        addView(presetBlock(), UiKit.fullWidth(context));
        addView(UiKit.divider(context), UiKit.fullWidth(context));
        LinearLayout toggles = new LinearLayout(context);
        toggles.setOrientation(VERTICAL);
        toggles.addView(toggleRow(), UiKit.fullWidth(context));
        takenChip = UiKit.text(context, context.getString(R.string.car_limit_taken), 11,
                Theme.color(context, R.color.deck_accent), false);
        LinearLayout.LayoutParams takenParams = UiKit.fullWidth(context);
        takenParams.topMargin = UiKit.dp(context, 8);
        toggles.addView(takenChip, takenParams);
        addView(toggles, UiKit.fullWidth(context));

        TextView note = UiKit.muted(context, context.getString(R.string.car_limit_note));
        note.setPadding(0, UiKit.dp(context, 10), 0, 0);
        addView(note, UiKit.fullWidth(context));

        refresh();
    }

    /** Reads the preferences again: on open, and whenever the phone edits the same numbers. */
    public void refresh() {
        int limit = CarSpeedPrefs.limit(app);
        boolean mapped = CarSpeedPrefs.mapLimit(app);
        plate.setText(limit > 0 ? String.valueOf(limit) : "\u2014");
        plate.setBackground(UiKit.shape(limit > 0 ? 0xFFF6F7FA
                : Theme.color(app, R.color.deck_surface_elevated), UiKit.dp(app, 54),
                limit > 0 ? 0xFFD0342A : Theme.color(app, R.color.deck_border),
                UiKit.dp(app, limit > 0 ? 5 : 1)));
        plate.setTextColor(limit > 0 ? 0xFF16202E : Theme.color(app, R.color.deck_muted));
        plateCaption.setText(limit > 0 ? R.string.car_limit_unit : R.string.car_limit_none);
        for (int index = 0; index < presetChips.length; index++) {
            label(presetChips[index], CarSpeedPrefs.CAR_PRESETS[index] == limit);
        }
        label(offChip, limit == 0);
        label(liveChip, CarSpeedPrefs.live(app));
        label(autoChip, mapped);
        // Only worth saying once the driver has taken the plate away from the map.
        takenChip.setVisibility(mapped || limit <= 0 ? View.GONE : View.VISIBLE);
    }

    private View titleRow(Host host) {
        LinearLayout row = UiKit.row(app);
        TextView title = UiKit.text(app, app.getString(R.string.car_limit_title), 16,
                Theme.color(app, R.color.deck_text), true);
        title.setSingleLine(true);
        row.addView(title, UiKit.weighted(app));
        Button close = UiKit.circleButton(app, "\u2715", 44, 16,
                Theme.color(app, R.color.deck_surface_elevated),
                Theme.color(app, R.color.deck_muted));
        close.setContentDescription(app.getString(R.string.car_limit_close));
        close.setOnClickListener(v -> host.closeLimitPanel());
        row.addView(close, new LinearLayout.LayoutParams(
                UiKit.dp(app, 44), UiKit.dp(app, 44)));
        return row;
    }

    /** The plate between two big steppers: the pair a driver actually uses on the move. */
    private View stepperRow() {
        LinearLayout row = UiKit.row(app);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, UiKit.dp(app, 10), 0, 0);
        int surface = Theme.color(app, R.color.deck_surface_elevated);
        int text = Theme.color(app, R.color.deck_text);

        Button less = UiKit.circleButton(app, "\u2212", 68, 26, surface, text);
        less.setContentDescription(app.getString(R.string.car_limit_lower));
        less.setOnClickListener(v -> shift(-CarSpeedPrefs.CAR_STEP));
        row.addView(less);

        plate = UiKit.text(app, "", 34, text, true);
        plate.setGravity(Gravity.CENTER);
        // A sign reads left to right whichever way the screen's language runs.
        plate.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout.LayoutParams plateParams = new LinearLayout.LayoutParams(
                UiKit.dp(app, 108), UiKit.dp(app, 108));
        plateParams.setMargins(UiKit.dp(app, 12), 0, UiKit.dp(app, 12), 0);
        row.addView(plate, plateParams);

        Button more = UiKit.circleButton(app, "+", 68, 26, surface, text);
        more.setContentDescription(app.getString(R.string.car_limit_raise));
        more.setOnClickListener(v -> shift(CarSpeedPrefs.CAR_STEP));
        row.addView(more);
        return row;
    }

    private View fineRow() {
        LinearLayout row = UiKit.row(app);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, UiKit.dp(app, 8), 0, 0);
        int surface = Theme.color(app, R.color.deck_surface_elevated);
        int text = Theme.color(app, R.color.deck_text);

        Button less = UiKit.circleButton(app, "\u2212", 46, 18, surface, text);
        less.setContentDescription(app.getString(R.string.car_limit_lower_one));
        less.setOnClickListener(v -> shift(-1));
        row.addView(less);

        plateCaption = UiKit.text(app, "", 12, Theme.color(app, R.color.deck_muted), false);
        plateCaption.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                UiKit.dp(app, 108), ViewGroup.LayoutParams.WRAP_CONTENT);
        captionParams.setMargins(UiKit.dp(app, 12), 0, UiKit.dp(app, 12), 0);
        row.addView(plateCaption, captionParams);

        Button more = UiKit.circleButton(app, "+", 46, 18, surface, text);
        more.setContentDescription(app.getString(R.string.car_limit_raise_one));
        more.setOnClickListener(v -> shift(1));
        row.addView(more);
        return row;
    }

    private View presetBlock() {
        LinearLayout whole = new LinearLayout(app);
        whole.setOrientation(VERTICAL);
        whole.setPadding(0, UiKit.dp(app, 14), 0, 0);
        TextView caption = UiKit.text(app, app.getString(R.string.car_limit_presets), 12,
                Theme.color(app, R.color.deck_muted), false);
        caption.setPadding(0, 0, 0, UiKit.dp(app, 4));
        whole.addView(caption, UiKit.fullWidth(app));

        LinearLayout line = UiKit.row(app);
        for (int index = 0; index < presetChips.length; index++) {
            final int kmh = CarSpeedPrefs.CAR_PRESETS[index];
            presetChips[index] = pressable(String.valueOf(kmh), () -> set(kmh));
            line.addView(presetChips[index], UiKit.weighted(app));
            if (index == 2) {
                whole.addView(line, UiKit.fullWidth(app));
                line = UiKit.row(app);
            }
        }
        offChip = pressable(app.getString(R.string.car_limit_none_short), () -> set(0));
        line.addView(offChip, UiKit.weighted(app));
        whole.addView(line, UiKit.fullWidth(app));
        return whole;
    }

    private View toggleRow() {
        LinearLayout row = UiKit.row(app);
        row.setPadding(0, UiKit.dp(app, 12), 0, 0);
        liveChip = pressable(app.getString(R.string.car_limit_live), () -> {
            CarSpeedPrefs.setLive(app, !CarSpeedPrefs.live(app));
            refresh();
        });
        row.addView(liveChip, UiKit.weighted(app));
        autoChip = pressable(app.getString(R.string.car_limit_auto), () -> {
            CarSpeedPrefs.setMapLimit(app, !CarSpeedPrefs.mapLimit(app));
            refresh();
        });
        row.addView(autoChip, UiKit.weighted(app));
        return row;
    }

    private TextView pressable(String value, Runnable action) {
        TextView chip = UiKit.text(app, value, 15, Theme.color(app, R.color.deck_text), true);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(UiKit.dp(app, 52));
        chip.setPadding(UiKit.dp(app, 6), UiKit.dp(app, 10),
                UiKit.dp(app, 6), UiKit.dp(app, 10));
        chip.setOnClickListener(v -> action.run());
        return chip;
    }

    /** A chosen chip reads the way the phone screen's own switches do: accent, bold, filled. */
    private void label(TextView chip, boolean on) {
        int accent = Theme.color(app, R.color.deck_accent);
        int tint = on ? accent : Theme.color(app, R.color.deck_muted);
        chip.setTextColor(tint);
        chip.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        chip.setBackground(UiKit.ripple(UiKit.withAlpha(tint, on ? 46 : 26),
                Theme.color(app, R.color.deck_border), UiKit.dp(app, 12), tint,
                UiKit.dp(app, 1)));
    }

    private void shift(int delta) {
        set(CarSpeedPrefs.stepped(CarSpeedPrefs.limit(app), delta));
    }

    /**
     * Writes the number the driver asked for. If the map was supplying the plate, this takes it
     * back: a stepper that did nothing because the next street had a different limit would read as
     * a dead button, and the switch chip below visibly changes with it.
     */
    private void set(int kmh) {
        CarSpeedPrefs.setLimit(app, kmh);
        CarSpeedPrefs.setMapLimit(app, false);
        refresh();
    }
}
