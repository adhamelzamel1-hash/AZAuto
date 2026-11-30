package org.adham.drivdeck;

import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.function.Consumer;

public final class PlaybackClient {
    private final Context appContext;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ListenableFuture<MediaController> future;
    private MediaController controller;
    private boolean released;

    public PlaybackClient(Context context) {
        appContext = context.getApplicationContext();
    }

    public void connect(Consumer<MediaController> onReady) {
        if (controller != null) {
            onReady.accept(controller);
            return;
        }
        if (future != null || released) {
            return;
        }
        SessionToken token = new SessionToken(appContext,
                new ComponentName(appContext, PlaybackService.class));
        future = new MediaController.Builder(appContext, token).buildAsync();
        future.addListener(() -> {
            if (released) {
                return;
            }
            try {
                controller = future.get();
                onReady.accept(controller);
            } catch (Exception ignored) {
                controller = null;
            }
        }, handler::post);
    }

    public MediaController get() {
        return controller;
    }

    public boolean isConnected() {
        return controller != null;
    }

    public void release() {
        released = true;
        if (future != null) {
            MediaController.releaseFuture(future);
        }
        controller = null;
        future = null;
    }
}
