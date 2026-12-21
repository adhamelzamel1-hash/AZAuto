package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DownloadPolicyTest {
    @Test
    public void concurrentLimitClampsToRange() {
        assertEquals(1, DownloadPolicy.clampConcurrent(0));
        assertEquals(1, DownloadPolicy.clampConcurrent(-4));
        assertEquals(3, DownloadPolicy.clampConcurrent(3));
        assertEquals(5, DownloadPolicy.clampConcurrent(99));
    }

    @Test
    public void storageLimitAndLowSpaceChecks() {
        long mib = 1024L * 1024L;
        assertFalse(DownloadPolicy.storageLimitReached(100L * mib, 0));
        assertFalse(DownloadPolicy.storageLimitReached(99L * mib, 100));
        assertTrue(DownloadPolicy.storageLimitReached(100L * mib, 100));
        assertTrue(DownloadPolicy.storageLimitReached(101L * mib, 100));
        assertEquals(0L, DownloadPolicy.limitBytes(0));

        assertTrue(DownloadPolicy.lowStorage(10L * mib));
        assertFalse(DownloadPolicy.lowStorage(DownloadPolicy.LOW_STORAGE_BYTES));
        assertFalse(DownloadPolicy.lowStorage(2L * 1024L * mib));
    }

    @Test
    public void wifiOnlyHoldsUntilUnmetered() {
        assertTrue(DownloadPolicy.shouldHoldForNetwork(true, false));
        assertFalse(DownloadPolicy.shouldHoldForNetwork(true, true));
        assertFalse(DownloadPolicy.shouldHoldForNetwork(false, false));
        assertFalse(DownloadPolicy.shouldHoldForNetwork(false, true));
    }

    @Test
    public void speedIsComputedFromByteDelta() {
        assertEquals(0L, DownloadPolicy.speedBytesPerSecond(1000, 500, 0));
        assertEquals(0L, DownloadPolicy.speedBytesPerSecond(500, 1000, 1000));
        assertEquals(0L, DownloadPolicy.speedBytesPerSecond(500, 500, 1000));
        assertEquals(500L, DownloadPolicy.speedBytesPerSecond(1500, 500, 2000));
        assertEquals(1048576L, DownloadPolicy.speedBytesPerSecond(3L * 1048576L, 1048576L, 2000));
    }

    @Test
    public void etaRequiresReliableInputs() {
        long mib = 1024L * 1024L;
        assertEquals(-1L, DownloadPolicy.etaSeconds(0, 0, 1000));
        assertEquals(-1L, DownloadPolicy.etaSeconds(10L * mib, 0, 0));
        assertEquals(-1L, DownloadPolicy.etaSeconds(10L * mib, 10L * mib, 5000));
        assertEquals(-1L, DownloadPolicy.etaSeconds(10L * mib, 12L * mib, 5000));
        assertEquals(10L, DownloadPolicy.etaSeconds(10L * mib, 0, mib));
        assertEquals(5L, DownloadPolicy.etaSeconds(10L * mib, 5L * mib, mib));
        // Ceiling division so a partial second still shows as one second left.
        assertEquals(2L, DownloadPolicy.etaSeconds(10, 0, 6));
    }

    @Test
    public void progressPercentHandlesUnknownTotal() {
        assertEquals(-1, DownloadPolicy.progressPercent(500, 0));
        assertEquals(-1, DownloadPolicy.progressPercent(500, -10));
        assertEquals(0, DownloadPolicy.progressPercent(0, 1000));
        assertEquals(25, DownloadPolicy.progressPercent(250, 1000));
        assertEquals(100, DownloadPolicy.progressPercent(1000, 1000));
        assertEquals(100, DownloadPolicy.progressPercent(2000, 1000));
        assertEquals(0, DownloadPolicy.progressPercent(-5, 1000));
    }

    @Test
    public void byteAndSpeedFormatting() {
        long mib = 1024L * 1024L;
        assertEquals("0 B", DownloadPolicy.formatBytes(0));
        assertEquals("512 B", DownloadPolicy.formatBytes(512));
        assertEquals("1.0 KB", DownloadPolicy.formatBytes(1024));
        assertEquals("12.3 MB", DownloadPolicy.formatBytes((long) (12.3 * mib)));
        assertEquals("1.50 GB", DownloadPolicy.formatBytes(1536L * mib));
        assertEquals("—", DownloadPolicy.formatBytes(-1));
        assertEquals("2.0 MB/s", DownloadPolicy.formatSpeed(2L * mib));
    }

    @Test
    public void etaFormatting() {
        assertEquals("", DownloadPolicy.formatEta(-1));
        assertEquals("0:00", DownloadPolicy.formatEta(0));
        assertEquals("0:45", DownloadPolicy.formatEta(45));
        assertEquals("2:05", DownloadPolicy.formatEta(125));
        assertEquals("1:02:03", DownloadPolicy.formatEta(3723));
    }
}
