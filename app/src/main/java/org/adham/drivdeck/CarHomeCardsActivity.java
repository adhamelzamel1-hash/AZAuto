package org.adham.drivdeck;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Phone-side control for which cards the head unit shows on its home screen. */
public final class CarHomeCardsActivity extends LocaleActivity {
    private static final String[] KEYS = {
            CarHomeCards.HERO, CarHomeCards.CONTINUE, CarHomeCards.RECENT,
            CarHomeCards.NEWS, CarHomeCards.WEATHER};
    private static final int[] LABELS = {
            R.string.home_card_hero, R.string.car_continue_watching,
            R.string.car_recently_watched, R.string.home_card_news, R.string.home_card_weather};

    private final SharedPreferences.OnSharedPreferenceChangeListener follow =
            (source, key) -> refresh();
    private SharedPreferences prefs;
    private LinearLayout rows;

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

        root.addView(UiKit.header(this, getString(R.string.home_cards_title)));
        TextView note = UiKit.muted(this, getString(R.string.home_cards_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 14));
        root.addView(note, UiKit.fullWidth(this));

        rows = UiKit.card(this);
        root.addView(rows, UiKit.fullWidth(this));

        Button arrange = UiKit.button(this, getString(R.string.car_home_layout_title),
                UiKit.ButtonStyle.SECONDARY);
        arrange.setOnClickListener(v -> startActivity(new Intent(this,
                CarHomeLayoutActivity.class)));
        LinearLayout.LayoutParams arrangeParams = UiKit.fullWidth(this);
        arrangeParams.topMargin = UiKit.dp(this, 16);
        root.addView(arrange, arrangeParams);

        Button driving = UiKit.button(this, getString(R.string.speed_open),
                UiKit.ButtonStyle.SECONDARY);
        driving.setOnClickListener(v -> startActivity(new Intent(this,
                CarSpeedActivity.class)));
        LinearLayout.LayoutParams drivingParams = UiKit.fullWidth(this);
        drivingParams.topMargin = UiKit.dp(this, 10);
        root.addView(driving, drivingParams);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        prefs = getSharedPreferences(CarHomeCards.PREFS, MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(follow);
        refresh();
    }

    @Override
    protected void onDestroy() {
        if (prefs != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(follow);
        }
        super.onDestroy();
    }

    private void refresh() {
        if (rows == null) {
            return;
        }
        rows.removeAllViews();
        for (int index = 0; index < KEYS.length; index++) {
            if (index > 0) {
                rows.addView(UiKit.divider(this), UiKit.fullWidth(this));
            }
            rows.addView(row(getString(LABELS[index]), KEYS[index]), UiKit.fullWidth(this));
        }
    }

    private LinearLayout row(String label, String key) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));

        TextView name = UiKit.text(this, label, 15,
                Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(name, UiKit.weighted(this));

        boolean shown = CarHomeCards.shown(this, key);
        int accent = Theme.color(this, R.color.deck_accent);
        int tint = shown ? accent : Theme.color(this, R.color.deck_muted);
        TextView chip = UiKit.text(this,
                getString(shown ? R.string.home_card_showing : R.string.home_card_hidden),
                13, tint, shown);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(UiKit.dp(this, 40));
        chip.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        chip.setBackground(UiKit.ripple(
                UiKit.withAlpha(tint, shown ? 46 : 26),
                Theme.color(this, R.color.deck_border), UiKit.dp(this, 12), tint,
                UiKit.dp(this, 1)));
        chip.setOnClickListener(v -> CarHomeCards.setShown(this, key, !shown));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.setMarginStart(UiKit.dp(this, 10));
        line.addView(chip, chipParams);
        return line;
    }
}
