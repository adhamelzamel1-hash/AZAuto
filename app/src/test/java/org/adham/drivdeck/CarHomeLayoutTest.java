package org.adham.drivdeck;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CarHomeLayoutTest {
    private static final int SIGN = CarHomeLayout.indexFor(CarHomeLayout.SIGN);

    @Test
    public void defaultsTileTheWholeGrid() {
        int area = 0;
        for (int i = 0; i < CarHomeLayout.CARDS.length; i++) {
            int[] rect = CarHomeLayout.defaultRect(i);
            area += rect[2] * rect[3];
            for (int j = i + 1; j < CarHomeLayout.CARDS.length; j++) {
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

    @Test
    public void aDefaultBoardFillsTheGrid() {
        int area = 0;
        int[][] board = new int[CarHomeLayout.BLOCKS.length][];
        for (int i = 0; i < CarHomeLayout.CARDS.length; i++) {
            board[i] = CarHomeLayout.defaultRect(i);
            area += board[i][2] * board[i][3];
        }
        assertEquals(CarHomeLayout.COLS * CarHomeLayout.ROWS, area);
    }

    @Test
    public void growingABorderTakesWidthFromTheNeighbour() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        int[][] next = CarHomeLayout.stretch(hero, defaultBoard(),
                2, 0, CarHomeLayout.DRAG_WIDTH);
        assertArrayEquals(new int[]{0, 1, 15, 11}, next[hero]);
        assertArrayEquals(new int[]{15, 1, 9, 11},
                next[CarHomeLayout.indexFor(CarHomeLayout.CLOCK)]);
    }

    @Test
    public void shrinkingABorderHandsTheWidthBack() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        int[][] next = CarHomeLayout.stretch(hero, defaultBoard(),
                -3, 0, CarHomeLayout.DRAG_WIDTH);
        assertArrayEquals(new int[]{0, 1, 10, 11}, next[hero]);
        assertArrayEquals(new int[]{10, 1, 14, 11},
                next[CarHomeLayout.indexFor(CarHomeLayout.CLOCK)]);
    }

    @Test
    public void aBorderStopsWhereTheNeighbourRunsOutOfRoom() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        // The clock may not go under its own four columns, so the hero cannot reach column 24.
        assertNull(CarHomeLayout.stretch(hero, defaultBoard(),
                20, 0, CarHomeLayout.DRAG_WIDTH));
        int[][] fits = CarHomeLayout.stretch(hero, defaultBoard(),
                7, 0, CarHomeLayout.DRAG_WIDTH);
        assertArrayEquals(new int[]{0, 1, 20, 11}, fits[hero]);
        assertArrayEquals(new int[]{20, 1, 4, 11},
                fits[CarHomeLayout.indexFor(CarHomeLayout.CLOCK)]);
    }

    @Test
    public void aStripGrowsDownByPushingTheRowBelow() {
        int weather = CarHomeLayout.indexFor(CarHomeLayout.WEATHER);
        int[][] next = CarHomeLayout.stretch(weather, defaultBoard(),
                0, 1, CarHomeLayout.DRAG_HEIGHT);
        assertArrayEquals(new int[]{0, 0, 5, 2}, next[weather]);
        assertArrayEquals(new int[]{0, 2, 13, 10},
                next[CarHomeLayout.indexFor(CarHomeLayout.HERO)]);
    }

    @Test
    public void stretchLeavesTheBoardWithoutOverlaps() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        int[][] next = CarHomeLayout.stretch(hero, defaultBoard(),
                -4, -2, CarHomeLayout.DRAG_GROW);
        assertCardsDoNotOverlap(next);
    }

    @Test
    public void theSignFloatsAboveTheCardsItCrosses() {
        assertTrue("the sign is meant to sit over the ticker",
                CarHomeLayout.collides(CarHomeLayout.defaultRect(SIGN),
                        CarHomeLayout.defaultRect(CarHomeLayout.indexFor(CarHomeLayout.TICKER))));
        assertArrayEquals(new int[]{13, 4, 2, 4},
                CarHomeLayout.slide(SIGN, defaultBoard(), -8, 4)[SIGN]);
    }

    @Test
    public void aHiddenCardHandsItsCellsToTheRest() {
        int[][] board = defaultBoard();
        board[CarHomeLayout.indexFor(CarHomeLayout.WEATHER)] = null;
        int ticker = CarHomeLayout.indexFor(CarHomeLayout.TICKER);
        assertArrayEquals(new int[]{0, 0, 19, 1},
                CarHomeLayout.slide(ticker, board, -5, 0)[ticker]);
    }

    @Test
    public void aBlockedMoveTradesPlacesWithTheCardItLandsOn() {
        int clock = CarHomeLayout.indexFor(CarHomeLayout.CLOCK);
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        int[][] next = CarHomeLayout.slide(clock, defaultBoard(), -14, 0);
        assertArrayEquals(CarHomeLayout.defaultRect(hero), next[clock]);
        assertArrayEquals(CarHomeLayout.defaultRect(clock), next[hero]);
        assertCardsDoNotOverlap(next);
        assertEquals(CarHomeLayout.COLS * CarHomeLayout.ROWS, tiledArea(next));
    }

    @Test
    public void aCardRefusesATradeIntoTooSmallASlot() {
        int weather = CarHomeLayout.indexFor(CarHomeLayout.WEATHER);
        assertNull("the ticker needs more columns than the strip can give back",
                CarHomeLayout.slide(weather, defaultBoard(), 14, 0));
    }

    @Test
    public void aCardComingBackTakesItsOwnPlaceAgain() {
        int weather = CarHomeLayout.indexFor(CarHomeLayout.WEATHER);
        int[][] board = defaultBoard();
        board[weather] = null;
        assertArrayEquals(CarHomeLayout.defaultRect(weather),
                CarHomeLayout.firstFit(weather, board, CarHomeLayout.defaultRect(weather)));
    }

    @Test
    public void aCardComingBackShrinksToWhatIsLeft() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        int[][] board = {new int[]{0, 0, 18, 2}, null, null, null, null};
        assertArrayEquals(new int[]{18, 0, 6, 11},
                CarHomeLayout.firstFit(hero, board, new int[]{0, 0, 13, 11}));
    }

    @Test
    public void aFullBoardKeepsTheCardHidden() {
        int weather = CarHomeLayout.indexFor(CarHomeLayout.WEATHER);
        int[][] board = {null, new int[]{0, 0, 24, 1},
                CarHomeLayout.defaultRect(CarHomeLayout.indexFor(CarHomeLayout.HERO)),
                CarHomeLayout.defaultRect(CarHomeLayout.indexFor(CarHomeLayout.CLOCK)),
                CarHomeLayout.defaultRect(SIGN)};
        assertNull(CarHomeLayout.firstFit(weather, board, CarHomeLayout.defaultRect(weather)));
    }

    @Test
    public void slideMovesABlockOnlyIntoFreeCells() {
        int hero = CarHomeLayout.indexFor(CarHomeLayout.HERO);
        assertNull(CarHomeLayout.slide(hero, defaultBoard(), 0, -1));
        int[][] shorter = CarHomeLayout.stretch(hero, defaultBoard(),
                0, -2, CarHomeLayout.DRAG_HEIGHT);
        int[][] moved = CarHomeLayout.slide(hero, shorter, 0, 2);
        assertArrayEquals(new int[]{0, 3, 13, 9}, moved[hero]);
    }

    @Test
    public void theSignSlotStaysBadgeSized() {
        assertArrayEquals(new int[]{0, 0, 6, 6},
                CarHomeLayout.clamp(SIGN, new int[]{0, 0, 24, 12}));
        int[][] board = defaultBoard();
        board[SIGN] = new int[]{0, 0, 2, 4};
        assertArrayEquals(new int[]{0, 0, 6, 4},
                CarHomeLayout.stretch(SIGN, board, 10, 0, CarHomeLayout.DRAG_WIDTH)[SIGN]);
    }

    /**
     * The overlay's hit map, in plain pixels: whichever of the two corners is nearer answers, and a
     * band along an edge sizes that one way. Both editors read the same numbers off the same box.
     */
    @Test
    public void a_touch_lands_on_exactly_one_part_of_a_block() {
        assertEquals(CarHomeLayout.ZONE_OUTSIDE, zone(401, 100));
        assertEquals(CarHomeLayout.ZONE_OUTSIDE, zone(-1, 100));
        assertEquals(CarHomeLayout.ZONE_OUTSIDE, zone(200, 201));
        assertEquals(CarHomeLayout.ZONE_BODY, zone(200, 100));
        assertEquals(CarHomeLayout.ZONE_CLOSE, zone(396, 4));
        assertEquals(CarHomeLayout.ZONE_GROW, zone(396, 196));
        assertEquals(CarHomeLayout.ZONE_WIDTH, zone(395, 100));
        assertEquals(CarHomeLayout.ZONE_HEIGHT, zone(200, 196));
    }

    /** A one row pill has to keep a body to drag by, so its handles shrink with it instead. */
    @Test
    public void a_thin_card_is_still_draggable_because_its_handles_keep_out_of_the_way() {
        assertEquals(13.5f, CarHomeLayout.cornerReach(400f, 30f, 20f), 0.001f);
        assertEquals(CarHomeLayout.ZONE_BODY, zone(200, 15, 400f, 30f));
        assertEquals(CarHomeLayout.ZONE_GROW, zone(396, 27, 400f, 30f));
        assertEquals(CarHomeLayout.ZONE_CLOSE, zone(396, 3, 400f, 30f));
    }

    @Test
    public void a_handle_never_eats_a_block_smaller_than_itself() {
        assertEquals(9f, CarHomeLayout.cornerReach(20f, 400f, 20f), 0.001f);
        assertEquals(20f, CarHomeLayout.cornerReach(400f, 400f, 20f), 0.001f);
        assertEquals(0f, CarHomeLayout.cornerReach(0f, 400f, 20f), 0.001f);
    }

    /** A restore tab may only offer what this screen's own cross took away, never a phone switch. */
    @Test
    public void only_the_names_in_a_list_count_as_hidden_on_the_car() {
        assertFalse(CarHomeLayout.listed("", CarHomeLayout.CLOCK));
        assertFalse(CarHomeLayout.listed(null, CarHomeLayout.CLOCK));
        assertFalse(CarHomeLayout.listed("clock", CarHomeLayout.CLOCK + "x"));
        assertTrue(CarHomeLayout.listed("weather,clock", CarHomeLayout.CLOCK));
        assertFalse(CarHomeLayout.listed("clock", ""));
    }

    @Test
    public void the_hidden_list_gains_and_loses_one_name_without_disturbing_the_rest() {
        assertEquals("clock", CarHomeLayout.listing("", CarHomeLayout.CLOCK, true));
        assertEquals("weather,clock,hero",
                CarHomeLayout.listing("weather,clock", CarHomeLayout.HERO, true));
        assertEquals("weather", CarHomeLayout.listing("clock,weather", CarHomeLayout.CLOCK, false));
        assertEquals("weather", CarHomeLayout.listing("weather", CarHomeLayout.CLOCK, false));
        assertEquals("", CarHomeLayout.listing("clock", CarHomeLayout.CLOCK, false));
        assertEquals("pressing twice changes nothing",
                "clock", CarHomeLayout.listing("clock", CarHomeLayout.CLOCK, true));
    }

    private static int zone(float x, float y) {
        return zone(x, y, 400f, 200f);
    }

    /** The block is always drawn from the same top-left, so only the touch and the size vary. */
    private static int zone(float x, float y, float width, float height) {
        return CarHomeLayout.zoneAt(x, y, 0f, 0f, width, height, 20f, 10f);
    }

    private static int[][] defaultBoard() {
        int[][] board = new int[CarHomeLayout.BLOCKS.length][];
        for (int i = 0; i < board.length; i++) {
            board[i] = CarHomeLayout.defaultRect(i);
        }
        return board;
    }

    /** The cards tile the grid; the sign is allowed to lie across them. */
    private static void assertCardsDoNotOverlap(int[][] board) {
        for (int i = 0; i < CarHomeLayout.CARDS.length; i++) {
            for (int j = i + 1; j < CarHomeLayout.CARDS.length; j++) {
                assertFalse("cards " + i + " and " + j + " overlap",
                        CarHomeLayout.collides(board[i], board[j]));
            }
        }
    }

    private static int tiledArea(int[][] board) {
        int area = 0;
        for (int i = 0; i < CarHomeLayout.CARDS.length; i++) {
            area += board[i] == null ? 0 : board[i][2] * board[i][3];
        }
        return area;
    }
}
