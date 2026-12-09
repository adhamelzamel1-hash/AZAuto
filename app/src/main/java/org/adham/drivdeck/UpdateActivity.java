package org.adham.drivdeck;

import android.app.Activity;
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

import java.io.File;

public final class UpdateActivity extends LocaleActivity {
    private TextView currentVersion;
    private TextView status;
    private TextView releaseNotes;
    private Button checkButton;
    private Button installButton;
    private ProgressBar progress;
    private GitHubUpdater.Release release;
    private File pendingInstall;
    private boolean checking;
    private boolean downloading;

    private TextView shizukuStatus;
    private Button shizukuAuthButton;
    private Button shizukuSetPlayStoreButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.deck_background));
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = UiKit.dp(this, 16);
        root.setPadding(padding, padding, padding, UiKit.dp(this, 28));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.eyebrow(this, "AZAUTO"));
        root.addView(UiKit.title(this, getString(R.string.updates_title)));
        currentVersion = UiKit.muted(this, "");
        currentVersion.setPadding(0, 0, 0, UiKit.dp(this, 16));
        root.addView(currentVersion, UiKit.fullWidth(this));

        LinearLayout updateCard = UiKit.card(this);
        status = UiKit.status(this, getString(R.string.updates_ready));
        updateCard.addView(status, UiKit.fullWidth(this));
        releaseNotes = UiKit.body(this, "");
        releaseNotes.setPadding(0, UiKit.dp(this, 12), 0, UiKit.dp(this, 12));
        releaseNotes.setVisibility(View.GONE);
        updateCard.addView(releaseNotes, UiKit.fullWidth(this));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        updateCard.addView(progress, UiKit.fullWidth(this));
        checkButton = UiKit.button(this, getString(R.string.updates_check),
                UiKit.ButtonStyle.SECONDARY);
        checkButton.setOnClickListener(v -> checkForUpdates());
        updateCard.addView(checkButton, UiKit.fullWidth(this, 52));
        installButton = UiKit.button(this, getString(R.string.updates_download_install),
                UiKit.ButtonStyle.PRIMARY);
        installButton.setVisibility(View.GONE);
        installButton.setOnClickListener(v -> downloadAndInstall());
        updateCard.addView(installButton, UiKit.fullWidth(this, 52));
        root.addView(updateCard);

        // Shizuku Integration Card
        LinearLayout shizukuCard = UiKit.card(this);
        shizukuCard.addView(UiKit.title(this, getString(R.string.shizuku_title)), UiKit.fullWidth(this));
        shizukuStatus = UiKit.status(this, "");
        shizukuCard.addView(shizukuStatus, UiKit.fullWidth(this));

        shizukuAuthButton = UiKit.button(this, getString(R.string.shizuku_btn_request),
                UiKit.ButtonStyle.SECONDARY);
        shizukuAuthButton.setOnClickListener(v -> requestShizukuPermission());
        shizukuCard.addView(shizukuAuthButton, UiKit.fullWidth(this, 52));

        shizukuSetPlayStoreButton = UiKit.button(this, getString(R.string.shizuku_btn_set_playstore),
                UiKit.ButtonStyle.PRIMARY);
        shizukuSetPlayStoreButton.setOnClickListener(v -> setPlayStoreIdentity());
        shizukuCard.addView(shizukuSetPlayStoreButton, UiKit.fullWidth(this, 52));

        root.addView(shizukuCard);

        TextView creator = UiKit.muted(this, getString(R.string.created_by));
        creator.setGravity(android.view.Gravity.CENTER);
        creator.setPadding(0, UiKit.dp(this, 18), 0, 0);
        root.addView(creator, UiKit.fullWidth(this));

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        showInstalledVersion();
        updateShizukuUi();
        checkForUpdates();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateShizukuUi();
        if (pendingInstall != null && GitHubUpdater.canInstall(this)) {
            installDownloadedApk();
        }
    }

    private void updateShizukuUi() {
        if (!ShizukuManager.isShizukuAvailable()) {
            shizukuStatus.setText(R.string.shizuku_status_unavailable);
            shizukuStatus.setTextColor(getColor(R.color.deck_muted));
            shizukuAuthButton.setVisibility(View.GONE);
            shizukuSetPlayStoreButton.setVisibility(View.GONE);
        } else if (!ShizukuManager.hasPermission()) {
            shizukuStatus.setText(R.string.shizuku_status_permission);
            shizukuStatus.setTextColor(getColor(R.color.deck_accent));
            shizukuAuthButton.setVisibility(View.VISIBLE);
            shizukuSetPlayStoreButton.setVisibility(View.GONE);
        } else {
            shizukuStatus.setText(R.string.shizuku_status_running);
            shizukuStatus.setTextColor(getColor(R.color.deck_accent));
            shizukuAuthButton.setVisibility(View.GONE);
            shizukuSetPlayStoreButton.setVisibility(View.VISIBLE);
        }
    }

    private void requestShizukuPermission() {
        ShizukuManager.requestPermission((requestCode, grantResult) -> runOnUiThread(this::updateShizukuUi));
    }

    private void setPlayStoreIdentity() {
        shizukuStatus.setText(R.string.shizuku_setting_identity);
        shizukuStatus.setTextColor(getColor(R.color.deck_accent));
        shizukuSetPlayStoreButton.setEnabled(false);

        ShizukuManager.adoptPlayStoreInstaller(getPackageName(), new ShizukuManager.InstallCallback() {
            @Override
            public void onProgress(String message) {
                runOnUiThread(() -> shizukuStatus.setText(message));
            }

            @Override
            public void onFinished(boolean success, String message) {
                runOnUiThread(() -> {
                    shizukuSetPlayStoreButton.setEnabled(true);
                    if (success) {
                        shizukuStatus.setText(R.string.shizuku_identity_success);
                        shizukuStatus.setTextColor(getColor(R.color.deck_accent));
                    } else {
                        shizukuStatus.setText(getString(R.string.shizuku_identity_failed, message));
                        shizukuStatus.setTextColor(getColor(R.color.deck_danger));
                    }
                });
            }
        });
    }

    private void showInstalledVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            currentVersion.setText(getString(R.string.updates_current, info.versionName));
        } catch (PackageManager.NameNotFoundException ignored) {
        }
    }

    private void checkForUpdates() {
        if (checking) {
            return;
        }
        checking = true;
        checkButton.setEnabled(false);
        installButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        status.setText(R.string.updates_checking);
        status.setTextColor(getColor(R.color.deck_muted));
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
                status.setText(getString(R.string.updates_check_failed, error));
                status.setTextColor(getColor(R.color.deck_danger));
                if (!GitHubUpdater.hasInternet(this) || GitHubUpdater.isNetworkError(error)) {
                    status.setText(R.string.updates_no_internet);
                }
                return;
            }
            release = latest;
            int installedVersion = getInstalledVersionCode();
            if (release.versionCode <= installedVersion) {
                releaseNotes.setVisibility(View.GONE);
                installButton.setVisibility(View.GONE);
                status.setText(R.string.updates_latest);
                status.setTextColor(getColor(R.color.deck_accent));
                return;
            }
            status.setText(getString(R.string.updates_available, release.versionName));
            status.setTextColor(getColor(R.color.deck_accent));
            if (release.notes != null && !release.notes.trim().isEmpty()) {
                releaseNotes.setText(release.notes);
                releaseNotes.setVisibility(View.VISIBLE);
            }
            installButton.setVisibility(View.VISIBLE);
            installButton.setEnabled(true);
        });
    }

    private void downloadAndInstall() {
        if (release == null || downloading) {
            return;
        }
        downloading = true;
        checkButton.setEnabled(false);
        installButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        status.setText(R.string.updates_downloading_zero);
        GitHubUpdater.download(this, release, new GitHubUpdater.DownloadCallback() {
            @Override
            public void onProgress(int percent) {
                if (isDestroyed() || !downloading) {
                    return;
                }
                progress.setProgress(Math.max(0, Math.min(100, percent)));
                if (percent >= 0) {
                    status.setText(getString(R.string.updates_downloading, percent));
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
                if (error != null) {
                    status.setText(getString(R.string.updates_download_failed, error));
                    status.setTextColor(getColor(R.color.deck_danger));
                    if (!GitHubUpdater.hasInternet(UpdateActivity.this)
                            || GitHubUpdater.isNetworkError(error)) {
                        status.setText(R.string.updates_no_internet);
                    }
                    return;
                }
                pendingInstall = apk;
                installDownloadedApk();
            }
        });
    }

    private void installDownloadedApk() {
        if (pendingInstall == null) {
            return;
        }

        // If Shizuku is authorized, install directly as Play Store package!
        if (ShizukuManager.hasPermission()) {
            status.setText("Installing update via Shizuku with Play Store identity...");
            status.setTextColor(getColor(R.color.deck_accent));
            ShizukuManager.installAsPlayStore(this, pendingInstall, new ShizukuManager.InstallCallback() {
                @Override
                public void onProgress(String message) {
                    runOnUiThread(() -> status.setText(message));
                }

                @Override
                public void onFinished(boolean success, String message) {
                    runOnUiThread(() -> {
                        if (success) {
                            status.setText(message);
                            status.setTextColor(getColor(R.color.deck_accent));
                            pendingInstall = null;
                        } else {
                            // Fallback to standard installer
                            fallbackStandardInstall();
                        }
                    });
                }
            });
            return;
        }

        fallbackStandardInstall();
    }

    private void fallbackStandardInstall() {
        if (!GitHubUpdater.canInstall(this)) {
            status.setText(R.string.updates_install_permission);
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (GitHubUpdater.install(this, pendingInstall)) {
            status.setText(R.string.updates_install_started);
            pendingInstall = null;
        } else {
            status.setText(R.string.updates_no_installer);
        }
    }

    private int getInstalledVersionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (PackageManager.NameNotFoundException error) {
            return 0;
        }
    }
}
