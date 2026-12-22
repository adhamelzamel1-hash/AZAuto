package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

/**
 * The switch for traffic nobody asked for while driving: the street limit behind the speed sign,
 * the news ticker, the weather, a provider's catalogue, the programme guide and an update file.
 * Chosen playback always goes through, because that is the driver asking for it. Everything else
 * waits for a network that does not count against a plan.
 */
public final class DataSaver {
    private static final String FILE = "data_saver";
    private static final String KEY_ON = "hold_background_on_mobile";

    private DataSaver() {
    }

    /**
     * On from the first run. A commute should not quietly spend a data plan, and the saver only
     * holds work the driver never asked for, so leaving it off has to be a decision.
     */
    public static boolean enabled(Context context) {
        return store(context).getBoolean(KEY_ON, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        store(context).edit().putBoolean(KEY_ON, enabled).apply();
    }

    /** The whole rule on its own, so it can be checked without a phone or a network. */
    public static boolean mayFetch(boolean saverEnabled, boolean unmetered) {
        return !saverEnabled || unmetered;
    }

    public static boolean mayFetch(Context context) {
        return mayFetch(enabled(context), isUnmetered(context));
    }

    /** True on Wi-Fi, ethernet and the like. False on cellular and on a network that says nothing. */
    public static boolean isUnmetered(Context context) {
        ConnectivityManager manager = manager(context);
        if (manager == null) {
            return false;
        }
        Network network = manager.getActiveNetwork();
        if (network == null) {
            return false;
        }
        NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
        return capabilities != null
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }

    private static ConnectivityManager manager(Context context) {
        try {
            return context.getApplicationContext().getSystemService(ConnectivityManager.class);
        } catch (Exception error) {
            return null;
        }
    }

    private static SharedPreferences store(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
