package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Before;
import org.junit.Test;

public class StorageAuditTest {
    private File files;
    private File cache;
    private File external;

    @Before
    public void makeRoots() throws IOException {
        files = Files.createTempDirectory("files").toFile();
        cache = Files.createTempDirectory("cache").toFile();
        external = Files.createTempDirectory("external").toFile();
    }

    @Test
    public void sizesIncludeEverythingBelowADirectory() throws IOException {
        write(new File(files, StorageAudit.GUIDE_DIR + "/a.json"), "12345");
        write(new File(files, StorageAudit.GUIDE_DIR + "/deep/b.json"), "678");
        StorageAudit.Bucket[] buckets = StorageAudit.buckets(files, cache, external);
        StorageAudit.measure(buckets);
        assertEquals(8, StorageAudit.bucket(buckets, StorageAudit.GUIDE).bytes);
        assertEquals(2, StorageAudit.bucket(buckets, StorageAudit.GUIDE).entries);
    }

    @Test
    public void aClearLeavesDownloadedMediaAndChannelListsAlone() throws IOException {
        write(new File(external, StorageAudit.MEDIA_DIR + "/episode.mp4"), "media");
        write(new File(files, StorageAudit.CHANNELS_DIR + "/main.m3u"), "channels");
        write(new File(files, StorageAudit.GUIDE_DIR + "/main.json"), "guide");
        write(new File(cache, StorageAudit.UPDATES_DIR + "/app.apk"), "update");
        write(new File(cache, StorageAudit.REPAIR_DIR + "/old.apk"), "repair");
        write(new File(external, StorageAudit.LOG_FILE), "log");
        StorageAudit.Bucket[] buckets = StorageAudit.buckets(files, cache, external);
        StorageAudit.clear(buckets);

        assertTrue(exists(new File(external, StorageAudit.MEDIA_DIR + "/episode.mp4")));
        assertTrue(exists(new File(files, StorageAudit.CHANNELS_DIR + "/main.m3u")));
        assertFalse(exists(new File(files, StorageAudit.GUIDE_DIR + "/main.json")));
        assertFalse(exists(new File(cache, StorageAudit.UPDATES_DIR + "/app.apk")));
        assertFalse(exists(new File(cache, StorageAudit.REPAIR_DIR + "/old.apk")));
        assertFalse(exists(new File(external, StorageAudit.LOG_FILE)));
    }

    @Test
    public void aClearKeepsTheDirectoriesSoCallersCanWriteAgain() throws IOException {
        write(new File(files, StorageAudit.GUIDE_DIR + "/main.json"), "guide");
        StorageAudit.Bucket[] buckets = StorageAudit.buckets(files, cache, external);
        StorageAudit.clear(buckets);
        assertTrue(exists(new File(files, StorageAudit.GUIDE_DIR)));
        write(new File(files, StorageAudit.GUIDE_DIR + "/next.json"), "again");
        StorageAudit.measure(buckets);
        assertEquals(5, StorageAudit.bucket(buckets, StorageAudit.GUIDE).bytes);
    }

    @Test
    public void theReportedFreeingIsWhatActuallyLeft() throws IOException {
        write(new File(files, StorageAudit.GUIDE_DIR + "/a.json"), "aaaa");
        write(new File(external, StorageAudit.MEDIA_DIR + "/episode.mp4"), "bbbbbb");
        StorageAudit.Bucket[] buckets = StorageAudit.buckets(files, cache, external);
        StorageAudit.measure(buckets);
        assertEquals(4, StorageAudit.clearableBytes(buckets));
        assertEquals(4, StorageAudit.clear(buckets));
        assertEquals(6, StorageAudit.bucket(buckets, StorageAudit.MEDIA).bytes);
        assertEquals(0, StorageAudit.clearableBytes(buckets));
    }

    @Test
    public void missingRootsMeasureZeroAndClearHarmlessly() {
        StorageAudit.Bucket[] buckets = StorageAudit.buckets(null, null, null);
        StorageAudit.measure(buckets);
        for (StorageAudit.Bucket bucket : buckets) {
            assertEquals(bucket.id, 0, bucket.bytes);
            assertEquals(bucket.id, 0, bucket.entries);
        }
        assertEquals(0, StorageAudit.clear(buckets));
    }

    @Test
    public void onlyTheCachesThatGrowBackAreClearable() {
        StorageAudit.Bucket[] buckets = StorageAudit.buckets(files, cache, external);
        assertFalse(StorageAudit.bucket(buckets, StorageAudit.MEDIA).clearable);
        assertFalse(StorageAudit.bucket(buckets, StorageAudit.CHANNELS).clearable);
        assertTrue(StorageAudit.bucket(buckets, StorageAudit.GUIDE).clearable);
        assertTrue(StorageAudit.bucket(buckets, StorageAudit.UPDATES).clearable);
        assertTrue(StorageAudit.bucket(buckets, StorageAudit.LOGS).clearable);
        assertTrue(StorageAudit.bucket(buckets, StorageAudit.IMAGES).clearable);
        assertTrue(StorageAudit.bucket(buckets, StorageAudit.WEATHER).clearable);
        assertTrue(StorageAudit.bucket(buckets, StorageAudit.NEWS).clearable);
        assertFalse(StorageAudit.bucket(buckets, StorageAudit.HISTORY).clearable);
        assertTrue(StorageAudit.isClearable(StorageAudit.GUIDE));
        assertFalse(StorageAudit.isClearable(StorageAudit.MEDIA));
        assertFalse(StorageAudit.isClearable("nothing"));
        assertTrue(StorageAudit.canClear(StorageAudit.CHANNELS));
        assertTrue(StorageAudit.canClear(StorageAudit.HISTORY));
        assertTrue(StorageAudit.canClear(StorageAudit.IMAGES));
        assertFalse(StorageAudit.canClear(StorageAudit.MEDIA));
        assertFalse(StorageAudit.canClear("nothing"));
    }

