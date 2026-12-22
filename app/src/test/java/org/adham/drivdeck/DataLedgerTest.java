package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The counting book: a day's bytes live under one key per reason, and the size written beside that
 * reason has to be readable on a phone screen at arm's length.
 */
public final class DataLedgerTest {
    @Test
    public void keysKeepDaysAndReasonsApart() {
        assertEquals("2026-12-22:map", DataLedger.key(DataLedger.MAP, "2026-12-22"));
        assertNotEquals(DataLedger.key(DataLedger.MAP, "2026-12-22"),
                DataLedger.key(DataLedger.NEWS, "2026-12-22"));
        assertNotEquals(DataLedger.key(DataLedger.MAP, "2026-12-22"),
                DataLedger.key(DataLedger.MAP, "2026-12-21"));
    }

    @Test
    public void countedReasonsAreDistinctAndComplete() {
        assertEquals(6, DataLedger.CATEGORIES.length);
        for (int i = 0; i < DataLedger.CATEGORIES.length; i++) {
            assertTrue(DataLedger.CATEGORIES[i].length() > 0);
            for (int j = i + 1; j < DataLedger.CATEGORIES.length; j++) {
                assertNotEquals(DataLedger.CATEGORIES[i], DataLedger.CATEGORIES[j]);
            }
        }
    }

    @Test
    public void aDayIsNamedByItsDate() {
        assertEquals(DataLedger.dayOf(0L).length(), "1970-01-01".length());
        assertTrue(DataLedger.dayOf(0L).compareTo("2026-01-01") < 0);
        assertTrue(DataLedger.dayOf(System.currentTimeMillis())
                .compareTo(DataLedger.dayOf(0L)) > 0);
    }

    @Test
    public void daysSortTheWayTheyRead() {
        assertTrue(DataLedger.dayOf(1_700_000_000_000L)
                .compareTo(DataLedger.dayOf(1_800_000_000_000L)) < 0);
    }

    @Test
    public void bytesRoundToTheUnitThatFits() {
        assertEquals("0 B", DataLedger.formatBytes(0L));
        assertEquals("512 B", DataLedger.formatBytes(512L));
        assertEquals("1.0 KB", DataLedger.formatBytes(1024L));
        assertEquals("1.5 KB", DataLedger.formatBytes(1536L));
        assertEquals("1.0 MB", DataLedger.formatBytes(1024L * 1024L));
        assertEquals("12.3 MB", DataLedger.formatBytes((long) (1024 * 1024 * 12.3)));
        assertEquals("100 MB", DataLedger.formatBytes(1024L * 1024 * 100));
        assertEquals("1.0 GB", DataLedger.formatBytes(1024L * 1024 * 1024));
    }
}
