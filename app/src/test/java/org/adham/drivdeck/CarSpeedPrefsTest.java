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

    @Test
    public void the_car_presets_climb_the_way_a_road_does() {
        assertEquals(30, CarSpeedPrefs.CAR_PRESETS[0]);
        for (int index = 1; index < CarSpeedPrefs.CAR_PRESETS.length; index++) {
            assertTrue("each preset is a bigger limit than the one before it",
                    CarSpeedPrefs.CAR_PRESETS[index] > CarSpeedPrefs.CAR_PRESETS[index - 1]);
        }
    }

    @Test
    public void the_first_lift_from_no_sign_lands_on_a_number_somebody_chose() {
        assertEquals(30, CarSpeedPrefs.stepped(0, CarSpeedPrefs.CAR_STEP));
        assertEquals("lowering an absent sign cannot invent one", 0,
                CarSpeedPrefs.stepped(0, -CarSpeedPrefs.CAR_STEP));
    }

    @Test
    public void stepping_down_past_the_smallest_sign_turns_it_off() {
        assertEquals(85, CarSpeedPrefs.stepped(90, -5));
        assertEquals(10, CarSpeedPrefs.stepped(15, -5));
        assertEquals(0, CarSpeedPrefs.stepped(10, -5));
        assertEquals(0, CarSpeedPrefs.stepped(10, -1));
    }

    @Test
    public void a_stepped_limit_is_always_one_the_plate_keeps() {
        assertEquals(250, CarSpeedPrefs.stepped(248, 5));
        assertEquals(250, CarSpeedPrefs.stepped(250, 5));
        for (int current : new int[]{0, 10, 30, 90, 250}) {
            for (int delta : new int[]{-5, -1, 1, 5}) {
                int next = CarSpeedPrefs.stepped(current, delta);
                assertEquals("stepping never produces a number the plate would drop to nothing",
                        next, CarSpeedPrefs.clampLimit(next));
            }
        }
    }
}
