package org.adham.drivdeck;

import android.annotation.SuppressLint;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.session.MediaController;

import com.google.android.apps.auto.sdk.CarActivity;

public final class DriveCarActivity extends CarActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int localeGeneration;
    private int themeGeneration;
    private boolean darkMode;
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
    private boolean carQueueLoop;
    private MediaHistory mediaHistory;
    private long lastHistorySave;
    private java.util.List<DeckItem> carQueueItems;
    private String pendingResumeId;
    private float pendingResumeFraction;
    private View resumePrompt;
    private TextView resumePromptMessage;
    private String pendingAskId;
    private float pendingAskFraction;
    private Button playerTracksButton;
    private View trackPicker;
    private View countdownPrompt;
    private TextView countdownMessage;
    private Runnable countdownTick;
    private int countdownLeft;
    private static final int COUNTDOWN_SECONDS = 5;

    private FrameLayout appRoot;
    private LinearLayout playerRoot;
    private FrameLayout playerVideoPane;
    private FrameLayout playerSplitPane;
    private View playerChrome;
    private Button playerQuickBack;
    private Button playerQuickExpand;
    private Button playerFitButton;
    private boolean playerChromeVisible = true;
    private boolean playerSplit;
    private boolean playerFill;
    private final Runnable hidePlayerChrome = () -> setPlayerChromeVisible(false);

    private FrameLayout youtubeVideoPane;
    private FrameLayout youtubeSplitPane;
    private View youtubeChrome;
    private Button youtubeQuickBack;
    private Button youtubeQuickExpand;
    private Button youtubeFullButton;
    private boolean youtubeChromeVisible = true;
    private boolean youtubeFullscreen;
    private boolean youtubeSplit;
    private final Runnable hideYoutubeChrome = () -> setYoutubeChromeVisible(false);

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
                setPlayerChromeVisible(true);
                recordCarQueueItem(mediaItem.mediaId);
                hideTrackPicker();
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    String advancedTo = mediaItem.mediaId;
                    handler.post(() -> onEpisodeAutoAdvanced(advancedTo));
                }
            }
            updateScreen();
        }

        @Override
        public void onPlaybackStateChanged(int playbackState) {
            if (playbackState == Player.STATE_ENDED) {
                MediaController controller = client == null ? null : client.get();
                if (controller != null && controller.getCurrentMediaItem() != null
                        && mediaHistory != null) {
                    mediaHistory.updateFraction(
                            controller.getCurrentMediaItem().mediaId, 1f);
                }
            }
        }

        @Override
        public void onPlayerError(androidx.media3.common.PlaybackException error) {
            handler.post(DriveCarActivity.this::tryQualityFallback);
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            if (isPlaying) {
                if (playerChromeVisible) {
                    handler.removeCallbacks(hidePlayerChrome);
                    handler.postDelayed(hidePlayerChrome, 4500);
                }
            } else {
                handler.removeCallbacks(hidePlayerChrome);
                if (!playerChromeVisible) {
                    setPlayerChromeVisible(true);
                }
            }
        }
    };

    /**
     * Opt-in quality fallback: when a stream fails, try the other quality versions of the
     * same channel one at a time. Each replacement removes the tried URI from the remaining
     * list, so retries are bounded and every stream goes through the single player.
     */
    private void tryQualityFallback() {
        if (!LibraryPrefs.isFallbackEnabled(this)) {
            return;
        }
        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            return;
        }
        MediaItem current = controller.getCurrentMediaItem();
        if (current == null || current.mediaMetadata == null
                || current.mediaMetadata.extras == null) {
            return;
        }
        java.util.ArrayList<String> alternates = current.mediaMetadata.extras
                .getStringArrayList(DeckItem.EXTRA_ALTERNATES);
        if (alternates == null || alternates.isEmpty()) {
            return;
        }
        String next = alternates.get(0);
        if (next == null || next.isEmpty()) {
            return;
        }
        java.util.ArrayList<String> remaining = new java.util.ArrayList<>();
        for (int i = 1; i < alternates.size(); i++) {
            String value = alternates.get(i);
            if (value != null && !value.isEmpty() && !remaining.contains(value)) {
                remaining.add(value);
            }
        }
        Bundle extras = new Bundle();
        if (!remaining.isEmpty()) {
            extras.putStringArrayList(DeckItem.EXTRA_ALTERNATES, remaining);
        }
        androidx.media3.common.MediaMetadata metadata =
                new androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(current.mediaMetadata.title)
                        .setArtist(current.mediaMetadata.artist)
                        .setIsPlayable(true)
                        .setExtras(extras)
                        .build();
        MediaItem replacement = current.buildUpon()
                .setUri(next)
                .setMediaMetadata(metadata)
                .build();
        int index = controller.getCurrentMediaItemIndex();
        if (index < 0) {
            return;
        }
        CarSessionState.lastCarMessage = getString(R.string.quality_fallback_switched);
        controller.replaceMediaItem(index, replacement);
        controller.prepare();
        controller.play();
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            boolean dark = Theme.isDark(DriveCarActivity.this);
            if (localeGeneration != LocaleHelper.getGeneration()
                    || themeGeneration != Theme.getGeneration()
                    || dark != darkMode) {
                localeGeneration = LocaleHelper.getGeneration();
                themeGeneration = Theme.getGeneration();
                darkMode = dark;
                rebuildForLocale();
            }
            syncYouTube();
            syncYouTubeCommand();
            long now = System.currentTimeMillis();
            if (now - lastHistorySave >= 5_000L) {
                lastHistorySave = now;
                persistHistoryFraction();
            }
            applyPendingResume();
            updateResumePromptMessage();
            if (browser != null) {
                browser.refreshLocalFolderIfChanged();
                browser.updateNowPlaying(nowPlayingSnapshot());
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
        themeGeneration = Theme.getGeneration();
        darkMode = Theme.isDark(newBase);
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        CarDiagnostics.log(this, "DriveCarActivity.onCreate begin");
        try {
            super.onCreate(savedInstanceState);
            mediaHistory = new MediaHistory(this);
            applyCarUiScale();
            buildUi();

            client = new PlaybackClient(this);
            PlaybackService.setSkipHandler(this,
                    direction -> handler.post(() -> skipCar(direction)));
            client.connect(controller -> {
                controller.addListener(playerListener);
                attachVideo();
                renderPlayer();
            });
            CarDiagnostics.log(this, "DriveCarActivity.onCreate ready");
        } catch (Throwable error) {
            CarDiagnostics.log(this, "DriveCarActivity.onCreate failed: "
                    + android.util.Log.getStackTraceString(error));
            throw error;
        }
    }

    private void applyCarUiScale() {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int shortSide = Math.min(metrics.widthPixels, metrics.heightPixels);
        float scale = Math.min(3f, Math.max(1f, shortSide / 360f));
        CarDiagnostics.log(this, "car display " + metrics.widthPixels + "x"
                + metrics.heightPixels + " dpi " + metrics.densityDpi + " density "
                + metrics.density + " uiScale " + scale);
        UiKit.markCarContext(this);
        UiKit.setUiScale(this, scale);
        CarDisplayPrefs.noteViewport(this, metrics.widthPixels, metrics.heightPixels,
                metrics.densityDpi, metrics.density, scale);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        appRoot = root;
        root.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> CarDisplayPrefs.noteRenderingArea(
                DriveCarActivity.this, right - left, bottom - top));
        root.setBackgroundColor(Theme.color(this, R.color.deck_background));
        browser = new CarMediaBrowser(this, new CarMediaBrowser.Callback() {
            @Override
            public void playQueue(java.util.List<DeckItem> items, int startIndex, boolean loop) {
                playCarQueue(items, startIndex, loop);
            }

            @Override
            public void skipNext() {
                skipCar(1);
            }

            @Override
            public void skipPrevious() {
                skipCar(-1);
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

            @Override
            public void openPlayerScreen() {
                DriveCarActivity.this.openPlayerScreen();
            }

            @Override
            public void togglePlayback() {
                DriveCarActivity.this.togglePlayback();
            }
        });
        home = browser.createView();
        String opening = CarDisplayPrefs.openingDestination(this);
        if (!CarDisplayPrefs.HOME.equals(opening)) {
            browser.openDestination(opening);
        }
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
        playerChromeVisible = true;
        youtubeChromeVisible = true;
        youtubeFullscreen = false;
        playerSplit = false;
        youtubeSplit = false;
        playerFill = PlaybackPrefs.rememberFill(this) && PlaybackPrefs.fillValue(this);
        playerChrome = null;
        youtubeChrome = null;
        playerVideoPane = null;
        playerSplitPane = null;
        youtubeVideoPane = null;
        youtubeSplitPane = null;

        Locale locale = new Locale(LocaleHelper.getLanguage(this));
        Configuration configuration = new Configuration(getResources().getConfiguration());
        configuration.setLocale(locale);
        configuration.setLayoutDirection(locale);
        getResources().updateConfiguration(configuration, getResources().getDisplayMetrics());
        darkMode = Theme.isDark(this);
        buildUi();
        attachVideo();
        renderPlayer();
        renderYouTube();
    }

    @Override
    public void onStart() {
        super.onStart();
        CarDiagnostics.log(this, "DriveCarActivity.onStart");
        if (localeGeneration != LocaleHelper.getGeneration()
                || themeGeneration != Theme.getGeneration()) {
            localeGeneration = LocaleHelper.getGeneration();
            themeGeneration = Theme.getGeneration();
            rebuildForLocale();
        }
        CarSessionState.carVisible = true;
        attachVideo();
        handler.removeCallbacks(refresh);
        handler.post(refresh);
        if (browser != null) {
            browser.onStart();
        }
        setPlayerChromeVisible(true);
        setYoutubeChromeVisible(true);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (browser != null) {
            browser.onResume();
        }
    }

    @Override
    public void onStop() {
        CarDiagnostics.log(this, "DriveCarActivity.onStop");
        CarSessionState.carVisible = false;
        handler.removeCallbacks(refresh);
        handler.removeCallbacks(hidePlayerChrome);
        handler.removeCallbacks(hideYoutubeChrome);
        if (browser != null) {
            browser.onStop();
        }
        detachVideo();
        super.onStop();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        PlaybackService.clearSkipHandler(this);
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
        boolean playerVisible = playerScreen != null
                && playerScreen.getVisibility() == View.VISIBLE;
        boolean youtubeVisible = youtubeScreen != null
                && youtubeScreen.getVisibility() == View.VISIBLE;
        if (youtubeVisible && youtubeFullscreen) {
            setYoutubeFullscreen(false);
            return;
        }
        if (playerVisible && playerSplit) {
            setPlayerSplit(false);
            return;
        }
        if (youtubeVisible && youtubeSplit) {
            setYoutubeSplit(false);
            return;
        }
        if (browser != null && browser.handleBack()) {
            return;
        }
        if (youtubeVisible || playerVisible) {
            showHome();
        } else {
            super.onBackPressed();
        }
    }

    private void playCarQueue(java.util.List<DeckItem> items, int startIndex, boolean loop) {
        MediaController controller = client.get();
        if (controller == null || items.isEmpty()) {
            return;
        }
        carQueueLoop = loop;
        carQueueItems = new java.util.ArrayList<>(items);
        cancelResumePrompt();
        cancelCountdown();
        hideTrackPicker();
        pendingResumeId = null;
        if (youtubeSplit) {
            setYoutubeSplit(false);
        }
        leaveYouTube();
        java.util.List<MediaItem> mediaItems = new java.util.ArrayList<>(items.size());
        for (DeckItem item : items) {
            mediaItems.add(item.toMediaItem());
        }
        int index = Math.max(0, Math.min(startIndex, mediaItems.size() - 1));
        // The picture goes on the screen before the sound starts. A surface handed over after
        // play() has the voice running ahead of the frame the viewer finally gets.
        CarSessionState.showPlayer = true;
        CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
        updateScreen();
        controller.setMediaItems(mediaItems, index, 0);
        controller.prepare();
        controller.play();
        mediaHistory.record(items.get(index), 0f);
        if (!loop && items.get(index).kind != DeckItem.Kind.IPTV) {
            float saved = mediaHistory.fractionFor(items.get(index).id);
            applyResumeChoice(items.get(index), saved);
        }
        setPlayerChromeVisible(true);
    }

    private void persistHistoryFraction() {
        if (mediaHistory == null) {
            return;
        }
        MediaController controller = client == null ? null : client.get();
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        long duration = controller.getDuration();
        if (duration == C.TIME_UNSET || duration <= 0) {
            return;
        }
        float fraction = Math.min(1f, controller.getCurrentPosition() / (float) duration);
        mediaHistory.updateFraction(controller.getCurrentMediaItem().mediaId, fraction);
    }

    /**
     * The queue rolled onto the next episode by itself. The default keeps playing it exactly
     * as before; turning auto-next off holds on the first frame, and the countdown gives the
     * viewer a few seconds to step in before it starts.
     */
    private void onEpisodeAutoAdvanced(String mediaId) {
        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            return;
        }
        MediaItem current = controller.getCurrentMediaItem();
        if (current == null || !mediaId.equals(current.mediaId)) {
            return;
        }
        if (!PlaybackPrefs.autoNext(this)) {
            controller.pause();
            controller.seekTo(0L);
            return;
        }
        if (!PlaybackPrefs.nextCountdown(this)) {
            return;
        }
        controller.pause();
        controller.seekTo(0L);
        beginCountdown(current);
    }

    private void beginCountdown(MediaItem item) {
        cancelCountdown();
        if (appRoot == null) {
            return;
        }
        String nextTitle = item.mediaMetadata != null && item.mediaMetadata.title != null
                ? item.mediaMetadata.title.toString() : "";
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setClickable(true);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.shape(CarHomeBlocks.glassSurface(this), dp(16), dp(1),
                UiKit.withAlpha(0xFFFFFF, 26)));
        int inset = dp(16);
        card.setPadding(inset, inset, inset, inset);

        TextView heading = UiKit.text(this, getString(R.string.playback_next_title), 15,
                Theme.color(this, R.color.deck_accent), true);
        card.addView(heading, UiKit.fullWidth(this));

        TextView name = UiKit.text(this, nextTitle, 16, Theme.color(this, R.color.deck_text), true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(0, dp(6), 0, 0);
        card.addView(name, UiKit.fullWidth(this));

        countdownMessage = UiKit.text(this, "", 13, Theme.color(this, R.color.deck_muted), false);
        countdownMessage.setPadding(0, dp(6), 0, dp(12));
        card.addView(countdownMessage, UiKit.fullWidth(this));

        LinearLayout buttons = UiKit.row(this);
        Button now = UiKit.button(this, getString(R.string.playback_play_now),
                UiKit.ButtonStyle.PRIMARY);
        now.setOnClickListener(v -> {
            cancelCountdown();
            MediaController controller = client == null ? null : client.get();
            if (controller != null) {
                controller.play();
            }
            renderPlayer();
        });
        Button cancel = UiKit.button(this, getString(R.string.playback_cancel),
                UiKit.ButtonStyle.SECONDARY);
        cancel.setOnClickListener(v -> {
            cancelCountdown();
            renderPlayer();
        });
        buttons.addView(now, UiKit.weighted(this));
        LinearLayout.LayoutParams cancelParams = UiKit.weighted(this);
        cancelParams.setMarginStart(dp(8));
        buttons.addView(cancel, cancelParams);
        card.addView(buttons, UiKit.fullWidth(this));

        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        cardParams.setMargins(dp(60), 0, dp(60), 0);
        scrim.addView(card, cardParams);
        appRoot.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.bringToFront();
        countdownPrompt = scrim;

        countdownLeft = COUNTDOWN_SECONDS;
        countdownTick = new Runnable() {
            @Override
            public void run() {
                if (countdownMessage == null) {
                    return;
                }
                if (countdownLeft <= 0) {
                    cancelCountdown();
                    MediaController controller = client == null ? null : client.get();
                    if (controller != null) {
                        controller.play();
                    }
                    renderPlayer();
                    return;
                }
                countdownMessage.setText(getString(R.string.playback_next_in, countdownLeft));
                countdownLeft--;
                handler.postDelayed(this, 1000L);
            }
        };
        handler.post(countdownTick);
    }

    private void cancelCountdown() {
        if (countdownTick != null) {
            handler.removeCallbacks(countdownTick);
            countdownTick = null;
        }
        countdownLeft = 0;
        countdownMessage = null;
        if (countdownPrompt != null && appRoot != null) {
            appRoot.removeView(countdownPrompt);
        }
        countdownPrompt = null;
    }

    /** Whether the current stream really offers a choice of audio or subtitle tracks. */
    private static boolean hasTrackChoices(Tracks tracks) {
        int choices = 0;
        for (Tracks.Group group : tracks.getGroups()) {
            if (!group.isSupported()) {
                continue;
            }
            if (group.getType() == C.TRACK_TYPE_AUDIO || group.getType() == C.TRACK_TYPE_TEXT) {
                choices++;
            }
        }
        return choices >= 2;
    }

    /**
     * Lists the audio and subtitle tracks the current stream offers and remembers the pick for
     * this title, keyed by language (or position when the stream names none) so it comes back
     * the next time the title plays.
     */
    private void showTrackPicker() {
        hideTrackPicker();
        MediaController controller = client == null ? null : client.get();
        if (controller == null || appRoot == null) {
            return;
        }
        MediaItem current = controller.getCurrentMediaItem();
        if (current == null) {
            return;
        }
        Tracks tracks = controller.getCurrentTracks();
        String mediaId = current.mediaId == null ? "" : current.mediaId;
        String audioKey = PlaybackPrefs.rememberedTrack(this, mediaId, true);
        String textKey = PlaybackPrefs.rememberedTrack(this, mediaId, false);

        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> hideTrackPicker());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setBackground(UiKit.shape(CarHomeBlocks.glassSurface(this), dp(16), dp(1),
                UiKit.withAlpha(0xFFFFFF, 26)));
        int inset = dp(16);
        card.setPadding(inset, inset, inset, inset);
        card.addView(UiKit.text(this, getString(R.string.car_tracks_title), 16,
                Theme.color(this, R.color.deck_text), true), UiKit.fullWidth(this));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int audioIndex = 0;
        int textIndex = 0;
        boolean audioHeader = false;
        boolean textHeader = false;
        for (Tracks.Group group : tracks.getGroups()) {
            if (!group.isSupported()) {
                continue;
            }
            int type = group.getType();
            Format format = group.getTrackFormat(0);
            if (type == C.TRACK_TYPE_AUDIO) {
                String key = TrackMemory.keyFor(format.language, audioIndex);
                audioIndex++;
                if (!audioHeader) {
                    audioHeader = true;
                    body.addView(trackSection(getString(R.string.car_tracks_audio)));
                }
                boolean on = audioKey.isEmpty() ? group.isSelected() : key.equals(audioKey);
                String label = trackLabel(format, audioIndex);
                final String pickKey = key;
                final TrackGroup pickGroup = group.getMediaTrackGroup();
                body.addView(trackRow(label, on, () -> chooseTrack(true, pickKey, pickGroup)));
            } else if (type == C.TRACK_TYPE_TEXT) {
                String key = TrackMemory.keyFor(format.language, textIndex);
                textIndex++;
                if (!textHeader) {
                    textHeader = true;
                    body.addView(trackSection(getString(R.string.car_tracks_text)));
                    body.addView(trackRow(getString(R.string.car_tracks_off),
                            TrackMemory.OFF.equals(textKey),
                            () -> chooseTrack(false, TrackMemory.OFF, null)));
                }
                boolean on = !textKey.isEmpty() && !TrackMemory.OFF.equals(textKey)
                        ? textKey.equals(key) : (textKey.isEmpty() && group.isSelected());
                String label = trackLabel(format, textIndex);
                final String pickKey = key;
                final TrackGroup pickGroup = group.getMediaTrackGroup();
                body.addView(trackRow(label, on, () -> chooseTrack(false, pickKey, pickGroup)));
            }
        }
        if (body.getChildCount() == 0) {
            body.addView(UiKit.muted(this, getString(R.string.car_tracks_none)));
        }
        ScrollView list = new ScrollView(this);
        list.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams listParams = UiKit.fullWidth(this);
        listParams.topMargin = dp(8);
        card.addView(list, listParams);

        Button close = UiKit.button(this, getString(R.string.car_tracks_close),
                UiKit.ButtonStyle.SECONDARY);
        close.setOnClickListener(v -> hideTrackPicker());
        LinearLayout.LayoutParams closeParams = UiKit.fullWidth(this);
        closeParams.topMargin = dp(10);
        card.addView(close, closeParams);

        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        cardParams.setMargins(dp(120), dp(24), dp(120), dp(24));
        scrim.addView(card, cardParams);
        appRoot.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.bringToFront();
        trackPicker = scrim;
    }

    private TextView trackSection(String label) {
        TextView view = UiKit.text(this, label, 12, Theme.color(this, R.color.deck_accent), true);
        view.setPadding(0, dp(10), 0, dp(4));
        return view;
    }

    private TextView trackRow(String label, boolean on, Runnable pick) {
        int accent = Theme.color(this, R.color.deck_accent);
        TextView row = UiKit.text(this, label, 14,
                on ? accent : Theme.color(this, R.color.deck_text), on);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setMinHeight(dp(44));
        row.setPadding(dp(12), dp(6), dp(12), dp(6));
        row.setBackground(UiKit.ripple(UiKit.withAlpha(accent, on ? 46 : 0),
                Theme.color(this, R.color.deck_surface_elevated), dp(12),
                Theme.color(this, R.color.deck_border), dp(1)));
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.bottomMargin = dp(6);
        row.setLayoutParams(params);
        row.setOnClickListener(v -> pick.run());
        return row;
    }

    private String trackLabel(Format format, int number) {
        if (format.label != null && !format.label.trim().isEmpty()) {
            return format.label.trim();
        }
        if (format.language != null && !format.language.trim().isEmpty()) {
            return format.language.trim().toUpperCase(Locale.US);
        }
        return getString(R.string.car_track_n, number);
    }

    /** Saves the pick for this title first, then moves the live player onto it. */
    private void chooseTrack(boolean audio, String key, TrackGroup group) {
        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            hideTrackPicker();
            return;
        }
        MediaItem current = controller.getCurrentMediaItem();
        if (current != null && current.mediaId != null) {
            PlaybackPrefs.rememberTrack(this, current.mediaId, audio, key);
        }
        TrackSelectionParameters.Builder build = controller.getTrackSelectionParameters()
                .buildUpon();
        if (audio) {
            build.clearOverridesOfType(C.TRACK_TYPE_AUDIO);
            if (group != null) {
                build.addOverride(new TrackSelectionOverride(group, 0));
            }
        } else {
            build.clearOverridesOfType(C.TRACK_TYPE_TEXT);
            build.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, TrackMemory.OFF.equals(key));
            if (group != null) {
                build.addOverride(new TrackSelectionOverride(group, 0));
            }
        }
        controller.setTrackSelectionParameters(build.build());
        hideTrackPicker();
        renderPlayer();
    }

    private void hideTrackPicker() {
        if (trackPicker != null && appRoot != null) {
            appRoot.removeView(trackPicker);
        }
        trackPicker = null;
    }

    /** Honours the viewer's resume choice; the default stays the quiet auto-resume. */
    private void applyResumeChoice(DeckItem item, float saved) {
        int decision = PlaybackPolicy.resumeDecision(PlaybackPrefs.resumeMode(this), saved);
        if (decision == PlaybackPolicy.RESUME_YES) {
            pendingResumeId = item.id;
            pendingResumeFraction = saved;
        } else if (decision == PlaybackPolicy.RESUME_ASK) {
            askResume(item, saved);
        }
    }

    /**
     * Always ask before resuming: playback holds on the first frame, paused, until the viewer
     * picks up where they stopped or starts over. A system dialog is not an option on this
     * screen, so the question is drawn over the player like the browser's own sheets.
     */
    private void askResume(DeckItem item, float fraction) {
        cancelResumePrompt();
        MediaController controller = client == null ? null : client.get();
        if (controller == null || appRoot == null) {
            return;
        }
        pendingAskId = item.id;
        pendingAskFraction = fraction;
        controller.pause();

        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setClickable(true);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.shape(CarHomeBlocks.glassSurface(this), dp(16), dp(1),
                UiKit.withAlpha(0xFFFFFF, 26)));
        int inset = dp(16);
        card.setPadding(inset, inset, inset, inset);

        TextView heading = UiKit.text(this, getString(R.string.playback_resume_title), 16,
                Theme.color(this, R.color.deck_text), true);
        heading.setMaxLines(2);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(heading, UiKit.fullWidth(this));

        TextView name = UiKit.text(this, item.title == null ? "" : item.title, 13,
                Theme.color(this, R.color.deck_muted), false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(0, dp(6), 0, 0);
        card.addView(name, UiKit.fullWidth(this));

        resumePromptMessage = UiKit.text(this, "", 12, Theme.color(this, R.color.deck_accent),
                false);
        resumePromptMessage.setPadding(0, dp(4), 0, dp(12));
        card.addView(resumePromptMessage, UiKit.fullWidth(this));
        updateResumePromptMessage();

        Button resume = UiKit.button(this, getString(R.string.playback_resume_yes),
                UiKit.ButtonStyle.PRIMARY);
        resume.setOnClickListener(v -> answerResume(true));
        card.addView(resume, UiKit.fullWidth(this));

        Button restart = UiKit.button(this, getString(R.string.playback_resume_restart),
                UiKit.ButtonStyle.SECONDARY);
        restart.setOnClickListener(v -> answerResume(false));
        LinearLayout.LayoutParams restartParams = UiKit.fullWidth(this);
        restartParams.topMargin = dp(8);
        card.addView(restart, restartParams);

        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        cardParams.setMargins(dp(60), 0, dp(60), 0);
        scrim.addView(card, cardParams);
        appRoot.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.bringToFront();
        resumePrompt = scrim;
    }

    private void updateResumePromptMessage() {
        if (resumePromptMessage == null || pendingAskId == null) {
            return;
        }
        MediaController controller = client == null ? null : client.get();
        MediaItem current = controller == null ? null : controller.getCurrentMediaItem();
        if (current == null || !pendingAskId.equals(current.mediaId)) {
            return;
        }
        long duration = controller.getDuration();
        if (duration == C.TIME_UNSET || duration <= 0) {
            return;
        }
        long at = Math.round(duration * pendingAskFraction);
        resumePromptMessage.setText(getString(R.string.playback_resume_at, formatTime(at)));
    }

    private void answerResume(boolean resume) {
        String id = pendingAskId;
        float fraction = pendingAskFraction;
        cancelResumePrompt();
        if (id == null) {
            return;
        }
        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            return;
        }
        if (resume) {
            pendingResumeId = id;
            pendingResumeFraction = fraction;
            applyPendingResume();
        }
        controller.play();
        renderPlayer();
    }

    private void cancelResumePrompt() {
        pendingAskId = null;
        pendingAskFraction = 0f;
        resumePromptMessage = null;
        if (resumePrompt != null && appRoot != null) {
            appRoot.removeView(resumePrompt);
        }
        resumePrompt = null;
    }

    private void applyPendingResume() {
        if (pendingResumeId == null) {
            return;
        }
        MediaController controller = client == null ? null : client.get();
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        if (item == null || !pendingResumeId.equals(item.mediaId)) {
            pendingResumeId = null;
            return;
        }
        long duration = controller.getDuration();
        if (duration == C.TIME_UNSET || duration <= 0) {
            return;
        }
        float fraction = pendingResumeFraction;
        pendingResumeId = null;
        controller.seekTo(Math.round(duration * fraction));
    }

    private void recordCarQueueItem(String mediaId) {
        if (mediaHistory == null || mediaId == null || carQueueItems == null) {
            return;
        }
        for (DeckItem item : carQueueItems) {
            if (mediaId.equals(item.id)) {
                mediaHistory.record(item, 0f);
                return;
            }
        }
    }

    private boolean canSkip(MediaController controller, int direction) {
        if (controller == null || CarSessionState.youtubeActive) {
            return false;
        }
        return CarQueue.skipTarget(controller.getCurrentMediaItemIndex(),
                controller.getMediaItemCount(), direction, carQueueLoop) >= 0;
    }

    private void skipCar(int direction) {
        MediaController controller = client == null ? null : client.get();
        if (controller == null || CarSessionState.youtubeActive) {
            return;
        }
        int target = CarQueue.skipTarget(controller.getCurrentMediaItemIndex(),
                controller.getMediaItemCount(), direction, carQueueLoop);
        if (target < 0) {
            return;
        }
        pendingResumeId = null;
        controller.seekTo(target, 0);
        controller.prepare();
        controller.play();
        setPlayerChromeVisible(true);
    }

    private void playCarYouTube(String videoId, String title) {
        MediaController controller = client.get();
        if (controller != null) {
            controller.pause();
        }
        if (playerSplit) {
            setPlayerSplit(false);
        }
        CarSessionState.playYouTube(videoId, title);
        new YouTubeHistory(this).record(videoId, title);
        CarSessionState.lastCarMessage = getString(R.string.youtube_car_opened);
        setYoutubeChromeVisible(true);
        updateScreen();
    }

    private void openPhoneSetup(Class<?> activityClass) {
        openOnPhone(new Intent(this, activityClass));
    }

    private void openPlayerScreen() {
        MediaController controller = client == null ? null : client.get();
        boolean hasMedia = CarSessionState.youtubeActive
                || (controller != null && controller.getCurrentMediaItem() != null);
        if (!hasMedia) {
            return;
        }
        CarSessionState.showPlayer = true;
        setPlayerChromeVisible(true);
        setYoutubeChromeVisible(true);
        updateScreen();
    }

    private CarMediaBrowser.NowPlaying nowPlayingSnapshot() {
        if (CarSessionState.youtubeActive) {
            long position = CarSessionState.youtubePositionMs;
            long duration = CarSessionState.youtubeDurationMs;
            float fraction = duration > 0
                    ? Math.min(1f, position / (float) duration) : 0f;
            String time = duration > 0
                    ? formatTime(position) + " / " + formatTime(duration) : "";
            boolean playing = CarSessionState.youtubeState == 1;
            String state = getString(playing
                    ? R.string.player_playing : R.string.player_paused);
            return new CarMediaBrowser.NowPlaying(true, playing,
                    CarSessionState.youtubeTitle, "", state, time, fraction);
        }
        MediaController controller = client == null ? null : client.get();
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return new CarMediaBrowser.NowPlaying(false, false, "", "", "", "", 0f);
        }
        MediaItem item = controller.getCurrentMediaItem();
        String title = item.mediaMetadata.title == null
                ? "" : item.mediaMetadata.title.toString();
        String subtitle = item.mediaMetadata.artist == null
                ? "" : item.mediaMetadata.artist.toString();
        boolean playing = controller.isPlaying();
        long position = controller.getCurrentPosition();
        long duration = controller.getDuration();
        float fraction = duration != C.TIME_UNSET && duration > 0
                ? Math.min(1f, position / (float) duration) : 0f;
        String time = duration != C.TIME_UNSET && duration > 0
                ? formatTime(position) + " / " + formatTime(duration) : "";
        String state;
        androidx.media3.common.PlaybackException error = controller.getPlayerError();
        if (error != null) {
            state = getString(R.string.player_error);
        } else if (controller.getPlaybackState() == Player.STATE_BUFFERING) {
            state = getString(R.string.player_buffering);
        } else if (controller.getPlaybackState() == Player.STATE_ENDED) {
            state = getString(R.string.player_ended);
        } else {
            state = getString(playing
                    ? R.string.player_playing : R.string.player_paused);
        }
        return new CarMediaBrowser.NowPlaying(true, playing, title, subtitle, state, time,
                fraction, canSkip(controller, 1), canSkip(controller, -1));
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
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.BLACK);

        playerRoot = new LinearLayout(this);
        playerRoot.setOrientation(LinearLayout.HORIZONTAL);
        screen.addView(playerRoot, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        playerVideoPane = new FrameLayout(this);
        playerVideoPane.setBackgroundColor(Color.BLACK);
        playerRoot.addView(playerVideoPane, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        playerSplitPane = new FrameLayout(this);
        playerSplitPane.setBackgroundColor(getColor(R.color.deck_background));
        playerSplitPane.setVisibility(View.GONE);
        playerRoot.addView(playerSplitPane, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 0f));

        videoFrame = new FrameLayout(this);
        videoFrame.setBackgroundColor(Color.BLACK);
        videoFrame.setClickable(true);
        videoTexture = new TextureView(this);
        videoTexture.setOpaque(true);
        videoFrame.addView(videoTexture, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        videoFrame.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                                               oldRight, oldBottom) -> updateVideoScale());
        videoFrame.setOnClickListener(v -> setPlayerChromeVisible(!playerChromeVisible));
        playerVideoPane.addView(videoFrame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        playerChrome = buildPlayerChrome(false);
        playerVideoPane.addView(playerChrome, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        playerQuickBack = quickChip("\u2039", getString(R.string.car_back),
                this::showHome);
        playerVideoPane.addView(playerQuickBack, quickTopParams());
        playerQuickExpand = quickChip("\u2699", getString(R.string.car_show_controls),
                () -> setPlayerChromeVisible(true));
        playerVideoPane.addView(playerQuickExpand, quickBottomParams());
        return screen;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private View createYouTubeScreen() {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.BLACK);

        LinearLayout youtubeRoot = new LinearLayout(this);
        youtubeRoot.setOrientation(LinearLayout.HORIZONTAL);
        screen.addView(youtubeRoot, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        youtubeVideoPane = new FrameLayout(this);
        youtubeVideoPane.setBackgroundColor(Color.BLACK);
        youtubeRoot.addView(youtubeVideoPane, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        youtubeSplitPane = new FrameLayout(this);
        youtubeSplitPane.setBackgroundColor(getColor(R.color.deck_background));
        youtubeSplitPane.setVisibility(View.GONE);
        youtubeRoot.addView(youtubeSplitPane, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 0f));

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
        webFrame.setBackgroundColor(Color.BLACK);
        webFrame.setClickable(true);
        webFrame.addView(youtubeWeb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        webFrame.setOnClickListener(v -> setYoutubeChromeVisible(!youtubeChromeVisible));
        youtubeVideoPane.addView(webFrame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        youtubeChrome = buildPlayerChrome(true);
        youtubeVideoPane.addView(youtubeChrome, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        youtubeQuickBack = quickChip("\u2039", getString(R.string.car_back),
                this::showHome);
        youtubeVideoPane.addView(youtubeQuickBack, quickTopParams());
        youtubeQuickExpand = quickChip("\u2699", getString(R.string.car_show_controls),
                () -> setYoutubeFullscreen(false));
        youtubeVideoPane.addView(youtubeQuickExpand, quickBottomParams());
        return screen;
    }

    private Button quickChip(String glyph, String description, Runnable action) {
        Button chip = UiKit.circleButton(this, glyph, 40, 18, 0x8C000000, 0xFFFFFFFF);
        chip.setContentDescription(description);
        chip.setOnClickListener(v -> action.run());
        chip.setVisibility(View.GONE);
        return chip;
    }

    private FrameLayout.LayoutParams quickTopParams() {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(40), dp(40),
                Gravity.TOP | Gravity.START);
        params.setMargins(dp(10), dp(10), 0, 0);
        return params;
    }

    private FrameLayout.LayoutParams quickBottomParams() {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(40), dp(40),
                Gravity.BOTTOM | Gravity.END);
        params.setMargins(0, 0, dp(12), dp(12));
        return params;
    }

    private View buildPlayerChrome(boolean youtube) {
        LinearLayout chrome = new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xE6000000, 0x99000000, 0x00000000}));
        top.setPadding(dp(4), dp(4), dp(10), dp(12));

        Button back = UiKit.button(this, "\u2039", UiKit.ButtonStyle.GHOST);
        UiKit.sp(back, 26);
        back.setContentDescription(getString(R.string.car_back));
        back.setOnClickListener(v -> showHome());
        top.addView(back, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout titleBlock = new LinearLayout(this);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        titleBlock.setGravity(Gravity.CENTER_VERTICAL);
        titleBlock.setPadding(dp(6), 0, dp(8), 0);
        TextView mainTitle = UiKit.text(this, "", 16, getColor(R.color.deck_text), true);
        mainTitle.setSingleLine(true);
        mainTitle.setEllipsize(TextUtils.TruncateAt.END);
        TextView subTitle = UiKit.text(this, "", 11, getColor(R.color.deck_muted), false);
        subTitle.setSingleLine(true);
        subTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleBlock.addView(mainTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        titleBlock.addView(subTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        top.addView(titleBlock, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chip = UiKit.text(this, "", 12, getColor(R.color.deck_accent), true);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        chip.setBackground(UiKit.shape(0xCC082F49, dp(10), 0, 0));
        top.addView(chip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        chrome.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        chrome.addView(new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xF2000000, 0x99000000, 0x00000000}));
        bottom.setPadding(dp(12), dp(10), dp(12), dp(6));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView stateView = UiKit.text(this, "", 12, getColor(R.color.deck_accent), true);
        stateView.setSingleLine(true);
        stateView.setEllipsize(TextUtils.TruncateAt.END);
        TextView progressView = UiKit.text(this, "", 12, getColor(R.color.deck_muted), false);
        progressView.setTypeface(android.graphics.Typeface.MONOSPACE);
        progressView.setGravity(Gravity.END);
        progressView.setSingleLine(true);
        statusRow.addView(stateView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusRow.addView(progressView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bottom.addView(statusRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        SeekBar seek = UiKit.seekBar(this);
        seek.setPadding(0, 0, 0, 0);
        bottom.addView(seek, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final int seekStep = PlaybackPrefs.seekSeconds(this);
        Button rewind = overlayButton(youtube ? "\u2212" + seekStep : "\u23EE",
                UiKit.ButtonStyle.SECONDARY);
        rewind.setContentDescription(youtube
                ? getString(R.string.playback_seek_back, seekStep)
                : getString(R.string.car_previous_item));
        Button play = overlayButton("▶", UiKit.ButtonStyle.PRIMARY);
        play.setContentDescription(getString(R.string.play));
        UiKit.sp(play, 15);
        Button forward = overlayButton(youtube ? "+" + seekStep : "\u23ED",
                UiKit.ButtonStyle.SECONDARY);
        forward.setContentDescription(youtube
                ? getString(R.string.playback_seek_forward, seekStep)
                : getString(R.string.car_next_item));
        Button fit = youtube ? null : overlayButton(getString(playerFill
                ? R.string.car_fill : R.string.car_fit), UiKit.ButtonStyle.SECONDARY);
        Button tracks = youtube ? null : overlayButton(getString(R.string.car_tracks),
                UiKit.ButtonStyle.SECONDARY);
        Button split = overlayButton(getString(R.string.car_split),
                UiKit.ButtonStyle.SECONDARY);
        Button full = youtube ? overlayButton(getString(R.string.car_fullscreen),
                UiKit.ButtonStyle.SECONDARY) : null;
        Button stop = overlayButton(getString(R.string.stop), UiKit.ButtonStyle.DANGER);
        addOverlayButton(row, rewind);
        addOverlayButton(row, play);
        addOverlayButton(row, forward);
        if (fit != null) {
            addOverlayButton(row, fit);
        }
        if (tracks != null) {
            tracks.setVisibility(View.GONE);
            addOverlayButton(row, tracks);
        }
        addOverlayButton(row, split);
        if (full != null) {
            addOverlayButton(row, full);
        }
        addOverlayButton(row, stop);
        bottom.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        chrome.addView(bottom, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (youtube) {
            youtubeChrome = chrome;
            youtubeTitle = mainTitle;
            youtubeSubtitle = subTitle;
            youtubeStateText = stateView;
            youtubeProgress = progressView;
            youtubeSeekBar = seek;
            youtubePlayPause = play;
            youtubeFullButton = full;
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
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
            rewind.setOnClickListener(v -> {
                youtubeSeek(-seekStep);
                setYoutubeChromeVisible(true);
            });
            forward.setOnClickListener(v -> {
                youtubeSeek(seekStep);
                setYoutubeChromeVisible(true);
            });
            play.setOnClickListener(v -> {
                toggleYouTube();
                setYoutubeChromeVisible(true);
            });
            stop.setOnClickListener(v -> stopYouTube());
            split.setOnClickListener(v -> {
                setYoutubeSplit(!youtubeSplit);
                setYoutubeChromeVisible(true);
            });
            full.setOnClickListener(v -> {
                setYoutubeFullscreen(!youtubeFullscreen);
                setYoutubeChromeVisible(true);
            });
        } else {
            title = mainTitle;
            subtitle = subTitle;
            state = stateView;
            progress = progressView;
            playerSeekBar = seek;
            playPause = play;
            playerFitButton = fit;
            playerTracksButton = tracks;
            tracks.setOnClickListener(v -> showTrackPicker());
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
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
            rewind.setOnClickListener(v -> {
                skipCar(-1);
                setPlayerChromeVisible(true);
            });
            forward.setOnClickListener(v -> {
                skipCar(1);
                setPlayerChromeVisible(true);
            });
            play.setOnClickListener(v -> {
                togglePlayback();
                setPlayerChromeVisible(true);
            });
            fit.setOnClickListener(v -> {
                playerFill = !playerFill;
                if (PlaybackPrefs.rememberFill(this)) {
                    PlaybackPrefs.setFillValue(this, playerFill);
                }
                fit.setText(playerFill ? R.string.car_fill : R.string.car_fit);
                updateVideoScale();
                setPlayerChromeVisible(true);
            });
            split.setOnClickListener(v -> {
                setPlayerSplit(!playerSplit);
                setPlayerChromeVisible(true);
            });
            stop.setOnClickListener(v -> stopPlayback());
        }
        return chrome;
    }

    private Button overlayButton(String label, UiKit.ButtonStyle style) {
        Button button = UiKit.darkButton(this, label, style);
        UiKit.sp(button, 12);
        button.setPadding(dp(2), 0, dp(2), 0);
        button.setMinimumWidth(0);
        return button;
    }

    private void addOverlayButton(LinearLayout row, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1f);
        params.setMargins(dp(3), 0, dp(3), 0);
        row.addView(button, params);
    }

    private void playDemo() {
        MediaController controller = client.get();
        if (controller == null) {
            return;
        }
        leaveYouTube();
        carQueueLoop = false;
        carQueueItems = null;
        pendingResumeId = null;
        DeckItem item = DeckItem.demo(this);
        CarSessionState.showPlayer = true;
        CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
        updateScreen();
        controller.setMediaItem(item.toMediaItem(), true);
        controller.prepare();
        controller.play();
    }

    private void togglePlayback() {
        if (CarSessionState.youtubeActive) {
            toggleYouTube();
            return;
        }
        MediaController controller = client.get();
        if (controller == null) {
            return;
        }
        if (controller.getCurrentMediaItem() == null) {
            playDemo();
        } else if (controller.isPlaying()) {
            controller.pause();
        } else if (controller.getPlayerError() != null) {
            controller.prepare();
            controller.play();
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
        cancelResumePrompt();
        cancelCountdown();
        hideTrackPicker();
        PlaybackService.cancelSleep();
        pendingResumeId = null;
        MediaController controller = client.get();
        if (controller != null) {
            controller.stop();
            controller.clearMediaItems();
        }
        showHome();
    }

    private void showHome() {
        cancelResumePrompt();
        cancelCountdown();
        hideTrackPicker();
        if (CarSessionState.youtubeActive) {
            youtubeCommand("if (window.player) player.pauseVideo();");
        }
        setYoutubeFullscreen(false);
        setPlayerSplit(false);
        setYoutubeSplit(false);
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
        boolean splitActive = showYouTube ? youtubeSplit : (showPlayer && playerSplit);
        home.setVisibility(showPlayer && !splitActive ? View.GONE : View.VISIBLE);
        playerScreen.setVisibility(showPlayer && !showYouTube ? View.VISIBLE : View.GONE);
        youtubeScreen.setVisibility(showYouTube ? View.VISIBLE : View.GONE);
        if (showPlayer && !showYouTube) {
            attachVideo();
        } else {
            detachVideo();
        }
    }

    private void setPlayerChromeVisible(boolean visible) {
        if (playerChrome == null) {
            return;
        }
        playerChromeVisible = visible;
        playerChrome.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (playerQuickBack != null) {
            playerQuickBack.setVisibility(visible ? View.GONE : View.VISIBLE);
        }
        if (playerQuickExpand != null) {
            playerQuickExpand.setVisibility(visible ? View.GONE : View.VISIBLE);
        }
        handler.removeCallbacks(hidePlayerChrome);
        if (visible && isMediaPlaying()) {
            handler.postDelayed(hidePlayerChrome, 4500);
        }
    }

    private void setYoutubeChromeVisible(boolean visible) {
        if (youtubeChrome == null) {
            return;
        }
        youtubeChromeVisible = visible;
        youtubeChrome.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (youtubeQuickBack != null) {
            youtubeQuickBack.setVisibility(visible ? View.GONE : View.VISIBLE);
        }
        if (youtubeQuickExpand != null) {
            youtubeQuickExpand.setVisibility(visible ? View.GONE : View.VISIBLE);
        }
        handler.removeCallbacks(hideYoutubeChrome);
        if (visible && youtubeFullscreen) {
            // The WebView consumes taps, so only fullscreen auto-hides; the quick chips restore it.
            handler.postDelayed(hideYoutubeChrome, 4500);
        }
    }

    private boolean isMediaPlaying() {
        MediaController controller = client == null ? null : client.get();
        return controller != null && controller.isPlaying();
    }

    private void setYoutubeFullscreen(boolean fullscreen) {
        if (fullscreen && youtubeSplit) {
            setYoutubeSplit(false);
        }
        youtubeFullscreen = fullscreen;
        if (youtubeFullButton != null) {
            youtubeFullButton.setText(fullscreen
                    ? R.string.car_windowed : R.string.car_fullscreen);
        }
        applyImmersive(fullscreen);
        setYoutubeChromeVisible(true);
    }

    private void setPlayerSplit(boolean split) {
        if (playerRoot == null || split == playerSplit) {
            return;
        }
        playerSplit = split;
        LinearLayout.LayoutParams videoParams =
                (LinearLayout.LayoutParams) playerVideoPane.getLayoutParams();
        LinearLayout.LayoutParams splitParams =
                (LinearLayout.LayoutParams) playerSplitPane.getLayoutParams();
        if (split) {
            attachBrowser(playerSplitPane);
            videoParams.weight = 1.7f;
            splitParams.weight = 1f;
            playerSplitPane.setVisibility(View.VISIBLE);
        } else {
            playerSplitPane.setVisibility(View.GONE);
            videoParams.weight = 1f;
            splitParams.weight = 0f;
            restoreBrowser();
        }
        playerVideoPane.setLayoutParams(videoParams);
        playerSplitPane.setLayoutParams(splitParams);
        updateScreen();
    }

    private void setYoutubeSplit(boolean split) {
        if (youtubeVideoPane == null || split == youtubeSplit) {
            return;
        }
        youtubeSplit = split;
        if (split && youtubeFullscreen) {
            setYoutubeFullscreen(false);
        }
        LinearLayout.LayoutParams videoParams =
                (LinearLayout.LayoutParams) youtubeVideoPane.getLayoutParams();
        LinearLayout.LayoutParams splitParams =
                (LinearLayout.LayoutParams) youtubeSplitPane.getLayoutParams();
        if (split) {
            attachBrowser(youtubeSplitPane);
            videoParams.weight = 1.7f;
            splitParams.weight = 1f;
            youtubeSplitPane.setVisibility(View.VISIBLE);
        } else {
            youtubeSplitPane.setVisibility(View.GONE);
            videoParams.weight = 1f;
            splitParams.weight = 0f;
            restoreBrowser();
        }
        youtubeVideoPane.setLayoutParams(videoParams);
        youtubeSplitPane.setLayoutParams(splitParams);
        updateScreen();
    }

    private void attachBrowser(FrameLayout pane) {
        if (home == null || pane == null) {
            return;
        }
        ViewParent parent = home.getParent();
        if (parent instanceof ViewGroup && parent != pane) {
            ((ViewGroup) parent).removeView(home);
        }
        if (home.getParent() == null) {
            pane.addView(home, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        home.setVisibility(View.VISIBLE);
        if (browser != null) {
            browser.showHome();
        }
    }

    private void restoreBrowser() {
        if (home == null || appRoot == null || home.getParent() == appRoot) {
            if (home != null && home.getParent() == appRoot) {
                home.setVisibility(CarSessionState.showPlayer ? View.GONE : View.VISIBLE);
            }
            return;
        }
        ViewParent parent = home.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(home);
        }
        appRoot.addView(home, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        home.setVisibility(CarSessionState.showPlayer ? View.GONE : View.VISIBLE);
    }

    private void applyImmersive(boolean immersive) {
        // Projected car content has no system bars; fullscreen is handled by the video filling the
        // whole car viewport with auto-hidden chrome.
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
            state.setTextColor(getColor(R.color.deck_accent));
            state.setText(R.string.player_idle);
            progress.setText("");
            updatePlayerSeek(0, 0);
            playPause.setText("▶");
            if (playerTracksButton != null) {
                playerTracksButton.setVisibility(View.GONE);
            }
            return;
        }
        if (playerTracksButton != null) {
            playerTracksButton.setVisibility(hasTrackChoices(controller.getCurrentTracks())
                    ? View.VISIBLE : View.GONE);
        }
        CharSequence itemTitle = item.mediaMetadata.title;
        CharSequence itemSubtitle = item.mediaMetadata.artist;
        title.setText(itemTitle == null ? getString(R.string.untitled) : itemTitle);
        subtitle.setText(itemSubtitle == null ? "" : itemSubtitle);
        boolean failed = controller.getPlayerError() != null;
        if (failed) {
            state.setText(R.string.player_error);
        } else if (controller.getPlaybackState() == Player.STATE_BUFFERING) {
            state.setText(R.string.player_buffering);
        } else if (controller.getPlaybackState() == Player.STATE_ENDED) {
            state.setText(R.string.player_ended);
        } else if (controller.isPlaying()) {
            state.setText(R.string.player_playing);
        } else {
            state.setText(R.string.player_paused);
        }
        state.setTextColor(getColor(failed
                ? R.color.deck_danger : R.color.deck_accent));
        playPause.setText(controller.isPlaying() ? "❚❚" : "▶");
        playPause.setContentDescription(getString(failed
                ? R.string.youtube_retry : R.string.play));
        long duration = controller.getDuration();
        if (failed) {
            progress.setText("");
            updatePlayerSeek(0, 0);
        } else if (duration != C.TIME_UNSET && duration > 0) {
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
        boolean widerVideo = videoRatio > frameRatio;
        float scaleX;
        float scaleY;
        if (playerFill) {
            if (widerVideo) {
                scaleX = videoRatio / frameRatio;
                scaleY = 1f;
            } else {
                scaleX = 1f;
                scaleY = frameRatio / videoRatio;
            }
        } else {
            if (widerVideo) {
                scaleX = 1f;
                scaleY = frameRatio / videoRatio;
            } else {
                scaleX = videoRatio / frameRatio;
                scaleY = 1f;
            }
        }
        videoTexture.setScaleX(scaleX);
        videoTexture.setScaleY(scaleY);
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
            youtubeStateText.setTextColor(Theme.color(this, R.color.deck_danger));
            youtubeProgress.setText("");
            updateYouTubeSeek(0, 0);
            youtubePlayPause.setText(R.string.youtube_retry);
            return;
        }
        youtubeStateText.setTextColor(Theme.color(this, R.color.deck_accent));
        if (!CarSessionState.youtubeError.isEmpty()) {
            youtubeStateText.setTextColor(Theme.color(this, R.color.deck_danger));
            youtubeStateText.setText(getString(R.string.youtube_error,
                    CarSessionState.youtubeError));
            youtubeProgress.setText("");
            updateYouTubeSeek(0, 0);
            youtubePlayPause.setText("▶");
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
        youtubePlayPause.setText(youtubeState == 1 ? "❚❚" : "▶");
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
