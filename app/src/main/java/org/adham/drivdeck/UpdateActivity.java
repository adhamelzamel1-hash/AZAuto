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

public final class UpdateActivity extends Activity {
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

        TextView creator = UiKit.muted(this, getString(R.string.created_by));
        creator.setGravity(android.view.Gravity.CENTER);
        creator.setPadding(0, UiKit.dp(this, 18), 0, 0);
        root.addView(creator, UiKit.fullWidth(this));

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        showInstalledVersion();
        checkForUpdates();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingInstall != null && GitHubUpdater.canInstall(this)) {
            installDownloadedApk();
        }
    }

    private void showInstalledVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            currentVersion.setText(getString(R.string.updates_current, info.versionName));
        } catch (PackageManager.NameNotFoundException error) {
            currentVersion.setText(getString(R.string.updates_current, "unknown"));
        }
    }

    private void checkForUpdates() {
        if (checking || downloading) {
            return;
        }
        checking = true;
        checkButton.setEnabled(false);
        installButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        status.setText(R.string.updates_checking);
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
                return;
            }
            release = latest;
            int installedVersion = getInstalledVersionCode();
            if (release.versionCode <= installedVersion) {
                releaseNotes.setVisibility(View.GONE);
                installButton.setVisibility(View.GONE);
                status.setText(R.string.updates_latest);
                return;
            }
            status.setText(getString(R.string.updates_available, release.versionName));
            if (release.notes.isEmpty()) {
                releaseNotes.setVisibility(View.GONE);
            } else {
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
