package org.adham.drivdeck;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;

public final class LanguageActivity extends LocaleActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.deck_background));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = UiKit.dp(this, 16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.eyebrow(this, "AZAUTO"));
        root.addView(UiKit.title(this, getString(R.string.language_title)));
        root.addView(UiKit.muted(this, getString(R.string.language_note)),
                UiKit.fullWidth(this));

        LinearLayout card = UiKit.card(this);
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        addOption(group, LocaleHelper.ENGLISH, "English");
        addOption(group, LocaleHelper.ARABIC, "العربية");
        addOption(group, LocaleHelper.GERMAN, "Deutsch");
        String current = LocaleHelper.getLanguage(this);
        if (LocaleHelper.ENGLISH.equals(current)) {
            group.check(group.getChildAt(0).getId());
        } else if (LocaleHelper.ARABIC.equals(current)) {
            group.check(group.getChildAt(1).getId());
        } else {
            group.check(group.getChildAt(2).getId());
        }
        group.setOnCheckedChangeListener((radioGroup, checkedId) -> {
            View child = radioGroup.findViewById(checkedId);
            String language = (String) child.getTag();
            if (!language.equals(LocaleHelper.getLanguage(this))) {
                LocaleHelper.setLanguage(this, language);
                recreate();
            }
        });
        card.addView(group, UiKit.fullWidth(this));
        root.addView(card);
        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
    }

    private void addOption(RadioGroup group, String language, String label) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setTag(language);
        button.setText(label);
        button.setTextSize(18);
        button.setMinHeight(UiKit.dp(this, 56));
        button.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 12),
                UiKit.dp(this, 8), UiKit.dp(this, 12));
        button.setButtonTintList(android.content.res.ColorStateList.valueOf(
                getColor(R.color.deck_accent)));
        group.addView(button, new RadioGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
