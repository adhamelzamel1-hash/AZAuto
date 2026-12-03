package org.adham.drivdeck;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.Button;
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

public final class MainActivity extends LocalizedActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PlaybackClient client;
    private TextView carConnection;
    private TextView mediaTitle;
    private TextView mediaSubtitle;
    private TextView playbackState;
    private TextView progress;
    private SeekBar seekBar;
    private boolean seeking;
    private TextView sourceNote;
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
        screen.setBackgroundColor(getColor(R.color.deck_background));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        screen.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        content.addView(UiKit.eyebrow(this, "AZAUTO"));
        content.addView(UiKit.title(this, getString(R.string.phone_title)));
        TextView instructions = UiKit.muted(this, getString(R.string.phone_instructions));
        instructions.setPadding(0, 0, 0, dp(16));
        content.addView(instructions);

        LinearLayout connectionCard = UiKit.card(this);
        connectionCard.addView(UiKit.section(this, getString(R.string.car_status)));
        carConnection = UiKit.text(this, "", 18, getColor(R.color.deck_text), true);
        carConnection.setPadding(0, dp(6), 0, dp(10));
        connectionCard.addView(carConnection, UiKit.fullWidth(this));
        Button openCar = UiKit.button(this, getString(R.string.open_car_screen),
                UiKit.ButtonStyle.SECONDARY);
        openCar.setOnClickListener(v -> launchCarScreen(false));
        connectionCard.addView(openCar, UiKit.fullWidth(this, 52));
        content.addView(connectionCard);

        LinearLayout mediaCard = UiKit.card(this);
        mediaCard.addView(UiKit.section(this, getString(R.string.sources)));
        sourceNote = UiKit.muted(this, getString(R.string.demo_source_note));
        sourceNote.setPadding(0, dp(6), 0, dp(12));
        mediaCard.addView(sourceNote, UiKit.fullWidth(this));

        LinearLayout sourceRowOne = UiKit.row(this);
        Button demo = UiKit.button(this, getString(R.string.play_demo),
                UiKit.ButtonStyle.PRIMARY);
        demo.setOnClickListener(v -> playDemo());
        Button iptv = UiKit.button(this, getString(R.string.iptv_open),
                UiKit.ButtonStyle.SECONDARY);
        iptv.setOnClickListener(v -> startActivity(new android.content.Intent(this, IptvActivity.class)));
        sourceRowOne.addView(demo, UiKit.weighted(this));
        sourceRowOne.addView(iptv, UiKit.weighted(this));
        mediaCard.addView(sourceRowOne, UiKit.fullWidth(this));

        LinearLayout sourceRowTwo = UiKit.row(this);
        Button local = UiKit.button(this, getString(R.string.local_open),
                UiKit.ButtonStyle.SECONDARY);
        local.setOnClickListener(v -> startActivity(new android.content.Intent(this, LocalMediaActivity.class)));
        Button youtube = UiKit.button(this, getString(R.string.youtube_open),
                UiKit.ButtonStyle.SECONDARY);
        youtube.setOnClickListener(v -> startActivity(new android.content.Intent(this, YouTubeActivity.class)));
        sourceRowTwo.addView(local, UiKit.weighted(this));
        sourceRowTwo.addView(youtube, UiKit.weighted(this));
        mediaCard.addView(sourceRowTwo, UiKit.fullWidth(this));

        Button news = UiKit.button(this, getString(R.string.news_weather_open),
                UiKit.ButtonStyle.PRIMARY);
        news.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, NewsWeatherActivity.class)));
        mediaCard.addView(news, UiKit.fullWidth(this, 52));
        content.addView(mediaCard);

        LinearLayout appCard = UiKit.card(this);
        appCard.addView(UiKit.section(this, getString(R.string.app_name)));
        TextView creator = UiKit.muted(this, getString(R.string.created_by));
        creator.setGravity(android.view.Gravity.CENTER);
        creator.setPadding(0, dp(8), 0, 0);
        appCard.addView(creator, UiKit.fullWidth(this));
        Button language = UiKit.button(this, getString(R.string.language_setting),
                UiKit.ButtonStyle.SECONDARY);
        language.setOnClickListener(v -> showLanguagePicker());
        appCard.addView(language, UiKit.fullWidth(this, 52));
        content.addView(appCard);

        LinearLayout nowPlayingCard = UiKit.card(this);
        nowPlayingCard.addView(UiKit.section(this, getString(R.string.now_playing)));
        mediaTitle = UiKit.text(this, getString(R.string.nothing_playing), 20,
                getColor(R.color.deck_text), true);
        mediaTitle.setPadding(0, dp(6), 0, dp(2));
        nowPlayingCard.addView(mediaTitle, UiKit.fullWidth(this));
        mediaSubtitle = UiKit.muted(this, "");
        nowPlayingCard.addView(mediaSubtitle, UiKit.fullWidth(this));
        playbackState = UiKit.text(this, getString(R.string.player_idle), 14,
                getColor(R.color.deck_accent), true);
        playbackState.setMaxLines(4);
        playbackState.setPadding(0, dp(10), 0, dp(2));
        nowPlayingCard.addView(playbackState, UiKit.fullWidth(this));
        progress = UiKit.muted(this, "");
        progress.setTypeface(android.graphics.Typeface.MONOSPACE);
        progress.setPadding(0, 0, 0, dp(8));
        nowPlayingCard.addView(progress, UiKit.fullWidth(this));
        seekBar = UiKit.seekBar(this);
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
        nowPlayingCard.addView(seekBar, UiKit.fullWidth(this));
        content.addView(nowPlayingCard);

        LinearLayout controlsCard = UiKit.card(this);
        controlsCard.addView(UiKit.section(this, getString(R.string.playback_controls)));
        LinearLayout seekRow = UiKit.row(this);
        Button back = UiKit.button(this, getString(R.string.back_10),
                UiKit.ButtonStyle.SECONDARY);
        back.setOnClickListener(v -> seekBy(-10_000));
        Button forward = UiKit.button(this, getString(R.string.forward_10),
                UiKit.ButtonStyle.SECONDARY);
        forward.setOnClickListener(v -> seekBy(10_000));
        seekRow.addView(back, UiKit.weighted(this));
        seekRow.addView(forward, UiKit.weighted(this));
        controlsCard.addView(seekRow, UiKit.fullWidth(this));

        playPause = UiKit.button(this, getString(R.string.play), UiKit.ButtonStyle.PRIMARY);
        playPause.setOnClickListener(v -> togglePlayback());
        controlsCard.addView(playPause, UiKit.fullWidth(this, 52));

        LinearLayout carRow = UiKit.row(this);
        Button stop = UiKit.button(this, getString(R.string.stop), UiKit.ButtonStyle.DANGER);
        stop.setOnClickListener(v -> stopPlayback());
        carScreen = UiKit.button(this, getString(R.string.show_car_player),
                UiKit.ButtonStyle.SECONDARY);
        carScreen.setOnClickListener(v -> showCarScreen());
        carRow.addView(stop, UiKit.weighted(this));
        carRow.addView(carScreen, UiKit.weighted(this));
        controlsCard.addView(carRow, UiKit.fullWidth(this));
        content.addView(controlsCard);

        setContentView(screen);
        UiKit.applySystemBarInsets(screen);
        requestNotificationPermission();
        client = new PlaybackClient(this);
        client.connect(controller -> {
            controller.addListener(playerListener);
            render();
        });
    }

    private void showLanguagePicker() {
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.language_setting)
                .setSingleChoiceItems(R.array.app_language_names,
                        LanguageManager.selectedIndex(this), (dialog, selectedIndex) -> {
                            LanguageManager.setLanguage(this,
                                    LanguageManager.languageAt(selectedIndex));
                            dialog.dismiss();
                            recreate();
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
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
                : CarSessionState.carVisible ? R.string.car_visible : R.string.car_connected;
        carConnection.setText(carState);
        carConnection.setTextColor(getColor(carConnected
                ? R.color.deck_accent : R.color.deck_danger));
        playbackState.setTextColor(getColor(R.color.deck_accent));

        if (CarSessionState.youtubeActive) {
            mediaTitle.setText(CarSessionState.youtubeTitle);
            mediaSubtitle.setText(R.string.youtube_official_player);
            if (CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
                playbackState.setText(R.string.youtube_no_internet);
                playbackState.setTextColor(getColor(R.color.deck_danger));
            } else if (!CarSessionState.youtubeError.isEmpty()) {
                playbackState.setText(getString(R.string.youtube_error,
                        CarSessionState.youtubeError));
                playbackState.setTextColor(getColor(R.color.deck_danger));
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
                updateSeek(CarSessionState.youtubePositionMs,
                        CarSessionState.youtubeDurationMs);
            } else {
                progress.setText("");
                updateSeek(0, 0);
            }
            playPause.setText(CarSessionState.YOUTUBE_NO_INTERNET.equals(
                    CarSessionState.youtubeError)
                    ? R.string.youtube_retry
                    : CarSessionState.youtubeState == 1 ? R.string.pause : R.string.play);
            playPause.setEnabled(true);
            carScreen.setEnabled(true);
            return;
        }

        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            mediaTitle.setText(R.string.player_starting);
            mediaSubtitle.setText("");
            playbackState.setText(R.string.player_connecting);
            progress.setText("");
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
        } else {
            mediaTitle.setText(R.string.nothing_playing);
            mediaSubtitle.setText("");
        }

        if (!hasItem) {
            playbackState.setText(R.string.player_idle);
            progress.setText("");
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
            updateSeek(controller.getCurrentPosition(), controller.getDuration());
        } else {
            progress.setText("");
            updateSeek(0, 0);
        }
        playPause.setText(controller.isPlaying() ? R.string.pause : R.string.play);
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
