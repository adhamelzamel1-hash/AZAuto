package org.adham.drivdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Provider EPG options: custom XMLTV feed, automatic refresh, time correction and cache. */
public final class EpgSettings {
    private static final int[] OFFSETS = {-120, -90, -60, -30, 0, 30, 60, 90, 120};

    private EpgSettings() {
    }

    public static void show(Activity activity, IptvSource source, Runnable onSaved) {
        if (activity == null || source == null) {
            return;
        }
        Handler main = new Handler(Looper.getMainLooper());
        ExecutorService worker = Executors.newSingleThreadExecutor();

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 12), dp(activity, 4), dp(activity, 12), 0);

        TextView info = UiKit.muted(activity, "");
        info.setPadding(0, 0, 0, dp(activity, 8));
        body.addView(info, UiKit.fullWidth(activity));

        body.addView(label(activity, activity.getString(R.string.epg_custom_url)),
                UiKit.fullWidth(activity));
        final EditText urlInput = UiKit.input(activity,
                activity.getString(R.string.epg_custom_url_hint), false);
        urlInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setText(new IptvRepository(activity).loadEpgUrl(source.id));
        body.addView(urlInput, UiKit.fullWidth(activity));
        TextView urlHint = UiKit.muted(activity, activity.getString(R.string.epg_custom_url_note));
        urlHint.setPadding(0, dp(activity, 4), 0, dp(activity, 10));
        body.addView(urlHint, UiKit.fullWidth(activity));

        final CheckBox autoRefresh = UiKit.checkBox(activity,
                activity.getString(R.string.epg_auto_refresh));
        autoRefresh.setChecked(LibraryPrefs.isEpgAutoRefresh(activity, source.id));
        body.addView(autoRefresh, UiKit.fullWidth(activity));
        TextView autoHint = UiKit.muted(activity, activity.getString(R.string.epg_auto_hint));
        autoHint.setPadding(0, 0, 0, dp(activity, 10));
        body.addView(autoHint, UiKit.fullWidth(activity));

        body.addView(label(activity, activity.getString(R.string.epg_offset)),
                UiKit.fullWidth(activity));
        final Spinner offsetSpinner = UiKit.spinner(activity);
        List<String> labels = new ArrayList<>();
        int selected = 0;
        for (int i = 0; i < OFFSETS.length; i++) {
            labels.add(offsetLabel(activity, OFFSETS[i]));
            if (OFFSETS[i] == clamp(LibraryPrefs.getEpgOffsetMinutes(activity, source.id))) {
                selected = i;
            }
        }
        offsetSpinner.setAdapter(new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, labels));
        offsetSpinner.setSelection(selected);
        body.addView(offsetSpinner, UiKit.fullWidth(activity, 48));
        TextView offsetHint = UiKit.muted(activity, activity.getString(R.string.epg_offset_hint));
        offsetHint.setPadding(0, dp(activity, 4), 0, dp(activity, 10));
        body.addView(offsetHint, UiKit.fullWidth(activity));

        Button save = UiKit.button(activity, activity.getString(R.string.iptv_save_source),
                UiKit.ButtonStyle.PRIMARY);
        body.addView(save, UiKit.fullWidth(activity, 50));
        Button clear = UiKit.button(activity, activity.getString(R.string.epg_clear_cache),
                UiKit.ButtonStyle.DANGER);
        clear.setVisibility(View.GONE);
        LinearLayout.LayoutParams clearParams = UiKit.fullWidth(activity, 46);
        clearParams.topMargin = dp(activity, 8);
        body.addView(clear, clearParams);

        final AlertDialog dialog = UiKit.dialog(activity)
                .setTitle(R.string.epg_settings_title)
                .setView(body)
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener(ignored -> worker.shutdownNow())
                .create();

        try {
            worker.execute(() -> {
                EpgCache.Data data = EpgManager.cached(activity, source.id);
                final String text = describe(activity, data);
                main.post(() -> {
                    if (dialog.isShowing()) {
                        info.setText(text);
                        clear.setVisibility(View.VISIBLE);
                    }
                });
            });
        } catch (RuntimeException ignored) {
            info.setText("");
        }

        save.setOnClickListener(v -> {
            save.setEnabled(false);
            final String url = urlInput.getText().toString().trim();
            final boolean auto = autoRefresh.isChecked();
            final int minutes = OFFSETS[Math.max(0, Math.min(OFFSETS.length - 1,
                    offsetSpinner.getSelectedItemPosition()))];
            try {
                worker.execute(() -> {
                    String error = null;
                    try {
                        new IptvRepository(activity).saveEpgUrl(source.id, url);
                        LibraryPrefs.setEpgAutoRefresh(activity, source.id, auto);
                        LibraryPrefs.setEpgOffsetMinutes(activity, source.id, minutes);
                        ProviderMaintenance.ensureScheduled(activity);
                    } catch (Exception failure) {
                        error = failure.getMessage() == null
                                ? failure.getClass().getSimpleName() : failure.getMessage();
                    }
                    final String problem = error;
                    main.post(() -> {
                        if (problem != null) {
                            info.setText(activity.getString(R.string.epg_save_failed, problem));
                            save.setEnabled(true);
                            return;
                        }
                        dialog.dismiss();
                        if (onSaved != null) {
                            onSaved.run();
                        } else {
                            android.widget.Toast.makeText(activity, R.string.epg_saved,
                                    android.widget.Toast.LENGTH_SHORT).show();
                        }
                    });
                });
            } catch (RuntimeException ignored) {
                save.setEnabled(true);
            }
        });
        clear.setOnClickListener(v -> UiKit.dialog(activity)
                .setTitle(R.string.epg_clear_cache)
                .setMessage(R.string.epg_clear_confirm)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    try {
                        worker.execute(() -> {
                            EpgManager.clearCache(activity, source.id);
                            EpgCache.Data empty = EpgManager.cached(activity, source.id);
                            main.post(() -> {
                                if (dialog.isShowing()) {
                                    info.setText(describe(activity, empty));
                                }
                                if (onSaved != null) {
                                    onSaved.run();
                                }
                            });
                        });
                    } catch (RuntimeException ignored) {
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
        dialog.show();
    }

    private static String describe(Activity activity, EpgCache.Data data) {
        if (data == null || data.updatedAt() <= 0) {
            return activity.getString(R.string.epg_never_cached);
        }
        return activity.getString(R.string.epg_updated,
                new SimpleDateFormat("EEE HH:mm", Locale.getDefault())
                        .format(new Date(data.updatedAt())), data.totalProgrammes())
                + " · " + activity.getString(R.string.epg_channels, data.channelCount());
    }

    private static String offsetLabel(Activity activity, int minutes) {
        if (minutes == 0) {
            return activity.getString(R.string.epg_offset_none);
        }
        int value = Math.abs(minutes);
        return String.format(Locale.getDefault(), "%s%d:%02d", minutes < 0 ? "−" : "+",
                value / 60, value % 60);
    }

    private static int clamp(int minutes) {
        for (int offset : OFFSETS) {
            if (offset == minutes) {
                return minutes;
            }
        }
        return 0;
    }

    private static TextView label(Activity activity, String value) {
        TextView view = UiKit.section(activity, value);
        view.setPadding(0, dp(activity, 10), 0, dp(activity, 4));
        return view;
    }

    private static int dp(Activity activity, int value) {
        return UiKit.dp(activity, value);
    }
}
