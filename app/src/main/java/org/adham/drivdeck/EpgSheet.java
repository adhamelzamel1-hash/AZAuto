package org.adham.drivdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Programme guide dialog: current and next showings, schedule, reminders and catch-up. */
public final class EpgSheet {
    /** Playback and refresh hooks so the sheet never duplicates screen logic. */
    public interface Host {
        /** Live channels of the provider, used to keep a full guide fetch small. */
        List<IptvParser.Channel> liveChannels();

        /** Starts the timeshift stream of a finished programme (display times). */
        void playCatchup(IptvSource source, IptvParser.Channel channel, EpgProgramme programme);

        /** Called after mappings, time corrections or the cache changed. */
        void epgChanged();
    }

    private static final int MAX_ROWS = 60;
    private static final long LOOKBACK_MS = 12L * 3_600_000L;
    private static final long LOOKAHEAD_MS = 36L * 3_600_000L;
    private static final int DESC_LIMIT = 150;

    private final Activity activity;
    private final IptvSource source;
    private final IptvParser.Channel channel;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<EpgProgramme> cached = new ArrayList<>();
    private final List<EpgProgramme> visible = new ArrayList<>();

    private AlertDialog dialog;
    private TextView statusView;
    private TextView infoView;
    private LinearLayout schedule;
    private Button remindButton;
    private Button catchupButton;
    private Button fullButton;
    private Button shortButton;
    private EpgCache.Data data = new EpgCache.Data();
    private String epgKey = "";
    private long offsetMillis;
    private boolean busy;

    private EpgSheet(Activity activity, IptvSource source, IptvParser.Channel channel,
                     Host host) {
        this.activity = activity;
        this.source = source;
        this.channel = channel;
        this.host = host;
    }

    public static void show(Activity activity, IptvSource source,
                            IptvParser.Channel channel, Host host) {
        if (activity == null || source == null || channel == null || host == null) {
            return;
        }
        new EpgSheet(activity, source, channel, host).build();
    }

    private void build() {
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(4), dp(12), 0);

        statusView = UiKit.text(activity, activity.getString(R.string.epg_loading), 14,
                UiKit.color(activity, R.color.deck_accent), true);
        statusView.setPadding(0, 0, 0, dp(4));
        body.addView(statusView, UiKit.fullWidth(activity));

        infoView = UiKit.muted(activity, "");
        infoView.setPadding(0, 0, 0, dp(6));
        infoView.setVisibility(View.GONE);
        body.addView(infoView, UiKit.fullWidth(activity));

        schedule = new LinearLayout(activity);
        schedule.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.setClipToPadding(false);
        scroll.addView(schedule);
        body.addView(scroll, UiKit.fullWidth(activity, 340));

        LinearLayout actionRow = UiKit.row(activity);
        remindButton = UiKit.button(activity, activity.getString(R.string.epg_remind),
                UiKit.ButtonStyle.SECONDARY);
        remindButton.setOnClickListener(v -> remindNext());
        catchupButton = UiKit.button(activity, activity.getString(R.string.epg_catchup),
                UiKit.ButtonStyle.SECONDARY);
        catchupButton.setOnClickListener(v -> startCatchup(lastCatchup(System.currentTimeMillis())));
        actionRow.addView(remindButton, UiKit.weighted(activity));
        actionRow.addView(catchupButton, UiKit.weighted(activity));
        body.addView(actionRow, UiKit.fullWidth(activity));

        LinearLayout loadRow = UiKit.row(activity);
        shortButton = UiKit.button(activity, activity.getString(R.string.epg_load_channel),
                UiKit.ButtonStyle.GHOST);
        shortButton.setOnClickListener(v -> load(true, false));
        fullButton = UiKit.button(activity, activity.getString(R.string.epg_refresh_guide),
                UiKit.ButtonStyle.GHOST);
        fullButton.setOnClickListener(v -> confirmFullRefresh());
        loadRow.addView(shortButton, UiKit.weighted(activity));
        loadRow.addView(fullButton, UiKit.weighted(activity));
        body.addView(loadRow, UiKit.fullWidth(activity));

        LinearLayout optionRow = UiKit.row(activity);
        Button mapButton = UiKit.button(activity, activity.getString(R.string.epg_map),
                UiKit.ButtonStyle.GHOST);
        mapButton.setOnClickListener(v -> promptMapping());
        Button settingsButton = UiKit.button(activity, activity.getString(R.string.epg_settings),
                UiKit.ButtonStyle.GHOST);
        settingsButton.setOnClickListener(v -> EpgSettings.show(activity, source,
                () -> load(false, false)));
        optionRow.addView(mapButton, UiKit.weighted(activity));
        optionRow.addView(settingsButton, UiKit.weighted(activity));
        body.addView(optionRow, UiKit.fullWidth(activity));

