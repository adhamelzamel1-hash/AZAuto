package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class CarKeyboardView extends LinearLayout {
    public interface Listener {
        void onDone();
    }

    private static final String[] ROW1 = {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"};
    private static final String[] ROW2 = {"a", "s", "d", "f", "g", "h", "j", "k", "l"};
    private static final String[] ROW3 = {"z", "x", "c", "v", "b", "n", "m"};
    private static final String[] NUM1 = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
    private static final String[] NUM2 = {"-", "/", ":", ";", "(", ")", "$", "&", "@", "."};
    private static final String[] AR1 = {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"};
    private static final String[] AR2 = {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"};
    private static final String[] AR3 = {"ذ", "د", "ز", "ر", "و", "ة", "ى", "ء"};

    private static final int MODE_EN = 0;
    private static final int MODE_NUM = 1;
    private static final int MODE_AR = 2;

    private final LinearLayout rowBox;
    private final TextView preview;
    private TextWatcher previewWatcher;
    private int mode = MODE_EN;
    private boolean shift;
    private EditText target;
    private Listener listener;

    public CarKeyboardView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackground(UiKit.shape(Theme.color(context, R.color.deck_surface), dp(12),
                Theme.color(context, R.color.deck_border), dp(1)));
        setPadding(dp(6), dp(6), dp(6), dp(6));
        // The keyboard overlays the field it types into, so it echoes the text itself.
        preview = UiKit.text(context, "", 13, Theme.color(context, R.color.deck_text), false);
        preview.setSingleLine(true);
        preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        preview.setPadding(dp(8), dp(2), dp(8), dp(4));
        addView(preview, new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT));
        rowBox = new LinearLayout(context);
        rowBox.setOrientation(VERTICAL);
        addView(rowBox, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        renderRows();
        setVisibility(GONE);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void showFor(EditText field) {
        detachPreview();
        target = field;
        shift = false;
        renderRows();
        attachPreview();
        setVisibility(VISIBLE);
        target.requestFocus();
        target.setSelection(target.getText().length());
    }

    public void hide() {
        detachPreview();
        setVisibility(GONE);
        target = null;
    }

    private void attachPreview() {
        if (target == null) {
            return;
        }
        previewWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                renderPreview();
            }
        };
        target.addTextChangedListener(previewWatcher);
        renderPreview();
    }

    private void detachPreview() {
        if (target != null && previewWatcher != null) {
            target.removeTextChangedListener(previewWatcher);
        }
        previewWatcher = null;
    }

    private void renderPreview() {
        CharSequence value = target == null ? "" : target.getText();
        boolean empty = value == null || value.length() == 0;
        if (empty) {
            preview.setText(target == null || target.getHint() == null ? "" : target.getHint());
            preview.setTextColor(Theme.color(getContext(), R.color.deck_muted));
        } else {
            preview.setText(value);
            preview.setTextColor(Theme.color(getContext(), R.color.deck_text));
        }
    }

    public boolean isActive() {
        return getVisibility() == VISIBLE;
    }

    private void renderRows() {
        rowBox.removeAllViews();
        switch (mode) {
            case MODE_NUM:
                addCharRow(NUM1);
                addNumSymbolRow();
                addBottomRow(true);
                break;
            case MODE_AR:
                addCharRow(AR1);
                addCharRow(AR2);
                addArabicBackRow();
                addBottomRow(true);
                break;
            case MODE_EN:
            default:
                addCharRow(ROW1);
                addCharRow(ROW2);
                addShiftRow();
                addBottomRow(false);
                break;
        }
    }

    private void addCharRow(String[] keys) {
        LinearLayout row = rowBox();
        for (String key : keys) {
            row.addView(charKey(shift ? key.toUpperCase(java.util.Locale.ROOT) : key), weight());
        }
    }

    private void addShiftRow() {
        LinearLayout row = rowBox();
        TextView shiftKey = functionKey(shift ? "CAP" : "Shift", 0);
        shiftKey.setOnClickListener(v -> {
            shift = !shift;
            renderRows();
        });
        row.addView(shiftKey, weight(1.5f));
        for (String key : ROW3) {
            row.addView(charKey(shift ? key.toUpperCase(java.util.Locale.ROOT) : key), weight());
        }
        row.addView(backspaceKey(), weight(1.5f));
    }

    private void addNumSymbolRow() {
        LinearLayout row = rowBox();
        for (String key : NUM2) {
            row.addView(charKey(key), weight());
        }
        row.addView(backspaceKey(), weight());
    }

    private void addArabicBackRow() {
        LinearLayout row = rowBox();
        row.addView(backspaceKey(), weight(1.5f));
        for (String key : AR3) {
            row.addView(charKey(key), weight());
        }
        row.addView(backspaceKey(), weight(1.5f));
    }

    private TextView backspaceKey() {
        TextView key = functionKey("\u232B", 0);
        key.setOnClickListener(v -> deleteChar());
        return key;
    }

    private void deleteChar() {
        if (target == null) {
            return;
        }
        Editable editable = target.getText();
        int start = Math.max(0, target.getSelectionStart());
        int end = Math.max(0, target.getSelectionEnd());
        start = Math.min(start, editable.length());
        end = Math.min(end, editable.length());
        if (end > start) {
            editable.delete(start, end);
            target.setSelection(start);
        } else if (start > 0) {
            editable.delete(start - 1, start);
            target.setSelection(start - 1);
        }
    }

    private void addBottomRow(boolean numeric) {
        LinearLayout row = rowBox();
        row.addView(modeKey(numeric ? "ABC" : "123"), weight(1.5f));
        row.addView(modeKey(mode == MODE_AR ? "EN" : "\u0639\u0631\u0628\u064A"), weight(1.5f));
        TextView space = functionKey("", 0);
        space.setText(getContext().getString(R.string.car_kb_space));
        UiKit.sp(space, 11);
        space.setTextColor(Theme.color(getContext(), R.color.deck_muted));
        space.setOnClickListener(v -> typeChar(" "));
        row.addView(space, weight(4f));
        TextView done = functionKey("\u2713", 0);
        done.setBackground(UiKit.ripple(Theme.color(getContext(), R.color.deck_accent),
                UiKit.withAlpha(0xFFFFFF, 60), dp(8), 0, 0));
        done.setTextColor(Theme.isDark(getContext()) ? 0xFF06121C : 0xFFFFFFFF);
        done.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        done.setOnClickListener(v -> {
            hide();
            if (listener != null) {
                listener.onDone();
            }
        });
        row.addView(done, weight(1.5f));
    }

    private TextView modeKey(String label) {
        TextView key = functionKey(label, 0);
        UiKit.sp(key, 11);
        key.setOnClickListener(v -> {
            mode = "ABC".equals(label) || "EN".equals(label) ? MODE_EN : MODE_AR;
            if ("123".equals(label)) {
                mode = MODE_NUM;
            }
            shift = false;
            renderRows();
        });
        return key;
    }

    private TextView charKey(String label) {
        TextView key = functionKey(label, 0);
        key.setOnClickListener(v -> typeChar(label));
        return key;
    }

    private TextView functionKey(String label, int colorRes) {
        TextView key = new TextView(getContext());
        key.setText(label);
        key.setGravity(Gravity.CENTER);
        UiKit.sp(key, 14);
        key.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        key.setTextColor(Theme.color(getContext(), R.color.deck_text));
        key.setBackground(UiKit.ripple(Theme.color(getContext(), R.color.deck_surface_elevated),
                UiKit.withAlpha(0xFFFFFF, 40), dp(8),
                UiKit.withAlpha(Theme.color(getContext(), R.color.deck_border), 120), dp(1)));
        key.setClickable(true);
        return key;
    }

    private void typeChar(String text) {
        if (target == null) {
            return;
        }
        Editable editable = target.getText();
        int start = Math.max(0, target.getSelectionStart());
        int end = Math.max(0, target.getSelectionEnd());
        start = Math.min(start, editable.length());
        end = Math.min(Math.max(end, start), editable.length());
        editable.replace(start, end, text);
        target.setSelection(start + text.length());
    }

    private LinearLayout rowBox() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        rowBox.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return row;
    }

    private LinearLayout.LayoutParams weight() {
        return weight(1f);
    }

    private LinearLayout.LayoutParams weight(float value) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(34), value);
        int margin = dp(2);
        params.setMargins(margin, margin, margin, margin);
        return params;
    }

    private int dp(int value) {
        return UiKit.dp(getContext(), value);
    }
}
