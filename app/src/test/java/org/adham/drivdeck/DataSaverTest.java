package org.adham.drivdeck;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The saver rule on its own: playback the driver asked for is never in here, because that traffic
 * is the whole point of the screen. Only traffic nobody requested gets held.
 */
public final class DataSaverTest {
    @Test
    public void unmeteredNetworksAlwaysFetch() {
        assertTrue(DataSaver.mayFetch(true, true));
        assertTrue(DataSaver.mayFetch(false, true));
    }

    @Test
    public void meteredNetworkFetchesOnlyWhenTheSaverIsOff() {
        assertFalse(DataSaver.mayFetch(true, false));
        assertTrue(DataSaver.mayFetch(false, false));
    }
}
