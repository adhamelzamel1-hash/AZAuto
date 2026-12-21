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
    private static final java.util.WeakHashMap<Context, Float> UI_SCALES =
            new java.util.WeakHashMap<>();
    /** Contexts that draw the car display, which keeps its own look and size. */
    private static final java.util.WeakHashMap<Context, Boolean> CAR_CONTEXTS =
            new java.util.WeakHashMap<>();

    private UiKit() {
    }

    public static void markCarContext(Context context) {
        if (context != null) {
            CAR_CONTEXTS.put(context, Boolean.TRUE);
        }
    }

    public static boolean isCarContext(Context context) {
        return context != null && CAR_CONTEXTS.containsKey(context);
    }

    /** How long an animation of {@code baseMs} runs under the viewer's motion choices. */
    public static long animDuration(Context context, long baseMs) {
        if (isCarContext(context)) {
            return baseMs;
        }
        return AppearancePrefs.animDuration(context, baseMs);
    }

    public static void setUiScale(Context context, float scale) {
        if (scale > 1.001f) {
            UI_SCALES.put(context, scale);
        } else {
            UI_SCALES.remove(context);
        }
    }

    public static float uiScale(Context context) {
        Float scale = UI_SCALES.get(context);
        return scale == null ? 1f : scale;
    }

    public static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density
                * uiScale(context));
    }

    public static void sp(TextView view, float size) {
        Context context = view.getContext();
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                size * context.getResources().getDisplayMetrics().scaledDensity
                        * uiScale(context) * Theme.fontScale(context));
    }

    public enum ButtonStyle {
        PRIMARY,
        SECONDARY,
        DANGER,
        GHOST
    }

    public static int color(Context context, int resource) {
        return Theme.color(context, resource);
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

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    public static GradientDrawable gradient(int[] colors) {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors);
    }

    public static android.graphics.drawable.Drawable appBackground(Context context) {
        if (!isCarContext(context)) {
            android.graphics.drawable.Drawable picture =
                    AppearancePrefs.wallpaperDrawable(context);
            if (picture != null) {
                return picture;
            }
        }
        if (Theme.isDark(context)) {
            int[] colors = isCarContext(context)
                    ? new int[]{0xFF0B1324, 0xFF05070C}
                    : AppearancePrefs.gradientColors(context, true,
                            new int[]{0xFF0B1324, 0xFF05070C});
            return gradient(colors);
        }
        int[] colors = isCarContext(context)
                ? new int[]{0xFFF8FAFD, 0xFFEAF1F8}
                : AppearancePrefs.gradientColors(context, false,
                        new int[]{0xFFF8FAFD, 0xFFEAF1F8});
        return gradient(colors);
    }

    public static GradientDrawable heroBackground(Context context, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B1324, 0xFF10243E, 0xFF090D16});
        drawable.setCornerRadius(dp(context, radiusDp));
        drawable.setStroke(dp(context, 1), color(context, R.color.deck_border));
        return drawable;
    }

    public static LinearLayout header(Context context, String titleText) {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.addView(eyebrow(context, "AZAUTO"));
        header.addView(title(context, titleText));
        return header;
    }

    public static TextView badge(Context context, String label, int tint) {
        TextView view = text(context, label, 11, tint, true);
        view.setLetterSpacing(0.08f);
        view.setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5));
        view.setBackground(shape(withAlpha(tint, 38), dp(context, 9),
                withAlpha(tint, 90), dp(context, 1)));
        return view;
    }

    public static Button circleButton(Context context, String glyph, int sizeDp, float textSize,
                                      int fill, int textColor) {
        Button view = new Button(context);
        view.setText(glyph);
        sp(view, textSize);
        view.setAllCaps(false);
        view.setGravity(Gravity.CENTER);
        view.setMinWidth(0);
        view.setMinHeight(0);
        view.setPadding(0, 0, 0, 0);
        view.setStateListAnimator(null);
        view.setBackgroundTintList(null);
        int size = dp(context, sizeDp);
        view.setBackground(ripple(fill, withAlpha(
                Theme.isDark(context) ? 0xFFFFFF : 0x0B1220, 40), size / 2, 0, 0));
        view.setTextColor(textColor);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return view;
    }

    public static LinearLayout tile(Context context, String glyph, String label, int tint) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12));
        tile.setBackground(ripple(color(context, R.color.deck_surface),
                Theme.isDark(context) ? 0xFF22304A : 0xFFD9E4F0,
                dp(context, 16), color(context, R.color.deck_border), dp(context, 1)));
        TextView icon = text(context, glyph, 19, tint, true);
        icon.setGravity(Gravity.CENTER);
        int box = dp(context, 40);
        icon.setBackground(shape(withAlpha(tint, 34), dp(context, 12), 0, 0));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(box, box);
        iconParams.setMarginEnd(dp(context, 10));
        tile.addView(icon, iconParams);
        TextView title = text(context, label, 14, color(context, R.color.deck_text), true);
        title.setMaxLines(2);
        tile.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tile.setClickable(true);
        tile.setFocusable(true);
        return tile;
    }

    public static LinearLayout tileColumn(Context context, String glyph, String label, int tint) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(context, 8), dp(context, 12), dp(context, 8), dp(context, 12));
        tile.setBackground(ripple(color(context, R.color.deck_surface),
                Theme.isDark(context) ? 0xFF22304A : 0xFFD9E4F0,
                dp(context, 16), color(context, R.color.deck_border), dp(context, 1)));
        TextView icon = text(context, glyph, 18, tint, true);
        icon.setGravity(Gravity.CENTER);
        int box = dp(context, 36);
        icon.setBackground(shape(withAlpha(tint, 34), dp(context, 12), 0, 0));
        tile.addView(icon, new LinearLayout.LayoutParams(box, box));
        TextView title = text(context, label, 12, color(context, R.color.deck_text), true);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(context, 8);
        tile.addView(title, titleParams);
        tile.setClickable(true);
        tile.setFocusable(true);
        return tile;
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
        view.setBackground(shape(Theme.isDark(context)
                        ? color(context, R.color.deck_accent_dark) : 0xFFE0F2FE,
                dp(context, 12), color(context, R.color.deck_border), dp(context, 1)));
        return view;
    }

    public static TextView text(Context context, String value, float size, int textColor,
                                boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        sp(view, size);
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
        sp(view, 15);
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
        boolean dark = Theme.isDark(context);
        switch (style) {
            case PRIMARY:
                fill = color(context, R.color.deck_accent);
                pressed = dark ? 0xFF7DD3FC : 0xFF075985;
                stroke = fill;
                textColor = color(context, R.color.deck_accent_dark);
                break;
            case DANGER:
                fill = color(context, R.color.deck_surface_elevated);
                pressed = dark ? 0xFF3A2228 : 0xFFFBE3E3;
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
                pressed = dark ? 0xFF2B3947 : 0xFFD6E1EE;
                stroke = color(context, R.color.deck_border);
                textColor = color(context, R.color.deck_text);
                break;
        }
        view.setBackground(ripple(fill, pressed, dp(context, 14), stroke, dp(context, 1)));
        view.setTextColor(textColor);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    public static Button darkButton(Context context, String label, ButtonStyle style) {
        Button view = new Button(context);
        view.setText(label);
        sp(view, 15);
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
                fill = 0xFF00D2FF;
                pressed = 0xFF7DD3FC;
                stroke = fill;
                textColor = 0xFF090D16;
                break;
            case DANGER:
                fill = 0xFF192234;
                pressed = 0xFF3A2228;
                stroke = 0xFFEF4444;
                textColor = 0xFFEF4444;
                break;
            case GHOST:
                fill = 0x00000000;
                pressed = 0xFF192234;
                stroke = 0x00000000;
                textColor = 0xFF94A3B8;
                break;
            case SECONDARY:
            default:
                fill = 0xFF192234;
                pressed = 0xFF2B3947;
                stroke = 0xFF22304A;
                textColor = 0xFFF8FAFC;
                break;
        }
        view.setBackground(ripple(fill, pressed, dp(context, 14), stroke, dp(context, 1)));
        view.setTextColor(textColor);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    public static android.app.AlertDialog.Builder dialog(Context context) {
        return new android.app.AlertDialog.Builder(context, Theme.isDark(context)
                ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    public static EditText input(Context context, String hint, boolean password) {
        EditText view = new EditText(context);
        view.setHint(hint);
        sp(view, 15);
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
        sp(view, 14);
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
                shape(Theme.isDark(context)
                                ? color(context, R.color.deck_accent_dark) : 0xFFE0F2FE,
                        dp(context, 12), color(context, R.color.deck_accent), dp(context, 1)));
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
        float metrics = context.getResources().getDisplayMetrics().scaledDensity
                * uiScale(context);
        int titlePx = Math.round(16 * metrics);
        int subtitlePx = Math.round(13 * metrics);
        SpannableStringBuilder value = new SpannableStringBuilder();
        int start = value.length();
        value.append(title);
        value.setSpan(new StyleSpan(Typeface.BOLD), start, value.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        value.setSpan(new AbsoluteSizeSpan(titlePx), start, value.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        value.setSpan(new ForegroundColorSpan(color(context, R.color.deck_text)), start,
                value.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (subtitle != null && !subtitle.isEmpty()) {
            value.append('\n');
            start = value.length();
            value.append(subtitle);
            value.setSpan(new AbsoluteSizeSpan(subtitlePx), start, value.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            value.setSpan(new ForegroundColorSpan(color(context, R.color.deck_muted)), start,
                    value.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        view.setText(value);
        sp(view, 15);
        view.setTextColor(color(context, R.color.deck_text));
    }

    /**
     * A label with a showing/hidden chip on the far side. The car screens already switch a card
     * this way, so the settings that preview them use the same row rather than a new kind of switch.
     */
    public static View switchRow(Context context, String label, boolean shown,
                                 java.util.function.Consumer<Boolean> set) {
        LinearLayout line = row(context);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(context, 10), 0, dp(context, 10));

        TextView name = text(context, label, 15, color(context, R.color.deck_text), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(name, weighted(context));

        int tint = color(context, shown ? R.color.deck_accent : R.color.deck_muted);
        TextView chip = text(context, context.getString(
                shown ? R.string.home_card_showing : R.string.home_card_hidden), 13, tint, shown);
        chip.setGravity(android.view.Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(dp(context, 40));
        chip.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6));
        chip.setBackground(ripple(withAlpha(tint, shown ? 46 : 26),
                color(context, R.color.deck_border), dp(context, 12), tint, dp(context, 1)));
        chip.setOnClickListener(v -> set.accept(!shown));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.setMarginStart(dp(context, 10));
        line.addView(chip, chipParams);
        return line;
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
