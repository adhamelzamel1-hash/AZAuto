package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The screens a preview can stand in for. A preset has to dress itself the way the real head unit
 * dresses itself, and nothing the app has never seen may pass for a detected screen.
 */
public final class CarDisplayPrefsTest {

    /** The car's own rule, copied here so a silent change to either one shows up. */
    private static float expectedScale(int widthPx, int heightPx) {
        return Math.min(3f, Math.max(1f, Math.min(widthPx, heightPx) / 360f));
    }

    @Test
    public void a_preset_scales_the_way_the_head_unit_does() {
        assertEquals(4.0f / 3.0f, CarDisplayPrefs.preset(800, 480, 1.5f).uiScale, 0.0001f);
        assertEquals(2.0f, CarDisplayPrefs.preset(1280, 720, 2.0f).uiScale, 0.0001f);
        assertEquals(3.0f, CarDisplayPrefs.preset(1920, 1080, 2.0f).uiScale, 0.0001f);
    }

    @Test
    public void a_preset_never_goes_below_one_or_above_the_car_maximum() {
        assertEquals(1.0f, CarDisplayPrefs.preset(640, 360, 1.0f).uiScale, 0.0001f);
        assertEquals(1.0f, CarDisplayPrefs.preset(320, 240, 1.0f).uiScale, 0.0001f);
        assertEquals(3.0f, CarDisplayPrefs.preset(3840, 2160, 2.0f).uiScale, 0.0001f);
    }

    @Test
    public void a_preset_keeps_the_size_it_was_given() {
        CarDisplayPrefs.Viewport hd = CarDisplayPrefs.preset(1280, 720, 1.75f);
        assertEquals(1280, hd.widthPx);
        assertEquals(720, hd.heightPx);
        assertEquals(1.75f, hd.density, 0.0001f);
        assertEquals(280, hd.densityDpi);
        assertEquals(1.75f * 2.0f, hd.pixelsPerDp(), 0.0001f);
    }

    @Test
    public void the_smaller_side_decides_even_when_the_screen_is_portrait() {
        assertEquals(expectedScale(480, 800), CarDisplayPrefs.preset(480, 800, 1.5f).uiScale, 0.0001f);
        assertEquals(expectedScale(800, 480), CarDisplayPrefs.preset(800, 480, 1.5f).uiScale, 0.0001f);
    }

    @Test
    public void a_detected_screen_survives_the_round_trip() {
        CarDisplayPrefs.Viewport before = CarDisplayPrefs.preset(1920, 1080, 2.0f);
        CarDisplayPrefs.Viewport after = CarDisplayPrefs.Viewport.parse(before.encode());
        assertNotNull(after);
        assertEquals(before.widthPx, after.widthPx);
        assertEquals(before.heightPx, after.heightPx);
        assertEquals(before.densityDpi, after.densityDpi);
        assertEquals(before.density, after.density, 0.0001f);
        assertEquals(before.uiScale, after.uiScale, 0.0001f);
    }

    @Test
    public void a_screen_that_was_never_seen_is_not_a_viewport() {
        assertNull(CarDisplayPrefs.Viewport.parse(null));
        assertNull(CarDisplayPrefs.Viewport.parse(""));
        assertNull(CarDisplayPrefs.Viewport.parse("garbage"));
        assertNull(CarDisplayPrefs.Viewport.parse("800,480"));
        assertNull(CarDisplayPrefs.Viewport.parse("0,480,240,1.5,1.3"));
        assertNull(CarDisplayPrefs.Viewport.parse("800,480,240,0.0,1.3"));
        assertNull(CarDisplayPrefs.Viewport.parse("800,480,240,1.5,-1"));
    }

    @Test
    public void every_destination_the_rail_offers_is_known() {
        for (String destination : CarDisplayPrefs.DESTINATIONS) {
            assertTrue(destination + " is not a place the car can open",
                    CarDisplayPrefs.known(destination));
        }
        assertTrue(CarDisplayPrefs.known(CarDisplayPrefs.HOME));
        assertTrue("the rail starts somewhere", CarDisplayPrefs.DESTINATIONS.length > 0);
    }

    @Test
    public void a_place_the_app_does_not_have_is_not_invented() {
        assertTrue(!CarDisplayPrefs.known("settings"));
        assertTrue(!CarDisplayPrefs.known(null));
    }
}
