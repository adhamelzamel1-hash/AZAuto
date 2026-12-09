package org.adham.drivdeck;

import android.annotation.SuppressLint;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.session.MediaController;

import com.google.android.apps.auto.sdk.CarActivity;

public final class DriveCarActivity extends CarActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int localeGeneration;
    private PlaybackClient client;
    private View home;
    private View playerScreen;
    private View youtubeScreen;
    private FrameLayout videoFrame;
    private TextureView videoTexture;
    private TextView title;
    private TextView subtitle;
    private TextView state;
    private TextView progress;
    private SeekBar playerSeekBar;
    private boolean playerSeeking;
    private Button playPause;
    private WebView youtubeWeb;
    private TextView youtubeTitle;
    private TextView youtubeSubtitle;
    private TextView youtubeStateText;
    private TextView youtubeProgress;
    private SeekBar youtubeSeekBar;
    private boolean youtubeSeeking;
    private Button youtubePlayPause;
    private CarMediaBrowser browser;
    private String loadedYoutubeId = "";
    private int youtubeGeneration = -1;
    private int youtubeCommandGeneration = -1;
    private boolean youtubeReady;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onEvents(Player player, Player.Events events) {
            renderPlayer();
        }

        @Override
        public void onVideoSizeChanged(VideoSize videoSize) {
            updateVideoScale();
        }

        @Override
        public void onMediaItemTransition(MediaItem mediaItem, int reason) {
            if (mediaItem != null) {
                CarSessionState.showPlayer = true;
                CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
            }
            updateScreen();
        }
    };

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            if (localeGeneration != LocaleHelper.getGeneration()) {
                localeGeneration = LocaleHelper.getGeneration();
                rebuildForLocale();
            }
            syncYouTube();
            syncYouTubeCommand();
            if (browser != null) {
                browser.refreshLocalFolderIfChanged();
            }
            updateScreen();
            renderPlayer();
            renderYouTube();
            handler.postDelayed(this, 250);
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        localeGeneration = LocaleHelper.getGeneration();
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();

        client = new PlaybackClient(this);
        client.connect(controller -> {
            controller.addListener(playerListener);
            attachVideo();
            renderPlayer();
        });
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(getColor(R.color.deck_background));
        browser = new CarMediaBrowser(this, new CarMediaBrowser.Callback() {
            @Override
            public void play(DeckItem item) {
                playCarItem(item);
            }

            @Override
            public void playDemo() {
                DriveCarActivity.this.playDemo();
            }

            @Override
            public void playYouTube(String videoId, String title) {
                playCarYouTube(videoId, title);
            }

            @Override
            public void requestVideoPermission() {
                DriveCarActivity.this.requestVideoPermission();
            }

            @Override
            public void openPhoneSetup(Class<?> activityClass) {
                DriveCarActivity.this.openPhoneSetup(activityClass);
            }

            @Override
            public void openPhoneFolderPicker() {
                Intent intent = new Intent(DriveCarActivity.this, LocalMediaActivity.class);
                intent.putExtra(LocalMediaActivity.EXTRA_PICK_FOLDER, true);
                openOnPhone(intent);
            }

            @Override
            public void openArticle(String link) {
                openOnPhone(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link)));
            }
        });
        home = browser.createView();
        playerScreen = createPlayerScreen();
        youtubeScreen = createYouTubeScreen();
        root.addView(home, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(playerScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(youtubeScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        updateScreen();
    }

    @SuppressWarnings("deprecation")
    private void rebuildForLocale() {
        detachVideo();
        if (browser != null) {
            browser.onDestroy();
            browser = null;
        }
        if (youtubeWeb != null) {
            youtubeWeb.loadUrl("about:blank");
            youtubeWeb.removeJavascriptInterface("DriveDeckYouTube");
            youtubeWeb.destroy();
            youtubeWeb = null;
        }
        home = null;
        playerScreen = null;
        youtubeScreen = null;
        loadedYoutubeId = "";
        youtubeGeneration = -1;
        youtubeCommandGeneration = -1;
        youtubeReady = false;
        playerSeeking = false;
        youtubeSeeking = false;

        Locale locale = new Locale(LocaleHelper.getLanguage(this));
        Configuration configuration = new Configuration(getResources().getConfiguration());
        configuration.setLocale(locale);
        configuration.setLayoutDirection(locale);
        getResources().updateConfiguration(configuration, getResources().getDisplayMetrics());
        buildUi();
        attachVideo();
        renderPlayer();
        renderYouTube();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (localeGeneration != LocaleHelper.getGeneration()) {
            localeGeneration = LocaleHelper.getGeneration();
            rebuildForLocale();
        }
        CarSessionState.carVisible = true;
        attachVideo();
        handler.removeCallbacks(refresh);
        handler.post(refresh);
        if (browser != null) {
            browser.onStart();
        }
    }

    @Override
    public void onStop() {
        CarSessionState.carVisible = false;
        handler.removeCallbacks(refresh);
        if (browser != null) {
            browser.onStop();
        }
        detachVideo();
        super.onStop();
    }

    @Override
    public void onDestroy() {
        if (client != null) {
            MediaController controller = client.get();
            if (controller != null) {
                controller.removeListener(playerListener);
            }
            client.release();
        }
        if (youtubeWeb != null) {
            youtubeWeb.loadUrl("about:blank");
            youtubeWeb.removeJavascriptInterface("DriveDeckYouTube");
            youtubeWeb.destroy();
            youtubeWeb = null;
        }
        if (browser != null) {
            browser.onDestroy();
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (browser != null && browser.handleBack()) {
            return;
        }
        if (youtubeScreen != null && youtubeScreen.getVisibility() == View.VISIBLE) {
            showHome();
        } else if (playerScreen != null && playerScreen.getVisibility() == View.VISIBLE) {
            showHome();
        } else {
            super.onBackPressed();
        }
    }

    private void playCarItem(DeckItem item) {
        MediaController controller = client.get();
        if (controller == null) {
            return;
        }
        leaveYouTube();
        controller.setMediaItem(item.toMediaItem(), true);
        controller.prepare();
        controller.play();
        CarSessionState.showPlayer = true;
        CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
        updateScreen();
    }

    private void playCarYouTube(String videoId, String title) {
        MediaController controller = client.get();
        if (controller != null) {
            controller.pause();
        }
        CarSessionState.playYouTube(videoId, title);
        new YouTubeHistory(this).record(videoId, title);
        CarSessionState.lastCarMessage = getString(R.string.youtube_car_opened);
        updateScreen();
    }

    private void openPhoneSetup(Class<?> activityClass) {
        openOnPhone(new Intent(this, activityClass));
    }

    private void openOnPhone(Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
        try {
            startActivity(intent, options.toBundle());
        } catch (Exception error) {
            android.widget.Toast.makeText(this, R.string.news_no_browser,
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void requestVideoPermission() {
        openPhoneSetup(LocalMediaActivity.class);
    }

    private View createPlayerScreen() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(getColor(R.color.deck_background));
        int padding = dp(24);
        layout.setPadding(padding, padding, padding, padding);

        LinearLayout header = UiKit.card(this);
        header.addView(UiKit.eyebrow(this, getString(R.string.now_playing)));
        title = UiKit.text(this, "", 22, getColor(R.color.deck_text), true);
        title.setMaxLines(1);
        header.addView(title, UiKit.fullWidth(this));
        subtitle = UiKit.muted(this, "");
        subtitle.setMaxLines(1);
        header.addView(subtitle, UiKit.fullWidth(this));
        layout.addView(header);

        videoFrame = new FrameLayout(this);
        videoFrame.setBackground(UiKit.shape(Color.BLACK, dp(18),
                getColor(R.color.deck_border), dp(1)));
        videoFrame.setClipToOutline(true);
        videoTexture = new TextureView(this);
        videoTexture.setOpaque(true);
        videoFrame.addView(videoTexture, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        videoFrame.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                                               oldRight, oldBottom) -> updateVideoScale());
        LinearLayout.LayoutParams videoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        videoParams.bottomMargin = dp(12);
        layout.addView(videoFrame, videoParams);

        LinearLayout controls = UiKit.card(this);
        LinearLayout statusRow = UiKit.row(this);
        state = UiKit.text(this, getString(R.string.player_idle), 14,
                getColor(R.color.deck_accent), true);
        progress = UiKit.muted(this, "");
        progress.setTypeface(android.graphics.Typeface.MONOSPACE);
        progress.setGravity(Gravity.END);
        statusRow.addView(state, UiKit.weighted(this));
        statusRow.addView(progress, UiKit.weighted(this));
        controls.addView(statusRow, UiKit.fullWidth(this));

        playerSeekBar = UiKit.seekBar(this);
        playerSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                playerSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                playerSeekToFraction(bar.getProgress() / 1000f);
                playerSeeking = false;
                renderPlayer();
            }
        });
        controls.addView(playerSeekBar, UiKit.fullWidth(this));

        LinearLayout seekRow = UiKit.row(this);
        Button back = UiKit.button(this, getString(R.string.back_10),
                UiKit.ButtonStyle.SECONDARY);
        back.setTextSize(15);
        back.setOnClickListener(v -> seekBy(-10_000));
        playPause = UiKit.button(this, getString(R.string.play), UiKit.ButtonStyle.PRIMARY);
        playPause.setTextSize(17);
        playPause.setOnClickListener(v -> togglePlayback());
        Button forward = UiKit.button(this, getString(R.string.forward_10),
                UiKit.ButtonStyle.SECONDARY);
        forward.setTextSize(15);
        forward.setOnClickListener(v -> seekBy(10_000));
        seekRow.addView(back, UiKit.weighted(this));
        seekRow.addView(playPause, UiKit.weighted(this));
        seekRow.addView(forward, UiKit.weighted(this));
        controls.addView(seekRow, UiKit.fullWidth(this, 56));

        LinearLayout navRow = UiKit.row(this);
        Button stop = UiKit.button(this, getString(R.string.stop), UiKit.ButtonStyle.DANGER);
        stop.setOnClickListener(v -> stopPlayback());
        Button homeButton = UiKit.button(this, getString(R.string.car_home),
                UiKit.ButtonStyle.SECONDARY);
        homeButton.setOnClickListener(v -> showHome());
        navRow.addView(stop, UiKit.weighted(this));
        navRow.addView(homeButton, UiKit.weighted(this));
        controls.addView(navRow, UiKit.fullWidth(this, 52));
        layout.addView(controls, UiKit.fullWidth(this));
        return layout;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private View createYouTubeScreen() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(24);
        layout.setPadding(padding, padding, padding, padding);
        layout.setBackgroundColor(getColor(R.color.deck_background));

        LinearLayout header = UiKit.card(this);
        header.addView(UiKit.eyebrow(this, getString(R.string.youtube_title)));
        youtubeTitle = UiKit.text(this, getString(R.string.youtube_title), 22,
                getColor(R.color.deck_text), true);
        youtubeTitle.setMaxLines(1);
        header.addView(youtubeTitle, UiKit.fullWidth(this));
        youtubeSubtitle = UiKit.muted(this, getString(R.string.youtube_official_player));
        youtubeSubtitle.setMaxLines(1);
        header.addView(youtubeSubtitle, UiKit.fullWidth(this));
        layout.addView(header);

        youtubeWeb = new WebView(this);
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        youtubeWeb.setBackgroundColor(Color.BLACK);
        youtubeWeb.getSettings().setJavaScriptEnabled(true);
        youtubeWeb.getSettings().setDomStorageEnabled(true);
        youtubeWeb.getSettings().setMediaPlaybackRequiresUserGesture(false);
        youtubeWeb.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage message) {
                android.util.Log.d("DriveDeckYouTube", message.message() + " @ "
                        + message.lineNumber());
                return true;
            }
        });
        youtubeWeb.setWebViewClient(new android.webkit.WebViewClient() {
            @Override
            public void onReceivedError(WebView view, android.webkit.WebResourceRequest request,
                                        android.webkit.WebResourceError error) {
                android.util.Log.e("DriveDeckYouTube", "WebView error: "
                        + error.getDescription() + " " + request.getUrl());
            }
        });
        youtubeWeb.addJavascriptInterface(new YouTubeBridge(), "DriveDeckYouTube");
        FrameLayout webFrame = new FrameLayout(this);
        webFrame.setBackground(UiKit.shape(Color.BLACK, dp(18),
                getColor(R.color.deck_border), dp(1)));
        webFrame.setClipToOutline(true);
        webFrame.addView(youtubeWeb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams webParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        webParams.bottomMargin = dp(12);
        layout.addView(webFrame, webParams);

        LinearLayout controls = UiKit.card(this);
        LinearLayout statusRow = UiKit.row(this);
        youtubeStateText = UiKit.text(this, getString(R.string.youtube_loading), 14,
                getColor(R.color.deck_accent), true);
        youtubeStateText.setMaxLines(3);
        youtubeProgress = UiKit.muted(this, "");
        youtubeProgress.setTypeface(android.graphics.Typeface.MONOSPACE);
        youtubeProgress.setGravity(Gravity.END);
        statusRow.addView(youtubeStateText, UiKit.weighted(this));
        statusRow.addView(youtubeProgress, UiKit.weighted(this));
        controls.addView(statusRow, UiKit.fullWidth(this));

        youtubeSeekBar = UiKit.seekBar(this);
        youtubeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                youtubeSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                youtubeSeekToFraction(bar.getProgress() / 1000f);
                youtubeSeeking = false;
                renderYouTube();
            }
        });
        controls.addView(youtubeSeekBar, UiKit.fullWidth(this));

        LinearLayout seekRow = UiKit.row(this);
        Button back = UiKit.button(this, getString(R.string.back_10),
                UiKit.ButtonStyle.SECONDARY);
        back.setTextSize(15);
        back.setOnClickListener(v -> youtubeSeek(-10));
        youtubePlayPause = UiKit.button(this, getString(R.string.play),
                UiKit.ButtonStyle.PRIMARY);
        youtubePlayPause.setTextSize(17);
        youtubePlayPause.setOnClickListener(v -> toggleYouTube());
        Button forward = UiKit.button(this, getString(R.string.forward_10),
                UiKit.ButtonStyle.SECONDARY);
        forward.setTextSize(15);
        forward.setOnClickListener(v -> youtubeSeek(10));
        seekRow.addView(back, UiKit.weighted(this));
        seekRow.addView(youtubePlayPause, UiKit.weighted(this));
        seekRow.addView(forward, UiKit.weighted(this));
        controls.addView(seekRow, UiKit.fullWidth(this, 56));

        LinearLayout navRow = UiKit.row(this);
        Button stop = UiKit.button(this, getString(R.string.stop), UiKit.ButtonStyle.DANGER);
        stop.setOnClickListener(v -> stopYouTube());
        Button homeButton = UiKit.button(this, getString(R.string.car_home),
                UiKit.ButtonStyle.SECONDARY);
        homeButton.setOnClickListener(v -> showHome());
        navRow.addView(stop, UiKit.weighted(this));
        navRow.addView(homeButton, UiKit.weighted(this));
        controls.addView(navRow, UiKit.fullWidth(this, 52));
        layout.addView(controls, UiKit.fullWidth(this));
        return layout;
    }

    private void playDemo() {
        MediaController controller = client.get();
        if (controller == null) {
            return;
        }
        leaveYouTube();
        DeckItem item = DeckItem.demo(this);
        controller.setMediaItem(item.toMediaItem(), true);
        controller.prepare();
        controller.play();
        CarSessionState.showPlayer = true;
        CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
        updateScreen();
    }

    private void togglePlayback() {
        MediaController controller = client.get();
        if (controller == null) {
            return;
        }
        if (controller.getCurrentMediaItem() == null) {
            playDemo();
        } else if (controller.isPlaying()) {
            controller.pause();
        } else {
            controller.play();
        }
        renderPlayer();
    }

    private void seekBy(long milliseconds) {
        MediaController controller = client.get();
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        long target = controller.getCurrentPosition() + milliseconds;
        long duration = controller.getDuration();
        if (duration != C.TIME_UNSET) {
            target = Math.max(0, Math.min(target, duration));
        }
        controller.seekTo(Math.max(0, target));
    }

    private void stopPlayback() {
        leaveYouTube();
        MediaController controller = client.get();
        if (controller != null) {
            controller.stop();
            controller.clearMediaItems();
        }
        showHome();
    }

    private void showHome() {
        if (CarSessionState.youtubeActive) {
            youtubeCommand("if (window.player) player.pauseVideo();");
        }
        CarSessionState.showPlayer = false;
        if (browser != null) {
            browser.showHome();
        }
        updateScreen();
    }

    private void updateScreen() {
        if (home == null || playerScreen == null || youtubeScreen == null) {
            return;
        }
        boolean showPlayer = CarSessionState.showPlayer;
        boolean showYouTube = showPlayer && CarSessionState.youtubeActive;
        home.setVisibility(showPlayer ? View.GONE : View.VISIBLE);
        playerScreen.setVisibility(showPlayer && !showYouTube ? View.VISIBLE : View.GONE);
        youtubeScreen.setVisibility(showYouTube ? View.VISIBLE : View.GONE);
        if (showPlayer && !showYouTube) {
            attachVideo();
        } else {
            detachVideo();
        }
    }

    private void attachVideo() {
        if (!CarSessionState.youtubeActive && client != null && client.isConnected()
                && videoTexture != null) {
            client.get().setVideoTextureView(videoTexture);
        }
    }

    private void detachVideo() {
        if (client != null && client.isConnected() && videoTexture != null) {
            client.get().clearVideoTextureView(videoTexture);
        }
    }

    private void renderPlayer() {
        MediaController controller = client == null ? null : client.get();
        if (controller == null || title == null || CarSessionState.youtubeActive) {
            return;
        }
        MediaItem item = controller.getCurrentMediaItem();
        if (item == null) {
            title.setText(R.string.nothing_playing);
            subtitle.setText("");
            state.setText(R.string.player_idle);
            progress.setText("");
            updatePlayerSeek(0, 0);
            playPause.setText(R.string.play);
            return;
        }
        CharSequence itemTitle = item.mediaMetadata.title;
        CharSequence itemSubtitle = item.mediaMetadata.artist;
        title.setText(itemTitle == null ? getString(R.string.untitled) : itemTitle);
        subtitle.setText(itemSubtitle == null ? "" : itemSubtitle);
        if (controller.getPlaybackState() == Player.STATE_BUFFERING) {
            state.setText(R.string.player_buffering);
        } else if (controller.getPlaybackState() == Player.STATE_ENDED) {
            state.setText(R.string.player_ended);
        } else if (controller.isPlaying()) {
            state.setText(R.string.player_playing);
        } else {
            state.setText(R.string.player_paused);
        }
        playPause.setText(controller.isPlaying() ? R.string.pause : R.string.play);
        long duration = controller.getDuration();
        if (duration != C.TIME_UNSET && duration > 0) {
            progress.setText(getString(R.string.playback_progress,
                    formatTime(controller.getCurrentPosition()), formatTime(duration)));
            updatePlayerSeek(controller.getCurrentPosition(), duration);
        } else {
            progress.setText("");
            updatePlayerSeek(0, 0);
        }
    }

    private void playerSeekToFraction(float fraction) {
        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            return;
        }
        long duration = controller.getDuration();
        if (duration == C.TIME_UNSET || duration <= 0) {
            return;
        }
        fraction = Math.max(0f, Math.min(1f, fraction));
        controller.seekTo((long) (duration * fraction));
    }

    private void updatePlayerSeek(long positionMs, long durationMs) {
        boolean available = durationMs > 0;
        playerSeekBar.setEnabled(available);
        playerSeekBar.setAlpha(available ? 1f : 0.4f);
        if (playerSeeking) {
            return;
        }
        if (!available) {
            playerSeekBar.setProgress(0);
            return;
        }
        int value = (int) Math.max(0, Math.min(1000,
                Math.round(positionMs * 1000f / durationMs)));
        playerSeekBar.setProgress(value);
    }

    private String formatTime(long milliseconds) {
        long seconds = Math.max(0, milliseconds / 1000);
        long minutes = seconds / 60;
        long hours = minutes / 60;
        minutes %= 60;
        seconds %= 60;
        return hours > 0
                ? String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(java.util.Locale.US, "%d:%02d", minutes, seconds);
    }

    private void updateVideoScale() {
        MediaController controller = client == null ? null : client.get();
        if (controller == null || videoFrame == null || videoTexture == null) {
            return;
        }
        int width = videoFrame.getWidth();
        int height = videoFrame.getHeight();
        VideoSize videoSize = controller.getVideoSize();
        if (width == 0 || height == 0 || videoSize.width == 0 || videoSize.height == 0) {
            videoTexture.setScaleX(1f);
            videoTexture.setScaleY(1f);
            return;
        }
        float frameRatio = width / (float) height;
        float videoRatio = videoSize.width / (float) videoSize.height;
        if (videoRatio > frameRatio) {
            videoTexture.setScaleX(videoRatio / frameRatio);
            videoTexture.setScaleY(1f);
        } else {
            videoTexture.setScaleX(1f);
            videoTexture.setScaleY(frameRatio / videoRatio);
        }
    }

    private void syncYouTube() {
        if (youtubeWeb == null) {
            return;
        }
        int generation = CarSessionState.youtubeRequestGeneration;
        if (generation == youtubeGeneration) {
            return;
        }
        youtubeGeneration = generation;
        String videoId = CarSessionState.youtubeActive ? CarSessionState.youtubeVideoId : "";
        if (videoId.isEmpty()) {
            loadedYoutubeId = "";
            youtubeReady = false;
            youtubeWeb.loadUrl("about:blank");
            return;
        }
        if (videoId.equals(loadedYoutubeId)
                && !CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
            return;
        }
        loadedYoutubeId = videoId;
        youtubeReady = false;
        CarSessionState.youtubeState = -1;
        CarSessionState.youtubePositionMs = 0;
        CarSessionState.youtubeDurationMs = 0;
        CarSessionState.youtubeError = "";
        MediaController controller = client == null ? null : client.get();
        if (controller != null) {
            controller.pause();
        }
        if (!hasValidatedInternet()) {
            CarSessionState.youtubeError = CarSessionState.YOUTUBE_NO_INTERNET;
            renderYouTube();
            return;
        }
        youtubeWeb.loadDataWithBaseURL("https://www.youtube-nocookie.com",
                youtubeHtml(videoId, CarSessionState.youtubeListId),
                "text/html", "UTF-8", null);
    }

    private boolean hasValidatedInternet() {
        android.net.ConnectivityManager manager = getSystemService(
                android.net.ConnectivityManager.class);
        android.net.Network network = manager.getActiveNetwork();
        if (network == null) {
            return false;
        }
        android.net.NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
        return capabilities != null
                && capabilities.hasCapability(
                android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && capabilities.hasCapability(
                android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    private void syncYouTubeCommand() {
        int generation = CarSessionState.youtubeCommandGeneration;
        if (generation == youtubeCommandGeneration) {
            return;
        }
        youtubeCommandGeneration = generation;
        youtubeCommand(CarSessionState.youtubeCommand);
    }

    private void renderYouTube() {
        if (!CarSessionState.youtubeActive || youtubeTitle == null) {
            return;
        }
        youtubeTitle.setText(CarSessionState.youtubeTitle);
        if (CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
            youtubeStateText.setText(R.string.youtube_no_internet);
            youtubeStateText.setTextColor(getColor(R.color.deck_danger));
            youtubeProgress.setText("");
            updateYouTubeSeek(0, 0);
            youtubePlayPause.setText(R.string.youtube_retry);
            return;
        }
        youtubeStateText.setTextColor(getColor(R.color.deck_accent));
        if (!CarSessionState.youtubeError.isEmpty()) {
            youtubeStateText.setTextColor(getColor(R.color.deck_danger));
            youtubeStateText.setText(getString(R.string.youtube_error,
                    CarSessionState.youtubeError));
            youtubeProgress.setText("");
            updateYouTubeSeek(0, 0);
            youtubePlayPause.setText(R.string.play);
            return;
        }
        int youtubeState = CarSessionState.youtubeState;
        if (youtubeState == 3) {
            youtubeStateText.setText(R.string.youtube_buffering);
        } else if (youtubeState == 0) {
            youtubeStateText.setText(R.string.player_ended);
        } else if (youtubeState == 1) {
            youtubeStateText.setText(R.string.player_playing);
        } else if (youtubeState == 2 || youtubeState == 5) {
            youtubeStateText.setText(R.string.player_paused);
        } else {
            youtubeStateText.setText(R.string.youtube_loading);
        }
        if (CarSessionState.youtubeDurationMs > 0) {
            youtubeProgress.setText(getString(R.string.playback_progress,
                    formatTime(CarSessionState.youtubePositionMs),
                    formatTime(CarSessionState.youtubeDurationMs)));
            updateYouTubeSeek(CarSessionState.youtubePositionMs,
                    CarSessionState.youtubeDurationMs);
        } else {
            youtubeProgress.setText("");
            updateYouTubeSeek(0, 0);
        }
        youtubePlayPause.setText(youtubeState == 1 ? R.string.pause : R.string.play);
    }

    private void youtubeSeekToFraction(float fraction) {
        if (CarSessionState.youtubeDurationMs <= 0) {
            return;
        }
        fraction = Math.max(0f, Math.min(1f, fraction));
        long targetMs = (long) (CarSessionState.youtubeDurationMs * fraction);
        youtubeCommand("if (window.player) player.seekTo(" + (targetMs / 1000f) + ", true);");
        CarSessionState.youtubePositionMs = targetMs;
    }

    private void updateYouTubeSeek(long positionMs, long durationMs) {
        boolean available = durationMs > 0;
        youtubeSeekBar.setEnabled(available);
        youtubeSeekBar.setAlpha(available ? 1f : 0.4f);
        if (youtubeSeeking) {
            return;
        }
        if (!available) {
            youtubeSeekBar.setProgress(0);
            return;
        }
        int value = (int) Math.max(0, Math.min(1000,
                Math.round(positionMs * 1000f / durationMs)));
        youtubeSeekBar.setProgress(value);
    }

    private void toggleYouTube() {
        if (CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
            CarSessionState.youtubeRequestGeneration++;
            return;
        }
        if (CarSessionState.youtubeState == 1) {
            youtubeCommand("if (window.player) player.pauseVideo();");
        } else {
            youtubeCommand("if (window.player) player.playVideo();");
        }
    }

    private void youtubeSeek(int seconds) {
        youtubeCommand("if (window.player) { var t = player.getCurrentTime() + " + seconds
                + "; player.seekTo(t, true); }");
    }

    private void stopYouTube() {
        youtubeCommand("if (window.player) player.stopVideo();");
        leaveYouTube();
        CarSessionState.showPlayer = false;
        updateScreen();
    }

    private void leaveYouTube() {
        if (CarSessionState.youtubeActive) {
            youtubeCommand("if (window.player) player.pauseVideo();");
            CarSessionState.youtubeActive = false;
            CarSessionState.youtubeRequestGeneration++;
        }
    }

    private void youtubeCommand(String script) {
        if (youtubeReady && youtubeWeb != null) {
            youtubeWeb.evaluateJavascript(script, null);
        }
    }

    private String youtubeHtml(String videoId, String listId) {
        String playlist = listId != null && listId.matches("[A-Za-z0-9_-]{10,100}")
                ? ",listType:'playlist',list:'" + listId + "'" : "";
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,"
                + "initial-scale=1,maximum-scale=1,user-scalable=no'>"
                + "<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;"
                + "overflow:hidden}#player,#player iframe{width:100%;height:100%;border:0}</style>"
                + "</head><body><div id='player'></div><script>"
                + "var player; function onYouTubeIframeAPIReady(){player=new YT.Player('player',{"
                + "width:'100%',height:'100%',videoId:'" + videoId + "',playerVars:{autoplay:1,"
                + "playsinline:1,controls:0,fs:0,rel:0,modestbranding:1" + playlist + "},events:{"
                + "onReady:function(e){DriveDeckYouTube.ready(e.target.getVideoData().title,"
                + "e.target.getDuration());e.target.playVideo();},"
                + "onStateChange:function(e){DriveDeckYouTube.state(e.data);"
                + "DriveDeckYouTube.ready(e.target.getVideoData().title,e.target.getDuration());},"
                + "onError:function(e){DriveDeckYouTube.error(e.data);}}});}"
                + "setInterval(function(){if(player&&player.getCurrentTime){"
                + "DriveDeckYouTube.tick(player.getCurrentTime(),player.getDuration());}},500);"
                + "</script><script src='https://www.youtube.com/iframe_api'></script></body></html>";
    }

    private final class YouTubeBridge {
        @JavascriptInterface
        public void ready(String videoTitle, long duration) {
            android.util.Log.d("DriveDeckYouTube", "ready: " + videoTitle + " / " + duration);
            String videoId = CarSessionState.youtubeVideoId;
            handler.post(() -> {
                youtubeReady = true;
                if (videoTitle != null && !videoTitle.isEmpty()) {
                    CarSessionState.youtubeTitle = videoTitle;
                    if (!videoId.isEmpty()) {
                        new YouTubeHistory(DriveCarActivity.this).record(videoId, videoTitle);
                    }
                }
                CarSessionState.youtubeDurationMs = duration > 0 ? duration * 1000 : 0;
            });
        }

        @JavascriptInterface
        public void state(int state) {
            android.util.Log.d("DriveDeckYouTube", "state: " + state);
            handler.post(() -> CarSessionState.youtubeState = state);
        }

        @JavascriptInterface
        public void tick(long positionSeconds, long durationSeconds) {
            handler.post(() -> {
                CarSessionState.youtubePositionMs = Math.max(0, positionSeconds * 1000);
                if (durationSeconds > 0) {
                    CarSessionState.youtubeDurationMs = durationSeconds * 1000;
                }
            });
        }

        @JavascriptInterface
        public void error(int code) {
            android.util.Log.e("DriveDeckYouTube", "player error: " + code);
            handler.post(() -> CarSessionState.youtubeError = Integer.toString(code));
        }
    }

    private int dp(int value) {
        return UiKit.dp(this, value);
    }
}
