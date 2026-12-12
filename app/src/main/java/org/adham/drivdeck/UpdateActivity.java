package org.adham.drivdeck;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class UpdateActivity extends LocaleActivity {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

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

    private TextView carInstallStatus;
    private TextView carInstallTracker;
    private Button carInstallButton;
    private boolean carInstallBusy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = UiKit.dp(this, 16);
        root.setPadding(padding, padding, padding, UiKit.dp(this, 28));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.updates_title)));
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

        LinearLayout carCard = UiKit.card(this);
        carCard.addView(UiKit.section(this, getString(R.string.car_install_title)),
                UiKit.fullWidth(this));
        carInstallStatus = UiKit.status(this, "");
        carCard.addView(carInstallStatus, UiKit.fullWidth(this));
        carInstallTracker = UiKit.muted(this, "");
        carInstallTracker.setVisibility(View.GONE);
        carCard.addView(carInstallTracker, UiKit.fullWidth(this));
        TextView carInstallNote = UiKit.muted(this, getString(R.string.car_install_note));
        carInstallNote.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        carCard.addView(carInstallNote, UiKit.fullWidth(this));
        carInstallButton = UiKit.button(this, getString(R.string.car_install_repair),
                UiKit.ButtonStyle.PRIMARY);
        carInstallButton.setOnClickListener(v -> onCarInstallAction());
        carCard.addView(carInstallButton, UiKit.fullWidth(this, 52));
        root.addView(carCard);

        LinearLayout shizukuCard = UiKit.card(this);
        shizukuCard.addView(UiKit.section(this, getString(R.string.shizuku_title)),
                UiKit.fullWidth(this));
        shizukuStatus = UiKit.status(this, "");
        shizukuCard.addView(shizukuStatus, UiKit.fullWidth(this));
        TextView shizukuNote = UiKit.muted(this, getString(R.string.shizuku_note));
        shizukuNote.setPadding(0, 0, 0, UiKit.dp(this, 10));
        shizukuCard.addView(shizukuNote, UiKit.fullWidth(this));

        shizukuAuthButton = UiKit.button(this, getString(R.string.shizuku_btn_request),
                UiKit.ButtonStyle.SECONDARY);
        shizukuAuthButton.setOnClickListener(v -> requestShizukuPermission());
        shizukuCard.addView(shizukuAuthButton, UiKit.fullWidth(this, 52));

        root.addView(shizukuCard);

        TextView creator = UiKit.muted(this, getString(R.string.created_by));
        creator.setGravity(android.view.Gravity.CENTER);
        creator.setPadding(0, UiKit.dp(this, 18), 0, 0);
        root.addView(creator, UiKit.fullWidth(this));

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        showInstalledVersion();
        updateShizukuUi();
        pollInstallTracker();
        refreshCarInstallState();
        checkForUpdates();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateShizukuUi();
        pollInstallTracker();
        refreshCarInstallState();
        if (pendingInstall != null && GitHubUpdater.canInstall(this)) {
            installDownloadedApk();
        }
    }

    private void updateShizukuUi() {
        if (!ShizukuManager.isShizukuAvailable()) {
            shizukuStatus.setText(R.string.shizuku_status_unavailable);
            shizukuStatus.setTextColor(Theme.color(this, R.color.deck_muted));
            shizukuAuthButton.setText(R.string.shizuku_btn_open);
            shizukuAuthButton.setOnClickListener(v -> openShizuku());
            shizukuAuthButton.setVisibility(View.VISIBLE);
        } else if (!ShizukuManager.hasPermission()) {
            shizukuStatus.setText(R.string.shizuku_status_permission);
            shizukuStatus.setTextColor(Theme.color(this, R.color.deck_accent));
            shizukuAuthButton.setText(R.string.shizuku_btn_request);
            shizukuAuthButton.setOnClickListener(v -> requestShizukuPermission());
            shizukuAuthButton.setVisibility(View.VISIBLE);
        } else {
            shizukuStatus.setText(R.string.shizuku_status_running);
            shizukuStatus.setTextColor(Theme.color(this, R.color.deck_accent));
            shizukuAuthButton.setVisibility(View.GONE);
        }
    }

    private void refreshCarInstallState() {
        InstallSource source = InstallSource.read(this);
        String authority = getPackageName() + ".downloads";
        if (!source.installed) {
            carInstallStatus.setText(R.string.car_install_unknown);
            carInstallStatus.setTextColor(Theme.color(this, R.color.deck_danger));
            carInstallButton.setVisibility(View.GONE);
            return;
        }
        if (source.matchesExpected(getPackageManager(), authority)) {
            carInstallStatus.setText(R.string.car_install_ready);
            carInstallStatus.setTextColor(Theme.color(this, R.color.deck_accent));
            carInstallButton.setVisibility(View.GONE);
            return;
        }
        if (source.viaPlayStore()) {
            carInstallStatus.setText(getString(R.string.car_install_partial,
                    showPackage(source.initiating)));
            carInstallStatus.setTextColor(Theme.color(this, R.color.deck_accent));
        } else {
            carInstallStatus.setText(getString(R.string.car_install_missing,
                    showPackage(source.installing)));
            carInstallStatus.setTextColor(Theme.color(this, R.color.deck_danger));
        }
        carInstallButton.setVisibility(View.VISIBLE);
        carInstallButton.setEnabled(!carInstallBusy);
        if (!ShizukuManager.isShizukuAvailable()) {
            carInstallButton.setText(R.string.shizuku_btn_open);
        } else if (!ShizukuManager.hasPermission()) {
            carInstallButton.setText(R.string.shizuku_btn_request);
        } else {
            carInstallButton.setText(R.string.car_install_repair);
        }
    }

    private static String showPackage(String value) {
        return value == null || value.isEmpty() ? "unknown" : value;
    }

    private void pollInstallTracker() {
        ShizukuInstallTracker.Pending pending = ShizukuInstallTracker.poll(this);
        if (pending.status == ShizukuInstallTracker.Status.NONE) {
            carInstallTracker.setVisibility(View.GONE);
            return;
        }
        carInstallTracker.setVisibility(View.VISIBLE);
        switch (pending.status) {
            case WAITING:
                carInstallTracker.setText(R.string.car_install_waiting);
                carInstallTracker.setTextColor(Theme.color(this, R.color.deck_muted));
                break;
            case FINISHED:
                InstallSource source = InstallSource.read(this);
                carInstallTracker.setText(getString(R.string.car_install_finished,
                        showPackage(source.installing)));
                carInstallTracker.setTextColor(Theme.color(this, R.color.deck_accent));
                break;
            case EXPIRED:
                carInstallTracker.setText(R.string.car_install_expired);
                carInstallTracker.setTextColor(Theme.color(this, R.color.deck_danger));
                break;
            default:
                carInstallTracker.setVisibility(View.GONE);
                break;
        }
    }

    private void onCarInstallAction() {
        if (!ShizukuManager.isShizukuAvailable()) {
            openShizuku();
        } else if (!ShizukuManager.hasPermission()) {
            requestShizukuPermission();
        } else {
            repairCarInstallation();
        }
    }

    private void repairCarInstallation() {
        if (carInstallBusy) {
            return;
        }
        carInstallBusy = true;
        carInstallButton.setEnabled(false);
        carInstallTracker.setVisibility(View.VISIBLE);
        carInstallTracker.setText(R.string.car_install_preparing);
        carInstallTracker.setTextColor(Theme.color(this, R.color.deck_muted));
        IO.execute(() -> {
            File repair;
            try {
                repair = RepairApk.prepare(getApplicationContext());
            } catch (Exception failure) {
                String message = failure.getMessage() == null
                        ? failure.getClass().getSimpleName() : failure.getMessage();
                runOnUiThread(() -> {
                    carInstallBusy = false;
                    carInstallTracker.setText(getString(R.string.car_install_failed, message));
                    carInstallTracker.setTextColor(Theme.color(this, R.color.deck_danger));
                    refreshCarInstallState();
                });
                return;
            }
            ShizukuManager.openInstaller(getApplicationContext(), repair, true,
                    new ShizukuManager.OpenCallback() {
                        @Override
                        public void onOpened(boolean opened, String message) {
                            runOnUiThread(() -> {
                                if (isDestroyed()) {
                                    return;
                                }
                                carInstallBusy = false;
                                if (opened) {
                                    carInstallTracker.setText(R.string.car_install_waiting);
                                    carInstallTracker.setTextColor(Theme.color(UpdateActivity.this, R.color.deck_accent));
                                } else {
                                    carInstallTracker.setText(
                                            getString(R.string.car_install_failed, message));
                                    carInstallTracker.setTextColor(
                                            Theme.color(UpdateActivity.this, R.color.deck_danger));
                                }
                                refreshCarInstallState();
                            });
                        }
                    });
        });
    }

    private void requestShizukuPermission() {
        ShizukuManager.requestPermission((requestCode, grantResult) -> runOnUiThread(() -> {
            updateShizukuUi();
            refreshCarInstallState();
        }));
    }

    private void openShizuku() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(
                ShizukuManager.SHIZUKU_PACKAGE);
        if (launch != null) {
            startActivity(launch);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://shizuku.rikka.app/download/")));
        } catch (RuntimeException unavailable) {
            shizukuStatus.setText(R.string.shizuku_open_failed);
            shizukuStatus.setTextColor(Theme.color(this, R.color.deck_danger));
        }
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
        status.setTextColor(Theme.color(this, R.color.deck_muted));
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
                status.setTextColor(Theme.color(this, R.color.deck_danger));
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
                status.setTextColor(Theme.color(this, R.color.deck_accent));
                return;
            }
            status.setText(getString(R.string.updates_available, release.versionName));
            status.setTextColor(Theme.color(this, R.color.deck_accent));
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
                    status.setTextColor(Theme.color(UpdateActivity.this, R.color.deck_danger));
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

        // The Shizuku route opens Android's real installer with Play Store attribution.
        if (ShizukuManager.hasPermission()) {
            status.setText(R.string.shizuku_install_start);
            status.setTextColor(Theme.color(this, R.color.deck_accent));
            File apk = pendingInstall;
            ShizukuManager.openInstaller(this, apk, false, new ShizukuManager.OpenCallback() {
                @Override
                public void onOpened(boolean opened, String message) {
                    runOnUiThread(() -> {
                        if (isDestroyed()) {
                            return;
                        }
                        if (opened) {
                            pendingInstall = null;
                            status.setText(R.string.shizuku_install_success);
                            status.setTextColor(Theme.color(UpdateActivity.this, R.color.deck_accent));
                            pollInstallTracker();
                        } else {
                            status.setText(getString(R.string.shizuku_install_failed, message));
                            status.setTextColor(Theme.color(UpdateActivity.this, R.color.deck_danger));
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
