package org.adham.drivdeck;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Phone-side control for the car screen that follows the real car: live speed, the limit sign and
 * the tone. It also shows the speed the phone is reading right now, so the GPS can be checked
 * before getting on the road.
 */
public final class CarSpeedActivity extends LocaleActivity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            showSpeed();
            feedMapLimit();
            showMapLimit();
            main.postDelayed(this, 1000L);
        }
    };

    private TextView liveChip;
    private TextView beepChip;
    private TextView mapChip;
    private TextView mapValue;
    private TextView nowValue;
    private TextView offsetValue;
    private EditText limitInput;
    private Button permission;
    private CarMotion motion;
    private android.media.ToneGenerator testTone;
    private MapSpeedLimit mapLimit;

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

        root.addView(UiKit.header(this, getString(R.string.speed_title)));
        TextView note = UiKit.muted(this, getString(R.string.speed_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 14));
        root.addView(note, UiKit.fullWidth(this));

        LinearLayout card = UiKit.card(this);
        addToggle(card, getString(R.string.speed_live),
                () -> CarSpeedPrefs.live(this), on -> CarSpeedPrefs.setLive(this, on),
                chip -> liveChip = chip);
        card.addView(UiKit.divider(this), UiKit.fullWidth(this));
        card.addView(speedRow(), UiKit.fullWidth(this));
        card.addView(UiKit.divider(this), UiKit.fullWidth(this));
        card.addView(offsetRow(), UiKit.fullWidth(this));
        card.addView(UiKit.divider(this), UiKit.fullWidth(this));
        card.addView(limitRow(), UiKit.fullWidth(this));
        card.addView(UiKit.divider(this), UiKit.fullWidth(this));
        card.addView(mapLimitBlock(), UiKit.fullWidth(this));
        card.addView(UiKit.divider(this), UiKit.fullWidth(this));
        addToggle(card, getString(R.string.speed_beep),
                () -> CarSpeedPrefs.beep(this), on -> CarSpeedPrefs.setBeep(this, on),
                chip -> beepChip = chip);
        root.addView(card, UiKit.fullWidth(this));

        Button toneTest = UiKit.button(this, getString(R.string.speed_beep_test),
                UiKit.ButtonStyle.SECONDARY);
        toneTest.setOnClickListener(v -> testTone = SpeedTone.play(testTone));
        LinearLayout.LayoutParams toneParams = UiKit.fullWidth(this);
        toneParams.topMargin = UiKit.dp(this, 14);
        root.addView(toneTest, toneParams);

        permission = UiKit.button(this, getString(R.string.speed_permission),
                UiKit.ButtonStyle.SECONDARY);
        permission.setOnClickListener(v -> requestPermissions(
                new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION}, 42));
        LinearLayout.LayoutParams permissionParams = UiKit.fullWidth(this);
        permissionParams.topMargin = UiKit.dp(this, 14);
        root.addView(permission, permissionParams);

        Button appSettings = UiKit.button(this, getString(R.string.speed_app_settings),
                UiKit.ButtonStyle.GHOST);
        appSettings.setOnClickListener(v -> openAppSettings());
        LinearLayout.LayoutParams settingsParams = UiKit.fullWidth(this);
        settingsParams.topMargin = UiKit.dp(this, 10);
        root.addView(appSettings, settingsParams);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (CarMotion.available(this)) {
            motion = new CarMotion(this);
            motion.start();
            main.postDelayed(poll, 600L);
        }
        refresh();
        showSpeed();
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(poll);
        SpeedTone.release(testTone);
        testTone = null;
        stopMapLimit();
        if (motion != null) {
            motion.stop();
            motion = null;
        }
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        refresh();
    }

    private void refresh() {
        boolean live = CarSpeedPrefs.live(this);
        label(liveChip, live);
        label(beepChip, CarSpeedPrefs.beep(this));
        if (mapChip != null) {
            label(mapChip, CarSpeedPrefs.mapLimit(this));
        }
        permission.setVisibility(CarMotion.available(this) ? View.GONE : View.VISIBLE);
        if (offsetValue != null) {
            int offset = CarSpeedPrefs.offset(this);
            offsetValue.setText(signed(offset));
            offsetValue.setTextColor(Theme.color(this,
                    offset == 0 ? R.color.deck_text : R.color.deck_accent));
        }
        syncMapLimit();
        showMapLimit();
    }

    /**
     * The map limit switch, the number the map is giving right now and a note on where that comes
     * from. The lookup runs here too, while the screen is open, so the street can be checked before
     * getting on the road.
     */
    private View mapLimitBlock() {
        LinearLayout whole = new LinearLayout(this);
        whole.setOrientation(LinearLayout.VERTICAL);
        addToggle(whole, getString(R.string.speed_map_limit),
                () -> CarSpeedPrefs.mapLimit(this), on -> CarSpeedPrefs.setMapLimit(this, on),
                chip -> mapChip = chip);
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, 0, 0, UiKit.dp(this, 4));
        line.addView(UiKit.text(this, getString(R.string.speed_map_now), 14,
                Theme.color(this, R.color.deck_muted), false), UiKit.weighted(this));
        mapValue = UiKit.text(this, "", 14, Theme.color(this, R.color.deck_muted), true);
        line.addView(mapValue, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        whole.addView(line, UiKit.fullWidth(this));
        TextView note = UiKit.muted(this, getString(R.string.speed_map_note));
        note.setPadding(0, UiKit.dp(this, 2), 0, UiKit.dp(this, 8));
        whole.addView(note, UiKit.fullWidth(this));
        return whole;
    }

    private void syncMapLimit() {
        boolean wanted = CarSpeedPrefs.mapLimit(this) && motion != null;
        if (wanted && mapLimit == null) {
            mapLimit = new MapSpeedLimit(this);
            mapLimit.setListener(this::showMapLimit);
            mapLimit.start();
        } else if (!wanted) {
            stopMapLimit();
        }
    }

    private void stopMapLimit() {
        if (mapLimit != null) {
            mapLimit.stop();
            mapLimit = null;
        }
    }

    private void feedMapLimit() {
        if (mapLimit == null || motion == null || Double.isNaN(motion.latitude())) {
            return;
        }
        mapLimit.observe(motion.latitude(), motion.longitude(), SystemClock.uptimeMillis());
    }

    private void showMapLimit() {
        if (mapValue == null) {
            return;
        }
        int color = R.color.deck_muted;
        String text;
        if (!CarSpeedPrefs.mapLimit(this)) {
            text = getString(R.string.speed_map_off);
        } else if (mapLimit == null) {
            text = getString(R.string.speed_no_fix);
        } else {
            int status = mapLimit.status();
            if (status == MapSpeedLimit.KNOWN) {
                text = mapLimit.limit() + " km/h";
                color = R.color.deck_accent;
            } else if (status == MapSpeedLimit.UNMAPPED) {
                text = getString(R.string.speed_map_unmapped);
            } else if (status == MapSpeedLimit.UNAVAILABLE) {
                text = getString(R.string.speed_map_unavailable);
            } else if (status == MapSpeedLimit.HELD) {
                text = getString(R.string.speed_map_held);
            } else if (status == MapSpeedLimit.LOADING) {
                text = getString(R.string.speed_map_loading);
            } else {
                text = getString(R.string.speed_no_fix);
            }
        }
        mapValue.setText(text);
        mapValue.setTextColor(Theme.color(this, color));
    }

    private void showSpeed() {
        if (nowValue == null) {
            return;
        }
        boolean fixed = motion != null && motion.hasFix();
        nowValue.setText(fixed
                ? String.format(Locale.US, "%.0f km/h", motion.kmh())
                : getString(R.string.speed_no_fix));
        nowValue.setTextColor(Theme.color(this,
                fixed ? R.color.deck_accent : R.color.deck_muted));
    }

    /**
     * Adds a name on the left and a chip on the right that flips a switch when tapped. The chip is
     * handed to {@code keep} because it lives inside the row, not in the card directly.
     */
    private void addToggle(LinearLayout parent, String label,
                           java.util.function.BooleanSupplier current,
                           java.util.function.Consumer<Boolean> set,
                           java.util.function.Consumer<TextView> keep) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        TextView name = UiKit.text(this, label, 15,
                Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(name, UiKit.weighted(this));
        TextView chip = chip(current.getAsBoolean());
        chip.setOnClickListener(v -> {
            set.accept(!current.getAsBoolean());
            refresh();
        });
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.setMarginStart(UiKit.dp(this, 10));
        line.addView(chip, chipParams);
        keep.accept(chip);
        parent.addView(line, UiKit.fullWidth(this));
    }

    private View speedRow() {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        line.addView(UiKit.text(this, getString(R.string.speed_now), 15,
                Theme.color(this, R.color.deck_text), true), UiKit.weighted(this));
        nowValue = UiKit.text(this, getString(R.string.speed_no_fix), 14,
                Theme.color(this, R.color.deck_muted), true);
        line.addView(nowValue, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return line;
    }

    /**
     * The gap between the phone's GPS and the car's own dial, stepped by one. Tapping the number
     * returns it to zero, which is the reading the app used before the option existed.
     */
    private View offsetRow() {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        TextView name = UiKit.text(this, getString(R.string.speed_offset), 15,
                Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        line.addView(name, UiKit.weighted(this));

        int surface = Theme.color(this, R.color.deck_surface_elevated);
        int text = Theme.color(this, R.color.deck_text);
        LinearLayout step = new LinearLayout(this);
        step.setOrientation(LinearLayout.HORIZONTAL);
        step.setGravity(Gravity.CENTER_VERTICAL);

        Button less = UiKit.circleButton(this, "−", 40, 20, surface, text);
        less.setContentDescription(getString(R.string.speed_offset_lower));
        less.setOnClickListener(v -> shiftOffset(-1));
        step.addView(less);

        offsetValue = UiKit.text(this, signed(CarSpeedPrefs.offset(this)), 16, text, true);
        offsetValue.setGravity(Gravity.CENTER);
        // A sign belongs to the left of a number even when the screen reads right to left.
        offsetValue.setTextDirection(View.TEXT_DIRECTION_LTR);
        offsetValue.setMinWidth(UiKit.dp(this, 46));
        offsetValue.setOnClickListener(v -> {
            CarSpeedPrefs.setOffset(this, 0);
            refresh();
        });
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valueParams.setMarginStart(UiKit.dp(this, 4));
        valueParams.setMarginEnd(UiKit.dp(this, 4));
        step.addView(offsetValue, valueParams);

        Button more = UiKit.circleButton(this, "+", 40, 18, surface, text);
        more.setContentDescription(getString(R.string.speed_offset_raise));
        more.setOnClickListener(v -> shiftOffset(1));
        step.addView(more);

        LinearLayout.LayoutParams stepParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stepParams.setMarginStart(UiKit.dp(this, 10));
        line.addView(step, stepParams);

        LinearLayout whole = new LinearLayout(this);
        whole.setOrientation(LinearLayout.VERTICAL);
        whole.addView(line, UiKit.fullWidth(this));
        TextView note = UiKit.muted(this, getString(R.string.speed_offset_note));
        note.setPadding(0, UiKit.dp(this, 2), 0, 0);
        whole.addView(note, UiKit.fullWidth(this));
        return whole;
    }

    private void shiftOffset(int delta) {
        CarSpeedPrefs.setOffset(this, CarSpeedPrefs.offset(this) + delta);
        refresh();
    }

    /** A correction of zero reads as nothing, and a positive one says so with its sign. */
    private static String signed(int kmh) {
        if (kmh > 0) {
            return "+" + kmh;
        }
        return String.valueOf(kmh);
    }

    private View limitRow() {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        TextView name = UiKit.text(this, getString(R.string.speed_limit), 15,
                Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        line.addView(name, UiKit.weighted(this));
        limitInput = UiKit.input(this, getString(R.string.speed_limit_hint), false);
        limitInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        limitInput.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(3)});
        int current = CarSpeedPrefs.limit(this);
        limitInput.setText(current == 0 ? "" : String.valueOf(current));
        limitInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                CarSpeedPrefs.setLimit(CarSpeedActivity.this, parseInt(s));
            }
        });
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                UiKit.dp(this, 92), ViewGroup.LayoutParams.WRAP_CONTENT);
        inputParams.setMarginStart(UiKit.dp(this, 10));
        line.addView(limitInput, inputParams);

        LinearLayout whole = new LinearLayout(this);
        whole.setOrientation(LinearLayout.VERTICAL);
        whole.addView(line, UiKit.fullWidth(this));
        TextView hint = UiKit.muted(this, getString(R.string.speed_limit_car_hint));
        hint.setPadding(0, UiKit.dp(this, 2), 0, 0);
        whole.addView(hint, UiKit.fullWidth(this));
        return whole;
    }

    private static int parseInt(CharSequence text) {
        try {
            return Integer.parseInt(text.toString().trim());
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    private TextView chip(boolean on) {
        int accent = Theme.color(this, R.color.deck_accent);
        int tint = on ? accent : Theme.color(this, R.color.deck_muted);
        TextView chip = UiKit.text(this,
                getString(on ? R.string.speed_enabled : R.string.speed_disabled),
                13, tint, on);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(UiKit.dp(this, 40));
        chip.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        chip.setBackground(UiKit.ripple(
                UiKit.withAlpha(tint, on ? 46 : 26),
                Theme.color(this, R.color.deck_border), UiKit.dp(this, 12), tint,
                UiKit.dp(this, 1)));
        return chip;
    }

    private static void label(TextView chip, boolean on) {
        int accent = chip.getContext().getColor(R.color.deck_accent);
        int muted = chip.getContext().getColor(R.color.deck_muted);
        int tint = on ? accent : muted;
        chip.setText(on ? R.string.speed_enabled : R.string.speed_disabled);
        chip.setTextColor(tint);
        chip.setTypeface(null, on ? android.graphics.Typeface.BOLD
                : android.graphics.Typeface.NORMAL);
        chip.setBackground(UiKit.ripple(
                UiKit.withAlpha(tint, on ? 46 : 26),
                chip.getContext().getColor(R.color.deck_border),
                UiKit.dp(chip.getContext(), 12), tint, UiKit.dp(chip.getContext(), 1)));
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        } catch (Exception error) {
            // No settings screen on this device.
        }
    }
}
