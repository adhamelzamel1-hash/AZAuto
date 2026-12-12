package org.adham.drivdeck;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

public final class ThemeActivity extends LocaleActivity {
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

        root.addView(UiKit.header(this, getString(R.string.theme_title)));
        TextView note = UiKit.muted(this, getString(R.string.theme_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 14));
        root.addView(note, UiKit.fullWidth(this));

        LinearLayout card = UiKit.card(this);
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        addOption(group, Theme.AUTO, getString(R.string.theme_mode_auto));
        addOption(group, Theme.DAY, getString(R.string.theme_mode_day));
        addOption(group, Theme.NIGHT, getString(R.string.theme_mode_night));
        String current = Theme.mode(this);
        int index = Theme.DAY.equals(current) ? 1 : Theme.NIGHT.equals(current) ? 2 : 0;
        group.check(group.getChildAt(index).getId());
        group.setOnCheckedChangeListener((radioGroup, checkedId) -> {
            View child = radioGroup.findViewById(checkedId);
            String mode = (String) child.getTag();
            if (!mode.equals(Theme.mode(this))) {
                Theme.setMode(this, mode);
                recreate();
            }
        });
        card.addView(group, UiKit.fullWidth(this));
        root.addView(card);
        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
    }

    private void addOption(RadioGroup group, String mode, String label) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setTag(mode);
        button.setText(label);
        button.setTextSize(18);
        button.setTextColor(Theme.color(this, R.color.deck_text));
        button.setMinHeight(UiKit.dp(this, 56));
        button.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 12),
                UiKit.dp(this, 8), UiKit.dp(this, 12));
        button.setButtonTintList(android.content.res.ColorStateList.valueOf(
                Theme.color(this, R.color.deck_accent)));
        group.addView(button, new RadioGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
