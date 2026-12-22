package org.adham.drivdeck;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Background playlist refresh and subscription expiry reminders. */
public final class ProviderMaintenance {
    private static final int JOB_ID = 4401;
    private static final long PERIOD_MS = TimeUnit.HOURS.toMillis(6);
    private static final String CHANNEL_ID = "azauto_provider";
    private static final int[] THRESHOLDS = {1, 3, 7, 14, 30};
    private static final long DAY_MS = 86_400_000L;

    public static final class RefreshResult {
        public final boolean success;
        public final String error;
        public final XtreamAccount account;
        public final int channelCount;

        private RefreshResult(boolean success, String error, XtreamAccount account,
                              int channelCount) {
            this.success = success;
            this.error = error;
            this.account = account;
            this.channelCount = channelCount;
        }

        static RefreshResult ok(XtreamAccount account, int channelCount) {
            return new RefreshResult(true, "", account, channelCount);
        }

        static RefreshResult fail(String error) {
            return new RefreshResult(false, error == null ? "" : error, null, 0);
        }
    }

    private ProviderMaintenance() {
    }

    public static boolean isOnline(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        if (manager == null) {
            return false;
        }
        Network network = manager.getActiveNetwork();
        if (network == null) {
            return false;
        }
        NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
        return capabilities != null
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    public static boolean isOnWifi(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        if (manager == null) {
            return false;
        }
        Network network = manager.getActiveNetwork();
        if (network == null) {
            return false;
        }
        NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
        return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }

    /** Fetches the playlist or account info; keeps cached data untouched on failure. */
    public static RefreshResult refreshNow(Context context, IptvSource source) {
        try {
            if (source.type == IptvSource.Type.M3U) {
                String content = new IptvNetwork(context).fetch(source.url, source);
                if (!content.toUpperCase(Locale.US).contains("#EXTM3U")) {
                    return RefreshResult.fail("Invalid playlist");
                }
                PlaylistCache.write(context, source.id, content);
                int count = 0;
                for (String line : content.split("\n")) {
                    if (line.trim().startsWith("#EXTINF:")) {
                        count++;
                    }
                }
                ProviderPrefs.putValue(context, source.id, "lastRefreshAt",
                        System.currentTimeMillis());
                return RefreshResult.ok(null, count);
            }
            String body = new IptvNetwork(context).fetchAccount(source);
            XtreamAccount account = XtreamAccount.parse(body);
            if (!account.parsed) {
                return RefreshResult.fail("Unexpected server response");
            }
            saveAccount(context, source.id, account);
            ProviderPrefs.putValue(context, source.id, "lastRefreshAt",
                    System.currentTimeMillis());
            return RefreshResult.ok(account, -1);
        } catch (Exception error) {
            return RefreshResult.fail(ErrorText.of(error));
        }
    }

    public static void saveAccount(Context context, String sourceId, XtreamAccount account) {
        if (sourceId == null || account == null || !account.parsed) {
            return;
        }
        JSONObject data = ProviderPrefs.getSource(context, sourceId);
        try {
            data.put("status", account.status);
            data.put("expiry", account.expiryMillis);
            data.put("maxConnections", account.maxConnections);
            data.put("activeConnections", account.activeConnections);
            data.put("formats", android.text.TextUtils.join(", ", account.formats));
            data.put("timezone", account.timezone);
            if (account.authorized) {
                data.put("lastConnectedAt", System.currentTimeMillis());
            }
            ProviderPrefs.putSource(context, sourceId, data);
        } catch (Exception ignored) {
        }
    }

    public static int thresholdFor(int daysLeft) {
        for (int threshold : THRESHOLDS) {
            if (daysLeft <= threshold) {
                return threshold;
            }
        }
        return 0;
    }

    public static void ensureScheduled(Context context) {
        try {
            JobScheduler scheduler = context.getSystemService(JobScheduler.class);
            if (scheduler == null) {
                return;
            }
            if (!ProviderPrefs.hasScheduledWork(context)) {
                scheduler.cancel(JOB_ID);
                return;
            }
            if (scheduler.getPendingJob(JOB_ID) != null) {
                return;
            }
            JobInfo job = new JobInfo.Builder(JOB_ID,
                    new ComponentName(context, ProviderJobService.class))
                    .setPeriodic(PERIOD_MS)
                    .setPersisted(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build();
            scheduler.schedule(job);
        } catch (Exception ignored) {
        }
    }

    /** Runs due refresh jobs and expiry reminders. Safe to call from a background thread. */
    public static void runBlocking(Context context) {
        List<IptvSource> sources = new IptvRepository(context).load();
        boolean online = isOnline(context);
        boolean wifi = isOnWifi(context);
        boolean backgroundAllowed = DataSaver.mayFetch(context);
        long now = System.currentTimeMillis();
        for (IptvSource source : sources) {
            JSONObject prefs = ProviderPrefs.getSource(context, source.id);
            int hours = prefs.optInt("refreshHours", 0);
            long last = prefs.optLong("lastRefreshAt", 0);
            if (hours > 0 && online && backgroundAllowed
                    && (!prefs.optBoolean("wifiOnly", false) || wifi)
                    && now - last >= hours * 3_600_000L) {
                refreshNow(context, source);
            }
            if (prefs.optBoolean("reminders", false)) {
                long expiry = prefs.optLong("expiry", 0);
                if (expiry <= 0) {
                    continue;
                }
                long diff = expiry - now;
                int days = diff <= 0 ? 0 : (int) ((diff + DAY_MS - 1) / DAY_MS);
                int threshold = thresholdFor(days);
                if (threshold == 0) {
                    continue;
                }
                String key = expiry + ":" + threshold;
                if (!key.equals(prefs.optString("reminderKey", ""))) {
                    notifyExpiring(context, source.name, days, (int) (expiry / 1000L));
                    ProviderPrefs.putValue(context, source.id, "reminderKey", key);
                }
            }
        }
        EpgReminders.rescheduleAll(context);
        EpgManager.runAutoRefreshBlocking(context);
    }

    private static void notifyExpiring(Context context, String name, int days, int id) {
        try {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null || !manager.areNotificationsEnabled()) {
                return;
            }
            manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.provider_notify_channel),
                    NotificationManager.IMPORTANCE_DEFAULT));
            String text;
            if (days <= 0) {
                text = context.getString(R.string.provider_notify_expired, name);
            } else if (days == 1) {
                text = context.getString(R.string.provider_notify_expiring_tomorrow, name);
            } else {
                text = context.getString(R.string.provider_notify_expiring_days, name, days);
            }
            Notification notification = new Notification.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_brand)
                    .setContentTitle(context.getString(R.string.provider_notify_expiring_title))
                    .setContentText(text)
                    .setAutoCancel(true)
                    .build();
            manager.notify("provider_expiry", id, notification);
        } catch (Exception ignored) {
        }
    }
}