    @Test
    public void anIndividualClearLeavesOtherBucketsAlone() throws IOException {
        write(new File(files, StorageAudit.CHANNELS_DIR + "/main.m3u"), "channels");
        write(new File(files, StorageAudit.GUIDE_DIR + "/main.json"), "guide");
        write(new File(external, StorageAudit.MEDIA_DIR + "/episode.mp4"), "media");
        StorageAudit.Bucket[] buckets = StorageAudit.buckets(files, cache, external);
        StorageAudit.measure(buckets);

        assertEquals(8, StorageAudit.clearBucket(buckets, StorageAudit.CHANNELS));
        assertFalse(exists(new File(files, StorageAudit.CHANNELS_DIR + "/main.m3u")));
        assertTrue(exists(new File(files, StorageAudit.GUIDE_DIR + "/main.json")));
        assertTrue(exists(new File(external, StorageAudit.MEDIA_DIR + "/episode.mp4")));

        assertEquals(0, StorageAudit.clearBucket(buckets, StorageAudit.HISTORY));
        assertEquals(0, StorageAudit.clearBucket(buckets, "nothing"));
    }

    @Test
    public void imageCacheIsMeasuredAndClearedByTheBulkClear() throws IOException {
        write(new File(files, StorageAudit.IMAGES_DIR + "/logo.png"), "img");
        write(new File(cache, StorageAudit.IMAGES_DIR + "/poster.png"), "img");
        StorageAudit.Bucket[] buckets = StorageAudit.buckets(files, cache, external);
        StorageAudit.measure(buckets);
        assertEquals(6, StorageAudit.bucket(buckets, StorageAudit.IMAGES).bytes);
        StorageAudit.clear(buckets);
        assertFalse(exists(new File(files, StorageAudit.IMAGES_DIR + "/logo.png")));
        assertFalse(exists(new File(cache, StorageAudit.IMAGES_DIR + "/poster.png")));
        assertTrue(exists(new File(files, StorageAudit.IMAGES_DIR)));
    }

    @Test
    public void limitTrimsTheOldestRenewableFilesFirst() throws IOException {
        File oldGuide = new File(files, StorageAudit.GUIDE_DIR + "/old.json");
        File newGuide = new File(files, StorageAudit.GUIDE_DIR + "/new.json");
        File image = new File(cache, StorageAudit.IMAGES_DIR + "/logo.png");
        File log = new File(external, StorageAudit.LOG_FILE);
        File media = new File(external, StorageAudit.MEDIA_DIR + "/episode.mp4");
        File channel = new File(files, StorageAudit.CHANNELS_DIR + "/main.m3u");
        write(oldGuide, repeat('a', 100));
        write(newGuide, repeat('b', 100));
        write(image, repeat('c', 100));
        write(log, repeat('d', 100));
        write(media, repeat('e', 500));
        write(channel, repeat('f', 500));
        oldGuide.setLastModified(1000000L);
        newGuide.setLastModified(2000000L);
        image.setLastModified(3000000L);
        log.setLastModified(4000000L);

        StorageAudit.Bucket[] buckets = StorageAudit.buckets(files, cache, external);
        assertEquals(0, StorageAudit.enforceLimit(buckets, 0));
        assertEquals(0, StorageAudit.enforceLimit(buckets, 1000));

        assertEquals(200, StorageAudit.enforceLimit(buckets, 250));
        assertFalse(oldGuide.exists());
        assertFalse(newGuide.exists());
        assertTrue(image.exists());
        assertTrue(log.exists());
        assertTrue(media.exists());
        assertTrue(channel.exists());

        assertEquals(200, StorageAudit.enforceLimit(buckets, 1));
        assertFalse(image.exists());
        assertFalse(log.exists());
        assertTrue(media.exists());
        assertTrue(channel.exists());
    }

    @Test
    public void lowStorageWarnsOnlyBelowTheThreshold() {
        assertTrue(StorageAudit.lowStorage(0));
        assertTrue(StorageAudit.lowStorage(StorageAudit.LOW_STORAGE_BYTES - 1));
        assertFalse(StorageAudit.lowStorage(StorageAudit.LOW_STORAGE_BYTES));
        assertFalse(StorageAudit.lowStorage(StorageAudit.LOW_STORAGE_BYTES * 4));
        assertFalse(StorageAudit.lowStorage(-1));
        assertEquals(0, StorageAudit.limitBytes(0));
        assertEquals(0, StorageAudit.limitBytes(-5));
        assertEquals(100L * 1024L * 1024L, StorageAudit.limitBytes(100));
    }

    private static String repeat(char c, int count) {
        StringBuilder text = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            text.append(c);
        }
        return text.toString();
    }

    @Test
    public void sizesReadTheSameInEveryLanguage() {
        assertEquals("0 B", StorageAudit.format(0));
        assertEquals("512 B", StorageAudit.format(512));
        assertEquals("2 KB", StorageAudit.format(2048));
        assertEquals("1.5 MB", StorageAudit.format(1536L * 1024L));
        assertEquals("2.00 GB", StorageAudit.format(2048L * 1024L * 1024L));
    }

    private static void write(File file, String text) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("could not create " + parent);
        }
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean exists(File file) {
        return file != null && file.exists();
    }
}
