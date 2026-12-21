package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The arithmetic behind the speed correction, checked without a phone or a road. */
public final class CarSpeedPrefsTest {

    private static final double EPS = 0.0001;

    @Test
    public void no_correction_leaves_the_reading_alone() {
        assertEquals(62.0, CarSpeedPrefs.corrected(62.0, 0), EPS);
        assertEquals(0.0, CarSpeedPrefs.corrected(0.0, 0), EPS);
    }

    @Test
    public void a_positive_shift_lifts_the_readout_and_the_tone_together() {
        double shifted = CarSpeedPrefs.corrected(62.0, 5);
        assertEquals(67.0, shifted, EPS);
        SpeedAlert alert = new SpeedAlert();
        assertTrue("a dial reading low still counts as over sixty",
                alert.update(shifted, 60, 0L));
        assertTrue("the same car without the correction is still under it",
                !new SpeedAlert().update(62.0, 60, 0L));
    }

    @Test
    public void a_parked_car_stays_parked_whatever_the_correction_says() {
        assertEquals("the receiver drifts a couple of km/h while stopped",
                0.0, CarSpeedPrefs.corrected(CarSpeedPrefs.withDeadband(1.4), 8), EPS);
        assertEquals(0.0, CarSpeedPrefs.corrected(0.0, 8), EPS);
    }

    @Test
    public void a_correction_that_would_push_the_car_backwards_stops_at_zero() {
        assertEquals(0.0, CarSpeedPrefs.corrected(3.0, -20), EPS);
        assertEquals(2.0, CarSpeedPrefs.corrected(12.0, -10), EPS);
    }

    @Test
    public void a_wild_entry_is_held_inside_the_range() {
        assertEquals(CarSpeedPrefs.MAX_OFFSET, CarSpeedPrefs.clampOffset(400));
        assertEquals(-CarSpeedPrefs.MAX_OFFSET, CarSpeedPrefs.clampOffset(-400));
        assertEquals(0, CarSpeedPrefs.clampOffset(0));
        assertEquals(-7, CarSpeedPrefs.clampOffset(-7));
    }

    @Test
    public void a_limit_outside_a_plausible_road_still_means_no_sign() {
        assertEquals(0, CarSpeedPrefs.clampLimit(0));
        assertEquals(0, CarSpeedPrefs.clampLimit(9));
        assertEquals(0, CarSpeedPrefs.clampLimit(251));
        assertEquals(120, CarSpeedPrefs.clampLimit(120));
    }
}
