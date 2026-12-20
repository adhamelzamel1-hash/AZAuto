package org.adham.drivdeck;

import java.io.File;
import java.util.Locale;

/**
 * What the app is spending space on, and what a cache clear is allowed to touch. Everything here
 * is plain file arithmetic over the app's own directories so the numbers on screen are the numbers
 * the tests prove.
 *
 * <p>Downloaded media and the offline channel lists stay out of reach of a clear: the first is
 * something the user asked to keep, the second is what makes a library openable without a network.
 */
public final class StorageAudit {
    public static final String GUIDE = "guide";
    public static final String CHANNELS = "channels";
    public static final String UPDATES = "updates";
    public static final String LOGS = "logs";
    public static final String MEDIA = "media";

    /** The directories the app writes to, kept here so the audit measures what is really used. */
    public static final String GUIDE_DIR = "epg-cache";
    public static final String CHANNELS_DIR = "playlist-cache";
    public static final String UPDATES_DIR = "updates";
    public static final String REPAIR_DIR = "repair";
    public static final String MEDIA_DIR = "Movies";
    public static final String LOG_FILE = "car-launch.log";

    private static final String[] CLEARABLE = {GUIDE, UPDATES, LOGS};

    private StorageAudit() {
    }

    /** One directory the user can see a size for. */
    public static final class Bucket {
        public final String id;
        public final File[] files;
        public final boolean clearable;
        public long bytes;
        public int entries;

        Bucket(String id, boolean clearable, File... files) {
            this.id = id;
            this.clearable = clearable;
            this.files = files;
        }
    }

    /**
     * The buckets the storage screen lists. Any of the three roots may be null on a device where
     * the app was started before external storage was ready, so missing roots simply measure zero.
     */
    public static Bucket[] buckets(File filesDir, File cacheDir, File externalDir) {
        return new Bucket[]{
                new Bucket(MEDIA, false,
                        externalDir == null ? null : new File(externalDir, MEDIA_DIR)),
                new Bucket(CHANNELS, false,
                        filesDir == null ? null : new File(filesDir, CHANNELS_DIR)),
                new Bucket(GUIDE, true,
                        filesDir == null ? null : new File(filesDir, GUIDE_DIR)),
                new Bucket(UPDATES, true,
                        cacheDir == null ? null : new File(cacheDir, UPDATES_DIR),
                        cacheDir == null ? null : new File(cacheDir, REPAIR_DIR)),
                new Bucket(LOGS, true,
                        externalDir == null ? null : new File(externalDir, LOG_FILE)),
        };
    }

    /** Fills in the size and entry count of every bucket. */
    public static void measure(Bucket[] buckets) {
        for (Bucket bucket : buckets) {
            long bytes = 0;
            int entries = 0;
            for (File file : bucket.files) {
                if (file == null) {
                    continue;
                }
                bytes += sizeOf(file);
                entries += file.isDirectory() ? countChildren(file) : (file.isFile() ? 1 : 0);
            }
            bucket.bytes = bytes;
            bucket.entries = entries;
        }
    }

    /** Bytes a clear is allowed to free, which is never media or the offline channel lists. */
    public static long clearableBytes(Bucket[] buckets) {
        long total = 0;
        for (Bucket bucket : buckets) {
            if (bucket.clearable) {
                total += bucket.bytes;
            }
        }
        return total;
    }

    /**
     * Empties the clearable buckets, leaving the directories themselves standing. Returns the bytes
     * actually gone, so the screen can report what really happened rather than what was expected.
     */
    public static long clear(Bucket[] buckets) {
        long before = clearableBytes(buckets);
        for (Bucket bucket : buckets) {
            if (!bucket.clearable) {
                continue;
            }
            for (File file : bucket.files) {
                if (file != null) {
                    removeContents(file);
                }
            }
        }
        measure(buckets);
        return Math.max(0, before - clearableBytes(buckets));
    }

    public static Bucket bucket(Bucket[] buckets, String id) {
        for (Bucket bucket : buckets) {
            if (bucket.id.equals(id)) {
                return bucket;
            }
        }
        return null;
    }

    /** True when a bucket id may be handed to a clear. */
    public static boolean isClearable(String id) {
        for (String clearable : CLEARABLE) {
            if (clearable.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** A file's size, or a whole directory tree's, and zero for anything missing. */
    public static long sizeOf(File file) {
        if (file == null || !file.exists()) {
            return 0;
        }
        if (file.isFile()) {
            return file.length();
        }
        long bytes = 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                bytes += sizeOf(child);
            }
        }
        return bytes;
    }

    private static int countChildren(File dir) {
        File[] children = dir.listFiles();
        return children == null ? 0 : children.length;
    }

    /** Deletes what is inside a path, keeping the path itself, which callers expect to exist. */
    private static void removeContents(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isFile()) {
            if (!file.delete()) {
                return;
            }
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    removeContents(child);
                }
            }
        }
    }

    /** Sizes the way the rest of the app writes them, so a value reads the same in every language. */
    public static String format(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.US, "%.0f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024) {
            return String.format(Locale.US, "%.1f MB", mb);
        }
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }
}
