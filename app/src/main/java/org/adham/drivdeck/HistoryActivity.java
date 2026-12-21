package org.adham.drivdeck;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/**
 * Phone-side control for what the app remembers about watching: how many titles it keeps, how long
 * a visit has to be before it counts, and how far in a title is finished. The list underneath the
 * rules is the same one the car offers to resume, so a row removed here is gone from the head unit
 * too. Nothing on this screen touches a download, a favourite or a provider entry.
 */
public final class HistoryActivity extends LocaleActivity {
    private static final int ROW_STEP = 5;
    private static final int IGNORE_STEP = 5;
    private static final int IGNORE_CEILING = 120;
    private static final int DONE_STEP = 5;

    private TextView rowsValue;
    private TextView ignoreValue;
    private TextView doneValue;
    private TextView dropChip;
    private TextView nextChip;
    private LinearLayout entries;
    private Button clear;
    private MediaHistory history;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        history = new MediaHistory(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = UiKit.dp(this, 16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.history_title)));
        TextView note = UiKit.muted(this, getString(R.string.history_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 14));
        root.addView(note, UiKit.fullWidth(this));

        LinearLayout rules = UiKit.card(this);
        rules.addView(rowsRow(), UiKit.fullWidth(this));
        rules.addView(UiKit.divider(this), UiKit.fullWidth(this));
        rules.addView(ignoreRow(), UiKit.fullWidth(this));
        rules.addView(UiKit.divider(this), UiKit.fullWidth(this));
        rules.addView(doneRow(), UiKit.fullWidth(this));
        rules.addView(UiKit.divider(this), UiKit.fullWidth(this));
        addToggle(rules, getString(R.string.history_drop),
                () -> HistoryPrefs.dropsCompleted(this),
                on -> HistoryPrefs.setDropsCompleted(this, on),
                chip -> dropChip = chip);
        rules.addView(UiKit.divider(this), UiKit.fullWidth(this));
        addToggle(rules, getString(R.string.history_next),
                () -> HistoryPrefs.continuesToNextEpisode(this),
                on -> HistoryPrefs.setContinuesToNextEpisode(this, on),
                chip -> nextChip = chip);
        TextView nextNote = UiKit.muted(this, getString(R.string.history_next_note));
        nextNote.setPadding(0, 0, 0, UiKit.dp(this, 10));
        rules.addView(nextNote, UiKit.fullWidth(this));
        root.addView(rules, UiKit.fullWidth(this));

        root.addView(UiKit.section(this, getString(R.string.history_entries)));
        entries = new LinearLayout(this);
        entries.setOrientation(LinearLayout.VERTICAL);
        root.addView(entries, UiKit.fullWidth(this));

        clear = UiKit.button(this, getString(R.string.history_clear),
                UiKit.ButtonStyle.DANGER);
        clear.setOnClickListener(v -> confirmClear());
        LinearLayout.LayoutParams clearParams = UiKit.fullWidth(this);
        clearParams.topMargin = UiKit.dp(this, 16);
        root.addView(clear, clearParams);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        rowsValue.setText(String.valueOf(HistoryPrefs.policy(this).maxEntries));
        int ignore = HistoryPrefs.ignoreSeconds(this);
        // The pattern is localised but the digits are not, so this screen reads the same way the
        // percentages on the car screen do.
        ignoreValue.setText(ignore == 0
                ? getString(R.string.history_all_sessions)
                : String.format(Locale.US, getString(R.string.history_seconds), ignore));
        ignoreValue.setTextColor(Theme.color(this,
                ignore == 0 ? R.color.deck_muted : R.color.deck_accent));
        doneValue.setText(String.format(Locale.US, getString(R.string.history_percent),
                HistoryPrefs.completionPercent(this)));
        label(dropChip, HistoryPrefs.dropsCompleted(this));
        label(nextChip, HistoryPrefs.continuesToNextEpisode(this));
        drawEntries();
    }

    private void drawEntries() {
        entries.removeAllViews();
        List<MediaHistory.Entry> rows = history.load();
        clear.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
        if (rows.isEmpty()) {
            TextView empty = UiKit.muted(this, getString(R.string.history_empty));
            empty.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 4));
            entries.addView(empty, UiKit.fullWidth(this));
            return;
        }
        for (MediaHistory.Entry entry : rows) {
            entries.addView(entryRow(entry), UiKit.fullWidth(this));
        }
    }

    private View entryRow(MediaHistory.Entry entry) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 8));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = UiKit.text(this, entry.title, 15,
                Theme.color(this, R.color.deck_text), true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(title, UiKit.fullWidth(this));
        TextView caption = UiKit.text(this, captionFor(entry), 12,
                Theme.color(this, R.color.deck_muted), false);
        caption.setSingleLine(true);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(caption, UiKit.fullWidth(this));
        line.addView(texts, UiKit.weighted(this));

        int surface = Theme.color(this, R.color.deck_surface_elevated);
        int text = Theme.color(this, R.color.deck_text);

        Button toggle = UiKit.circleButton(this, entry.watched ? "↺" : "✓", 40, 17, surface, text);
        toggle.setContentDescription(getString(R.string.history_toggle));
        toggle.setOnClickListener(v -> {
            if (entry.watched) {
                history.markUnwatched(entry.id);
            } else {
                history.markWatched(entry.id);
            }
            refresh();
        });
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toggleParams.setMarginStart(UiKit.dp(this, 6));
        line.addView(toggle, toggleParams);

        Button remove = UiKit.circleButton(this, "✕", 40, 17, surface,
                Theme.color(this, R.color.deck_danger));
        remove.setContentDescription(getString(R.string.history_remove_entry));
        remove.setOnClickListener(v -> {
            history.remove(entry.id);
            refresh();
        });
        LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        removeParams.setMarginStart(UiKit.dp(this, 6));
        line.addView(remove, removeParams);
        return line;
    }

    /** A finished title says so; one that stopped halfway says how far it got. */
    private String captionFor(MediaHistory.Entry entry) {
        if (entry.watched) {
            return getString(R.string.history_watched);
        }
        int percent = Math.round(entry.fraction * 100f);
        String subtitle = entry.subtitle == null ? "" : entry.subtitle;
        return percent > 0 ? subtitle + " · " + percent + "%" : subtitle;
    }

    private View rowsRow() {
        return stepper(R.string.history_rows, rowsValue -> this.rowsValue = rowsValue,
                HistoryPolicy.SMALLEST_HISTORY, HistoryPolicy.LARGEST_HISTORY, ROW_STEP,
                new Stepper() {
                    @Override
                    public int current() {
                        return HistoryPrefs.policy(HistoryActivity.this).maxEntries;
                    }

                    @Override
                    public void set(int value) {
                        HistoryPrefs.setMaxEntries(HistoryActivity.this, value);
                    }

                    @Override
                    public void reset() {
                        HistoryPrefs.setMaxEntries(HistoryActivity.this,
                                HistoryPolicy.DEFAULT_MAX_ENTRIES);
                    }
                });
    }

    private View ignoreRow() {
        return stepper(R.string.history_ignore, rowsValue -> this.ignoreValue = rowsValue,
                0, IGNORE_CEILING, IGNORE_STEP, new Stepper() {
                    @Override
                    public int current() {
                        return HistoryPrefs.ignoreSeconds(HistoryActivity.this);
                    }

                    @Override
                    public void set(int value) {
                        HistoryPrefs.setIgnoreSeconds(HistoryActivity.this, value);
                    }

                    @Override
                    public void reset() {
                        HistoryPrefs.setIgnoreSeconds(HistoryActivity.this, 0);
                    }
                });
    }

    private View doneRow() {
        return stepper(R.string.history_done, rowsValue -> this.doneValue = rowsValue,
                50, 100, DONE_STEP, new Stepper() {
                    @Override
                    public int current() {
                        return HistoryPrefs.completionPercent(HistoryActivity.this);
                    }

                    @Override
                    public void set(int value) {
                        HistoryPrefs.setCompletionPercent(HistoryActivity.this, value);
                    }

                    @Override
                    public void reset() {
                        HistoryPrefs.setCompletionPercent(HistoryActivity.this, 92);
                    }
                });
    }

    private interface Stepper {
        int current();

        void set(int value);

        void reset();
    }

    /**
     * A name, then a number that steps by {@code step} between two bounds. Tapping the number
     * returns it to whatever the app did before the option existed.
     */
    private View stepper(int label, java.util.function.Consumer<TextView> keep,
                         int floor, int ceiling, int step, Stepper value) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        TextView name = UiKit.text(this, getString(label), 15,
                Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        line.addView(name, UiKit.weighted(this));

        int surface = Theme.color(this, R.color.deck_surface_elevated);
        int text = Theme.color(this, R.color.deck_text);
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setGravity(Gravity.CENTER_VERTICAL);

        Button less = UiKit.circleButton(this, "−", 40, 20, surface, text);
        less.setContentDescription(getString(R.string.history_lower));
        less.setOnClickListener(v -> {
            value.set(clamp(value.current() - step, floor, ceiling));
            refresh();
        });
        group.addView(less);

        TextView shown = UiKit.text(this, "", 15, text, true);
        shown.setGravity(Gravity.CENTER);
        shown.setTextDirection(View.TEXT_DIRECTION_LTR);
        shown.setMinWidth(UiKit.dp(this, 66));
        shown.setOnClickListener(v -> {
            value.reset();
            refresh();
        });
        LinearLayout.LayoutParams shownParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shownParams.setMarginStart(UiKit.dp(this, 4));
        shownParams.setMarginEnd(UiKit.dp(this, 4));
        group.addView(shown, shownParams);
        keep.accept(shown);

        Button more = UiKit.circleButton(this, "+", 40, 18, surface, text);
        more.setContentDescription(getString(R.string.history_raise));
        more.setOnClickListener(v -> {
            value.set(clamp(value.current() + step, floor, ceiling));
            refresh();
        });
        group.addView(more);

        LinearLayout.LayoutParams groupParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        groupParams.setMarginStart(UiKit.dp(this, 10));
        line.addView(group, groupParams);
        return line;
    }

    private static int clamp(int value, int floor, int ceiling) {
        return Math.max(floor, Math.min(ceiling, value));
    }

    private void confirmClear() {
        UiKit.dialog(this)
                .setTitle(R.string.history_clear)
                .setMessage(R.string.history_clear_confirm)
                .setNegativeButton(R.string.history_dismiss, null)
                .setPositiveButton(R.string.history_clear, (dialog, which) -> {
                    history.clear();
                    refresh();
                })
                .show();
    }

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

    private void label(TextView chip, boolean on) {
        if (chip == null) {
            return;
        }
        int accent = Theme.color(this, R.color.deck_accent);
        int muted = Theme.color(this, R.color.deck_muted);
        int tint = on ? accent : muted;
        chip.setText(on ? R.string.speed_enabled : R.string.speed_disabled);
        chip.setTextColor(tint);
        chip.setTypeface(null, on ? android.graphics.Typeface.BOLD
                : android.graphics.Typeface.NORMAL);
        chip.setBackground(UiKit.ripple(
                UiKit.withAlpha(tint, on ? 46 : 26),
                Theme.color(this, R.color.deck_border), UiKit.dp(this, 12), tint,
                UiKit.dp(this, 1)));
    }
}
