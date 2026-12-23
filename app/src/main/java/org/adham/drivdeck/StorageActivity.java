package org.adham.drivdeck;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * What the app is holding on disk, and a way to shrink only the parts that grow back on their own.
 * Every cache has its own clear action; downloaded media is listed but never touched by any clear.
 */
public final class StorageActivity extends LocaleActivity {
    private static final String[] IDS = {
            StorageAudit.CHANNELS, StorageAudit.IMAGES, StorageAudit.GUIDE,
            StorageAudit.WEATHER, StorageAudit.NEWS, StorageAudit.MEDIA,
            StorageAudit.UPDATES, StorageAudit.LOGS, StorageAudit.HISTORY};
    private static final int[] LABELS = {
            R.string.storage_channels, R.string.storage_images, R.string.storage_guide,
            R.string.storage_weather, R.string.storage_news, R.string.storage_media,
            R.string.storage_updates, R.string.storage_logs, R.string.storage_history};
    private static final int[] NOTES = {
            R.string.storage_channels_note, R.string.storage_images_note, 0,
            R.string.storage_weather_note, R.string.storage_news_note,
            R.string.storage_media_note, R.string.storage_updates_note, 0,
            R.string.storage_history_note};
    private static final int[] DATA_LABELS = {
            R.string.data_catalog, R.string.data_guide, R.string.data_map,
            R.string.data_news, R.string.data_weather, R.string.data_update};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextView[] sizes = new TextView[IDS.length];
    private final TextView[] subs = new TextView[IDS.length];
    private final Button[] clears = new Button[IDS.length];
    private StorageAudit.Bucket[] buckets;

    private LinearLayout rows;
    private Button clear;
    private TextView summary;
    private TextView warning;
    private Chips limitChips;
    private CheckBox dataSaver;
    private TextView dataTotal;
    private final TextView[] dataSizes = new TextView[DataLedger.CATEGORIES.length];
    private Thread worker;
    private volatile boolean busy;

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

        root.addView(UiKit.header(this, getString(R.string.storage_title)));
        TextView note = UiKit.muted(this, getString(R.string.storage_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 14));
        root.addView(note, UiKit.fullWidth(this));

        rows = UiKit.card(this);
        root.addView(rows, UiKit.fullWidth(this));

        root.addView(buildLimitCard(), spacedCard());
        root.addView(buildDataCard(), spacedCard());

        summary = UiKit.muted(this, getString(R.string.storage_measuring));
        LinearLayout.LayoutParams summaryParams = UiKit.fullWidth(this);
        summaryParams.topMargin = UiKit.dp(this, 14);
        root.addView(summary, summaryParams);

        warning = UiKit.text(this, "", 13,
                Theme.color(this, R.color.deck_danger), true);
        warning.setVisibility(View.GONE);
        LinearLayout.LayoutParams warningParams = UiKit.fullWidth(this);
        warningParams.topMargin = UiKit.dp(this, 8);
        root.addView(warning, warningParams);

