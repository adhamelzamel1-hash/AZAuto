package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * App-level download queue on top of the system DownloadManager: limits concurrency,
 * holds tasks for Wi-Fi or the storage limit and promotes pending tasks in queue order.
 */
public final class DownloadQueue {
    private static final String PREFS = "download_prefs_v1";
    private static final String KEY_CONCURRENT = "max_concurrent";
    private static final String KEY_WIFI_ONLY = "wifi_only";
    private static final String KEY_LIMIT_MB = "storage_limit_mb";
    private static final String KEY_NOTIFY = "notifications";

    public static final String HOLD_NONE = "";
    public static final String HOLD_WIFI = "wifi";
    public static final String HOLD_STORAGE_LIMIT = "storage_limit";

    private DownloadQueue() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int maxConcurrent(Context context) {
        return DownloadPolicy.clampConcurrent(
                prefs(context).getInt(KEY_CONCURRENT, DownloadPolicy.DEFAULT_CONCURRENT));
    }

    public static void setMaxConcurrent(Context context, int value) {
        prefs(context).edit()
                .putInt(KEY_CONCURRENT, DownloadPolicy.clampConcurrent(value)).apply();
    }

    public static boolean wifiOnly(Context context) {
        return prefs(context).getBoolean(KEY_WIFI_ONLY, false);
    }

