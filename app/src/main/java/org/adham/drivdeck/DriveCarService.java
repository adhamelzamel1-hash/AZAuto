package org.adham.drivdeck;

import android.content.Intent;
import android.os.IBinder;

import com.google.android.apps.auto.sdk.CarActivity;
import com.google.android.apps.auto.sdk.CarActivityService;

public final class DriveCarService extends CarActivityService {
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
            CarSessionState.serviceBound = true;
            CarSessionState.connectionGeneration++;
            CarSessionState.lastCarMessage = "Car service bound";
        }
        return binder;
    }

    @Override
    public void onRebind(Intent intent) {
        super.onRebind(intent);
        CarDiagnostics.log(this, "DriveCarService.onRebind");
        CarSessionState.serviceBound = true;
        CarSessionState.connectionGeneration++;
        CarSessionState.lastCarMessage = "Car service rebound";
    }

    @Override
    public boolean onUnbind(Intent intent) {
        CarDiagnostics.log(this, "DriveCarService.onUnbind");
        CarSessionState.serviceBound = false;
        CarSessionState.carVisible = false;
        CarSessionState.lastCarMessage = "Car service unbound";
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        CarDiagnostics.log(this, "DriveCarService.onDestroy");
        CarSessionState.serviceBound = false;
        CarSessionState.carVisible = false;
        CarSessionState.lastCarMessage = "Car service stopped";
        super.onDestroy();
    }
}
