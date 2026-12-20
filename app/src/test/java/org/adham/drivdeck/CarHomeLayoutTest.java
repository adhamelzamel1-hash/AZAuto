package org.adham.drivdeck;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CarHomeLayoutTest {
    @Test
    public void defaultsTileTheWholeGrid() {
        int area = 0;
        for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
            int[] rect = CarHomeLayout.defaultRect(i);
            area += rect[2] * rect[3];
            for (int j = i + 1; j < CarHomeLayout.BLOCKS.length; j++) {
                assertFalse("blocks " + i + " and " + j + " overlap",
                        CarHomeLayout.collides(rect, CarHomeLayout.defaultRect(j)));
            }
        }
        assertEquals(CarHomeLayout.COLS * CarHomeLayout.ROWS, area);
    }

    @Test
    public void rectSurvivesAnEncodeRoundTrip() {
        int[] rect = new int[]{3, 4, 9, 5};
        assertArrayEquals(rect, CarHomeLayout.decode(CarHomeLayout.encode(rect)));
    }

    @Test
    public void unreadableEntriesFallBack() {
        assertNull(CarHomeLayout.decode(null));
        assertNull(CarHomeLayout.decode("1,2,3"));
        assertNull(CarHomeLayout.decode("1,2,3,x"));
        assertNull(CarHomeLayout.decode(""));
    }

    @Test
    public void clampedIntoTheGrid() {
        int clock = CarHomeLayout.indexFor(CarHomeLayout.CLOCK);
        assertArrayEquals(new int[]{18, 8, 6, 4},
                CarHomeLayout.clamp(clock, new int[]{40, 40, 6, 4}));
        assertArrayEquals(new int[]{0, 0, 24, 12},
                CarHomeLayout.clamp(clock, new int[]{40, 40, 99, 99}));
    }

    @Test
    public void clampedToItsMinimum() {
        assertArrayEquals(new int[]{0, 0, 6, 4},
                CarHomeLayout.clamp(CarHomeLayout.indexFor(CarHomeLayout.HERO),
                        new int[]{0, 0, 1, 1}));
        assertArrayEquals(new int[]{0, 0, 6, 1},
                CarHomeLayout.clamp(CarHomeLayout.indexFor(CarHomeLayout.TICKER),
                        new int[]{0, 0, 1, 1}));
    }

    @Test
    public void touchingEdgesAreNotOverlaps() {
        assertFalse(CarHomeLayout.collides(new int[]{0, 0, 5, 1}, new int[]{5, 0, 19, 1}));
        assertTrue(CarHomeLayout.collides(new int[]{0, 0, 6, 1}, new int[]{5, 0, 19, 1}));
    }

    @Test
    public void mirrorKeepsWidthAndSwapsSides() {
        int[] hero = CarHomeLayout.defaultRect(2);
        int[] clock = CarHomeLayout.defaultRect(3);
        assertEquals(11, CarHomeLayout.mirrorX(hero[0], hero[2]));
        assertEquals(0, CarHomeLayout.mirrorX(clock[0], clock[2]));
    }

    @Test
    public void unknownBlockHasNoIndex() {
        assertEquals(-1, CarHomeLayout.indexFor("nowhere"));
        assertEquals(0, CarHomeLayout.indexFor(CarHomeLayout.WEATHER));
    }

    @Test
    public void dragMovesByWholeCells() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        assertArrayEquals(new int[]{2, 1, 13, 11},
                CarHomeLayout.dragged(hero, CarHomeLayout.defaultRect(hero),
                        2, 2, CarHomeLayout.DRAG_MOVE, new int[0][]));
        int weather = CarHomeLayout.indexFor(CarHomeLayout.WEATHER);
        assertArrayEquals(new int[]{4, 3, 5, 1},
                CarHomeLayout.dragged(weather, CarHomeLayout.defaultRect(weather),
                        4, 3, CarHomeLayout.DRAG_MOVE, new int[0][]));
    }

    @Test
    public void dragStopsAtTheGridEdge() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        assertArrayEquals(new int[]{11, 1, 13, 11},
                CarHomeLayout.dragged(hero, CarHomeLayout.defaultRect(hero),
                        30, 0, CarHomeLayout.DRAG_MOVE, new int[0][]));
    }

    @Test
    public void resizeKeepsTheMinimumAndTheGrid() {
        int ticker = CarHomeLayout.indexFor(CarHomeLayout.TICKER);
        assertArrayEquals(new int[]{1, 0, 23, 1},
                CarHomeLayout.dragged(ticker, CarHomeLayout.defaultRect(ticker),
                        4, 0, CarHomeLayout.DRAG_GROW, new int[0][]));
        int clock = CarHomeLayout.indexFor(CarHomeLayout.CLOCK);
        assertArrayEquals(new int[]{13, 1, 4, 3},
                CarHomeLayout.dragged(clock, CarHomeLayout.defaultRect(clock),
                        -20, -20, CarHomeLayout.DRAG_GROW, new int[0][]));
    }

    @Test
    public void edgeDragsChangeOneDimension() {
        int clock = CarHomeLayout.indexFor(CarHomeLayout.CLOCK);
        assertArrayEquals(new int[]{13, 1, 8, 11},
                CarHomeLayout.dragged(clock, CarHomeLayout.defaultRect(clock),
                        -3, -7, CarHomeLayout.DRAG_WIDTH, new int[0][]));
        assertArrayEquals(new int[]{13, 1, 11, 4},
                CarHomeLayout.dragged(clock, CarHomeLayout.defaultRect(clock),
                        -3, -7, CarHomeLayout.DRAG_HEIGHT, new int[0][]));
    }

    @Test
    public void dragOntoANeighbourIsRefused() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        int[][] weatherOnly = {CarHomeLayout.defaultRect(0), null, null, null};
        assertNull(CarHomeLayout.dragged(hero, CarHomeLayout.defaultRect(hero),
                0, -1, CarHomeLayout.DRAG_MOVE, weatherOnly));
    }

    @Test
    public void dragUpToANeighbourIsAllowed() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        int[][] weatherOnly = {CarHomeLayout.defaultRect(0), null, null, null};
        assertArrayEquals(new int[]{5, 1, 13, 11},
                CarHomeLayout.dragged(hero, CarHomeLayout.defaultRect(hero),
                        5, 0, CarHomeLayout.DRAG_MOVE, weatherOnly));
    }
}
