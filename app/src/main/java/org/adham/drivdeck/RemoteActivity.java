package org.adham.drivdeck;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;

public final class RemoteActivity extends LocaleActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PlaybackClient client;
    private TextView carConnection;
    private TextView carDot;
    private LinearLayout carPill;
    private TextView mediaTitle;
    private TextView playbackState;
    private TextView volumeLabel;
    private Button previous;
    private Button next;
    private Button playPause;
    private Button stop;
    private Button volumeDown;
    private Button volumeUp;
    private boolean volumeKnown;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onEvents(Player player, Player.Events events) {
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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackground(UiKit.appBackground(this));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        screen.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout topRow = UiKit.row(this);
        Button back = UiKit.circleButton(this, "\u2039", 42, 22,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_text));
        back.setContentDescription(getString(R.string.car_back));
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(dp(42), dp(42));
        backParams.setMarginEnd(dp(12));
        topRow.addView(back, backParams);

        LinearLayout wordmark = new LinearLayout(this);
        wordmark.setOrientation(LinearLayout.VERTICAL);
        TextView brand = UiKit.text(this, "AZAUTO", 13, Theme.color(this, R.color.deck_accent), true);
        brand.setLetterSpacing(0.22f);
        wordmark.addView(brand);
        TextView heading = UiKit.text(this, getString(R.string.remote_title), 26,
                Theme.color(this, R.color.deck_text), true);
        heading.setIncludeFontPadding(false);
        wordmark.addView(heading);
        topRow.addView(wordmark, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        carPill = UiKit.row(this);
        carPill.setPadding(dp(10), dp(6), dp(12), dp(6));
        carDot = UiKit.text(this, "●", 9, Theme.color(this, R.color.deck_success), true);
        carPill.addView(carDot);
        carConnection = UiKit.text(this, "", 11, Theme.color(this, R.color.deck_success), true);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dotParams.setMarginEnd(dp(6));
        carDot.setLayoutParams(dotParams);
        carPill.addView(carConnection);
        topRow.addView(carPill);
        content.addView(topRow, UiKit.fullWidth(this));

        TextView hint = UiKit.muted(this, getString(R.string.remote_hint));
        hint.setTextSize(12);
        hint.setPadding(0, dp(10), 0, dp(16));
        content.addView(hint);

        LinearLayout card = UiKit.card(this);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(18), dp(22), dp(18), dp(22));
        content.addView(card);

        card.addView(UiKit.badge(this, getString(R.string.car_now_playing),
                Theme.color(this, R.color.deck_accent)), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mediaTitle = UiKit.text(this, getString(R.string.nothing_playing), 22,
                Theme.color(this, R.color.deck_text), true);
        mediaTitle.setMaxLines(2);
        mediaTitle.setGravity(Gravity.CENTER);
        mediaTitle.setIncludeFontPadding(false);
        mediaTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mediaTitle.setPadding(0, dp(12), 0, dp(4));
        card.addView(mediaTitle, UiKit.fullWidth(this));

        playbackState = UiKit.text(this, getString(R.string.player_idle), 14,
                Theme.color(this, R.color.deck_accent), true);
        playbackState.setGravity(Gravity.CENTER);
        playbackState.setIncludeFontPadding(false);
        card.addView(playbackState, UiKit.fullWidth(this));

        volumeLabel = UiKit.muted(this, "");
        volumeLabel.setGravity(Gravity.CENTER);
        volumeLabel.setPadding(0, dp(8), 0, 0);
        card.addView(volumeLabel, UiKit.fullWidth(this));

        LinearLayout transport = UiKit.row(this);
        transport.setGravity(Gravity.CENTER);
        previous = UiKit.circleButton(this, "\u23EE", 64, 24,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_text));
        previous.setContentDescription(getString(R.string.car_previous_item));
        previous.setOnClickListener(v -> skipToPrevious());
        playPause = UiKit.circleButton(this, "\u25B6", 84, 30,
                Theme.color(this, R.color.deck_accent), Theme.color(this, R.color.deck_accent_dark));
        playPause.setContentDescription(getString(R.string.play));
        playPause.setOnClickListener(v -> togglePlayback());
        next = UiKit.circleButton(this, "\u23ED", 64, 24,
                Theme.color(this, R.color.deck_surface_elevated), Theme.color(this, R.color.deck_text));
        next.setContentDescription(getString(R.string.car_next_item));
        next.setOnClickListener(v -> skipToNext());
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(dp(64), dp(64));
        p1.setMarginEnd(dp(18));
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(dp(84), dp(84));
        p2.setMarginEnd(dp(18));
        transport.addView(previous, p1);
        transport.addView(playPause, p2);
        transport.addView(next, new LinearLayout.LayoutParams(dp(64), dp(64)));
        LinearLayout.LayoutParams transportParams = UiKit.fullWidth(this);
        transportParams.topMargin = dp(24);
        card.addView(transport, transportParams);

        LinearLayout volumeRow = UiKit.row(this);
        volumeDown = UiKit.button(this, "\u2212 " + getString(R.string.remote_volume_short),
                UiKit.ButtonStyle.SECONDARY);
        volumeDown.setContentDescription(getString(R.string.remote_volume_down));
        volumeDown.setOnClickListener(v -> stepVolume(-1));
        volumeUp = UiKit.button(this, "+ " + getString(R.string.remote_volume_short),
                UiKit.ButtonStyle.SECONDARY);
        volumeUp.setContentDescription(getString(R.string.remote_volume_up));
        volumeUp.setOnClickListener(v -> stepVolume(1));
        LinearLayout.LayoutParams v1 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        v1.setMarginEnd(dp(6));
        LinearLayout.LayoutParams v2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        v2.setMarginStart(dp(6));
        volumeRow.addView(volumeDown, v1);
        volumeRow.addView(volumeUp, v2);
        LinearLayout.LayoutParams volumeParams = UiKit.fullWidth(this, 54);
        volumeParams.topMargin = dp(16);
        card.addView(volumeRow, volumeParams);

        stop = UiKit.button(this, getString(R.string.stop), UiKit.ButtonStyle.DANGER);
        stop.setOnClickListener(v -> stopPlayback());
        LinearLayout.LayoutParams stopParams = UiKit.fullWidth(this, 50);
        stopParams.topMargin = dp(14);
        card.addView(stop, stopParams);

        setContentView(screen);
        UiKit.applySystemBarInsets(screen);

        client = new PlaybackClient(this);
        client.connect(controller -> {
            controller.addListener(playerListener);
            readVolume(controller);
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

    private void readVolume(MediaController controller) {
        try {
            controller.getVolume();
            volumeKnown = true;
        } catch (UnsupportedOperationException ignored) {
            volumeKnown = false;
        }
    }

    private void skipToPrevious() {
        MediaController controller = client == null ? null : client.get();
        if (controller != null && controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem();
        }
    }

    private void skipToNext() {
        MediaController controller = client == null ? null : client.get();
        if (controller != null && controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem();
        }
    }

    private void togglePlayback() {
        if (CarSessionState.youtubeActive) {
            CarSessionState.commandYouTube(CarSessionState.youtubeState == 1
                    ? "if (window.player) player.pauseVideo();"
                    : "if (window.player) player.playVideo();");
            return;
        }
        MediaController controller = client == null ? null : client.get();
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        if (controller.isPlaying()) {
            controller.pause();
        } else {
            controller.play();
        }
        render();
    }

    private void stopPlayback() {
        if (CarSessionState.youtubeActive) {
            CarSessionState.commandYouTube("if (window.player) player.stopVideo();");
            CarSessionState.youtubeActive = false;
            CarSessionState.youtubeRequestGeneration++;
        }
        MediaController controller = client == null ? null : client.get();
        if (controller != null) {
            controller.stop();
            controller.clearMediaItems();
        }
        CarSessionState.showPlayer = false;
        render();
    }

    private void stepVolume(int direction) {
        MediaController controller = client == null ? null : client.get();
        if (controller == null || CarSessionState.youtubeActive) {
            return;
        }
        try {
            float current = volumeKnown ? controller.getVolume() : 1f;
            float target = Math.max(0f, Math.min(1f, current + direction * 0.1f));
            controller.setVolume(target);
            volumeKnown = true;
            render();
        } catch (UnsupportedOperationException ignored) {
            volumeKnown = false;
        }
    }

    private void render() {
        if (mediaTitle == null) {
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

        if (CarSessionState.youtubeActive) {
            mediaTitle.setText(CarSessionState.youtubeTitle);
            if (CarSessionState.YOUTUBE_NO_INTERNET.equals(CarSessionState.youtubeError)) {
                playbackState.setText(R.string.youtube_no_internet);
            } else if (!CarSessionState.youtubeError.isEmpty()) {
                playbackState.setText(getString(R.string.youtube_error,
                        CarSessionState.youtubeError));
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
            volumeLabel.setText("");
            playPause.setText(CarSessionState.youtubeState == 1 ? "\u275A\u275A" : "\u25B6");
            setEnabled(playPause, true);
            setEnabled(stop, true);
            setEnabled(previous, false);
            setEnabled(next, false);
            setEnabled(volumeDown, false);
            setEnabled(volumeUp, false);
            return;
        }

        MediaController controller = client == null ? null : client.get();
        if (controller == null) {
            mediaTitle.setText(R.string.player_starting);
            playbackState.setText(R.string.player_connecting);
            volumeLabel.setText("");
            setEnabled(playPause, false);
            setEnabled(stop, false);
            setEnabled(previous, false);
            setEnabled(next, false);
            setEnabled(volumeDown, false);
            setEnabled(volumeUp, false);
            return;
        }

        MediaItem item = controller.getCurrentMediaItem();
        boolean hasItem = item != null;
        if (hasItem) {
            CharSequence title = item.mediaMetadata.title;
            mediaTitle.setText(title == null ? getString(R.string.untitled) : title);
        } else {
            mediaTitle.setText(R.string.nothing_playing);
        }
        if (!hasItem) {
            playbackState.setText(R.string.player_idle);
        } else if (controller.getPlayerError() != null) {
            playbackState.setText(R.string.player_error);
        } else if (controller.getPlaybackState() == Player.STATE_BUFFERING) {
            playbackState.setText(R.string.player_buffering);
        } else if (controller.getPlaybackState() == Player.STATE_ENDED) {
            playbackState.setText(R.string.player_ended);
        } else if (controller.isPlaying()) {
            playbackState.setText(R.string.player_playing);
        } else {
            playbackState.setText(R.string.player_paused);
        }

        float volume = 1f;
        try {
            volume = controller.getVolume();
            volumeKnown = true;
        } catch (UnsupportedOperationException ignored) {
            volumeKnown = false;
        }
        volumeLabel.setText(volumeKnown
                ? getString(R.string.remote_volume, Math.round(volume * 100f)) : "");

        playPause.setText(controller.isPlaying() ? "\u275A\u275A" : "\u25B6");
        setEnabled(playPause, hasItem);
        setEnabled(stop, hasItem);
        setEnabled(previous, hasItem && controller.hasPreviousMediaItem());
        setEnabled(next, hasItem && controller.hasNextMediaItem());
        setEnabled(volumeDown, volumeKnown);
        setEnabled(volumeUp, volumeKnown);
    }

    private void setEnabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.45f);
    }

    private int dp(int value) {
        return UiKit.dp(this, value);
    }
}
