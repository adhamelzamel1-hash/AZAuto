package org.adham.drivdeck;

import android.app.PendingIntent;
import android.content.Intent;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

@OptIn(markerClass = UnstableApi.class)
public final class PlaybackService extends MediaSessionService {
    private static final String TAG = "AZFocus";
    /** Lets the car activity decide what next/previous mean for its own queue. */
    public interface SkipHandler {
        void skip(int direction);
    }

    private static volatile Object skipOwner;
    private static volatile SkipHandler skipHandler;

    public static void setSkipHandler(Object owner, SkipHandler handler) {
        skipOwner = owner;
        skipHandler = handler;
    }

    public static void clearSkipHandler(Object owner) {
        if (skipOwner == owner) {
            skipOwner = null;
            skipHandler = null;
        }
    }

    private boolean dispatchSkip(int direction) {
        SkipHandler handler = skipHandler;
        if (handler != null && player != null && player.getMediaItemCount() > 1) {
            handler.skip(direction);
            return true;
        }
        return false;
    }

    private static final long RECLAIM_DELAY_MS = 400;
    private static final int MAX_RECLAIMS = 6;
    private static final float DUCK_FACTOR = 0.25f;

    private ExoPlayer player;
    private MediaSession session;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private boolean hasFocus;
    private boolean transientPause;
    private boolean ducked;
    private float volumeBeforeDuck = 1f;
    private int reclaims;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable connectionWatchdog = new Runnable() {
        @Override
        public void run() {
            if (player != null && player.isPlaying()
                    && !CarConnectionState.isConnected(PlaybackService.this)) {
                player.pause();
                CarSessionState.carVisible = false;
            }
            handler.postDelayed(this, 1000);
        }
    };
    private final Runnable reclaim = () -> {
        if (!wantsPlayback()) {
            return;
        }
        if (!CarConnectionState.isConnected(PlaybackService.this) || reclaims >= MAX_RECLAIMS) {
            player.pause();
            return;
        }
        reclaims++;
        int result = audioManager.requestAudioFocus(focusRequest);
        Log.d(TAG, "reclaim focus: " + result + " attempt " + reclaims);
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            hasFocus = true;
        } else {
            player.pause();
        }
    };
    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                hasFocus = true;
                if (ducked) {
                    ducked = false;
                    player.setVolume(volumeBeforeDuck);
                }
                if (transientPause) {
                    transientPause = false;
                    player.play();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                hasFocus = false;
                if (wantsPlayback()) {
                    transientPause = true;
                    player.pause();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (!ducked) {
                    ducked = true;
                    volumeBeforeDuck = player.getVolume();
                    player.setVolume(volumeBeforeDuck * DUCK_FACTOR);
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                hasFocus = false;
                if (wantsPlayback() && CarConnectionState.isConnected(PlaybackService.this)) {
                    Log.d(TAG, "focus stolen while playing on car, reclaiming");
                    handler.removeCallbacks(reclaim);
                    handler.postDelayed(reclaim, RECLAIM_DELAY_MS);
                } else if (wantsPlayback()) {
                    transientPause = false;
                    player.pause();
                }
                break;
        }
    };
    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
            if (playWhenReady) {
                reclaims = 0;
                transientPause = false;
                ensureFocus();
            } else if (!transientPause) {
                abandonFocus();
            }
        }

        @Override
        public void onPlaybackStateChanged(int playbackState) {
            if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) {
                abandonFocus();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent("AZAuto/0.4 (Android)")
                .setAllowCrossProtocolRedirects(false);
        DefaultDataSource.Factory dataSourceFactory = new DefaultDataSource.Factory(
                this, httpFactory);
        audioManager = getSystemService(AudioManager.class);
        if (audioManager != null) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build())
                    .setAcceptsDelayedFocusGain(false)
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(focusListener, handler)
                    .build();
        }
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(dataSourceFactory))
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(), false)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.addListener(playerListener);
        PendingIntent openApp = PendingIntent.getActivity(
                this,
                0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        session = new MediaSession.Builder(this, new androidx.media3.common.ForwardingPlayer(player) {
            @Override
            public Player.Commands getAvailableCommands() {
                // Keep next/previous advertised even while an item is buffering or failed,
                // so the steering wheel can skip past a broken channel.
                return super.getAvailableCommands().buildUpon()
                        .remove(Player.COMMAND_SEEK_BACK)
                        .remove(Player.COMMAND_SEEK_FORWARD)
                        .add(Player.COMMAND_SEEK_TO_NEXT)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .build();
            }

            @Override
            public void seekToNext() {
                if (!dispatchSkip(1)) {
                    super.seekToNext();
                }
            }

            @Override
            public void seekToNextMediaItem() {
                if (!dispatchSkip(1)) {
                    super.seekToNextMediaItem();
                }
            }

            @Override
            public void seekToPrevious() {
                if (!dispatchSkip(-1)) {
                    super.seekToPrevious();
                }
            }

            @Override
            public void seekToPreviousMediaItem() {
                if (!dispatchSkip(-1)) {
                    super.seekToPreviousMediaItem();
                }
            }
        })
                .setSessionActivity(openApp)
                .build();
        handler.post(connectionWatchdog);
    }

    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(connectionWatchdog);
        handler.removeCallbacks(reclaim);
        if (player != null) {
            player.removeListener(playerListener);
        }
        abandonFocus();
        if (session != null) {
            session.release();
        }
        if (player != null) {
            player.release();
        }
        super.onDestroy();
    }

    private boolean wantsPlayback() {
        if (player == null) {
            return false;
        }
        int state = player.getPlaybackState();
        return player.getPlayWhenReady()
                && state != Player.STATE_IDLE
                && state != Player.STATE_ENDED;
    }

    private void ensureFocus() {
        if (hasFocus || focusRequest == null || audioManager == null) {
            return;
        }
        int result = audioManager.requestAudioFocus(focusRequest);
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            hasFocus = true;
        }
    }

    private void abandonFocus() {
        handler.removeCallbacks(reclaim);
        if (hasFocus && focusRequest != null && audioManager != null) {
            audioManager.abandonAudioFocusRequest(focusRequest);
        }
        hasFocus = false;
        if (ducked && player != null) {
            ducked = false;
            player.setVolume(volumeBeforeDuck);
        }
    }
}
