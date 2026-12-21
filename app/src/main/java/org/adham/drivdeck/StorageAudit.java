package org.adham.drivdeck;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * What the app is spending space on, and what a cache clear is allowed to touch. Everything here
 * is plain file arithmetic over the app's own directories so the numbers on screen are the numbers
 * the tests prove.
 *
 * <p>Downloaded media stays out of reach of every clear: it is something the user asked to keep.
 * The offline channel lists are only removed by their own explicit action, never by "Clear the
 * cache", so a library stays openable without a network unless the user says otherwise.
 */
public final class StorageAudit {
    public static final String GUIDE = "guide";
    public static final String CHANNELS = "channels";
    public static final String UPDATES = "updates";
    public static final String LOGS = "logs";
    public static final String MEDIA = "media";
    public static final String IMAGES = "images";
    public static final String WEATHER = "weather";
    public static final String NEWS = "news";
    public static final String HISTORY = "history";

    /** The directories the app writes to, kept here so the audit measures what is really used. */
    public static final String GUIDE_DIR = "epg-cache";
    public static final String CHANNELS_DIR = "playlist-cache";
    public static final String UPDATES_DIR = "updates";
    public static final String REPAIR_DIR = "repair";
    public static final String MEDIA_DIR = "Movies";
    public static final String IMAGES_DIR = "img-cache";
    public static final String LOG_FILE = "car-launch.log";

    /** Below this much free space the storage screen shows a warning. */
    public static final long LOW_STORAGE_BYTES = 500L * 1024L * 1024L;

    /** Cleared by "Clear the cache": everything that downloads or rebuilds on its own. */
    private static final String[] CLEARABLE = {IMAGES, GUIDE, WEATHER, NEWS, UPDATES, LOGS};
    /** Also clearable, but only by their own button and their own confirmation. */
    private static final String[] INDIVIDUAL = {CHANNELS, HISTORY};
    /** Bulk caches the automatic size limit is allowed to trim, oldest file first. */
    private static final String[] TRIMMABLE = {IMAGES, GUIDE, UPDATES, LOGS};

    private StorageAudit() {
    }

    /** One directory the user can see a size for. */
    public static final class Bucket {
        public final String id;
        public final File[] files;
        /** True when "Clear the cache" clears this bucket too. */
        public final boolean clearable;
        /** True when the bucket has its own clear action, confirmation included. */
        public final boolean individual;
        public long bytes;
        public int entries;

        Bucket(String id, boolean clearable, File... files) {
            this(id, clearable, clearable, files);
        }

        Bucket(String id, boolean clearable, boolean individual, File... files) {
            this.id = id;
            this.clearable = clearable;
            this.individual = individual;
            this.files = files;
        }
    }

    /**
     * The buckets the storage screen lists. Any of the three roots may be null on a device where
     * the app was started before external storage was ready, so missing roots simply measure zero.
     * Weather, news and history live in preferences, not files; the screen fills their sizes in.
     */
    public static Bucket[] buckets(File filesDir, File cacheDir, File externalDir) {
        return new Bucket[]{
                new Bucket(IMAGES, true, true,
                        filesDir == null ? null : new File(filesDir, IMAGES_DIR),
                        cacheDir == null ? null : new File(cacheDir, IMAGES_DIR)),
                new Bucket(CHANNELS, false, true,
                        filesDir == null ? null : new File(filesDir, CHANNELS_DIR)),
                new Bucket(GUIDE, true,
                        filesDir == null ? null : new File(filesDir, GUIDE_DIR)),
                new Bucket(WEATHER, true, true),
                new Bucket(NEWS, true, true),
                new Bucket(MEDIA, false,
                        externalDir == null ? null : new File(externalDir, MEDIA_DIR)),
                new Bucket(UPDATES, true,
                        cacheDir == null ? null : new File(cacheDir, UPDATES_DIR),
                        cacheDir == null ? null : new File(cacheDir, REPAIR_DIR)),
                new Bucket(LOGS, true,
                        externalDir == null ? null : new File(externalDir, LOG_FILE)),
                new Bucket(HISTORY, false, true),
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

    /** Empties one bucket's files and reports the bytes that actually left it. */
    public static long clearBucket(Bucket[] buckets, String id) {
        Bucket bucket = bucket(buckets, id);
        if (bucket == null) {
            return 0;
        }
        long before = bucket.bytes;
        for (File file : bucket.files) {
            if (file != null) {
                removeContents(file);
            }
        }
        measure(buckets);
        return Math.max(0, before - bucket.bytes);
    }

    public static Bucket bucket(Bucket[] buckets, String id) {
        for (Bucket bucket : buckets) {
            if (bucket.id.equals(id)) {
                return bucket;
            }
        }
        return null;
    }

    /** True when a bucket id belongs to "Clear the cache". */
    public static boolean isClearable(String id) {
        for (String clearable : CLEARABLE) {
            if (clearable.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** True when the bucket has a clear action of its own, confirmation included. */
    public static boolean canClear(String id) {
        if (isClearable(id)) {
            return true;
        }
        for (String individual : INDIVIDUAL) {
            if (individual.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** True when the automatic size limit may trim this bucket's oldest files. */
    public static boolean isTrimmable(String id) {
        for (String trimmable : TRIMMABLE) {
            if (trimmable.equals(id)) {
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
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            return;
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

    // ── automatic cache limit and low-storage warning ─────────────────────────────────────────

    /** Bytes for a limit chosen in megabytes; zero or less means no limit. */
    public static long limitBytes(int megabytes) {
        return megabytes <= 0 ? 0 : megabytes * 1024L * 1024L;
    }

    /** True when the free space left is small enough to warn about. */
    public static boolean lowStorage(long availableBytes) {
        return availableBytes >= 0 && availableBytes < LOW_STORAGE_BYTES;
    }

    /** Every trimmable file, oldest first, which is the order the limit removes them in. */
    public static List<File> trimmableFiles(Bucket[] buckets) {
        List<File> files = new ArrayList<>();
        for (Bucket bucket : buckets) {
            if (!isTrimmable(bucket.id)) {
                continue;
            }
            for (File file : bucket.files) {
                collectFiles(file, files);
            }
        }
        files.sort(Comparator.comparingLong(File::lastModified));
        return files;
    }

    private static void collectFiles(File file, List<File> out) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isFile()) {
            out.add(file);
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                collectFiles(child, out);
            }
        }
    }

    /**
     * Removes the oldest unused cache files until the clearable caches fit under the limit.
     * Never touches downloads, cached channel lists playlists, preferences or history.
     * Returns the bytes freed; does nothing when the limit is off or already met.
     */
    public static long enforceLimit(Bucket[] buckets, long limitBytes) {
        if (limitBytes <= 0) {
            return 0;
        }
        measure(buckets);
        long total = clearableBytes(buckets);
        if (total <= limitBytes) {
            return 0;
        }
        long freed = 0;
        for (File file : trimmableFiles(buckets)) {
            if (total <= limitBytes) {
                break;
            }
            long size = file.length();
            if (file.delete()) {
                freed += size;
                total -= size;
            }
        }
        measure(buckets);
        return freed;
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