        clear = UiKit.button(this, getString(R.string.storage_clear),
                UiKit.ButtonStyle.SECONDARY);
        clear.setOnClickListener(v -> clearCache());
        LinearLayout.LayoutParams clearParams = UiKit.fullWidth(this);
        clearParams.topMargin = UiKit.dp(this, 12);
        root.addView(clear, clearParams);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        buckets = StorageAudit.buckets(
                getFilesDir(), getCacheDir(), getExternalFilesDir(null));
        buildRows();
        measure();
    }

    @Override
    protected void onDestroy() {
        if (worker != null) {
            worker.interrupt();
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshData();
    }

    // ── automatic cache limit ──────────────────────────────────────────────────────────────────

    /** A full-width card that keeps its own height and sits below the previous one with a gap. */
    private LinearLayout.LayoutParams spacedCard() {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.topMargin = UiKit.dp(this, 14);
        return params;
    }

    private View buildLimitCard() {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.storage_section_limit)),
                UiKit.fullWidth(this));
        TextView note = UiKit.muted(this, getString(R.string.storage_limit_note));
        note.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 10));
        card.addView(note, UiKit.fullWidth(this));
        int[] choices = StoragePrefs.LIMIT_CHOICES_MB;
        String[] labels = new String[choices.length];
        String[] values = new String[choices.length];
        for (int i = 0; i < choices.length; i++) {
            labels[i] = choices[i] == 0
                    ? getString(R.string.storage_limit_off)
                    : getString(R.string.storage_limit_mb, choices[i]);
            values[i] = String.valueOf(choices[i]);
        }
        limitChips = new Chips(labels, values, String.valueOf(StoragePrefs.limitMb(this)),
                picked -> {
                    StoragePrefs.setLimitMb(this, Integer.parseInt(picked));
                    limitChips.select(picked);
                    StoragePrefs.trimInBackground(this);
                    Toast.makeText(this, R.string.storage_limit_saved, Toast.LENGTH_SHORT).show();
                    measure();
                });
        card.addView(limitChips.view, UiKit.fullWidth(this));
        return card;
    }

    // ── data the app pulled, and the switch that holds it back ─────────────────────────────────

    private View buildDataCard() {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.storage_data_title)),
                UiKit.fullWidth(this));
        TextView note = UiKit.muted(this, getString(R.string.storage_data_note));
        note.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 4));
        card.addView(note, UiKit.fullWidth(this));
        card.addView(UiKit.divider(this), UiKit.fullWidth(this));

        dataSaver = UiKit.checkBox(this, getString(R.string.storage_data_saver));
        dataSaver.setChecked(DataSaver.enabled(this));
        dataSaver.setOnCheckedChangeListener((view, on) -> DataSaver.setEnabled(this, on));
        card.addView(dataSaver, UiKit.fullWidth(this));
        TextView saverNote = UiKit.muted(this, getString(R.string.storage_data_saver_note));
        saverNote.setPadding(UiKit.dp(this, 4), 0, UiKit.dp(this, 4), UiKit.dp(this, 10));
        card.addView(saverNote, UiKit.fullWidth(this));

        dataTotal = UiKit.text(this, "", 14, Theme.color(this, R.color.deck_text), true);
        dataTotal.setPadding(0, UiKit.dp(this, 6), 0, UiKit.dp(this, 2));
        card.addView(dataTotal, UiKit.fullWidth(this));
        for (int i = 0; i < DataLedger.CATEGORIES.length; i++) {
            dataSizes[i] = UiKit.text(this, "", 14,
                    Theme.color(this, R.color.deck_muted), false);
            card.addView(dataLine(this, DATA_LABELS[i], dataSizes[i]), UiKit.fullWidth(this));
        }
        return card;
    }

    private static View dataLine(android.content.Context context, int labelRes, TextView value) {
        LinearLayout line = UiKit.row(context);
        line.setPadding(0, UiKit.dp(context, 6), 0, UiKit.dp(context, 6));
        TextView label = UiKit.text(context, context.getString(labelRes), 14,
                Theme.color(context, R.color.deck_text), false);
        line.addView(label, UiKit.weighted(context));
        line.addView(value, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return line;
    }

    private void refreshData() {
        long total = DataLedger.totalToday(this);
        dataTotal.setText(total > 0
                ? getString(R.string.storage_data_today, DataLedger.formatBytes(total))
                : getString(R.string.storage_data_none));
        for (int i = 0; i < DataLedger.CATEGORIES.length; i++) {
            dataSizes[i].setText(DataLedger.formatBytes(
                    DataLedger.today(this, DataLedger.CATEGORIES[i])));
        }
    }

    private final class Chips {
        final LinearLayout view = new LinearLayout(StorageActivity.this);
        final java.util.List<TextView> chips = new java.util.ArrayList<>();
        final String[] values;
        String current;

        Chips(String[] labels, String[] values, String current,
              java.util.function.Consumer<String> picked) {
            this.values = values;
            this.current = current;
            view.setOrientation(LinearLayout.VERTICAL);
            LinearLayout line = null;
            for (int i = 0; i < labels.length; i++) {
                if (i % 3 == 0) {
                    line = UiKit.row(StorageActivity.this);
                    LinearLayout.LayoutParams lineParams = UiKit.fullWidth(StorageActivity.this);
                    lineParams.bottomMargin = UiKit.dp(StorageActivity.this, 6);
                    view.addView(line, lineParams);
                }
                final int which = i;
                TextView chip = UiKit.text(StorageActivity.this, labels[i], 12,
                        Theme.color(StorageActivity.this, R.color.deck_text), false);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                chip.setMinHeight(UiKit.dp(StorageActivity.this, 44));
                chip.setPadding(UiKit.dp(StorageActivity.this, 4), UiKit.dp(StorageActivity.this, 6),
                        UiKit.dp(StorageActivity.this, 4), UiKit.dp(StorageActivity.this, 6));
                styleChip(chip, values[i].equals(current));
                chip.setOnClickListener(v -> {
                    if (values[which].equals(this.current)) {
                        return;
                    }
                    picked.accept(values[which]);
                });
                chips.add(chip);
                LinearLayout.LayoutParams chipParams = UiKit.weighted(StorageActivity.this);
                if (i % 3 != 0) {
                    chipParams.setMarginStart(UiKit.dp(StorageActivity.this, 6));
                }
                line.addView(chip, chipParams);
            }
        }

        void select(String value) {
            current = value;
            for (int i = 0; i < chips.size(); i++) {
                styleChip(chips.get(i), values[i].equals(current));
            }
        }

        void styleChip(TextView chip, boolean on) {
            int accent = Theme.color(StorageActivity.this, R.color.deck_accent);
            chip.setBackground(UiKit.ripple(UiKit.withAlpha(accent, on ? 46 : 0),
                    Theme.color(StorageActivity.this, R.color.deck_surface_elevated),
                    UiKit.dp(StorageActivity.this, 12),
                    Theme.color(StorageActivity.this, R.color.deck_border),
                    UiKit.dp(StorageActivity.this, 1)));
            chip.setTextColor(on ? accent : Theme.color(StorageActivity.this, R.color.deck_text));
            chip.getPaint().setFakeBoldText(on);
        }
    }

    // ── buckets ───────────────────────────────────────────────────────────────────────────────

    private void buildRows() {
        rows.removeAllViews();
        for (int index = 0; index < IDS.length; index++) {
            if (index > 0) {
                rows.addView(UiKit.divider(this), UiKit.fullWidth(this));
            }
            rows.addView(row(index), UiKit.fullWidth(this));
        }
    }

    private View row(int index) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.VERTICAL);
        line.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));

        LinearLayout head = UiKit.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = UiKit.text(this, getString(LABELS[index]), 15,
                Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(name, UiKit.weighted(this));
        sizes[index] = UiKit.text(this, "—", 14,
                Theme.color(this, R.color.deck_accent), true);
        sizes[index].setSingleLine(true);
        head.addView(sizes[index], new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        line.addView(head, UiKit.fullWidth(this));

        subs[index] = UiKit.muted(this, "");
        subs[index].setTextSize(12);
        line.addView(subs[index], UiKit.fullWidth(this));

        if (StorageAudit.canClear(IDS[index])) {
            final String id = IDS[index];
            LinearLayout actions = UiKit.row(this);
            actions.setGravity(Gravity.END);
            Button itemClear = UiKit.button(this, getString(R.string.storage_clear_item),
                    UiKit.ButtonStyle.SECONDARY);
            itemClear.setPadding(UiKit.dp(this, 6), 0, UiKit.dp(this, 6), 0);
            itemClear.setMinHeight(UiKit.dp(this, 44));
            itemClear.setMinWidth(0);
            itemClear.setSingleLine(true);
            itemClear.setOnClickListener(v -> requestClear(id));
            actions.addView(itemClear, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams actionParams = UiKit.fullWidth(this);
            actionParams.topMargin = UiKit.dp(this, 6);
            line.addView(actions, actionParams);
            clears[index] = itemClear;
        }
        return line;
    }

    private void refresh() {
        for (int index = 0; index < IDS.length; index++) {
            StorageAudit.Bucket bucket = StorageAudit.bucket(buckets, IDS[index]);
            sizes[index].setText(StorageAudit.format(bucket.bytes));
            subs[index].setText(subtitle(index, bucket));
            if (clears[index] != null) {
                clears[index].setEnabled(!busy && bucket.bytes > 0);
            }
        }
        long clearable = StorageAudit.clearableBytes(buckets);
        long free = usableSpace();
        summary.setText(getString(R.string.storage_free, StorageAudit.format(free))
                + "\n" + getString(clearable > 0
                ? R.string.storage_clearable : R.string.storage_nothing,
                StorageAudit.format(clearable)));
        if (StorageAudit.lowStorage(free)) {
            warning.setText(getString(R.string.storage_low_warning, StorageAudit.format(free)));
            warning.setVisibility(View.VISIBLE);
        } else {
            warning.setVisibility(View.GONE);
        }
        clear.setEnabled(!busy && clearable > 0);
    }

    /** How much is in a bucket, and what it is kept for. */
    private String subtitle(int index, StorageAudit.Bucket bucket) {
        String items = getString(R.string.storage_items, bucket.entries);
        int note = NOTES[index];
        if (note == 0) {
            return items;
        }
        return items + " · " + getString(note);
    }

    // ── measuring and clearing ────────────────────────────────────────────────────────────────

    private static boolean isRuntime(String id) {
        return StorageAudit.WEATHER.equals(id) || StorageAudit.NEWS.equals(id)
                || StorageAudit.HISTORY.equals(id);
    }

    /** Weather, news and history live in preferences, so their sizes come from the owners. */
    private static void measureRuntime(android.content.Context context,
            StorageAudit.Bucket[] buckets) {
        StorageAudit.Bucket weather = StorageAudit.bucket(buckets, StorageAudit.WEATHER);
        if (weather != null) {
            weather.bytes = WeatherCache.storedBytes(context);
            weather.entries = WeatherCache.hasReading(context) ? 1 : 0;
        }
        StorageAudit.Bucket news = StorageAudit.bucket(buckets, StorageAudit.NEWS);
        if (news != null) {
            news.bytes = NewsSettings.cacheBytes(context);
            news.entries = NewsSettings.cacheEntries(context);
        }
        StorageAudit.Bucket history = StorageAudit.bucket(buckets, StorageAudit.HISTORY);
        if (history != null) {
            try {
                MediaHistory mediaHistory = new MediaHistory(context);
                history.bytes = mediaHistory.storedBytes();
                history.entries = mediaHistory.storedCount();
            } catch (Exception error) {
                history.bytes = 0;
                history.entries = 0;
            }
        }
    }

    private long clearRuntime(StorageAudit.Bucket bucket) {
        long before = bucket.bytes;
        if (StorageAudit.WEATHER.equals(bucket.id)) {
            WeatherCache.clear(this);
        } else if (StorageAudit.NEWS.equals(bucket.id)) {
            NewsSettings.clearCache(this);
        } else if (StorageAudit.HISTORY.equals(bucket.id)) {
            new MediaHistory(this).clear();
        }
        bucket.bytes = 0;
        bucket.entries = 0;
        return before;
    }

    /** Everything "Clear the cache" promises: the caches that rebuild on their own. */
    private long clearAllBuckets() {
        long freed = 0;
        for (String id : new String[]{StorageAudit.WEATHER, StorageAudit.NEWS}) {
            StorageAudit.Bucket bucket = StorageAudit.bucket(buckets, id);
            if (bucket != null) {
                freed += clearRuntime(bucket);
            }
        }
        EpgManager.clearAllCache(this);
        for (StorageAudit.Bucket bucket : buckets) {
            if (bucket.clearable && !isRuntime(bucket.id)) {
                freed += StorageAudit.clearBucket(buckets, bucket.id);
            }
        }
        StorageAudit.measure(buckets);
        measureRuntime(this, buckets);
        return freed;
    }

    private long clearOneBucket(String id) {
        StorageAudit.Bucket bucket = StorageAudit.bucket(buckets, id);
        if (bucket == null) {
            return 0;
        }
        long freed;
        if (isRuntime(id)) {
            freed = clearRuntime(bucket);
        } else {
            long before = bucket.bytes;
            if (StorageAudit.GUIDE.equals(id)) {
                EpgManager.clearAllCache(this);
            } else if (StorageAudit.CHANNELS.equals(id)) {
                PlaylistCache.clearAll(this);
            }
            StorageAudit.clearBucket(buckets, id);
            freed = Math.max(0, before - bucket.bytes);
        }
        StorageAudit.measure(buckets);
        measureRuntime(this, buckets);
        return freed;
    }

    private void requestClear(String id) {
        if (busy) {
            return;
        }
        if (StorageAudit.HISTORY.equals(id)) {
            confirm(R.string.storage_history_confirm_title,
                    R.string.storage_history_confirm_message, id);
        } else if (StorageAudit.CHANNELS.equals(id)) {
            confirm(R.string.storage_channels_confirm_title,
                    R.string.storage_channels_confirm_message, id);
        } else {
            clearOne(id);
        }
    }

    private void confirm(int titleRes, int messageRes, String id) {
        UiKit.dialog(this)
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setPositiveButton(R.string.storage_clear_item, (dialog, which) -> clearOne(id))
                .setNegativeButton(R.string.appearance_cancel, null)
                .show();
    }

    private void measure() {
        if (busy) {
            return;
        }
        busy = true;
        clear.setEnabled(false);
        for (Button item : clears) {
            if (item != null) {
                item.setEnabled(false);
            }
        }
        worker = run("storage-measure", () -> {
            StorageAudit.measure(buckets);
            measureRuntime(this, buckets);
            return null;
        });
    }

    private void clearOne(String id) {
        if (busy) {
            return;
        }
        busy = true;
        setButtonsEnabled(false);
        worker = run("storage-clear-one", () -> clearOneBucket(id));
    }

    private void clearCache() {
        if (busy) {
            return;
        }
        busy = true;
        setButtonsEnabled(false);
        summary.setText(getString(R.string.storage_measuring));
        worker = run("storage-clear", this::clearAllBuckets);
    }

    private void setButtonsEnabled(boolean enabled) {
        clear.setEnabled(enabled);
        for (Button item : clears) {
            if (item != null) {
                item.setEnabled(enabled);
            }
        }
    }

    /** Sizes on a background thread; the disk can hold thousands of downloaded files. */
    private Thread run(String name, java.util.concurrent.Callable<Long> job) {
        Thread thread = new Thread(() -> {
            long value = 0;
            try {
                Long result = job.call();
                value = result == null ? 0 : result;
            } catch (Exception error) {
                value = -1;
            }
            long outcome = value;
            main.post(() -> {
                busy = false;
                refresh();
                if (outcome > 0) {
                    summary.setText(getString(R.string.storage_cleared,
                            StorageAudit.format(outcome)));
                }
            });
        }, name);
        thread.start();
        return thread;
    }

    private long usableSpace() {
        try {
            return new StatFs(getFilesDir().getPath()).getAvailableBytes();
        } catch (Exception error) {
            return -1;
        }
    }
}
