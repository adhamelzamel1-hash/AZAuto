package org.adham.drivdeck;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Phone-side control for the clock on the car screen: style, face, colour, or hidden. */
public final class CarClockActivity extends LocaleActivity {
    private static final int PER_ROW = 3;

    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener follow =
            (source, key) -> refresh();
    private android.content.SharedPreferences clockPrefs;
    private LinearLayout options;
    private CarClockView preview;
    private TextView hiddenNote;
    private android.widget.Button stepsOption;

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

        root.addView(UiKit.header(this, getString(R.string.clock_title)));
        TextView note = UiKit.muted(this, getString(R.string.clock_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 14));
        root.addView(note, UiKit.fullWidth(this));

        LinearLayout card = UiKit.card(this);
        preview = new CarClockView(this);
        card.addView(preview, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 130)));
        hiddenNote = UiKit.muted(this, getString(R.string.clock_option_hidden));
        hiddenNote.setGravity(Gravity.CENTER);
        hiddenNote.setMinHeight(UiKit.dp(this, 130));
        hiddenNote.setVisibility(View.GONE);
        card.addView(hiddenNote, UiKit.fullWidth(this));
        root.addView(card);

        options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        root.addView(options, UiKit.fullWidth(this));

        stepsOption = UiKit.button(this, getString(R.string.clock_steps_permission),
                UiKit.ButtonStyle.SECONDARY);
        stepsOption.setOnClickListener(v -> requestPermissions(
                new String[]{android.Manifest.permission.ACTIVITY_RECOGNITION}, 44));
        LinearLayout.LayoutParams stepsParams = UiKit.fullWidth(this);
        stepsParams.topMargin = UiKit.dp(this, 16);
        root.addView(stepsOption, stepsParams);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        clockPrefs = getSharedPreferences("car_clock", MODE_PRIVATE);
        clockPrefs.registerOnSharedPreferenceChangeListener(follow);
        refresh();
    }

    @Override
    protected void onDestroy() {
        if (clockPrefs != null) {
            clockPrefs.unregisterOnSharedPreferenceChangeListener(follow);
        }
        super.onDestroy();
    }

    private void refresh() {
        if (options == null) {
            return;
        }
        int style = CarClockView.style(this);
        boolean hidden = style == CarClockView.STYLE_HIDDEN;
        preview.setVisibility(hidden ? View.GONE : View.VISIBLE);
        hiddenNote.setVisibility(hidden ? View.VISIBLE : View.GONE);

        options.removeAllViews();
        addSection(getString(R.string.clock_style_title));
        LinearLayout styles = UiKit.row(this);
        styles.addView(option(getString(R.string.car_clock_analog),
                style == CarClockView.STYLE_ANALOG, () -> pick(CarClockView.STYLE_ANALOG)),
                UiKit.weighted(this));
        styles.addView(option(getString(R.string.car_clock_digital),
                style == CarClockView.STYLE_DIGITAL, () -> pick(CarClockView.STYLE_DIGITAL)),
                UiKit.weighted(this));
        styles.addView(option(getString(R.string.clock_option_hidden), hidden,
                () -> pick(CarClockView.STYLE_HIDDEN)), UiKit.weighted(this));
        options.addView(styles, UiKit.fullWidth(this));

        if (hidden) {
            return;
        }
        addSection(getString(R.string.clock_face_title));
        addChoices(CarClockView.faceLabels(this, style), CarClockView.faceIndex(this, style),
                index -> CarClockView.setFaceIndex(this, style, index));
        addSection(getString(R.string.clock_theme_title));
        addChoices(CarClockView.themeLabels(this), CarClockView.themeIndex(this),
                index -> CarClockView.setThemeIndex(this, index));

        boolean counting = checkSelfPermission(android.Manifest.permission.ACTIVITY_RECOGNITION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        stepsOption.setVisibility(counting ? View.GONE : View.VISIBLE);
    }

    private void pick(int style) {
        CarClockView.setStyle(this, style);
        refresh();
    }

    private void addSection(String value) {
        TextView label = UiKit.section(this, value);
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.topMargin = UiKit.dp(this, 14);
        params.bottomMargin = UiKit.dp(this, 4);
        options.addView(label, params);
    }

    private void addChoices(String[] labels, int selected, IntConsumer onPick) {
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % PER_ROW == 0) {
                row = UiKit.row(this);
                options.addView(row, UiKit.fullWidth(this));
            }
            final int index = i;
            row.addView(option(labels[i], i == selected, () -> {
                onPick.accept(index);
                refresh();
            }), UiKit.weighted(this));
        }
        int remainder = labels.length % PER_ROW;
        for (int i = remainder; i > 0 && i < PER_ROW; i++) {
            View spacer = new View(this);
            spacer.setVisibility(View.INVISIBLE);
            row.addView(spacer, UiKit.weighted(this));
        }
    }

    private TextView option(String label, boolean selected, Runnable onPick) {
        int accent = Theme.color(this, R.color.deck_accent);
        TextView chip = UiKit.text(this, label, 14,
                selected ? accent : Theme.color(this, R.color.deck_text), selected);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(UiKit.dp(this, 46));
        chip.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 8),
                UiKit.dp(this, 6), UiKit.dp(this, 8));
        chip.setBackground(UiKit.ripple(
                selected ? UiKit.withAlpha(accent, 46)
                        : Theme.color(this, R.color.deck_surface_elevated),
                Theme.color(this, R.color.deck_border), UiKit.dp(this, 12),
                selected ? accent : Theme.color(this, R.color.deck_border), UiKit.dp(this, 1)));
        chip.setOnClickListener(v -> onPick.run());
        return chip;
    }
}
