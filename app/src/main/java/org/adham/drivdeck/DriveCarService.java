package org.adham.drivdeck;

import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import com.google.android.apps.auto.sdk.CarActivity;
import com.google.android.apps.auto.sdk.CarActivityService;

public final class DriveCarService extends CarActivityService {
    private static final long AUTO_START_DELAY_MS = 1_200;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoStart = () -> {
        if (!AutoStart.isEnabled(this) || CarSessionState.carVisible) {
            return;
        }
        new CarProjectionLauncher(this, DriveCarActivity.class).start((success, status) -> {
            CarDiagnostics.log(this, "auto-start " + status);
            if (success) {
                CarSessionState.lastCarMessage = "Auto-started on connection";
            }
        });
    };

    @Override
    public void onCreate() {
        super.onCreate();
        CarDiagnostics.log(this, "DriveCarService.onCreate");
    }

    @Override
    public Class<? extends CarActivity> getCarActivity() {
        CarDiagnostics.log(this, "DriveCarService.getCarActivity -> DriveCarActivity");
        return DriveCarActivity.class;
    }

    @Override
    public IBinder onBind(Intent intent) {
        IBinder binder = super.onBind(intent);
        CarDiagnostics.log(this, "DriveCarService.onBind action="
                + (intent == null ? "null" : intent.getAction()) + " binder="
                + (binder == null ? "null" : "ok"));
        if (binder != null) {
            boolean newSession = !CarSessionState.serviceBound;
            CarSessionState.serviceBound = true;
            CarSessionState.connectionGeneration++;
            CarSessionState.lastCarMessage = "Car service bound";
            if (newSession) {
                DiagnosticsStore.noteBound(this);
                scheduleAutoStart();
            }
        }
        return binder;
    }

    @Override
    public void onRebind(Intent intent) {
        super.onRebind(intent);
        CarDiagnostics.log(this, "DriveCarService.onRebind");
        boolean newSession = !CarSessionState.serviceBound;
        CarSessionState.serviceBound = true;
        CarSessionState.connectionGeneration++;
        CarSessionState.lastCarMessage = "Car service rebound";
        if (newSession) {
            DiagnosticsStore.noteBound(this);
            scheduleAutoStart();
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        CarDiagnostics.log(this, "DriveCarService.onUnbind");
        handler.removeCallbacks(autoStart);
        CarSessionState.serviceBound = false;
        CarSessionState.carVisible = false;
        CarSessionState.lastCarMessage = "Car service unbound";
        DiagnosticsStore.noteUnbound(this);
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        CarDiagnostics.log(this, "DriveCarService.onDestroy");
        handler.removeCallbacks(autoStart);
        CarSessionState.serviceBound = false;
        CarSessionState.carVisible = false;
        CarSessionState.lastCarMessage = "Car service stopped";
        DiagnosticsStore.noteUnbound(this);
        super.onDestroy();
    }

    private void scheduleAutoStart() {
        if (!AutoStart.isEnabled(this)) {
            return;
        }
        handler.removeCallbacks(autoStart);
        handler.postDelayed(autoStart, AUTO_START_DELAY_MS);
    }
}
