package org.adham.drivdeck;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Playback options that are read on demand by the player: what happens to a saved position,
 * how far the skip buttons jump, how stubbornly a dropped stream is retried, and a sleep timer.
 * Every choice defaults to how the car player already behaved, and changing one never restarts
 * audio focus, routing, or the queue.
 */
public final class PlaybackActivity extends LocaleActivity {
    private static final int[] SLEEP_CHOICES = {15, 30, 60, 90};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (destroyed) {
                return;
            }
            renderSleep();
            main.postDelayed(this, 1000L);
        }
    };

    private PlaybackClient client;
    private TextView sleepStatus;
    private Button sleepCancel;
    private boolean destroyed;

    private int dp(int value) {
        return UiKit.dp(this, value);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        client = new PlaybackClient(this);
        client.connect(controller -> {
            if (!destroyed) {
                renderSleep();
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.playback_title)));
        TextView note = UiKit.muted(this, getString(R.string.playback_note));
        note.setPadding(0, 0, 0, dp(14));
        root.addView(note, UiKit.fullWidth(this));

        buildResumeCard(root);
        buildSeekCard(root);
        buildRetryCard(root);
        buildSleepCard(root);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        renderSleep();
    }

    private void buildResumeCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.playback_resume_section)),
                UiKit.fullWidth(this));
        String[] labels = {
                getString(R.string.playback_resume_auto),
                getString(R.string.playback_resume_ask),
                getString(R.string.playback_resume_beginning)};
        String[] values = {
                PlaybackPrefs.RESUME_AUTO, PlaybackPrefs.RESUME_ASK, PlaybackPrefs.RESUME_BEGINNING};
        String current = PlaybackPrefs.resumeMode(this);
        int start = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                start = i;
            }
        }
        addCard(root, card);
        card.addView(wrappedChips(labels, start, index -> {
            PlaybackPrefs.setResumeMode(this, values[index]);
        }), topMargin(dp(8)));
    }

    private void buildSeekCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.playback_seek_section)),
                UiKit.fullWidth(this));
        int[] choices = PlaybackPrefs.SEEK_CHOICES;
        String[] labels = new String[choices.length];
        int start = 0;
        int current = PlaybackPrefs.seekSeconds(this);
        for (int i = 0; i < choices.length; i++) {
            labels[i] = getString(R.string.playback_seconds, choices[i]);
            if (choices[i] == current) {
                start = i;
            }
        }
        addCard(root, card);
        card.addView(wrappedChips(labels, start, index -> {
            PlaybackPrefs.setSeekSeconds(this, choices[index]);
        }), topMargin(dp(8)));
    }

    private void buildRetryCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.playback_retry_section)),
                UiKit.fullWidth(this));
        String[] labels = {
                getString(R.string.playback_retry_standard),
                getString(R.string.playback_retry_patient),
                getString(R.string.playback_retry_off)};
        String[] values = {
                PlaybackPrefs.RETRY_STANDARD, PlaybackPrefs.RETRY_PATIENT, PlaybackPrefs.RETRY_OFF};
        String current = PlaybackPrefs.retryMode(this);
        int start = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                start = i;
            }
        }
        addCard(root, card);
        card.addView(wrappedChips(labels, start, index -> {
            PlaybackPrefs.setRetryMode(this, values[index]);
        }), topMargin(dp(8)));
        TextView retryNote = UiKit.muted(this, getString(R.string.playback_retry_note));
        LinearLayout.LayoutParams noteParams = UiKit.fullWidth(this);
        noteParams.topMargin = dp(10);
        card.addView(retryNote, noteParams);
    }

    private void buildSleepCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.playback_sleep_section)),
                UiKit.fullWidth(this));
        sleepStatus = UiKit.text(this, "", 15, Theme.color(this, R.color.deck_accent), true);
        LinearLayout.LayoutParams statusParams = UiKit.fullWidth(this);
        statusParams.topMargin = dp(10);
        card.addView(sleepStatus, statusParams);

        String[] labels = new String[SLEEP_CHOICES.length];
        for (int i = 0; i < SLEEP_CHOICES.length; i++) {
            labels[i] = getString(R.string.playback_sleep_minutes, SLEEP_CHOICES[i]);
        }
        View chips = wrappedChips(labels, -1, index -> startSleep(SLEEP_CHOICES[index]));
        LinearLayout.LayoutParams chipsParams = topMargin(dp(8));
        card.addView(chips, chipsParams);

        sleepCancel = UiKit.button(this, getString(R.string.playback_sleep_cancel),
                UiKit.ButtonStyle.SECONDARY);
        sleepCancel.setOnClickListener(v -> {
            PlaybackService.cancelSleep();
            renderSleep();
        });
        LinearLayout.LayoutParams cancelParams = topMargin(dp(8));
        card.addView(sleepCancel, cancelParams);
        addCard(root, card);
    }

    private void startSleep(int minutes) {
        if (PlaybackService.scheduleSleep(minutes)) {
            renderSleep();
        } else {
            Toast.makeText(this, getString(R.string.playback_sleep_unavailable),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void renderSleep() {
        if (sleepStatus == null || sleepCancel == null) {
            return;
        }
        long remaining = PlaybackService.sleepRemainingMs();
        if (remaining > 0L) {
            sleepStatus.setText(getString(R.string.playback_sleep_remaining,
                    PlaybackPolicy.formatRemaining(remaining)));
            sleepCancel.setVisibility(View.VISIBLE);
        } else {
            sleepStatus.setText(getString(R.string.playback_sleep_off));
            sleepCancel.setVisibility(View.GONE);
        }
    }

    private void addCard(LinearLayout root, View card) {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.topMargin = dp(12);
        root.addView(card, params);
    }

    private LinearLayout.LayoutParams topMargin(int margin) {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.topMargin = margin;
        return params;
    }

    /** Rows of up to three chips; {@code start} below zero leaves every chip unselected. */
    private View wrappedChips(String[] labels, int start,
                              java.util.function.IntConsumer picked) {
        ChipGroup group = new ChipGroup(labels, start, picked);
        return group.view;
    }

    private final class ChipGroup {
        final LinearLayout view = new LinearLayout(PlaybackActivity.this);
        final java.util.List<TextView> chips = new java.util.ArrayList<>();
        int index;

        ChipGroup(String[] labels, int start, java.util.function.IntConsumer picked) {
            view.setOrientation(LinearLayout.VERTICAL);
            index = start >= 0 ? Math.min(start, labels.length - 1) : -1;
            LinearLayout line = null;
            for (int i = 0; i < labels.length; i++) {
                if (i % 3 == 0) {
                    line = UiKit.row(PlaybackActivity.this);
                    LinearLayout.LayoutParams lineParams = UiKit.fullWidth(PlaybackActivity.this);
                    lineParams.bottomMargin = dp(6);
                    view.addView(line, lineParams);
                }
                final int which = i;
                TextView chip = UiKit.text(PlaybackActivity.this, labels[i], 12,
                        Theme.color(PlaybackActivity.this, R.color.deck_text), false);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                chip.setMinHeight(dp(44));
                chip.setPadding(dp(4), dp(6), dp(4), dp(6));
                chip.setOnClickListener(v -> {
                    if (index == which) {
                        return;
                    }
                    index = which;
                    style();
                    picked.accept(which);
                });
                chips.add(chip);
                LinearLayout.LayoutParams chipParams = UiKit.weighted(PlaybackActivity.this);
                if (i % 3 != 0) {
                    chipParams.setMarginStart(dp(6));
                }
                line.addView(chip, chipParams);
            }
            style();
        }

        void style() {
            int accent = Theme.color(PlaybackActivity.this, R.color.deck_accent);
            for (int i = 0; i < chips.size(); i++) {
                boolean on = i == index;
                TextView chip = chips.get(i);
                chip.setBackground(UiKit.ripple(UiKit.withAlpha(accent, on ? 46 : 0),
                        Theme.color(PlaybackActivity.this, R.color.deck_surface_elevated),
                        dp(12), Theme.color(PlaybackActivity.this, R.color.deck_border), dp(1)));
                chip.setTextColor(on ? accent
                        : Theme.color(PlaybackActivity.this, R.color.deck_text));
                chip.getPaint().setFakeBoldText(on);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        main.removeCallbacks(ticker);
        main.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(ticker);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        main.removeCallbacks(ticker);
        if (client != null) {
            client.release();
            client = null;
        }
        super.onDestroy();
    }
}
