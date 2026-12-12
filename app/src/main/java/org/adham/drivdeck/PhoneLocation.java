package org.adham.drivdeck;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Criteria;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PhoneLocation {
    public interface Callback {
        void onLocation(double latitude, double longitude);

        void onError(int messageResource);
    }

    private PhoneLocation() {
    }

    public static boolean hasPermission(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void getCurrent(Context context, Executor executor, Handler main,
                                  Callback callback) {
        if (!hasPermission(context)) {
            main.post(() -> callback.onError(R.string.weather_location_permission));
            return;
        }
        LocationManager manager = context.getSystemService(LocationManager.class);
        if (manager == null) {
            main.post(() -> callback.onError(R.string.weather_location_disabled));
            return;
        }

        Location fallback = latestKnownLocation(manager);
        if (fallback != null && System.currentTimeMillis() - fallback.getTime()
                < TimeUnit.HOURS.toMillis(2)) {
            deliver(main, callback, fallback);
            return;
        }

        boolean networkEnabled = manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        boolean gpsEnabled = manager.isProviderEnabled(LocationManager.GPS_PROVIDER);
        if (!networkEnabled && !gpsEnabled) {
            if (fallback != null) {
                deliver(main, callback, fallback);
            } else {
                main.post(() -> callback.onError(R.string.weather_location_disabled));
            }
            return;
        }

        String provider;
        if (networkEnabled) {
            provider = LocationManager.NETWORK_PROVIDER;
        } else if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            provider = LocationManager.GPS_PROVIDER;
        } else {
            if (fallback != null) {
                deliver(main, callback, fallback);
            } else {
                main.post(() -> callback.onError(R.string.weather_location_permission));
            }
            return;
        }

        Criteria criteria = new Criteria();
        criteria.setAccuracy(Criteria.ACCURACY_COARSE);
        AtomicBoolean finished = new AtomicBoolean();
        Runnable timeout = () -> {
            if (finished.compareAndSet(false, true)) {
                if (fallback != null) {
                    deliver(main, callback, fallback);
                } else {
                    main.post(() -> callback.onError(R.string.weather_location_timeout));
                }
            }
        };
        main.postDelayed(timeout, 12_000);
        try {
            manager.getCurrentLocation(provider, null, executor, location -> main.post(() -> {
                if (finished.compareAndSet(false, true)) {
                    main.removeCallbacks(timeout);
                    if (location != null) {
                        deliver(main, callback, location);
                    } else if (fallback != null) {
                        deliver(main, callback, fallback);
                    } else {
                        main.post(() -> callback.onError(R.string.weather_location_timeout));
                    }
                }
            }));
        } catch (SecurityException error) {
            finished.set(true);
            main.removeCallbacks(timeout);
            main.post(() -> callback.onError(R.string.weather_location_permission));
        }
    }

    private static Location latestKnownLocation(LocationManager manager) {
        Location latest = null;
        String[] providers = {
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
        };
        for (String provider : providers) {
            try {
                if (!manager.isProviderEnabled(provider)) {
                    continue;
                }
                Location location = manager.getLastKnownLocation(provider);
                if (location != null && (latest == null || location.getTime() > latest.getTime())) {
                    latest = location;
                }
            } catch (SecurityException ignored) {
            }
        }
        return latest;
    }

    private static void deliver(Handler main, Callback callback, Location location) {
        main.post(() -> callback.onLocation(location.getLatitude(), location.getLongitude()));
    }

    public static String placeName(Context context, double latitude, double longitude) {
        try {
            if (!Geocoder.isPresent()) {
                return null;
            }
            Geocoder geocoder = new Geocoder(context, Locale.getDefault());
            List<Address> addresses = geocoder.getFromLocation(latitude, longitude, 1);
            if (addresses == null || addresses.isEmpty()) {
                return null;
            }
            Address address = addresses.get(0);
            if (!isEmpty(address.getLocality())) {
                return address.getLocality();
            }
            if (!isEmpty(address.getSubAdminArea())) {
                return address.getSubAdminArea();
            }
            if (!isEmpty(address.getAdminArea())) {
                return address.getAdminArea();
            }
            return isEmpty(address.getCountryName()) ? null : address.getCountryName();
        } catch (Exception error) {
            return null;
        }
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }
}
