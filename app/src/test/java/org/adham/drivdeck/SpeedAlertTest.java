package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpeedAlertTest {
    private static final int LIMIT = 90;
    private static final long START = 1_000_000L;

    @Test
    public void noLimitMeansNoWarning() {
        SpeedAlert alert = new SpeedAlert();
        assertFalse(alert.update(180, 0, START));
        assertFalse(alert.isOver());
    }

    @Test
    public void crossingTheLimitWarnsOnceThenHolds() {
        SpeedAlert alert = new SpeedAlert();
        assertFalse(alert.update(88, LIMIT, START));
        assertTrue("crossing must beep", alert.update(95, LIMIT, START + 1000));
        assertFalse("staying over must not beep again at once",
                alert.update(96, LIMIT, START + 2000));
        assertTrue("the sign stays red while the car is over", alert.isOver());
    }

    @Test
    public void aReadingThatGrazesTheLimitStaysQuiet() {
        SpeedAlert alert = new SpeedAlert();
        // GPS speed wobbles by a couple of km/h around a steady value.
        assertFalse(alert.update(91, LIMIT, START));
        assertFalse(alert.update(92, LIMIT, START + 1000));
        assertFalse(alert.update(89, LIMIT, START + 2000));
        assertFalse(alert.isOver());
    }

    @Test
    public void slowingDownBelowTheLimitClearsIt() {
        SpeedAlert alert = new SpeedAlert();
        assertTrue(alert.update(100, LIMIT, START));
        assertFalse(alert.update(95, LIMIT, START + 1000));
        assertTrue("inside the slack band the sign is still red", alert.isOver());
        assertFalse(alert.update(86, LIMIT, START + 2000));
        assertFalse(alert.isOver());
    }

    @Test
    public void aLongOverspeedKeepsRepeatingOnTheInterval() {
        SpeedAlert alert = new SpeedAlert();
        assertTrue(alert.update(120, LIMIT, START));
        assertFalse(alert.update(121, LIMIT, START + SpeedAlert.REPEAT_MS - 1));
        assertTrue(alert.update(122, LIMIT, START + SpeedAlert.REPEAT_MS));
    }

    @Test
    public void aResetMakesTheNextCrossingWarnAgain() {
        SpeedAlert alert = new SpeedAlert();
        assertTrue(alert.update(120, LIMIT, START));
        alert.reset();
        assertFalse(alert.isOver());
        assertTrue(alert.update(120, LIMIT, START + 500));
    }

    @Test
    public void onlyAPlausibleLimitIsKept() {
        assertEquals(0, CarSpeedPrefs.clampLimit(0));
        assertEquals(0, CarSpeedPrefs.clampLimit(5));
        assertEquals(0, CarSpeedPrefs.clampLimit(300));
        assertEquals(90, CarSpeedPrefs.clampLimit(90));
        assertEquals(10, CarSpeedPrefs.clampLimit(10));
        assertEquals(250, CarSpeedPrefs.clampLimit(250));
    }

    @Test
    public void metresPerSecondBecomeRoadSpeed() {
        assertEquals(3.6, CarSpeedPrefs.kmh(1f), 0.001);
        assertEquals(0.0, CarSpeedPrefs.kmh(0f), 0.001);
        assertEquals(100.08, CarSpeedPrefs.kmh(27.8f), 0.1);
    }

    @Test
    public void aParkedReadingCountsAsStopped() {
        // A receiver sitting still still drifts a kilometre or two an hour.
        assertEquals(0.0, CarSpeedPrefs.withDeadband(0.0), 0.001);
        assertEquals(0.0, CarSpeedPrefs.withDeadband(1.0), 0.001);
        assertEquals(0.0, CarSpeedPrefs.withDeadband(CarSpeedPrefs.STOP_KMH - 0.1), 0.001);
        assertEquals(4.5, CarSpeedPrefs.withDeadband(4.5), 0.001);
    }
}
