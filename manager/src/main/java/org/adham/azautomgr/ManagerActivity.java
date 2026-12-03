package org.adham.azautomgr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import rikka.shizuku.Shizuku;

import java.io.File;

public final class ManagerActivity extends Activity {
    private static final int SHIZUKU_PERMISSION_REQUEST = 7021;

    private TextView installedVersion;
    private TextView status;
    private TextView releaseNotes;
    private Button checkButton;
    private Button installButton;
    private Button shizukuButton;
    private ProgressBar progress;
    private GitHubUpdater.Release release;
    private File pendingInstall;
    private boolean checking;
    private boolean downloading;
    private boolean refreshAfterInstaller;
    private boolean awaitingShizukuPermission;
    private final Shizuku.OnRequestPermissionResultListener permissionResultListener =
            (requestCode, grantResult) -> runOnUiThread(
                    () -> onShizukuPermissionResult(requestCode, grantResult));

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.manager_background));
        scroll.setFillViewport(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(20);
        content.setPadding(padding, padding, padding, dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text(getString(R.string.manager_title), 28, true);
        content.addView(title, fullWidth());
        installedVersion = text("", 15, false);
        installedVersion.setPadding(0, dp(8), 0, dp(20));
        content.addView(installedVersion, fullWidth());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.setBackgroundColor(0xFFFFFFFF);
        status = text(getString(R.string.manager_ready), 16, false);
        card.addView(status, fullWidth());

        releaseNotes = text("", 14, false);
        releaseNotes.setPadding(0, dp(12), 0, dp(8));
        releaseNotes.setVisibility(View.GONE);
        card.addView(releaseNotes, fullWidth());

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        card.addView(progress, fullWidth());

        checkButton = button(getString(R.string.manager_check), false);
        checkButton.setOnClickListener(view -> checkForUpdates());
        card.addView(checkButton, fullWidth());

        installButton = button(getString(R.string.manager_install), true);
        installButton.setVisibility(View.GONE);
        installButton.setOnClickListener(view -> downloadAndInstall());
        card.addView(installButton, fullWidth());

        shizukuButton = button(getString(R.string.manager_install_shizuku), false);
        shizukuButton.setVisibility(View.GONE);
        shizukuButton.setOnClickListener(view -> confirmShizukuInstall());
        card.addView(shizukuButton, fullWidth());
        content.addView(card, fullWidth());

        TextView trustNote = text(getString(R.string.manager_modes_note), 13, false);
        trustNote.setTextColor(getColor(R.color.manager_muted));
        trustNote.setPadding(0, dp(18), 0, 0);
        content.addView(trustNote, fullWidth());

        setContentView(scroll);
        Shizuku.addRequestPermissionResultListener(permissionResultListener);
        refreshInstalledVersion();
        checkForUpdates();
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionResultListener);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingInstall != null && GitHubUpdater.canInstall(this)) {
            installDownloadedApk();
            return;
        }
        if (refreshAfterInstaller) {
            refreshAfterInstaller = false;
            refreshInstalledVersion();
            checkForUpdates();
        }
    }

    private void refreshInstalledVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(
                    GitHubUpdater.TARGET_PACKAGE, 0);
            installedVersion.setText(getString(R.string.manager_current, info.versionName));
        } catch (PackageManager.NameNotFoundException notInstalled) {
            installedVersion.setText(R.string.manager_current_not_installed);
        }
    }

    private void checkForUpdates() {
        if (checking || downloading) {
            return;
        }
        checking = true;
        checkButton.setEnabled(false);
        installButton.setEnabled(false);
        shizukuButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        status.setText(R.string.manager_checking);
        GitHubUpdater.check(this, (latest, error) -> {
            if (isDestroyed()) {
                return;
            }
            checking = false;
            progress.setVisibility(View.GONE);
            checkButton.setEnabled(true);
            if (error != null) {
                release = null;
                releaseNotes.setVisibility(View.GONE);
                installButton.setVisibility(View.GONE);
                shizukuButton.setVisibility(View.GONE);
                status.setText(getString(R.string.manager_check_failed, error));
                return;
            }
            release = latest;
            long installedVersionCode = getInstalledVersionCode();
            if (release.versionCode <= installedVersionCode) {
                releaseNotes.setVisibility(View.GONE);
                installButton.setVisibility(View.GONE);
                shizukuButton.setVisibility(View.GONE);
                status.setText(R.string.manager_latest);
                return;
            }
            status.setText(getString(R.string.manager_available, release.versionName));
            if (release.notes.isEmpty()) {
                releaseNotes.setVisibility(View.GONE);
            } else {
                releaseNotes.setText(getString(R.string.manager_notes_title) + "\n"
                        + release.notes);
                releaseNotes.setVisibility(View.VISIBLE);
            }
            installButton.setText(installedVersionCode == 0
                    ? R.string.manager_install : R.string.manager_update);
            installButton.setVisibility(View.VISIBLE);
            installButton.setEnabled(true);
            shizukuButton.setVisibility(View.VISIBLE);
            shizukuButton.setEnabled(true);
        });
    }

    private void downloadAndInstall() {
        downloadAndInstall(false);
    }

    private void downloadAndInstall(boolean useShizuku) {
        if (release == null || downloading) {
            return;
        }
        downloading = true;
        checkButton.setEnabled(false);
        installButton.setEnabled(false);
        shizukuButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        status.setText(R.string.manager_download_start);
        GitHubUpdater.download(this, release, new GitHubUpdater.DownloadCallback() {
            @Override
            public void onProgress(int percent) {
                if (isDestroyed() || !downloading) {
                    return;
                }
                progress.setProgress(Math.max(0, Math.min(100, percent)));
                if (percent >= 0) {
                    status.setText(getString(R.string.manager_downloading, percent));
                }
            }

            @Override
            public void onComplete(File apk, String error) {
                if (isDestroyed()) {
                    return;
                }
                downloading = false;
                progress.setVisibility(View.GONE);
                checkButton.setEnabled(true);
                installButton.setEnabled(true);
                shizukuButton.setEnabled(true);
                if (error != null) {
                    status.setText(getString(R.string.manager_download_failed, error));
                    return;
                }
                pendingInstall = apk;
                if (useShizuku) {
                    installWithShizuku(apk);
                } else {
                    installDownloadedApk();
                }
            }
        });
    }

    private void confirmShizukuInstall() {
        if (release == null || downloading) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.manager_shizuku_title)
                .setMessage(R.string.manager_shizuku_confirmation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.manager_shizuku_continue,
                        (dialog, which) -> requestShizukuPermission())
                .show();
    }

    private void requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            showShizukuSetup();
            return;
        }
        try {
            if (Shizuku.isPreV11()) {
                status.setText(R.string.manager_shizuku_unsupported);
                return;
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                downloadAndInstall(true);
                return;
            }
            awaitingShizukuPermission = true;
            status.setText(R.string.manager_shizuku_permission_request);
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST);
        } catch (IllegalStateException unavailable) {
            awaitingShizukuPermission = false;
            status.setText(R.string.manager_shizuku_not_running);
        }
    }

    private void onShizukuPermissionResult(int requestCode, int grantResult) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (requestCode != SHIZUKU_PERMISSION_REQUEST || !awaitingShizukuPermission) {
            return;
        }
        awaitingShizukuPermission = false;
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            downloadAndInstall(true);
        } else {
            status.setText(R.string.manager_shizuku_permission_denied);
        }
    }

    private void showShizukuSetup() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.manager_shizuku_setup_title)
                .setMessage(R.string.manager_shizuku_not_running)
                .setPositiveButton(R.string.manager_shizuku_open,
                        (dialog, which) -> openShizuku())
                .setNeutralButton(R.string.manager_shizuku_guide,
                        (dialog, which) -> openUrl("https://shizuku.rikka.app/guide/setup/"))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void openShizuku() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(
                ShizukuInstaller.SHIZUKU_PACKAGE);
        if (launch != null) {
            startActivity(launch);
        } else {
            openUrl("https://shizuku.rikka.app/download/");
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException unavailable) {
            status.setText(R.string.manager_no_browser);
        }
    }

    private void installWithShizuku(File apk) {
        status.setText(R.string.manager_shizuku_installing);
        checkButton.setEnabled(false);
        installButton.setEnabled(false);
        shizukuButton.setEnabled(false);
        progress.setIndeterminate(true);
        progress.setVisibility(View.VISIBLE);
        long expectedVersion = release.versionCode;
        ShizukuInstaller.install(this, apk, error -> {
            if (isDestroyed()) {
                return;
            }
            pendingInstall = null;
            progress.setIndeterminate(false);
            progress.setVisibility(View.GONE);
            checkButton.setEnabled(true);
            installButton.setEnabled(true);
            shizukuButton.setEnabled(true);
            if (error != null) {
                status.setText(getString(R.string.manager_shizuku_failed, error));
                return;
            }
            if (getInstalledVersionCode() != expectedVersion) {
                status.setText(R.string.manager_shizuku_version_mismatch);
                return;
            }
            status.setText(R.string.manager_shizuku_success);
            refreshInstalledVersion();
            checkForUpdates();
        });
    }

    private void installDownloadedApk() {
        if (pendingInstall == null) {
            return;
        }
        if (!GitHubUpdater.canInstall(this)) {
            status.setText(R.string.manager_install_permission);
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (GitHubUpdater.install(this, pendingInstall)) {
            status.setText(R.string.manager_install_started);
            pendingInstall = null;
            refreshAfterInstaller = true;
        } else {
            status.setText(R.string.manager_no_installer);
        }
    }

    private long getInstalledVersionCode() {
        try {
            return getPackageManager().getPackageInfo(
                    GitHubUpdater.TARGET_PACKAGE, 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException notInstalled) {
            return 0;
        }
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        if (primary) {
            button.setTextColor(0xFFFFFFFF);
            button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    getColor(R.color.manager_primary)));
        }
        return button;
    }

    private TextView text(String value, int sizeSp, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(sizeSp);
        text.setTextColor(getColor(R.color.manager_text));
        if (bold) {
            text.setTypeface(null, android.graphics.Typeface.BOLD);
        }
        return text;
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
