package org.adham.drivdeck;

import android.content.Intent;
import android.os.IBinder;

import com.google.android.apps.auto.sdk.CarActivity;
import com.google.android.apps.auto.sdk.CarActivityService;

public final class DriveCarService extends CarActivityService {
    @Override
    public Class<? extends CarActivity> getCarActivity() {
        return DriveCarActivity.class;
    }

    @Override
    public IBinder onBind(Intent intent) {
        IBinder binder = super.onBind(intent);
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
        CarSessionState.serviceBound = true;
        CarSessionState.connectionGeneration++;
        CarSessionState.lastCarMessage = "Car service rebound";
    }

    @Override
    public boolean onUnbind(Intent intent) {
        CarSessionState.serviceBound = false;
        CarSessionState.carVisible = false;
        CarSessionState.lastCarMessage = "Car service unbound";
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        CarSessionState.serviceBound = false;
        CarSessionState.carVisible = false;
        CarSessionState.lastCarMessage = "Car service stopped";
        super.onDestroy();
    }
}
