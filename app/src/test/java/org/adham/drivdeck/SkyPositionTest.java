package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.Test;

public class SkyPositionTest {
    private static final double GREENWICH_LAT = 51.4777;
    private static final double GREENWICH_LON = 0.0;
    private static final double CAIRO_LAT = 30.0444;
    private static final double CAIRO_LON = 31.2357;

    @Test
    public void theJulianDayEpochIsExact() {
        assertEquals(2451545.0, SkyPosition.julianDay(utc(2000, 1, 1, 12, 0)), 0.0001);
    }

    @Test
    public void siderealTimeStartsWhereTheAlmanacPutsIt() {
        assertEquals(280.4606, SkyPosition.gmst(utc(2000, 1, 1, 12, 0)), 0.001);
    }

    @Test
    public void theSunIsWhereItSaysAtGreenwichNoonOnTheSolstice() {
        SkyPosition.Body sun = SkyPosition.sun(utc(2026, 6, 21, 11, 58),
                GREENWICH_LAT, GREENWICH_LON);
        // 90 - (51.48 - 23.44) is the noon height a northern observer sees on that day.
        assertEquals(61.96, sun.altitude, 0.5);
        assertEquals(180.0, sun.azimuth, 2.0);
        assertTrue(sun.isUp());
    }

    @Test
    public void theSunIsLowInTheSouthEastOnACairoWinterMorning() {
        SkyPosition.Body sun = SkyPosition.sun(utc(2026, 12, 21, 5, 30), CAIRO_LAT, CAIRO_LON);
        assertTrue("sun should be up by 07:30 local", sun.altitude > 5);
        assertTrue("morning sun belongs in the east, got " + sun.azimuth,
                sun.azimuth > 90 && sun.azimuth < 150);
    }

    @Test
    public void theSunIsUnderTheGroundAtCairoMidnight() {
        SkyPosition.Body sun = SkyPosition.sun(utc(2026, 12, 21, 22, 0), CAIRO_LAT, CAIRO_LON);
        assertFalse(sun.isUp());
        assertTrue(sun.altitude < -12);
    }

    @Test
    public void theHighestPointOfTheDayTracksTheSeason() {
        double summer = SkyPosition.sun(utc(2026, 6, 21, 9, 47), CAIRO_LAT, CAIRO_LON).altitude;
        double winter = SkyPosition.sun(utc(2026, 12, 21, 9, 47), CAIRO_LAT, CAIRO_LON).altitude;
        // Cairo tilts between 83.4 and 36.5 degrees, so the two seasons must be far apart.
        assertEquals(83.4, summer, 1.0);
        assertEquals(36.5, winter, 1.0);
        assertEquals(46.9, summer - winter, 1.0);
    }

    @Test
    public void theMoonStaysInsideTheSkyAndCarriesItsRealPhase() {
        SkyPosition.Body moon = SkyPosition.moon(utc(2026, 12, 21, 20, 0), CAIRO_LAT, CAIRO_LON);
        assertTrue(moon.altitude >= -90 && moon.altitude <= 90);
        assertTrue(moon.azimuth >= 0 && moon.azimuth < 360);
        assertTrue(moon.illumination >= 0 && moon.illumination <= 1);
        // Three days before the solstice the moon was near last quarter, so it is partly lit.
        assertTrue(moon.illumination > 0.1 && moon.illumination < 0.95);
    }

    @Test
    public void illuminationFollowsTheAngleBetweenTheMoonAndTheSun() {
        assertEquals(0.0, SkyPosition.illumination(0), 0.0001);
        assertEquals(0.5, SkyPosition.illumination(90), 0.0001);
        assertEquals(1.0, SkyPosition.illumination(180), 0.0001);
        assertEquals(0.5, SkyPosition.illumination(270), 0.0001);
    }

    @Test
    public void aBodyCrossesFromLeftToRightAsItSwingsSouth() {
        assertEquals(0.0, new SkyPosition.Body(10, 90, 1, false).crossing(), 0.0001);
        assertEquals(0.5, new SkyPosition.Body(10, 180, 1, false).crossing(), 0.0001);
        assertEquals(1.0, new SkyPosition.Body(10, 270, 1, false).crossing(), 0.0001);
    }

    private static long utc(int year, int month, int day, int hour, int minute) {
        return LocalDateTime.of(year, month, day, hour, minute)
                .toInstant(ZoneOffset.UTC).toEpochMilli();
    }
}
