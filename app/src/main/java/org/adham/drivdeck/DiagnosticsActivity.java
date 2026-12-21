package org.adham.drivdeck;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Real values about the phone, the network and the car session, with sanitized errors, a copy and
 * export action, and a way to forget the stored history. Anything that cannot be read says so.
 */
public final class DiagnosticsActivity extends LocaleActivity {
    private static final int REQ_EXPORT = 4301;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<String[]> reportRows = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();

    private LinearLayout rowsCard;
    private LinearLayout errorsCard;
    private boolean providerLoaded;
    /** Empty when no provider is selected, null when the selected one could not be read. */
    private String providerName;
    private boolean errorsLoaded;
    private String pendingExport;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.diag_title)));
        TextView note = UiKit.muted(this, getString(R.string.diag_note));
        note.setPadding(0, 0, 0, dp(14));
        root.addView(note, UiKit.fullWidth(this));

        rowsCard = UiKit.card(this);
        root.addView(rowsCard, UiKit.fullWidth(this));

        errorsCard = UiKit.card(this);
        LinearLayout.LayoutParams errorsParams = UiKit.fullWidth(this);
        errorsParams.topMargin = dp(14);
        root.addView(errorsCard, errorsParams);

        Button copy = UiKit.button(this, getString(R.string.diag_copy),
                UiKit.ButtonStyle.SECONDARY);
        copy.setOnClickListener(v -> copyReport());
        LinearLayout.LayoutParams copyParams = UiKit.fullWidth(this);
        copyParams.topMargin = dp(14);
        root.addView(copy, copyParams);

        Button export = UiKit.button(this, getString(R.string.diag_export),
                UiKit.ButtonStyle.SECONDARY);
        export.setOnClickListener(v -> exportReport());
        LinearLayout.LayoutParams exportParams = UiKit.fullWidth(this);
        exportParams.topMargin = dp(10);
        root.addView(export, exportParams);

        Button clear = UiKit.button(this, getString(R.string.diag_clear),
                UiKit.ButtonStyle.DANGER);
        clear.setOnClickListener(v -> confirmClear());
        LinearLayout.LayoutParams clearParams = UiKit.fullWidth(this);
        clearParams.topMargin = dp(10);
        root.addView(clear, clearParams);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        loadSlow();
    }

    private int dp(int value) {
        return UiKit.dp(this, value);
    }

    private String unavailable() {
        return getString(R.string.diag_unavailable);
    }

    // ── slow values: provider name and the run log ────────────────────────────────────────────

    private void loadSlow() {
        Thread thread = new Thread(() -> {
            String provider = null;
            String activeId = ProviderPrefs.getActiveSourceId(this);
            if (activeId == null || activeId.isEmpty()) {
                provider = "";
            } else {
                try {
                    for (IptvSource source : new IptvRepository(this).load()) {
                        if (activeId.equals(source.id)) {
                            provider = source.name;
                            break;
                        }
                    }
                } catch (Exception ignored) {
                    provider = null;
                }
            }
            List<String> loadedErrors;
            try {
                loadedErrors = DiagnosticsStore.recentErrors(this);
            } catch (Exception ignored) {
                loadedErrors = new ArrayList<>();
            }
            final String loadedProvider = provider;
            final List<String> finalErrors = loadedErrors;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                providerLoaded = true;
                providerName = loadedProvider;
                errorsLoaded = true;
                errors.clear();
                errors.addAll(finalErrors);
                render();
            });
        }, "diagnostics-load");
        thread.setDaemon(true);
        thread.start();
    }

    // ── rendering ─────────────────────────────────────────────────────────────────────────────

    private void render() {
        rowsCard.removeAllViews();
        reportRows.clear();

        addRow(R.string.diag_app_version, appVersion());
        addRow(R.string.diag_android, Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");

        String auto = DiagnosticsStore.androidAutoVersion(this);
        addRow(R.string.diag_android_auto,
                auto == null || auto.trim().isEmpty() ? unavailable() : auto.trim());

        addRow(R.string.diag_connection, CarConnectionState.isConnected(this)
                ? getString(R.string.diag_connected) : getString(R.string.diag_not_connected));

        String lastConnected = DiagnosticsReport.formatTimestamp(
                DiagnosticsStore.lastConnectedAt(this));
        addRow(R.string.diag_last_connected,
                lastConnected.isEmpty() ? unavailable() : lastConnected);

        long duration = DiagnosticsStore.connectionDurationMs(this);
        addRow(R.string.diag_duration,
                duration < 0 ? unavailable() : DiagnosticsReport.formatDuration(duration));

        addRow(R.string.diag_source, providerValue());
        addRow(R.string.diag_playback, playbackValue());
        addRow(R.string.diag_network, networkValue());

        CarDisplayPrefs.Viewport viewport = CarDisplayPrefs.detectedViewport(this);
        addRow(R.string.diag_viewport_w,
                viewport == null ? unavailable() : viewport.widthPx + " px");
        addRow(R.string.diag_viewport_h,
                viewport == null ? unavailable() : viewport.heightPx + " px");

        DisplayMetrics metrics = getResources().getDisplayMetrics();
        addRow(R.string.diag_density, metrics.densityDpi + " dpi · "
                + String.format(Locale.US, "%.2f", metrics.density).replaceAll("0+$", "")
                        .replaceAll("\\.$", "") + "x");

        int[] area = CarDisplayPrefs.renderingArea(this);
        addRow(R.string.diag_rendering,
                area == null ? unavailable() : area[0] + " × " + area[1] + " px");

        renderErrors();
    }

    private void addRow(int labelRes, String value) {
        if (rowsCard.getChildCount() > 0) {
            rowsCard.addView(UiKit.divider(this), UiKit.fullWidth(this));
        }
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.VERTICAL);
        line.setPadding(0, dp(10), 0, dp(10));
        TextView label = UiKit.muted(this, getString(labelRes));
        label.setTextSize(12);
        line.addView(label, UiKit.fullWidth(this));
        TextView text = UiKit.text(this, value, 15, Theme.color(this, R.color.deck_text), true);
        text.setTextIsSelectable(true);
        line.addView(text, UiKit.fullWidth(this));
        rowsCard.addView(line, UiKit.fullWidth(this));
        reportRows.add(new String[]{getString(labelRes), value});
    }

    private String appVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            String name = info.versionName == null ? "" : info.versionName;
            return (name.isEmpty() ? unavailable() : name) + " (" + info.getLongVersionCode() + ")";
        } catch (Exception ignored) {
            return unavailable();
        }
    }

    private String providerValue() {
        if (!providerLoaded) {
            return getString(R.string.diag_measuring);
        }
        if (providerName == null) {
            return unavailable();
        }
        if (providerName.isEmpty()) {
            return getString(R.string.diag_source_none);
        }
        return providerName;
    }

    private String playbackValue() {
        String[] snapshot = PlaybackService.diagnosticsSnapshot();
        if (snapshot == null || snapshot.length < 3) {
            return unavailable();
        }
        int state;
        try {
            state = Integer.parseInt(snapshot[0]);
        } catch (NumberFormatException error) {
            return unavailable();
        }
        String key = DiagnosticsReport.playbackKey(state, Boolean.parseBoolean(snapshot[1]));
        String label = stateLabel(key);
        String title = DiagnosticsReport.sanitize(snapshot[2]).trim();
        return title.isEmpty() ? label : label + " · " + title;
    }

    private String stateLabel(String key) {
        if ("playing".equals(key)) {
            return getString(R.string.diag_state_playing);
        }
        if ("buffering".equals(key)) {
            return getString(R.string.diag_state_buffering);
        }
        if ("paused".equals(key)) {
            return getString(R.string.diag_state_paused);
        }
        if ("ended".equals(key)) {
            return getString(R.string.diag_state_ended);
        }
        if ("idle".equals(key)) {
            return getString(R.string.diag_state_idle);
        }
        return unavailable();
    }

    private String networkValue() {
        String key = "none";
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        if (manager != null) {
            Network network = manager.getActiveNetwork();
            NetworkCapabilities capabilities = network == null
                    ? null : manager.getNetworkCapabilities(network);
            if (capabilities != null) {
                key = DiagnosticsReport.networkKey(
                        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_USB),
                        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                                || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)
                                || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_LOWPAN));
            }
        }
        switch (key) {
            case "wifi":
                return getString(R.string.diag_net_wifi);
            case "cellular":
                return getString(R.string.diag_net_cellular);
            case "ethernet":
                return getString(R.string.diag_net_ethernet);
            case "usb":
                return getString(R.string.diag_net_usb);
            case "other":
                return getString(R.string.diag_net_other);
            default:
                return getString(R.string.diag_net_none);
        }
    }

    private void renderErrors() {
        errorsCard.removeAllViews();
        errorsCard.addView(UiKit.section(this, getString(R.string.diag_errors_title)),
                UiKit.fullWidth(this));
        if (!errorsLoaded) {
            TextView waiting = UiKit.muted(this, getString(R.string.diag_measuring));
            waiting.setPadding(0, dp(8), 0, 0);
            errorsCard.addView(waiting, UiKit.fullWidth(this));
            return;
        }
        if (errors.isEmpty()) {
            TextView none = UiKit.muted(this, getString(R.string.diag_errors_none));
            none.setPadding(0, dp(8), 0, 0);
            errorsCard.addView(none, UiKit.fullWidth(this));
            return;
        }
        for (int i = 0; i < errors.size(); i++) {
            TextView line = UiKit.text(this, errors.get(i), 12,
                    Theme.color(this, R.color.deck_text), false);
            line.setPadding(0, dp(8), 0, 0);
            errorsCard.addView(line, UiKit.fullWidth(this));
        }
    }

    // ── report actions ────────────────────────────────────────────────────────────────────────

    private String buildReport() {
        String heading = getString(R.string.diag_report_heading, getString(R.string.app_name));
        String generated = getString(R.string.diag_generated,
                DiagnosticsReport.formatTimestamp(System.currentTimeMillis()));
        List<String> shownErrors = errorsLoaded ? new ArrayList<>(errors) : new ArrayList<>();
        String none = errorsLoaded ? getString(R.string.diag_errors_none)
                : getString(R.string.diag_measuring);
        return DiagnosticsReport.report(heading, generated, reportRows,
                getString(R.string.diag_errors_title), shownErrors, none);
    }

    private void copyReport() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        if (clipboard == null) {
            return;
        }
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText(
                    getString(R.string.diag_title), buildReport()));
            android.widget.Toast.makeText(this, R.string.diag_copied,
                    android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {
        }
    }

    private void exportReport() {
        pendingExport = buildReport();
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, "azauto-diagnostics.txt");
        try {
            startActivityForResult(intent, REQ_EXPORT);
        } catch (Exception unavailable) {
            pendingExport = null;
            android.widget.Toast.makeText(this, R.string.diag_export_failed,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmClear() {
        UiKit.dialog(this)
                .setTitle(R.string.diag_clear_title)
                .setMessage(R.string.diag_clear_message)
                .setPositiveButton(R.string.diag_clear, (dialog, which) -> clearHistory())
                .setNegativeButton(R.string.appearance_cancel, null)
                .show();
    }

    private void clearHistory() {
        DiagnosticsStore.clearHistory(this);
        errors.clear();
        errorsLoaded = false;
        render();
        android.widget.Toast.makeText(this, R.string.diag_cleared,
                android.widget.Toast.LENGTH_SHORT).show();
        loadSlow();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_EXPORT) {
            return;
        }
        String document = pendingExport;
        pendingExport = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || document == null) {
            return;
        }
        try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
            if (out == null) {
                throw new java.io.IOException("no stream");
            }
            out.write(document.getBytes(StandardCharsets.UTF_8));
            out.flush();
            android.widget.Toast.makeText(this, R.string.diag_exported,
                    android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception failed) {
            android.widget.Toast.makeText(this, R.string.diag_export_failed,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }
}
