package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class CarQueueSkipTest {
    @Test
    public void playlistMovesBetweenItemsWithoutWrapping() {
        assertEquals(1, CarQueue.skipTarget(0, 3, 1, false));
        assertEquals(2, CarQueue.skipTarget(1, 3, 1, false));
        assertEquals(1, CarQueue.skipTarget(2, 3, -1, false));
        assertEquals(0, CarQueue.skipTarget(1, 3, -1, false));
    }

    @Test
    public void playlistStopsAtBothEnds() {
        assertEquals(-1, CarQueue.skipTarget(2, 3, 1, false));
        assertEquals(-1, CarQueue.skipTarget(0, 3, -1, false));
    }

    @Test
    public void liveChannelsWrapAroundBothEnds() {
        assertEquals(0, CarQueue.skipTarget(4, 5, 1, true));
        assertEquals(4, CarQueue.skipTarget(0, 5, -1, true));
        assertEquals(3, CarQueue.skipTarget(4, 5, -1, true));
        assertEquals(1, CarQueue.skipTarget(0, 5, 1, true));
    }

    @Test
    public void singleItemHasNowhereToSkip() {
        assertEquals(-1, CarQueue.skipTarget(0, 1, 1, true));
        assertEquals(-1, CarQueue.skipTarget(0, 1, -1, true));
        assertEquals(-1, CarQueue.skipTarget(0, 0, 1, false));
        assertEquals(-1, CarQueue.skipTarget(-1, 3, 1, true));
    }
}
