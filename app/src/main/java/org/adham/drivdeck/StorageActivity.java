package org.adham.drivdeck;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * What the app is holding on disk, and a way to shrink only the parts that grow back on their own.
 * Downloaded media and the saved channel lists are listed but never touched by the clear button.
 */
public final class StorageActivity extends LocaleActivity {
    private static final String[] IDS = {
            StorageAudit.MEDIA, StorageAudit.CHANNELS, StorageAudit.GUIDE,
            StorageAudit.UPDATES, StorageAudit.LOGS};
    private static final int[] LABELS = {
            R.string.storage_media, R.string.storage_channels, R.string.storage_guide,
            R.string.storage_updates, R.string.storage_logs};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextView[] sizes = new TextView[IDS.length];
    private final TextView[] subs = new TextView[IDS.length];
    private StorageAudit.Bucket[] buckets;

    private LinearLayout rows;
    private Button clear;
    private TextView summary;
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

        summary = UiKit.muted(this, getString(R.string.storage_measuring));
        LinearLayout.LayoutParams summaryParams = UiKit.fullWidth(this);
        summaryParams.topMargin = UiKit.dp(this, 14);
        root.addView(summary, summaryParams);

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
        return line;
    }

    private void refresh() {
        for (int index = 0; index < IDS.length; index++) {
            StorageAudit.Bucket bucket = StorageAudit.bucket(buckets, IDS[index]);
            sizes[index].setText(StorageAudit.format(bucket.bytes));
            subs[index].setText(subtitle(bucket));
        }
        long clearable = StorageAudit.clearableBytes(buckets);
        summary.setText(getString(R.string.storage_free, StorageAudit.format(usableSpace()))
                + "\n" + getString(clearable > 0
                ? R.string.storage_clearable : R.string.storage_nothing,
                StorageAudit.format(clearable)));
        clear.setEnabled(!busy && clearable > 0);
    }

    /** How much is in a bucket, and for the protected ones why a clear leaves it alone. */
    private String subtitle(StorageAudit.Bucket bucket) {
        String items = getString(R.string.storage_items, bucket.entries);
        if (bucket.clearable) {
            return items;
        }
        int note = StorageAudit.MEDIA.equals(bucket.id)
                ? R.string.storage_media_note : R.string.storage_channels_note;
        return items + " · " + getString(note);
    }

    private void measure() {
        if (busy) {
            return;
        }
        busy = true;
        clear.setEnabled(false);
        worker = run("storage-measure", () -> {
            StorageAudit.measure(buckets);
            return null;
        });
    }

    private void clearCache() {
        if (busy) {
            return;
        }
        busy = true;
        clear.setEnabled(false);
        summary.setText(getString(R.string.storage_measuring));
        worker = run("storage-clear", () -> StorageAudit.clear(buckets));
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
            return 0;
        }
    }
}
