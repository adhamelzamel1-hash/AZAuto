package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.Manifest;
import android.content.pm.PackageManager;

import java.util.Calendar;

/**
 * Today's step count, from the system pedometer. The sensor reports the steps taken since the phone
 * booted, so the first reading of each calendar day becomes the baseline the rest are measured from.
 */
final class StepTracker implements SensorEventListener {
    private static final String KEY_DAY = "steps_day";
    private static final String KEY_BASE = "steps_base";

    private final SharedPreferences prefs;
    private final Runnable onUpdate;
    private final SensorManager sensors;
    private final Sensor pedometer;
    private boolean listening;

    StepTracker(Context context, Runnable onUpdate) {
        this.onUpdate = onUpdate;
        prefs = context.getSharedPreferences("car_clock", Context.MODE_PRIVATE);
        SensorManager manager = null;
        Sensor found = null;
        try {
            manager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
            if (manager != null) {
                found = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
            }
        } catch (Exception ignored) {
        }
        sensors = manager;
        pedometer = found;
    }

    /** Starts listening only when the phone will actually hand the count over. */
    void start(Context context) {
        if (listening || sensors == null || pedometer == null) {
            return;
        }
        if (context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            listening = sensors.registerListener(this, pedometer, SensorManager.SENSOR_DELAY_NORMAL);
        } catch (Exception ignored) {
            listening = false;
        }
    }

    void stop() {
        if (!listening) {
            return;
        }
        listening = false;
        try {
            sensors.unregisterListener(this);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        long counter = (long) event.values[0];
        long today = WatchData.epochDay(Calendar.getInstance().getTimeInMillis());
        long storedDay = prefs.getLong(KEY_DAY, -1);
        long base = storedDay == today ? prefs.getLong(KEY_BASE, counter) : counter;
        prefs.edit().putLong(KEY_DAY, today).putLong(KEY_BASE, base).apply();
        WatchData.publishSteps(WatchData.stepsForDay(counter, base));
        if (onUpdate != null) {
            onUpdate.run();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