    public static void setWifiOnly(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_WIFI_ONLY, value).apply();
    }

    public static int storageLimitMb(Context context) {
        return Math.max(0, prefs(context).getInt(KEY_LIMIT_MB, 0));
    }

    public static void setStorageLimitMb(Context context, int value) {
        prefs(context).edit().putInt(KEY_LIMIT_MB, Math.max(0, value)).apply();
    }

    public static boolean notifications(Context context) {
        return prefs(context).getBoolean(KEY_NOTIFY, true);
    }

    public static void setNotifications(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY_NOTIFY, value).apply();
    }

    static boolean isUnmetered(Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(
                Context.CONNECTIVITY_SERVICE);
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
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }

    static String holdReason(boolean wifiOnly, boolean unmetered, long usedBytes, int limitMb) {
        if (DownloadPolicy.shouldHoldForNetwork(wifiOnly, unmetered)) {
            return HOLD_WIFI;
        }
        if (DownloadPolicy.storageLimitReached(usedBytes, limitMb)) {
            return HOLD_STORAGE_LIMIT;
        }
        return HOLD_NONE;
    }

    static long usedMediaBytes(Context context) {
        File directory = mediaDirectory(context);
        return directory == null ? 0L : folderSize(directory);
    }

    static long freeBytes(Context context) {
        File directory = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        if (directory == null) {
            directory = context.getFilesDir();
        }
        return directory == null ? 0L : directory.getUsableSpace();
    }

    static boolean lowStorageNow(Context context) {
        return DownloadPolicy.lowStorage(freeBytes(context));
    }

    private static File mediaDirectory(Context context) {
        return context.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
    }

    private static long folderSize(File directory) {
        long total = 0L;
        File[] children = directory.listFiles();
        if (children == null) {
            return 0L;
        }
        for (File child : children) {
            total += child.isDirectory() ? folderSize(child) : child.length();
        }
        return total;
    }

    /** Reason new tasks are currently held on this device, or {@link #HOLD_NONE}. */
    public static String currentHold(Context context) {
        return holdReason(wifiOnly(context), isUnmetered(context), usedMediaBytes(context),
                storageLimitMb(context));
    }

    /** Promotes pending tasks while a slot is free and returns the refreshed task list. */
    public static List<IptvRepository.DownloadItem> pump(Context context) throws Exception {
        IptvRepository repository = new IptvRepository(context);
        List<IptvRepository.DownloadItem> items = repository.loadDownloads();
        int limit = maxConcurrent(context);
        int active = 0;
        List<IptvRepository.DownloadItem> pending = new ArrayList<>();
        for (IptvRepository.DownloadItem item : items) {
            if (item.downloadId >= 0L) {
                OfflineDownloads.State state = OfflineDownloads.query(context, item);
                if (state.status == OfflineDownloads.Status.RUNNING
                        || state.status == OfflineDownloads.Status.PAUSED
                        || state.status == OfflineDownloads.Status.QUEUED) {
                    active++;
                }
            } else if (item.downloadId == OfflineDownloads.PENDING_ID) {
                pending.add(item);
            }
        }
        boolean wifiOnly = wifiOnly(context);
        String hold = holdReason(wifiOnly, isUnmetered(context), usedMediaBytes(context),
                storageLimitMb(context));
        boolean notify = notifications(context);
        boolean changed = false;
        for (IptvRepository.DownloadItem task : pending) {
            if (active >= limit || !HOLD_NONE.equals(hold)) {
                break;
            }
            IptvRepository.DownloadItem replacement;
            try {
                replacement = OfflineDownloads.startTask(context, task, wifiOnly, notify);
                active++;
            } catch (Exception e) {
                replacement = new IptvRepository.DownloadItem(OfflineDownloads.FAILED_ID,
                        task.sourceId, task.mediaId, task.title, task.subtitle, task.filePath,
                        task.mimeType, task.url, task.queuedAt);
            }
            replace(items, task, replacement);
            changed = true;
        }
        if (changed) {
            repository.saveDownloads(items);
        }
        return items;
    }

    /** Adds a validated channel to the queue and starts whatever the limits allow. */
    public static List<IptvRepository.DownloadItem> add(Context context,
                                                        IptvParser.Channel channel,
                                                        IptvSource source) throws Exception {
        IptvRepository repository = new IptvRepository(context);
        IptvRepository.DownloadItem pending = OfflineDownloads.createPending(context, channel,
                source);
        List<IptvRepository.DownloadItem> items = repository.loadDownloads();
        items.add(pending);
        repository.saveDownloads(items);
        return pump(context);
    }

    /** Cancels a task: removes the queue entry and any partial file. */
    public static List<IptvRepository.DownloadItem> cancel(Context context,
                                                           IptvRepository.DownloadItem target)
            throws Exception {
        IptvRepository repository = new IptvRepository(context);
        List<IptvRepository.DownloadItem> items = repository.loadDownloads();
        List<IptvRepository.DownloadItem> kept = new ArrayList<>();
        for (IptvRepository.DownloadItem item : items) {
            if (OfflineDownloads.sameTask(item, target)) {
                if (item.downloadId >= 0L) {
                    OfflineDownloads.delete(context, item);
                } else {
                    deleteFile(item.filePath);
                }
            } else {
                kept.add(item);
            }
        }
        repository.saveDownloads(kept);
        return pump(context);
    }

    /** Queues a failed task again, reusing the same source URL and destination. */
    public static List<IptvRepository.DownloadItem> retry(Context context,
                                                          IptvRepository.DownloadItem target)
            throws Exception {
        if (OfflineDownloads.extension(target.url) == null) {
            throw new IllegalArgumentException("This download cannot be retried");
        }
        IptvRepository repository = new IptvRepository(context);
        List<IptvRepository.DownloadItem> items = repository.loadDownloads();
        List<IptvRepository.DownloadItem> updated = new ArrayList<>();
        boolean found = false;
        for (IptvRepository.DownloadItem item : items) {
            if (OfflineDownloads.sameTask(item, target)) {
                found = true;
                if (item.downloadId >= 0L) {
                    OfflineDownloads.delete(context, item);
                }
                updated.add(new IptvRepository.DownloadItem(OfflineDownloads.PENDING_ID,
                        item.sourceId, item.mediaId, item.title, item.subtitle, item.filePath,
                        item.mimeType, item.url, System.currentTimeMillis()));
            } else {
                updated.add(item);
            }
        }
        if (!found) {
            return items;
        }
        repository.saveDownloads(updated);
        return pump(context);
    }

    /** Removes finished entries from the download history without touching saved files. */
    public static List<IptvRepository.DownloadItem> clearFinished(Context context)
            throws Exception {
        IptvRepository repository = new IptvRepository(context);
        List<IptvRepository.DownloadItem> items = repository.loadDownloads();
        List<IptvRepository.DownloadItem> kept = new ArrayList<>();
        for (IptvRepository.DownloadItem item : items) {
            OfflineDownloads.State state = OfflineDownloads.query(context, item);
            boolean finished = state.status == OfflineDownloads.Status.COMPLETE
                    || state.status == OfflineDownloads.Status.MISSING
                    || state.status == OfflineDownloads.Status.FAILED;
            if (!finished) {
                kept.add(item);
            }
        }
        repository.saveDownloads(kept);
        return pump(context);
    }

    private static void replace(List<IptvRepository.DownloadItem> items,
                                IptvRepository.DownloadItem oldItem,
                                IptvRepository.DownloadItem replacement) {
        for (int i = 0; i < items.size(); i++) {
            if (OfflineDownloads.sameTask(items.get(i), oldItem)) {
                items.set(i, replacement);
                return;
            }
        }
    }

    private static void deleteFile(String path) {
        File file = new File(path);
        if (file.exists() && !file.delete()) {
            file.deleteOnExit();
        }
    }
}
