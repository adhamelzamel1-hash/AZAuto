package org.adham.drivdeck;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.HashMap;
import java.util.Locale;

/**
 * The phone's GPS used as the car's speedometer. A projected app is not allowed to read the
 * vehicle speed property, but the phone rides along, so a fix is the number the dashboard shows a
 * moment later.
 */
public final class CarMotion implements CarSceneView.SpeedSource {
    /** How often the device is asked for a fix. GPS reports once a second anyway. */
    private static final long INTERVAL_MS = 1_000L;
    /** A fix older than this means the phone stopped reporting, so the scene treats it as parked. */
    private static final long STALE_MS = 8_000L;
    /** How often a receiver that went quiet is nudged to register again; doubles up to the cap. */
    private static final long WATCH_MS = 10_000L;
    private static final long WATCH_MAX_MS = 60_000L;
    /** One diagnostic line every this often, so a drive can be read back afterwards. */
    private static final long SAMPLE_MS = 10_000L;

    private final Context context;
    private final LocationListener fix = this::onFix;
    /** Each provider keeps its own last fix, so a mirror cannot be measured against another's. */
    private final HashMap<String, Location> lastByProvider = new HashMap<>();
    private final Handler watch = new Handler(Looper.getMainLooper());
    private final Runnable check = this::checkAlive;
    private LocationManager manager;
    private double lastKmh;
    private double lastLatitude = Double.NaN;
    private double lastLongitude = Double.NaN;
    private FixListener fixListener;
    private long lastFixAt;
    private long lastSampleAt;
    private long nextCheck = WATCH_MS;
    private int reRegisters;
    private boolean running;

    /** Told where the phone is on every fix, for whoever needs the position and not just the speed. */
    public interface FixListener {
        void onFix(double latitude, double longitude);
    }

    public CarMotion(Context context) {
        this.context = context;
    }

    public void setFixListener(FixListener listener) {
        fixListener = listener;
    }

    /** The place of the latest fix, or NaN before the first one arrives. */
    public double latitude() {
        return lastLatitude;
    }

    public double longitude() {
        return lastLongitude;
    }

    public static boolean available(Context context) {
        return PhoneLocation.hasPermission(context);
    }

    /**
     * Starts reporting. Without a location permission nothing happens and the scene cruises, and a
     * permission revoked mid-drive is caught below.
     */
    @android.annotation.SuppressLint("MissingPermission")
    public void start() {
        if (running || !available(context)) {
            return;
        }
        manager = context.getSystemService(LocationManager.class);
        if (manager == null) {
            return;
        }
        running = true;
        reRegisters = 0;
        lastSampleAt = 0;
        nextCheck = WATCH_MS;
        register();
        watch.postDelayed(check, WATCH_MS);
        CarDiagnostics.log(context, "motion start");
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void register() {
        for (String provider : new String[]{LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try {
                manager.requestLocationUpdates(provider, INTERVAL_MS, 0f, fix,
                        Looper.getMainLooper());
            } catch (Exception error) {
                // A provider the device does not have, or a request refused while hidden.
            }
        }
    }

    /**
     * A car screen that is hidden but never stopped loses its location request on some phones, and
     * a listener that was silently dropped reads exactly like a parked car. Only a receiver that
     * used to report and then went quiet is re-armed: one that has never fixed yet is a cold start,
     * and re-registering it would keep restarting the search.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private void checkAlive() {
        if (!running) {
            return;
        }
        if (lastFixAt != 0 && !hasFix()) {
            try {
                manager.removeUpdates(fix);
            } catch (Exception error) {
                // Already gone.
            }
            lastByProvider.clear();
            register();
            reRegisters++;
            nextCheck = Math.min(WATCH_MAX_MS, nextCheck * 2);
        } else {
            nextCheck = WATCH_MS;
        }
        watch.postDelayed(check, nextCheck);
    }

    /** The car screen is in front again, so a lost receiver is re-armed now instead of after a wait. */
    public void wake() {
        if (!running) {
            return;
        }
        watch.removeCallbacks(check);
        nextCheck = WATCH_MS;
        if (lastFixAt != 0 && !hasFix()) {
            watch.post(check);
        } else {
            watch.postDelayed(check, WATCH_MS);
        }
    }

    public void stop() {
        boolean wasRunning = running;
        watch.removeCallbacks(check);
        if (manager != null) {
            try {
                manager.removeUpdates(fix);
            } catch (Exception error) {
                // Already gone.
            }
        }
        manager = null;
        lastByProvider.clear();
        running = false;
        lastKmh = 0;
        lastLatitude = Double.NaN;
        lastLongitude = Double.NaN;
        fixListener = null;
        lastFixAt = 0;
        reRegisters = 0;
        nextCheck = WATCH_MS;
        if (wasRunning) {
            CarDiagnostics.log(context, "motion stop");
        }
    }

    @Override
    public double kmh() {
        if (lastFixAt == 0 || SystemClock.elapsedRealtime() - lastFixAt > STALE_MS) {
            return 0;
        }
        return lastKmh;
    }

    /** True while a fresh fix is arriving, so the screen can say the reading is live. */
    @Override
    public boolean hasFix() {
        return lastFixAt != 0 && SystemClock.elapsedRealtime() - lastFixAt <= STALE_MS;
    }

    private void onFix(Location location) {
        if (!Double.isNaN(location.getLatitude()) && !Double.isNaN(location.getLongitude())) {
            lastLatitude = location.getLatitude();
            lastLongitude = location.getLongitude();
            if (fixListener != null) {
                fixListener.onFix(lastLatitude, lastLongitude);
            }
        }
        String provider = location.getProvider() == null ? "" : location.getProvider();
        Location before = lastByProvider.get(provider);
        lastByProvider.put(provider, location);
        if (before == null || before.getTime() == location.getTime()) {
            return;
        }
        double kmh = speedOf(before, location);
        if (Double.isNaN(kmh)) {
            return;
        }
        lastKmh = CarSpeedPrefs.corrected(CarSpeedPrefs.withDeadband(kmh),
                CarSpeedPrefs.offset(context));
        long now = SystemClock.elapsedRealtime();
        lastFixAt = now;
        nextCheck = WATCH_MS;
        if (reRegisters > 0) {
            CarDiagnostics.log(context, "motion fixes resumed after " + reRegisters
                    + " re-register attempt(s)");
            reRegisters = 0;
        }
        if (now - lastSampleAt >= SAMPLE_MS) {
            lastSampleAt = now;
            CarDiagnostics.log(context, String.format(Locale.US, "motion %s kmh=%.0f",
                    provider, lastKmh));
        }
    }

    /** The receiver reports speed directly; a fix without it is measured from the same provider. */
    private static double speedOf(Location before, Location after) {
        if (after.hasSpeed()) {
            return CarSpeedPrefs.kmh(after.getSpeed());
        }
        float[] metres = new float[1];
        Location.distanceBetween(before.getLatitude(), before.getLongitude(),
                after.getLatitude(), after.getLongitude(), metres);
        long millis = after.getTime() - before.getTime();
        return millis <= 0 ? Double.NaN : metres[0] * 3600.0 / millis;
    }
}
