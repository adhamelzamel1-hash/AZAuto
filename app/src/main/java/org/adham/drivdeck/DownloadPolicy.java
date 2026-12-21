package org.adham.drivdeck;

import java.util.Locale;

/** Pure rules behind the download queue: limits, storage checks, speed and time estimates. */
final class DownloadPolicy {
    static final int DEFAULT_CONCURRENT = 3;
    static final int MIN_CONCURRENT = 1;
    static final int MAX_CONCURRENT = 5;
    static final long LOW_STORAGE_BYTES = 500L * 1024L * 1024L;
    private static final long KIB = 1024L;
    private static final long MIB = KIB * 1024L;
    private static final long GIB = MIB * 1024L;

    private DownloadPolicy() {
    }

    static int clampConcurrent(int value) {
        return Math.max(MIN_CONCURRENT, Math.min(MAX_CONCURRENT, value));
    }

    static long limitBytes(int limitMb) {
        return limitMb <= 0 ? 0L : limitMb * MIB;
    }

    static boolean storageLimitReached(long usedBytes, int limitMb) {
        long limit = limitBytes(limitMb);
        return limit > 0L && usedBytes >= limit;
    }

    static boolean lowStorage(long freeBytes) {
        return freeBytes < LOW_STORAGE_BYTES;
    }

    static boolean shouldHoldForNetwork(boolean wifiOnly, boolean unmetered) {
        return wifiOnly && !unmetered;
    }

    static long speedBytesPerSecond(long downloadedNow, long downloadedBefore, long elapsedMs) {
        if (elapsedMs <= 0L) {
            return 0L;
        }
        long delta = downloadedNow - downloadedBefore;
        if (delta <= 0L) {
            return 0L;
        }
        return delta * 1000L / elapsedMs;
    }

    /** Returns the remaining seconds, or -1 when the estimate is not reliable. */
    static long etaSeconds(long totalBytes, long downloadedBytes, long speedBytesPerSecond) {
        if (totalBytes <= 0L || speedBytesPerSecond <= 0L || downloadedBytes < 0L
                || downloadedBytes >= totalBytes) {
            return -1L;
        }
        long remaining = totalBytes - downloadedBytes;
        return (remaining + speedBytesPerSecond - 1L) / speedBytesPerSecond;
    }

    /** Returns 0..100, or -1 when the total size is not known yet. */
    static int progressPercent(long downloadedBytes, long totalBytes) {
        if (totalBytes <= 0L) {
            return -1;
        }
        long value = Math.max(0L, Math.min(100L, downloadedBytes * 100L / totalBytes));
        return (int) value;
    }

    static String formatBytes(long bytes) {
        if (bytes < 0L) {
            return "—";
        }
        if (bytes < KIB) {
            return bytes + " B";
        }
        if (bytes < MIB) {
            return String.format(Locale.US, "%.1f KB", bytes / (double) KIB);
        }
        if (bytes < GIB) {
            return String.format(Locale.US, "%.1f MB", bytes / (double) MIB);
        }
        return String.format(Locale.US, "%.2f GB", bytes / (double) GIB);
    }

    static String formatSpeed(long bytesPerSecond) {
        return formatBytes(bytesPerSecond) + "/s";
    }

    static String formatEta(long seconds) {
        if (seconds < 0L) {
            return "";
        }
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long rest = seconds % 60L;
        return hours > 0L
                ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, rest)
                : String.format(Locale.US, "%d:%02d", minutes, rest);
    }
}
