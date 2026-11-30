package org.adham.drivdeck;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

public final class UiKit {
    private UiKit() {
    }

    public enum ButtonStyle {
        PRIMARY,
        SECONDARY,
        DANGER,
        GHOST
    }

    public static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static int color(Context context, int resource) {
        return context.getColor(resource);
    }

    public static GradientDrawable shape(int fill, int radius, int stroke, int strokeWidth) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        if (strokeWidth > 0) {
            drawable.setStroke(strokeWidth, stroke);
        }
        return drawable;
    }

    public static RippleDrawable ripple(int fill, int pressed, int radius, int stroke,
                                        int strokeWidth) {
        GradientDrawable content = shape(fill, radius, stroke, strokeWidth);
        GradientDrawable mask = shape(0xFFFFFFFF, radius, 0, 0);
        return new RippleDrawable(ColorStateList.valueOf(pressed), content, mask);
    }

    public static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(shape(color(context, R.color.deck_surface), dp(context, 20),
                color(context, R.color.deck_border), dp(context, 1)));
        card.setPadding(dp(context, 16), dp(context, 16), dp(context, 16), dp(context, 16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(context, 12);
        card.setLayoutParams(params);
        return card;
    }

    public static TextView eyebrow(Context context, String value) {
        TextView view = text(context, value, 12, color(context, R.color.deck_accent), true);
        view.setLetterSpacing(0.12f);
        view.setPadding(0, 0, 0, dp(context, 4));
        return view;
    }

    public static TextView title(Context context, String value) {
        TextView view = text(context, value, 28, color(context, R.color.deck_text), true);
        view.setPadding(0, 0, 0, dp(context, 6));
        return view;
    }

    public static TextView section(Context context, String value) {
        return text(context, value, 13, color(context, R.color.deck_muted), true);
    }

    public static TextView body(Context context, String value) {
        return text(context, value, 15, color(context, R.color.deck_text), false);
    }

    public static TextView muted(Context context, String value) {
        return text(context, value, 13, color(context, R.color.deck_muted), false);
    }

    public static TextView status(Context context, String value) {
        TextView view = text(context, value, 13, color(context, R.color.deck_accent), true);
        view.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        view.setBackground(shape(color(context, R.color.deck_accent_dark), dp(context, 12),
                color(context, R.color.deck_border), dp(context, 1)));
        return view;
    }

    public static TextView text(Context context, String value, float size, int textColor,
                                boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(textColor);
        view.setGravity(Gravity.START);
        view.setLineSpacing(dp(context, 2), 1f);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    public static Button button(Context context, String label, ButtonStyle style) {
        Button view = new Button(context);
        view.setText(label);
        view.setTextSize(15);
        view.setAllCaps(false);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(context, 48));
        view.setPadding(dp(context, 14), 0, dp(context, 14), 0);
        view.setStateListAnimator(null);
        view.setBackgroundTintList(null);
        int fill;
        int pressed;
        int stroke;
        int textColor;
        switch (style) {
            case PRIMARY:
                fill = color(context, R.color.deck_accent);
                pressed = 0xFF7DD3FC;
                stroke = fill;
                textColor = color(context, R.color.deck_accent_dark);
                break;
            case DANGER:
                fill = color(context, R.color.deck_surface_elevated);
                pressed = 0xFF3A2228;
                stroke = color(context, R.color.deck_danger);
                textColor = color(context, R.color.deck_danger);
                break;
            case GHOST:
                fill = 0x00000000;
                pressed = color(context, R.color.deck_surface_elevated);
                stroke = 0x00000000;
                textColor = color(context, R.color.deck_muted);
                break;
            case SECONDARY:
            default:
                fill = color(context, R.color.deck_surface_elevated);
                pressed = 0xFF2B3947;
                stroke = color(context, R.color.deck_border);
                textColor = color(context, R.color.deck_text);
                break;
        }
        view.setBackground(ripple(fill, pressed, dp(context, 14), stroke, dp(context, 1)));
        view.setTextColor(textColor);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    public static EditText input(Context context, String hint, boolean password) {
        EditText view = new EditText(context);
        view.setHint(hint);
        view.setTextSize(15);
        view.setSingleLine(true);
        view.setTextColor(color(context, R.color.deck_text));
        view.setHintTextColor(color(context, R.color.deck_muted));
        view.setPadding(dp(context, 14), 0, dp(context, 14), 0);
        view.setMinHeight(dp(context, 52));
        view.setBackground(shape(color(context, R.color.deck_surface_elevated), dp(context, 12),
                color(context, R.color.deck_border), dp(context, 1)));
        if (password) {
            view.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        return view;
    }

    public static Spinner spinner(Context context) {
        Spinner view = new Spinner(context);
        view.setMinimumHeight(dp(context, 48));
        view.setPadding(dp(context, 14), 0, dp(context, 14), 0);
        view.setBackground(shape(color(context, R.color.deck_surface_elevated), dp(context, 12),
                color(context, R.color.deck_border), dp(context, 1)));
        view.setPopupBackgroundDrawable(shape(color(context, R.color.deck_surface_elevated),
                dp(context, 12), color(context, R.color.deck_border), dp(context, 1)));
        return view;
    }

    public static SeekBar seekBar(Context context) {
        SeekBar view = new SeekBar(context);
        view.setMax(1000);
        view.setClickable(true);
        view.setFocusable(true);
        view.setMinHeight(dp(context, 48));
        view.setPadding(dp(context, 4), 0, dp(context, 4), 0);
        view.setProgressTintList(ColorStateList.valueOf(color(context, R.color.deck_accent)));
        view.setThumbTintList(ColorStateList.valueOf(color(context, R.color.deck_accent)));
        view.setProgressBackgroundTintList(ColorStateList.valueOf(
                color(context, R.color.deck_border)));
        return view;
    }

    public static CheckBox checkBox(Context context, String label) {
        CheckBox view = new CheckBox(context);
        view.setText(label);
        view.setTextSize(14);
        view.setTextColor(color(context, R.color.deck_text));
        view.setMinHeight(dp(context, 48));
        view.setButtonTintList(ColorStateList.valueOf(color(context, R.color.deck_accent)));
        return view;
    }

    public static CheckedTextView listItem(Context context, String title, String subtitle) {
        CheckedTextView view = new CheckedTextView(context);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
        view.setMinHeight(dp(context, 64));
        view.setCheckMarkDrawable(null);
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_checked},
                shape(color(context, R.color.deck_accent_dark), dp(context, 12),
                        color(context, R.color.deck_accent), dp(context, 1)));
        background.addState(new int[]{android.R.attr.state_pressed},
                shape(color(context, R.color.deck_surface_elevated), dp(context, 12),
                        color(context, R.color.deck_border), dp(context, 1)));
        background.addState(new int[]{},
                shape(color(context, R.color.deck_surface), dp(context, 12),
                        color(context, R.color.deck_border), dp(context, 1)));
        view.setBackground(background);
        bindListItem(view, title, subtitle);
        return view;
    }

    public static void bindListItem(CheckedTextView view, String title, String subtitle) {
        Context context = view.getContext();
        SpannableStringBuilder value = new SpannableStringBuilder();
        int start = value.length();
        value.append(title);
        value.setSpan(new StyleSpan(Typeface.BOLD), start, value.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        value.setSpan(new AbsoluteSizeSpan(16, true), start, value.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        value.setSpan(new ForegroundColorSpan(color(context, R.color.deck_text)), start,
                value.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (subtitle != null && !subtitle.isEmpty()) {
            value.append('\n');
            start = value.length();
            value.append(subtitle);
            value.setSpan(new AbsoluteSizeSpan(13, true), start, value.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            value.setSpan(new ForegroundColorSpan(color(context, R.color.deck_muted)), start,
                    value.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        view.setText(value);
        view.setTextSize(15);
        view.setTextColor(color(context, R.color.deck_text));
    }

    public static LinearLayout row(Context context) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    public static LinearLayout.LayoutParams fullWidth(Context context) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams fullWidth(Context context, int height) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, height));
    }

    public static LinearLayout.LayoutParams weighted(Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4));
        return params;
    }

    public static View divider(Context context) {
        View view = new View(context);
        view.setBackgroundColor(color(context, R.color.deck_border));
        view.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 1)));
        return view;
    }

    public static View space(Context context, int height) {
        View view = new View(context);
        view.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, height)));
        return view;
    }

    public static void applySystemBarInsets(View view) {
        int baseLeft = view.getPaddingLeft();
        int baseTop = view.getPaddingTop();
        int baseRight = view.getPaddingRight();
        int baseBottom = view.getPaddingBottom();
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(baseLeft + bars.left, baseTop + bars.top,
                    baseRight + bars.right, baseBottom + bars.bottom);
            return insets;
        });
        view.requestApplyInsets();
    }

    public static void setEnabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.45f);
    }
}
