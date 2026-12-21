package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.Locale;

/** The maths the drawn faces rely on, checked without a screen. */
public final class HondaFacesTest {

    @Test
    public void everyDigitLightsTheSegmentsSomebodyReadingAPanelWouldExpect() {
        assertEquals("top, both sides, bottom", 0b0111111, HondaFaces.segmentsFor('0'));
        assertEquals("the right hand side only", 0b0000110, HondaFaces.segmentsFor('1'));
        assertEquals("every segment", 0b1111111, HondaFaces.segmentsFor('8'));
        assertEquals("nothing", 0, HondaFaces.segmentsFor('x'));
        assertTrue(HondaFaces.segmentOn(HondaFaces.segmentsFor('7'), 0));
        assertFalse(HondaFaces.segmentOn(HondaFaces.segmentsFor('7'), 4));
        assertFalse(HondaFaces.segmentOn(HondaFaces.segmentsFor('7'), 7));
    }

    @Test
    public void aGaugeStaysOnItsScaleInsteadOfSwingingPastIt() {
        assertEquals(0.5, HondaFaces.fraction(50, 100), 0.0001);
        assertEquals(0.0, HondaFaces.fraction(-20, 100), 0.0001);
        assertEquals(1.0, HondaFaces.fraction(240, 100), 0.0001);
        assertEquals(0.0, HondaFaces.fraction(30, 0), 0.0001);
    }

    @Test
    public void handsPointWhereTheTimeSaysTheyShould() {
        assertEquals(0f, HondaFaces.handAngle(12, 12), 0.001f);
        assertEquals(90f, HondaFaces.handAngle(3, 12), 0.001f);
        assertEquals(180f, HondaFaces.handAngle(30, 60), 0.001f);
        assertEquals(270f, HondaFaces.handAngle(45, 60), 0.001f);
        assertEquals(0f, HondaFaces.handAngle(60, 60), 0.001f);
    }

    @Test
    public void theTimeOnTheFaceFollowsHowThePhoneDisplaysHours() {
        Calendar noon = Calendar.getInstance();
        noon.set(2026, Calendar.DECEMBER, 21, 12, 5, 0);
        assertEquals("12:05", HondaFaces.clockText(noon, false));
        assertEquals("12:05", HondaFaces.clockText(noon, true));

        Calendar evening = Calendar.getInstance();
        evening.set(2026, Calendar.DECEMBER, 21, 20, 41, 0);
        assertEquals("8:41", HondaFaces.clockText(evening, false));
        assertEquals("20:41", HondaFaces.clockText(evening, true));

        Calendar midnight = Calendar.getInstance();
        midnight.set(2026, Calendar.DECEMBER, 21, 0, 0, 0);
        assertEquals("12:00", HondaFaces.clockText(midnight, false));
        assertEquals("00:00", HondaFaces.clockText(midnight, true));
    }

    @Test
    public void aMissingWordNeverStopsADialFromBeingDrawn() {
        assertEquals("", HondaFaces.upper(null));
        assertEquals("THU", HondaFaces.upper("Thu"));
    }

    @Test
    public void theBatteryOnTheFaceIsTheBatteryThePhoneReports() {
        assertEquals(86, WatchData.batteryPercent(86, 100));
        assertEquals(50, WatchData.batteryPercent(1, 2));
        assertEquals(0, WatchData.batteryPercent(0, 100));
        assertEquals(WatchData.UNKNOWN, WatchData.batteryPercent(-1, 100));
        assertEquals(WatchData.UNKNOWN, WatchData.batteryPercent(40, 0));
    }

    @Test
    public void theStepCountNeverGoesBackwardsWhenThePhoneReboots() {
        assertEquals(120, WatchData.stepsForDay(1120, 1000));
        assertEquals(0, WatchData.stepsForDay(900, 1000));
        assertEquals(0, WatchData.stepsForDay(500, -1));
        assertEquals(WatchData.UNKNOWN, WatchData.stepsForDay(-1, 0));
    }

    @Test
    public void aNewDayOnTheCalendarStartsTheCountAgain() {
        long day = WatchData.epochDay(0L);
        assertEquals(0L, day);
        assertEquals(1L, WatchData.epochDay(24L * 60 * 60 * 1000L));
        assertEquals(0L, WatchData.epochDay(23L * 60 * 60 * 1000L));
        Calendar calendar = Calendar.getInstance(Locale.US);
        calendar.setTimeInMillis(48L * 60 * 60 * 1000L);
        assertEquals(2L, WatchData.epochDay(calendar.getTimeInMillis()));
    }
}
