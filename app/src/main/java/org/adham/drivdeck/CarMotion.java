package org.adham.drivdeck;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.SystemClock;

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

    private final Context context;
    private final LocationListener fix = this::onFix;
    /** Each provider keeps its own last fix, so a mirror cannot be measured against another's. */
    private final java.util.HashMap<String, Location> lastByProvider = new java.util.HashMap<>();
    private LocationManager manager;
    private double lastKmh;
    private long lastFixAt;
    private boolean running;

    public CarMotion(Context context) {
        this.context = context;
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
        for (String provider : new String[]{LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try {
                manager.requestLocationUpdates(provider, INTERVAL_MS, 0f, fix,
                        android.os.Looper.getMainLooper());
            } catch (Exception error) {
                // A provider the device does not have, or a permission revoked mid-drive.
            }
        }
    }

    public void stop() {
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
        lastFixAt = 0;
    }

    @Override
    public double kmh() {
        if (lastFixAt == 0 || SystemClock.elapsedRealtime() - lastFixAt > STALE_MS) {
            return 0;
        }
        return lastKmh;
    }

    /** True while a fresh fix is arriving, so the screen can say the reading is live. */
    public boolean hasFix() {
        return lastFixAt != 0 && SystemClock.elapsedRealtime() - lastFixAt <= STALE_MS;
    }

    private void onFix(Location location) {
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
        lastFixAt = SystemClock.elapsedRealtime();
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