        dialog = UiKit.dialog(activity)
                .setTitle(channel.name)
                .setView(body)
                .setNegativeButton(R.string.epg_close, null)
                .setOnDismissListener(ignored -> worker.shutdownNow())
                .create();
        dialog.show();
        load(false, false);
    }

    private void confirmFullRefresh() {
        UiKit.dialog(activity)
                .setTitle(R.string.epg_refresh_guide)
                .setMessage(R.string.epg_refresh_full_confirm)
                .setPositiveButton(android.R.string.ok, (d, w) -> load(false, true))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void load(boolean fetchShort, boolean fetchFull) {
        if (busy) {
            return;
        }
        busy = true;
        setControlsEnabled(false);
        statusView.setText(activity.getString(fetchShort || fetchFull
                ? R.string.epg_refreshing : R.string.epg_loading));
        infoView.setVisibility(View.GONE);
        schedule.removeAllViews();
        cached.clear();
        visible.clear();
        try {
            worker.execute(() -> fetch(fetchShort, fetchFull));
        } catch (RuntimeException ignored) {
            busy = false;
        }
    }

    private void fetch(boolean fetchShort, boolean fetchFull) {
        EpgManager.RefreshResult outcome = null;
        try {
            if (fetchFull) {
                outcome = EpgManager.refreshFull(activity, source, host.liveChannels());
            } else if (fetchShort) {
                outcome = EpgManager.refreshShortForChannel(activity, source, channel);
            }
        } catch (Exception error) {
            String message = error.getMessage();
            outcome = EpgManager.RefreshResult.fail(message == null || message.trim().isEmpty()
                    ? error.getClass().getSimpleName() : message);
        }
        if (Thread.currentThread().isInterrupted()) {
            return;
        }
        EpgCache.Data loaded = EpgManager.cached(activity, source.id);
        String key = EpgMatcher.resolveEpgId(channel, loaded,
                LibraryPrefs.loadEpgMappings(activity, source.id));
        List<EpgProgramme> programmes = key.isEmpty()
                ? new ArrayList<EpgProgramme>() : loaded.programmesFor(key);
        if (programmes.isEmpty() && !fetchShort && !fetchFull) {
            // A big provider cannot keep every channel cached, so fall back to the per-channel
            // short guide before reporting an empty schedule.
            EpgManager.RefreshResult onDemand =
                    EpgManager.refreshShortForChannel(activity, source, channel);
            if (outcome == null && onDemand != null && onDemand.success) {
                outcome = onDemand;
            }
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            loaded = EpgManager.cached(activity, source.id);
            key = EpgMatcher.resolveEpgId(channel, loaded,
                    LibraryPrefs.loadEpgMappings(activity, source.id));
            programmes = key.isEmpty()
                    ? new ArrayList<EpgProgramme>() : loaded.programmesFor(key);
        }
        final EpgManager.RefreshResult result = outcome;
        final EpgCache.Data guide = loaded;
        final String resolvedKey = key;
        final List<EpgProgramme> listings = programmes;
        final int total = loaded.totalProgrammes();
        final long updated = loaded.updatedAt();
        final long offset = EpgManager.offsetMillis(activity, source.id);
        main.post(() -> apply(result, guide, resolvedKey, listings, total, updated, offset));
    }

    private void apply(EpgManager.RefreshResult result, EpgCache.Data loaded, String key,
                       List<EpgProgramme> programmes, int total, long updated, long offset) {
        busy = false;
        data = loaded;
        epgKey = key;
        offsetMillis = offset;
        Collections.sort(programmes);
        cached.clear();
        cached.addAll(programmes);
        setControlsEnabled(true);
        if (result == null) {
            String line = EpgManager.compactLine(activity, programmes,
                    System.currentTimeMillis(), offset);
            statusView.setText(line.isEmpty()
                    ? activity.getString(R.string.epg_no_data) : line);
        } else if (!result.success) {
            statusView.setText(activity.getString(R.string.epg_refresh_failed, result.error));
        } else if (result != null && result.channels > 1) {
            statusView.setText(activity.getString(R.string.epg_refreshed, result.programmes,
                    result.channels));
        } else if (result != null) {
            statusView.setText(activity.getString(R.string.epg_short_loaded, result.programmes));
        }
        if (result != null && result.success && result.truncated) {
            statusView.setText(statusView.getText() + " · " + activity.getString(
                    R.string.epg_partial, EpgManager.MAX_FULL_PROGRAMMES));
        }
        StringBuilder info = new StringBuilder();
        info.append(updated > 0
                ? activity.getString(R.string.epg_updated, clock(updated), total)
                : activity.getString(R.string.epg_never_cached));
        info.append(" · ").append(activity.getString(key.isEmpty() ? R.string.epg_unmapped
                : R.string.epg_mapped_to, key));
        infoView.setText(info);
        infoView.setVisibility(View.VISIBLE);
        shortButton.setVisibility(source.type == IptvSource.Type.XTREAM
                && !channel.streamId.isEmpty() ? View.VISIBLE : View.GONE);
        render();
        host.epgChanged();
    }

    private void render() {
        long now = System.currentTimeMillis();
        visible.clear();
        for (EpgProgramme programme : EpgMatcher.shifted(cached, offsetMillis)) {
            if (programme.endMillis <= now - LOOKBACK_MS
                    || programme.startMillis >= now + LOOKAHEAD_MS) {
                continue;
            }
            if (visible.size() >= MAX_ROWS) {
                break;
            }
            visible.add(programme);
        }
        EpgProgramme current = EpgMatcher.current(visible, now);
        EpgProgramme upcoming = EpgMatcher.next(visible, now);
        int catchup = lastCatchup(now);
        schedule.removeAllViews();
        if (!visible.isEmpty()) {
            schedule.addView(UiKit.section(activity,
                    activity.getString(R.string.epg_schedule)), UiKit.fullWidth(activity));
        }
        for (int i = 0; i < visible.size(); i++) {
            EpgProgramme programme = visible.get(i);
            StringBuilder meta = new StringBuilder(times(programme, now));
            if (programme == current) {
                meta.append(" · ").append(activity.getString(R.string.epg_now)).append(' ')
                        .append(activity.getString(R.string.epg_progress,
                                Math.round(programme.progress(now) * 100f)));
            } else if (programme == upcoming) {
                meta.append(" · ").append(activity.getString(R.string.epg_next));
            }
            if (isReminderSet(programme)) {
                meta.append(" · ").append(activity.getString(R.string.epg_reminder_tag));
            } else if (i == catchup) {
                meta.append(" · ").append(activity.getString(R.string.epg_catchup_tag));
            }
            String description = programme.description == null
                    ? "" : programme.description.replace('\n', ' ').trim();
            if (description.length() > DESC_LIMIT) {
                description = description.substring(0, DESC_LIMIT) + "…";
            }
            if (!description.isEmpty()) {
                meta.append('\n').append(description);
            }
            CheckedTextView row = UiKit.listItem(activity, programme.title, meta.toString());
            row.setChecked(programme == current);
            final int position = i;
            row.setOnClickListener(v -> onRowTap(position));
            schedule.addView(row, UiKit.fullWidth(activity));
        }
        if (visible.isEmpty()) {
            TextView hint = UiKit.muted(activity, activity.getString(cached.isEmpty()
                    ? R.string.epg_no_data : R.string.epg_no_window));
            hint.setPadding(0, dp(8), 0, dp(8));
            schedule.addView(hint, UiKit.fullWidth(activity));
        }
        updateActionButtons(now);
    }

    private String times(EpgProgramme programme, long now) {
        return (sameDay(programme.startMillis, now) ? ""
                : new SimpleDateFormat("EEE ", Locale.getDefault())
                        .format(new Date(programme.startMillis)))
                + clock(programme.startMillis) + "–" + clock(programme.endMillis);
    }

    private static boolean sameDay(long left, long right) {
        Calendar a = Calendar.getInstance();
        a.setTimeInMillis(left);
        Calendar b = Calendar.getInstance();
        b.setTimeInMillis(right);
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /** Index of the most recent finished programme that can still be replayed, or -1. */
    private int lastCatchup(long now) {
        int found = -1;
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).ended(now) && EpgCatchup.eligible(channel, visible.get(i), now)) {
                found = i;
            }
        }
        return found;
    }

    private void updateActionButtons(long now) {
        EpgProgramme upcoming = EpgMatcher.next(visible, now);
        UiKit.setEnabled(remindButton, !busy && upcoming != null);
        remindButton.setText(upcoming != null && isReminderSet(upcoming)
                ? R.string.epg_reminder_active : R.string.epg_remind);
        // Channels that never advertise an archive keep no greyed-out action behind.
        catchupButton.setVisibility(EpgCatchup.supported(channel) ? View.VISIBLE : View.GONE);
        UiKit.setEnabled(catchupButton, !busy && lastCatchup(now) >= 0);
    }

    private void remindNext() {
        EpgProgramme programme = EpgMatcher.next(visible, System.currentTimeMillis());
        if (programme != null) {
            setReminder(programme);
        }
    }

    private void startCatchup(int position) {
        if (position < 0 || position >= visible.size()) {
            return;
        }
        confirmCatchup(visible.get(position));
    }

    private void onRowTap(int position) {
        if (position < 0 || position >= visible.size()) {
            return;
        }
        long now = System.currentTimeMillis();
        EpgProgramme programme = visible.get(position);
        if (programme.startMillis > now) {
            setReminder(programme);
        } else if (position == lastCatchup(now)) {
            confirmCatchup(programme);
        }
    }

    private void confirmCatchup(EpgProgramme programme) {
        UiKit.dialog(activity)
                .setTitle(R.string.epg_catchup)
                .setMessage(activity.getString(R.string.epg_catchup_confirm, programme.title,
                        clock(programme.startMillis)))
                .setPositiveButton(R.string.iptv_play_selected, (d, w) -> {
                    dialog.dismiss();
                    host.playCatchup(source, channel, programme);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void setReminder(EpgProgramme display) {
        if (display.startMillis <= System.currentTimeMillis()) {
            statusView.setText(activity.getString(R.string.epg_reminder_too_late));
            return;
        }
        boolean set = EpgReminders.toggle(activity, reminderFor(display));
        if (set && !notificationsEnabled()) {
            statusView.setText(activity.getString(R.string.epg_notifications_off));
        } else {
            statusView.setText(activity.getString(set ? R.string.epg_reminder_set
                    : R.string.epg_reminder_removed, display.title));
        }
        render();
    }

    private LibraryPrefs.EpgReminder reminderFor(EpgProgramme display) {
        return new LibraryPrefs.EpgReminder(source.id, epgKey, channel.name, display.title,
                display.startMillis, display.endMillis);
    }

    private boolean isReminderSet(EpgProgramme display) {
        return display != null && EpgReminders.isSet(activity, reminderFor(display));
    }

    private boolean notificationsEnabled() {
        NotificationManager manager = activity.getSystemService(NotificationManager.class);
        return manager != null && manager.areNotificationsEnabled();
    }

    private void promptMapping() {
        List<String> ids = new ArrayList<>();
        final Map<String, String> shown = new HashMap<>();
        for (String id : data.channelIds()) {
            if (!data.hasChannel(id)) {
                // A large guide is stored only up to a limit; ids without programmes can never
                // show a schedule, so offering them would be a dead end.
                continue;
            }
            List<String> names = data.namesFor(id);
            shown.put(id, names.isEmpty() ? id : names.get(0));
            ids.add(id);
        }
        if (ids.isEmpty()) {
            statusView.setText(activity.getString(R.string.epg_map_need_data));
            return;
        }
        Collections.sort(ids, (left, right) ->
                shown.get(left).compareToIgnoreCase(shown.get(right)));
        final String[] keys = ids.toArray(new String[0]);
        String[] labels = new String[keys.length + 1];
        labels[0] = activity.getString(R.string.epg_map_auto);
        for (int i = 0; i < keys.length; i++) {
            String label = shown.get(keys[i]) + " (" + keys[i] + ")";
            labels[i + 1] = label.length() > 90 ? label.substring(0, 90) + "…" : label;
        }
        int checked = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(epgKey)) {
                checked = i + 1;
                break;
            }
        }
        UiKit.dialog(activity)
                .setTitle(activity.getString(R.string.epg_map_title, channel.name))
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    String chosen = which <= 0 ? "" : keys[which - 1];
                    LibraryPrefs.setEpgMapping(activity, source.id, channel.id, chosen);
                    statusView.setText(activity.getString(chosen.isEmpty()
                            ? R.string.epg_map_cleared : R.string.epg_map_saved));
                    load(false, false);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void setControlsEnabled(boolean enabled) {
        UiKit.setEnabled(fullButton, enabled);
        UiKit.setEnabled(shortButton, enabled);
        UiKit.setEnabled(remindButton, enabled);
        UiKit.setEnabled(catchupButton, enabled);
    }

    private String clock(long millis) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(millis));
    }

    private int dp(int value) {
        return UiKit.dp(activity, value);
    }
}
