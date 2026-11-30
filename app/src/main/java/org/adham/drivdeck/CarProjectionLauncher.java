package org.adham.drivdeck;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import android.support.car.Car;
import android.support.car.CarConnectionCallback;

import com.google.android.apps.auto.sdk.service.CarFirstPartyManager;

public final class CarProjectionLauncher {
    public interface Callback {
        void onResult(boolean success, String status);
    }

    private static final long TIMEOUT_MS = 8_000;
    private static final long RETRY_MS = 250;

    private final Context context;
    private final Class<?> carActivityClass;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Intent intent;
    private final Runnable retry = this::connect;
    private final Runnable timeout = () -> finish(false, "timeout");

    private Car car;
    private Callback callback;
    private long deadline;
    private boolean finished;

    public CarProjectionLauncher(Context context, Class<?> carActivityClass) {
        this.context = context.getApplicationContext();
        this.carActivityClass = carActivityClass;
        intent = new Intent(Intent.ACTION_MAIN);
        intent.setComponent(new ComponentName(this.context, carActivityClass));
        intent.addCategory("com.google.android.gms.car.category.CATEGORY_PROJECTION");
        intent.putExtra("android.intent.extra.PACKAGE_NAME", this.context.getPackageName());
    }

    public void start(Callback callback) {
        this.callback = callback;
        deadline = System.currentTimeMillis() + TIMEOUT_MS;
        handler.postDelayed(timeout, TIMEOUT_MS);
        connect();
    }

    private void connect() {
        if (finished) {
            return;
        }
        if (System.currentTimeMillis() >= deadline) {
            finish(false, "timeout");
            return;
        }
        disconnectCar();
        try {
            car = Car.createCar(context, new CarConnectionCallback() {
                @Override
                public void onConnected(Car connectedCar) {
                    if (!finished && connectedCar == car) {
                        launch(connectedCar);
                    }
                }

                @Override
                public void onDisconnected(Car disconnectedCar) {
                    if (!finished && disconnectedCar == car) {
                        car = null;
                        handler.postDelayed(retry, RETRY_MS);
                    }
                }
            });
            if (car == null) {
                finish(false, "unavailable");
                return;
            }
            car.connect();
        } catch (SecurityException error) {
            finish(false, "denied");
        } catch (RuntimeException | LinkageError error) {
            finish(false, "unavailable");
        }
    }

    private void launch(Car connectedCar) {
        try {
            Object manager = connectedCar.getCarManager("car_1p");
            if (!(manager instanceof CarFirstPartyManager)) {
                finish(false, "unavailable");
                return;
            }
            ((CarFirstPartyManager) manager).startCarActivity(intent);
            finish(true, "started");
        } catch (Exception error) {
            finish(false, "failed");
        }
    }

    private void finish(boolean success, String status) {
        if (finished) {
            return;
        }
        finished = true;
        handler.removeCallbacks(retry);
        handler.removeCallbacks(timeout);
        disconnectCar();
        Callback listener = callback;
        callback = null;
        if (listener != null) {
            listener.onResult(success, status);
        }
    }

    private void disconnectCar() {
        Car previous = car;
        car = null;
        if (previous != null) {
            try {
                previous.disconnect();
            } catch (RuntimeException | LinkageError ignored) {
            }
        }
    }
}
