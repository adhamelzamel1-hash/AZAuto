package org.adham.drivdeck;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;

import java.util.Locale;

public final class MainActivity extends LocaleActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PlaybackClient client;
    private TextView carConnection;
    private TextView mediaTitle;
    private TextView mediaSubtitle;
    private TextView playbackState;
    private TextView progress;
    private SeekBar seekBar;
    private boolean seeking;
    private LinearLayout carPill;
    private TextView carDot;
    private Button playPause;
    private Button carScreen;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onEvents(Player player, Player.Events events) {
            render();
        }

        @Override
        public void onMediaItemTransition(MediaItem mediaItem, int reason) {
            if (mediaItem != null) {
                CarSessionState.showPlayer = true;
                CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
            }
            render();
        }
    };

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            render();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackground(UiKit.appBackground(this));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        screen.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout topRow = UiKit.row(this);
        LinearLayout wordmark = new LinearLayout(this);
        wordmark.setOrientation(LinearLayout.VERTICAL);
        LinearLayout brandRow = UiKit.row(this);
        ImageView brandMark = new ImageView(this);
        brandMark.setImageResource(R.drawable.brand_mark);
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        markParams.setMarginEnd(dp(10));
        brandRow.addView(brandMark, markParams);
        SpannableStringBuilder word = new SpannableStringBuilder("AZAuto");
        word.setSpan(new ForegroundColorSpan(Theme.color(this, R.color.deck_accent)), 0, 2,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView brand = UiKit.text(this, "", 19, Theme.color(this, R.color.deck_text), true);
        brand.setText(word);
        brand.setLetterSpacing(0.04f);
        brandRow.addView(brand);
        wordmark.addView(brandRow);
        TextView tagline = UiKit.muted(this, getString(R.string.phone_title));
        tagline.setTextSize(11);
        wordmark.addView(tagline);
        topRow.addView(wordmark, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        carPill = UiKit.row(this);
        carPill.setPadding(dp(10), dp(6), dp(12), dp(6));
        carDot = UiKit.text(this, "●", 9, Theme.color(this, R.color.deck_success), true);
        carPill.addView(carDot);
        carConnection = UiKit.text(this, "", 11, Theme.color(this, R.color.deck_success), true);
        android.widget.LinearLayout.LayoutParams dotParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        dotParams.setMarginEnd(dp(6));
        carDot.setLayoutParams(dotParams);
        carPill.addView(carConnection);
        topRow.addView(carPill);
        content.addView(topRow, UiKit.fullWidth(this));

        TextView instructions = UiKit.muted(this, getString(R.string.phone_instructions));
        instructions.setTextSize(12);
        instructions.setPadding(0, dp(6), 0, dp(14));
        content.addView(instructions);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable heroBg =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        Theme.isDark(this)
                                ? new int[]{0xFF0B1324, 0xFF10243E, 0xFF090D16}
                                : new int[]{0xFFEAF4FD, 0xFFF9FCFF, 0xFFEFF5FB});
        heroBg.setCornerRadius(dp(20));
        heroBg.setStroke(dp(1), Theme.color(this, R.color.deck_border));
        hero.setBackground(heroBg);
        hero.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams heroParams = UiKit.fullWidth(this);
        heroParams.bottomMargin = dp(18);
        content.addView(hero, heroParams);

        hero.addView(UiKit.badge(this, getString(R.string.car_now_playing),
                Theme.color(this, R.color.deck_accent)), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mediaTitle = UiKit.text(this, getString(R.string.nothing_playing), 24,
                Theme.color(this, R.color.deck_text), true);
        mediaTitle.setMaxLines(2);
        mediaTitle.setIncludeFontPadding(false);
        mediaTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mediaTitle.setPadding(0, dp(10), 0, dp(4));
        hero.addView(mediaTitle, UiKit.fullWidth(this));
        mediaSubtitle = UiKit.muted(this, "");
        mediaSubtitle.setMaxLines(1);
        mediaSubtitle.setIncludeFontPadding(false);
        mediaSubtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mediaSubtitle.setVisibility(android.view.View.GONE);
        hero.addView(mediaSubtitle, UiKit.fullWidth(this));
        playbackState = UiKit.text(this, getString(R.string.player_idle), 13,
                Theme.color(this, R.color.deck_accent), true);
        playbackState.setMaxLines(3);
        playbackState.setIncludeFontPadding(false);
        playbackState.setPadding(0, dp(6), 0, dp(2));
        hero.addView(playbackState, UiKit.fullWidth(this));
        progress = UiKit.muted(this, "");
        progress.setTypeface(android.graphics.Typeface.MONOSPACE);
        progress.setTextSize(12);
        progress.setIncludeFontPadding(false);
        progress.setPadding(0, dp(2), 0, 0);
        progress.setVisibility(android.view.View.GONE);
        hero.addView(progress, UiKit.fullWidth(this));

        seekBar = UiKit.seekBar(this);
        seekBar.setMinHeight(dp(32));
        seekBar.setPadding(0, 0, 0, 0);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                seeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                seekToFraction(bar.getProgress() / 1000f);
                seeking = false;
                render();
            }
        });
        hero.addView(seekBar, UiKit.fullWidth(this));

        LinearLayout controls = UiKit.row(this);
        controls.setGravity(android.view.Gravity.CENTER);
        final int seekStep = PlaybackPrefs.seekSeconds(this);
        Button back = UiKit.circleButton(this, "↺", 46, 18,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_text));
        back.setContentDescription(getString(R.string.playback_seek_back, seekStep));
        back.setOnClickListener(v -> seekBy(-seekStep * 1000L));
        playPause = UiKit.circleButton(this, "▶", 60, 22,
                Theme.color(this, R.color.deck_accent), Theme.color(this, R.color.deck_accent_dark));
        playPause.setContentDescription(getString(R.string.play));
        playPause.setOnClickListener(v -> togglePlayback());
        Button forward = UiKit.circleButton(this, "↻", 46, 18,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_text));
        forward.setContentDescription(getString(R.string.playback_seek_forward, seekStep));
        forward.setOnClickListener(v -> seekBy(seekStep * 1000L));
        Button stop = UiKit.circleButton(this, "■", 46, 13,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_danger));
        stop.setContentDescription(getString(R.string.stop));
        stop.setOnClickListener(v -> stopPlayback());
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(dp(46), dp(46));
        c1.setMarginEnd(dp(14));
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(dp(60), dp(60));
        c2.setMarginEnd(dp(14));
        LinearLayout.LayoutParams c3 = new LinearLayout.LayoutParams(dp(46), dp(46));
        c3.setMarginEnd(dp(14));
        controls.addView(back, c1);
        controls.addView(playPause, c2);
        controls.addView(forward, c3);
        controls.addView(stop, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout.LayoutParams controlsParams = UiKit.fullWidth(this);
        controlsParams.topMargin = dp(14);
        hero.addView(controls, controlsParams);

        LinearLayout carRow = UiKit.row(this);
        carScreen = UiKit.button(this, getString(R.string.open_car_screen),
                UiKit.ButtonStyle.SECONDARY);
        carScreen.setOnClickListener(v -> showCarScreen());
        Button remote = UiKit.button(this, getString(R.string.remote_open),
                UiKit.ButtonStyle.PRIMARY);
        remote.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, RemoteActivity.class)));
        LinearLayout.LayoutParams carParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        carParams.setMarginEnd(dp(6));
        carRow.addView(carScreen, carParams);
        carRow.addView(remote, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams carRowParams = UiKit.fullWidth(this, 50);
        carRowParams.topMargin = dp(14);
        hero.addView(carRow, carRowParams);

        CheckBox autoStart = UiKit.checkBox(this, getString(R.string.autostart_label));
        autoStart.setChecked(AutoStart.isEnabled(this));
        autoStart.setOnCheckedChangeListener((view, checked) ->
                AutoStart.setEnabled(this, checked));
        LinearLayout.LayoutParams autoParams = UiKit.fullWidth(this);
        autoParams.topMargin = dp(4);
        hero.addView(autoStart, autoParams);

        CheckBox fullScreen = UiKit.checkBox(this,
                getString(R.string.car_yt_fullscreen_label));
        fullScreen.setChecked(CarYouTubePrefs.autoFullscreen(this));
        fullScreen.setOnCheckedChangeListener((view, checked) ->
                CarYouTubePrefs.setAutoFullscreen(this, checked));
        LinearLayout.LayoutParams fullParams = UiKit.fullWidth(this);
        fullParams.topMargin = dp(2);
        hero.addView(fullScreen, fullParams);

        content.addView(UiKit.section(this, getString(R.string.sources)));

        LinearLayout sourcesOne = UiKit.row(this);
        LinearLayout iptv = UiKit.tile(this, "▭", getString(R.string.iptv_open),
                Theme.color(this, R.color.deck_accent));
        iptv.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, IptvActivity.class)));
        LinearLayout youtube = UiKit.tile(this, "▶", getString(R.string.youtube_open),
                Theme.color(this, R.color.deck_danger));
        youtube.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, YouTubeActivity.class)));
        sourcesOne.addView(iptv, UiKit.weighted(this));
        sourcesOne.addView(youtube, UiKit.weighted(this));
        content.addView(sourcesOne, UiKit.fullWidth(this));

        LinearLayout sourcesTwo = UiKit.row(this);
        LinearLayout local = UiKit.tile(this, "↓", getString(R.string.local_open),
                Theme.color(this, R.color.deck_success));
        local.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, LocalMediaActivity.class)));
        LinearLayout news = UiKit.tile(this, "≡", getString(R.string.news_weather_open),
                Theme.color(this, R.color.deck_amber));
        news.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, NewsWeatherActivity.class)));
        sourcesTwo.addView(local, UiKit.weighted(this));
        sourcesTwo.addView(news, UiKit.weighted(this));
        content.addView(sourcesTwo, UiKit.fullWidth(this));

        Button demo = UiKit.button(this, getString(R.string.play_demo),
                UiKit.ButtonStyle.GHOST);
        demo.setOnClickListener(v -> playDemo());
        LinearLayout.LayoutParams demoParams = UiKit.fullWidth(this, 46);
        demoParams.topMargin = dp(6);
        demoParams.bottomMargin = dp(12);
        content.addView(demo, demoParams);

        content.addView(UiKit.section(this, getString(R.string.app_name)));
        LinearLayout appRow = UiKit.row(this);
        LinearLayout language = UiKit.tileColumn(this, "Aa", getString(R.string.language_open),
                Theme.color(this, R.color.deck_accent));
        language.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, LanguageActivity.class)));
        LinearLayout theme = UiKit.tileColumn(this, "◐", getString(R.string.theme_open),
                Theme.color(this, R.color.deck_accent));
        theme.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, ThemeActivity.class)));
        LinearLayout clock = UiKit.tileColumn(this, "⏱", getString(R.string.clock_open),
                Theme.color(this, R.color.deck_accent));
        clock.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, CarClockActivity.class)));
        LinearLayout cards = UiKit.tileColumn(this, "▤", getString(R.string.home_cards_open),
                Theme.color(this, R.color.deck_accent));
        cards.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, CarHomeLayoutActivity.class)));
        LinearLayout updates = UiKit.tileColumn(this, "↻", getString(R.string.updates_open),
                Theme.color(this, R.color.deck_amber));
        updates.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, UpdateActivity.class)));
        appRow.addView(language, UiKit.weighted(this));
        appRow.addView(theme, UiKit.weighted(this));
        appRow.addView(clock, UiKit.weighted(this));
        appRow.addView(cards, UiKit.weighted(this));
        appRow.addView(updates, UiKit.weighted(this));
        content.addView(appRow, UiKit.fullWidth(this));

        Button carDisplay = UiKit.button(this, getString(R.string.car_display_title),
                UiKit.ButtonStyle.SECONDARY);
        carDisplay.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, CarDisplayActivity.class)));
        LinearLayout.LayoutParams carDisplayParams = UiKit.fullWidth(this);
        carDisplayParams.topMargin = dp(12);
        content.addView(carDisplay, carDisplayParams);

        Button storage = UiKit.button(this, getString(R.string.storage_open),
                UiKit.ButtonStyle.SECONDARY);
        storage.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, StorageActivity.class)));
        LinearLayout.LayoutParams storageParams = UiKit.fullWidth(this);
        storageParams.topMargin = dp(12);
        content.addView(storage, storageParams);

        Button diagnostics = UiKit.button(this, getString(R.string.diag_open),
                UiKit.ButtonStyle.SECONDARY);
        diagnostics.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, DiagnosticsActivity.class)));
        LinearLayout.LayoutParams diagnosticsParams = UiKit.fullWidth(this);
        diagnosticsParams.topMargin = dp(10);
        content.addView(diagnostics, diagnosticsParams);

        Button backup = UiKit.button(this, getString(R.string.backup_open),
                UiKit.ButtonStyle.SECONDARY);
        backup.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, BackupActivity.class)));
        LinearLayout.LayoutParams backupParams = UiKit.fullWidth(this);
        backupParams.topMargin = dp(10);
        content.addView(backup, backupParams);

        Button playback = UiKit.button(this, getString(R.string.playback_open),
                UiKit.ButtonStyle.SECONDARY);
        playback.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, PlaybackActivity.class)));
        LinearLayout.LayoutParams playbackParams = UiKit.fullWidth(this);
        playbackParams.topMargin = dp(12);
        content.addView(playback, playbackParams);

        Button profiles = UiKit.button(this, getString(R.string.profiles_open),
                UiKit.ButtonStyle.SECONDARY);
        profiles.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, ProfilesActivity.class)));
        LinearLayout.LayoutParams profilesParams = UiKit.fullWidth(this);
        profilesParams.topMargin = dp(10);
        content.addView(profiles, profilesParams);

        Button history = UiKit.button(this, getString(R.string.history_open),
                UiKit.ButtonStyle.SECONDARY);
        history.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, HistoryActivity.class)));
        Button search = UiKit.button(this, getString(R.string.search_open),
                UiKit.ButtonStyle.SECONDARY);
        search.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, SearchActivity.class)));
        LinearLayout.LayoutParams searchParams = UiKit.fullWidth(this);
        searchParams.topMargin = dp(10);
        content.addView(search, searchParams);
        Button collections = UiKit.button(this, getString(R.string.collections_open),
                UiKit.ButtonStyle.SECONDARY);
        collections.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, CollectionsActivity.class)));
        LinearLayout libraryRow = UiKit.row(this);
        libraryRow.addView(history, UiKit.weighted(this));
        libraryRow.addView(collections, UiKit.weighted(this));
        LinearLayout.LayoutParams libraryParams = UiKit.fullWidth(this);
        libraryParams.topMargin = dp(10);
        content.addView(libraryRow, libraryParams);

        TextView creator = UiKit.muted(this, getString(R.string.created_by));
        creator.setTextSize(11);
        creator.setGravity(android.view.Gravity.CENTER);
        creator.setPadding(0, dp(14), 0, dp(4));
        content.addView(creator, UiKit.fullWidth(this));

        setContentView(screen);
        screen.setFocusableInTouchMode(true);
        screen.requestFocus();
        scroll.post(() -> scroll.scrollTo(0, 0));
        UiKit.applySystemBarInsets(screen);
        requestNotificationPermission();
        StoragePrefs.trimInBackground(this);
        client = new PlaybackClient(this);
        client.connect(controller -> {
            controller.addListener(playerListener);
            render();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        handler.removeCallbacks(refresh);
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (client != null) {
            MediaController controller = client.get();
            if (controller != null) {
                controller.removeListener(playerListener);
            }
            client.release();
        }
        super.onDestroy();
    }

    private void playDemo() {
        if (!CarConnectionState.isConnected(this)) {
            Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
            return;
        }
        CarSessionState.commandYouTube("if (window.player) player.pauseVideo();");
        CarSessionState.youtubeActive = false;
        CarSessionState.youtubeRequestGeneration++;
        MediaController controller = client.get();
        if (controller == null) {
            Toast.makeText(this, R.string.player_starting, Toast.LENGTH_SHORT).show();
            return;
        }
        DeckItem item = DeckItem.demo(this);
        controller.setMediaItem(item.toMediaItem(), true);
        controller.prepare();
        controller.play();
        CarSessionState.showPlayer = true;
        CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
        render();
    }

    private void togglePlayback() {
        if (CarSessionState.youtubeActive) {
            if (!CarConnectionState.isConnected(this)) {
                Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
                return;
            }
            if (CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
                CarSessionState.youtubeRequestGeneration++;
                return;
            }
            CarSessionState.commandYouTube(CarSessionState.youtubeState == 1
                    ? "if (window.player) player.pauseVideo();"
                    : "if (window.player) player.playVideo();");
            return;
        }
        MediaController controller = client.get();
        if (controller == null || controller.getCurrentMediaItem() == null) {
            playDemo();
            return;
        }
        if (controller.isPlaying()) {
            controller.pause();
        } else {
            if (!CarConnectionState.isConnected(this)) {
                Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
                return;
            }
            controller.play();
        }
        render();
    }

    private void seekBy(long milliseconds) {
        if (CarSessionState.youtubeActive) {
            long seconds = milliseconds / 1000;
            CarSessionState.commandYouTube("if (window.player) { var t = player.getCurrentTime() + "
                    + seconds + "; player.seekTo(t, true); }");
            return;
        }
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
        render();
    }

    private void stopPlayback() {
        if (CarSessionState.youtubeActive) {
            CarSessionState.commandYouTube("if (window.player) player.stopVideo();");
            CarSessionState.youtubeActive = false;
            CarSessionState.youtubeRequestGeneration++;
        }
        MediaController controller = client.get();
        if (controller != null) {
            controller.stop();
            controller.clearMediaItems();
        }
        CarSessionState.showPlayer = false;
        render();
    }

    private void showCarScreen() {
        launchCarScreen(true);
    }

    private void launchCarScreen(boolean showPlayer) {
        if (CarSessionState.carVisible) {
            if (showPlayer) {
                CarSessionState.showPlayer = true;
            }
            render();
            return;
        }
        Toast.makeText(this, R.string.car_launch_started, Toast.LENGTH_SHORT).show();
        new CarProjectionLauncher(this, DriveCarActivity.class).start((success, status) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (success) {
                if (showPlayer) {
                    CarSessionState.showPlayer = true;
                }
                CarSessionState.lastCarMessage = getString(R.string.car_launch_success);
                Toast.makeText(this, R.string.car_launch_success, Toast.LENGTH_SHORT).show();
                render();
            } else {
                Toast.makeText(this, R.string.car_launch_failed, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void render() {
        if (carConnection == null) {
            return;
        }
        boolean carConnected = CarConnectionState.isConnected(this);
        int carState = !carConnected
                ? R.string.car_not_connected
                : CarSessionState.carVisible ? R.string.phone_pill_visible
                : R.string.phone_pill_connected;
        carConnection.setText(carState);
        int pillTint = carConnected ? Theme.color(this, R.color.deck_success)
                : Theme.color(this, R.color.deck_danger);
        carConnection.setTextColor(pillTint);
        carDot.setTextColor(pillTint);
        carPill.setBackground(UiKit.shape(UiKit.withAlpha(pillTint, 28), dp(20),
                UiKit.withAlpha(pillTint, 85), dp(1)));
        playbackState.setTextColor(Theme.color(this, R.color.deck_accent));

        if (CarSessionState.youtubeActive) {
            mediaTitle.setText(CarSessionState.youtubeTitle);
            mediaSubtitle.setText(R.string.youtube_official_player);
            mediaSubtitle.setVisibility(android.view.View.VISIBLE);
            if (CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
                playbackState.setText(R.string.youtube_no_internet);
                playbackState.setTextColor(Theme.color(this, R.color.deck_danger));
            } else if (!CarSessionState.youtubeError.isEmpty()) {
                playbackState.setText(getString(R.string.youtube_error,
                        CarSessionState.youtubeError));
                playbackState.setTextColor(Theme.color(this, R.color.deck_danger));
            } else if (CarSessionState.youtubeState == 3) {
                playbackState.setText(R.string.youtube_buffering);
            } else if (CarSessionState.youtubeState == 0) {
                playbackState.setText(R.string.player_ended);
            } else if (CarSessionState.youtubeState == 1) {
                playbackState.setText(R.string.player_playing);
            } else if (CarSessionState.youtubeState == 2
                    || CarSessionState.youtubeState == 5) {
                playbackState.setText(R.string.player_paused);
            } else {
                playbackState.setText(R.string.youtube_loading);
            }
            if (CarSessionState.youtubeDurationMs > 0) {
                progress.setText(getString(R.string.playback_progress,
                        formatTime(CarSessionState.youtubePositionMs),
                        formatTime(CarSessionState.youtubeDurationMs)));
                progress.setVisibility(android.view.View.VISIBLE);
                updateSeek(CarSessionState.youtubePositionMs,
                        CarSessionState.youtubeDurationMs);
            } else {
                progress.setVisibility(android.view.View.GONE);
                updateSeek(0, 0);
            }
            playPause.setText(CarSessionState.YOUTUBE_NO_INTERNET.equals(
                    CarSessionState.youtubeError)
                    ? "↻"
                    : CarSessionState.youtubeState == 1 ? "❚❚" : "▶");
            playPause.setEnabled(true);
            carScreen.setEnabled(true);
            return;
        }

        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            mediaTitle.setText(R.string.player_starting);
            mediaSubtitle.setVisibility(android.view.View.GONE);
            playbackState.setText(R.string.player_connecting);
            progress.setVisibility(android.view.View.GONE);
            updateSeek(0, 0);
            playPause.setEnabled(false);
            carScreen.setEnabled(false);
            return;
        }

        MediaItem item = controller.getCurrentMediaItem();
        boolean hasItem = item != null;
        if (hasItem) {
            CharSequence title = item.mediaMetadata.title;
            CharSequence subtitle = item.mediaMetadata.artist;
            mediaTitle.setText(title == null ? getString(R.string.untitled) : title);
            mediaSubtitle.setText(subtitle == null ? "" : subtitle);
            mediaSubtitle.setVisibility(android.text.TextUtils.isEmpty(subtitle)
                    ? android.view.View.GONE : android.view.View.VISIBLE);
        } else {
            mediaTitle.setText(R.string.nothing_playing);
            mediaSubtitle.setVisibility(android.view.View.GONE);
        }

        if (!hasItem) {
            playbackState.setText(R.string.player_idle);
            progress.setVisibility(android.view.View.GONE);
            updateSeek(0, 0);
        } else if (controller.getPlaybackState() == Player.STATE_BUFFERING) {
            playbackState.setText(R.string.player_buffering);
        } else if (controller.getPlaybackState() == Player.STATE_ENDED) {
            playbackState.setText(R.string.player_ended);
        } else if (controller.isPlaying()) {
            playbackState.setText(R.string.player_playing);
        } else {
            playbackState.setText(R.string.player_paused);
        }

        if (hasItem && controller.getDuration() != C.TIME_UNSET
                && controller.getDuration() > 0) {
            progress.setText(getString(R.string.playback_progress,
                    formatTime(controller.getCurrentPosition()),
                    formatTime(controller.getDuration())));
            progress.setVisibility(android.view.View.VISIBLE);
            updateSeek(controller.getCurrentPosition(), controller.getDuration());
        } else {
            progress.setVisibility(android.view.View.GONE);
            updateSeek(0, 0);
        }
        playPause.setText(controller.isPlaying() ? "❚❚" : "▶");
        playPause.setEnabled(true);
        carScreen.setEnabled(hasItem);
    }

    private void seekToFraction(float fraction) {
        fraction = Math.max(0f, Math.min(1f, fraction));
        if (CarSessionState.youtubeActive) {
            if (CarSessionState.youtubeDurationMs <= 0) {
                return;
            }
            long targetMs = (long) (CarSessionState.youtubeDurationMs * fraction);
            CarSessionState.commandYouTube("if (window.player) player.seekTo("
                    + (targetMs / 1000f) + ", true);");
            CarSessionState.youtubePositionMs = targetMs;
            return;
        }
        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            return;
        }
        long duration = controller.getDuration();
        if (duration == C.TIME_UNSET || duration <= 0) {
            return;
        }
        controller.seekTo((long) (duration * fraction));
    }

    private void updateSeek(long positionMs, long durationMs) {
        boolean available = durationMs > 0;
        seekBar.setEnabled(available);
        seekBar.setAlpha(available ? 1f : 0.4f);
        seekBar.setVisibility(available
                ? android.view.View.VISIBLE : android.view.View.GONE);
        if (seeking) {
            return;
        }
        if (!available) {
            seekBar.setProgress(0);
            return;
        }
        int value = (int) Math.max(0, Math.min(1000,
                Math.round(positionMs * 1000f / durationMs)));
        seekBar.setProgress(value);
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 10);
        }
    }

    private String formatTime(long milliseconds) {
        long seconds = Math.max(0, milliseconds / 1000);
        long minutes = seconds / 60;
        long hours = minutes / 60;
        minutes %= 60;
        seconds %= 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    private int dp(int value) {
        return UiKit.dp(this, value);
    }
}
