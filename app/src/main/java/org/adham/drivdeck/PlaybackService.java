package org.adham.drivdeck;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.exoplayer.video.VideoRendererEventListener;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import java.io.IOException;
import java.util.ArrayList;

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

    private static final float DUCK_FACTOR = 0.25f;
    /**
     * How long the picture is allowed to stay behind the sound after a channel opens. The player's
     * own five seconds is what a head unit decoder spends showing a voice with the wrong lips on
     * it, so the picture is told to catch up inside just over a second.
     */
    private static final long VIDEO_JOINING_MS = 1200L;

    private static volatile PlaybackService instance;

    private ExoPlayer player;
    private long sleepAtMillis;
    private MediaSession session;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private boolean hasFocus;
    private boolean transientPause;
    private boolean ducked;
    private float volumeBeforeDuck = 1f;
    private int focusAttempts;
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
    private final Runnable sleepRunnable = () -> {
        sleepAtMillis = 0L;
        if (player != null && player.isPlaying()) {
            player.pause();
        }
        CarSessionState.lastCarMessage = getString(R.string.playback_sleep_done);
    };
    private final Runnable focusRetry = () -> {
        if (!needsFocus()) {
            return;
        }
        ensureFocus();
    };
    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                handler.removeCallbacks(focusRetry);
                focusAttempts = 0;
                hasFocus = true;
                takeFocusBack();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                hasFocus = false;
                if (wantsPlayback()) {
                    transientPause = true;
                    player.pause();
                    // A head unit that borrows the sound for its own prompt does not always say
                    // it gave it back, so the pause is asked about rather than waited for.
                    focusAttempts = 0;
                    askForFocusAgain();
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
                if (!wantsPlayback()) {
                    break;
                }
                if (CarConnectionState.isConnected(PlaybackService.this)) {
                    Log.d(TAG, "focus stolen while playing on car, asking again");
                    focusAttempts = 0;
                    askForFocusAgain();
                } else {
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
                focusAttempts = 0;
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

        @Override
        public void onTracksChanged(Tracks tracks) {
            applyTrackPreferences(tracks);
        }
    };

    /**
     * Diagnostics only: playback state number, whether it is playing, and the item title. Returns
     * null when the service was never started, so reading it never wakes playback just to look.
     */
    static String[] diagnosticsSnapshot() {
        PlaybackService service = instance;
        if (service == null || service.player == null) {
            return null;
        }
        ExoPlayer player = service.player;
        String title = "";
        MediaItem item = player.getCurrentMediaItem();
        if (item != null && item.mediaMetadata != null && item.mediaMetadata.title != null) {
            title = item.mediaMetadata.title.toString();
        }
        return new String[]{String.valueOf(player.getPlaybackState()),
                String.valueOf(player.isPlaying()), title};
    }

    /**
     * Re-applies the viewer's language, speed and remembered track choices to the live player,
     * so a change made on the phone takes effect without restarting the stream.
     */
    public static void refreshPreferences() {
        PlaybackService service = instance;
        if (service == null || service.player == null) {
            return;
        }
        service.applyPlaybackPreferences();
        service.applyTrackPreferences(service.player.getCurrentTracks());
    }

    private void applyPlaybackPreferences() {
        if (player == null) {
            return;
        }
        TrackSelectionParameters.Builder build = player.getTrackSelectionParameters().buildUpon();
        String audio = PlaybackPrefs.audioLanguage(this);
        if (audio.isEmpty()) {
            build.setPreferredAudioLanguage(null);
        } else {
            build.setPreferredAudioLanguage(audio);
        }
        String text = PlaybackPrefs.textLanguage(this);
        if (text.isEmpty()) {
            build.setPreferredTextLanguage(null);
        } else {
            build.setPreferredTextLanguage(text);
        }
        TrackSelectionParameters desired = build.build();
        if (!desired.equals(player.getTrackSelectionParameters())) {
            player.setTrackSelectionParameters(desired);
        }
        player.setPlaybackSpeed(PlaybackPrefs.playbackSpeed(this));
    }

    /**
     * Layers the global language preferences, the per-title remembered picks and a remembered
     * "subtitles off" onto the current track groups. Only calls the player when something moved,
     * because the call itself triggers another onTracksChanged.
     */
    private void applyTrackPreferences(Tracks tracks) {
        if (player == null || tracks == null) {
            return;
        }
        MediaItem current = player.getCurrentMediaItem();
        String mediaId = current == null || current.mediaId == null ? "" : current.mediaId;
        String audioKey = PlaybackPrefs.rememberedTrack(this, mediaId, true);
        String textKey = PlaybackPrefs.rememberedTrack(this, mediaId, false);
        boolean subtitlesOff = TrackMemory.OFF.equals(textKey);

        TrackSelectionParameters.Builder build = player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitlesOff);
        String audioPref = PlaybackPrefs.audioLanguage(this);
        if (audioPref.isEmpty()) {
            build.setPreferredAudioLanguage(null);
        } else {
            build.setPreferredAudioLanguage(audioPref);
        }
        String textPref = PlaybackPrefs.textLanguage(this);
        if (textPref.isEmpty()) {
            build.setPreferredTextLanguage(null);
        } else {
            build.setPreferredTextLanguage(textPref);
        }
        TrackGroup audioGroup = audioKey.isEmpty() || TrackMemory.OFF.equals(audioKey)
                ? null : matchingGroup(tracks, C.TRACK_TYPE_AUDIO, audioKey);
        if (audioGroup != null) {
            build.addOverride(new TrackSelectionOverride(audioGroup, 0));
        }
        TrackGroup textGroup = textKey.isEmpty() || subtitlesOff
                ? null : matchingGroup(tracks, C.TRACK_TYPE_TEXT, textKey);
        if (textGroup != null) {
            build.addOverride(new TrackSelectionOverride(textGroup, 0));
        }
        TrackSelectionParameters desired = build.build();
        if (!desired.equals(player.getTrackSelectionParameters())) {
            player.setTrackSelectionParameters(desired);
        }
    }

    private static TrackGroup matchingGroup(Tracks tracks, int type, String key) {
        int indexInType = 0;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != type) {
                continue;
            }
            String candidate = TrackMemory.keyFor(group.getTrackFormat(0).language, indexInType);
            indexInType++;
            if (group.isSupported() && candidate.equals(key)) {
                return group.getMediaTrackGroup();
            }
        }
        return null;
    }

    /**
     * Pauses the player once the timer runs out. Returns false when the playback service is
     * not running, so the caller can say so instead of showing a timer that never fires.
     */
    public static boolean scheduleSleep(int minutes) {
        PlaybackService service = instance;
        long delay = PlaybackPolicy.sleepMillis(minutes);
        if (service == null || delay <= 0L) {
            return false;
        }
        service.handler.removeCallbacks(service.sleepRunnable);
        service.sleepAtMillis = SystemClock.elapsedRealtime() + delay;
        service.handler.postDelayed(service.sleepRunnable, delay);
        return true;
    }

    public static void cancelSleep() {
        PlaybackService service = instance;
        if (service == null) {
            return;
        }
        service.handler.removeCallbacks(service.sleepRunnable);
        service.sleepAtMillis = 0L;
    }

    public static long sleepRemainingMs() {
        PlaybackService service = instance;
        if (service == null || service.sleepAtMillis <= 0L) {
            return 0L;
        }
        return Math.max(0L, service.sleepAtMillis - SystemClock.elapsedRealtime());
    }

    /**
     * Bounded retry for network drops. Standard defers completely to the player's own policy,
     * so nothing changes until the viewer picks another recovery level.
     */
    private final class RetryPolicy extends DefaultLoadErrorHandlingPolicy {
        private final DefaultLoadErrorHandlingPolicy stock = new DefaultLoadErrorHandlingPolicy();

        @Override
        public int getMinimumLoadableRetryCount(int dataType) {
            String mode = PlaybackPrefs.retryMode(PlaybackService.this);
            if (PlaybackPrefs.RETRY_STANDARD.equals(mode)) {
                return stock.getMinimumLoadableRetryCount(dataType);
            }
            return PlaybackPolicy.retryCount(mode);
        }

        @Override
        public long getRetryDelayMsFor(LoadErrorHandlingPolicy.LoadErrorInfo loadErrorInfo) {
            String mode = PlaybackPrefs.retryMode(PlaybackService.this);
            if (PlaybackPrefs.RETRY_STANDARD.equals(mode)) {
                return stock.getRetryDelayMsFor(loadErrorInfo);
            }
            if (!(loadErrorInfo.exception instanceof IOException)) {
                return C.TIME_UNSET;
            }
            long delay = PlaybackPolicy.retryDelayMs(mode, loadErrorInfo.errorCount);
            return delay < 0L ? C.TIME_UNSET : delay;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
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
                    .setAcceptsDelayedFocusGain(true)
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(focusListener, handler)
                    .build();
        }
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(dataSourceFactory);
        sources.setLoadErrorHandlingPolicy(new RetryPolicy());
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(sources)
                .setRenderersFactory(new CarVideoRenderersFactory(this))
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(), false)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.addListener(playerListener);
        applyPlaybackPreferences();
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
        if (instance == this) {
            instance = null;
        }
        sleepAtMillis = 0L;
        handler.removeCallbacks(sleepRunnable);
        handler.removeCallbacks(connectionWatchdog);
        handler.removeCallbacks(focusRetry);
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
        Log.d(TAG, "request focus: " + result + " attempt " + focusAttempts);
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            askForFocusAgain();
            return;
        }
        handler.removeCallbacks(focusRetry);
        focusAttempts = 0;
        hasFocus = true;
        takeFocusBack();
    }

    /**
     * A refused request is not the end of it. A head unit is often still handing the stream over
     * when the first play is asked for, or is holding it for its own message, so the ask is
     * repeated on a short ladder instead of leaving the picture running without a sound.
     */
    private void askForFocusAgain() {
        long delay = PlaybackPolicy.focusRetryDelayMs(focusAttempts + 1);
        if (delay < 0) {
            Log.d(TAG, "no sound to ask for after " + focusAttempts + " tries");
            return;
        }
        focusAttempts++;
        handler.removeCallbacks(focusRetry);
        handler.postDelayed(focusRetry, delay);
    }

    /** Sound is wanted and has not been handed back yet. */
    private boolean needsFocus() {
        return player != null && (wantsPlayback() || transientPause);
    }

    /** Whatever a loss or a duck took away comes back: the level, then the playing. */
    private void takeFocusBack() {
        if (player == null) {
            return;
        }
        if (ducked) {
            ducked = false;
            player.setVolume(volumeBeforeDuck);
        }
        if (transientPause) {
            transientPause = false;
            player.play();
        }
    }

    private void abandonFocus() {
        handler.removeCallbacks(focusRetry);
        if (hasFocus && focusRequest != null && audioManager != null) {
            audioManager.abandonAudioFocusRequest(focusRequest);
        }
        hasFocus = false;
        if (ducked && player != null) {
            ducked = false;
            player.setVolume(volumeBeforeDuck);
        }
    }

    /** The player's own video renderers, with a shorter window for staying behind the sound. */
    private static final class CarVideoRenderersFactory extends DefaultRenderersFactory {
        CarVideoRenderersFactory(Context context) {
            super(context);
        }

        @Override
        protected void buildVideoRenderers(Context context, int decoderReuseBehavior,
                                           MediaCodecSelector selector, boolean decoderFallback,
                                           Handler eventHandler,
                                           VideoRendererEventListener listener,
                                           long allowedVideoJoiningTimeMs,
                                           ArrayList<Renderer> out) {
            super.buildVideoRenderers(context, decoderReuseBehavior, selector, decoderFallback,
                    eventHandler, listener, VIDEO_JOINING_MS, out);
        }
    }
}
