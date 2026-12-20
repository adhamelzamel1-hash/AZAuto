package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.adham.drivdeck.WeatherCodes.Phase;
import org.adham.drivdeck.WeatherCodes.Scene;
import org.adham.drivdeck.WeatherSettings.City;
import org.adham.drivdeck.WeatherSettings.Presentation;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public final class WeatherSettingsTest {
    private static final int SUNRISE = 360;
    private static final int SUNSET = 1080;

    @Test
    public void shippedNumbersReproduceTheCardThatAlreadyShipped() {
        Presentation shipped = WeatherSettings.of(100, 100, 100, 100,
                WeatherSettings.BACKGROUND_DEFAULT, WeatherSettings.SCENE_AUTO);
        assertEquals(1f, shipped.speed, 0f);
        assertEquals(1f, shipped.density, 0f);
        assertEquals(1f, shipped.brightness, 0f);
        assertEquals(1f, shipped.overlay, 0f);
        assertTrue(shipped.photo);
        assertTrue(shipped.particles);
        assertTrue(shipped.animate);
        assertNull(shipped.scene);
    }

    @Test
    public void aNumberOutsideTheSlidersTravelIsTreatedAsUnset() {
        Presentation broken = WeatherSettings.of(10, 900, -4, 1000,
                WeatherSettings.BACKGROUND_DEFAULT, WeatherSettings.SCENE_AUTO);
        assertEquals(1f, broken.speed, 0f);
        assertEquals(1f, broken.density, 0f);
        assertEquals(1f, broken.brightness, 0f);
        assertEquals(1f, broken.overlay, 0f);
    }

    @Test
    public void aLegitimateZeroIsKeptRatherThanReplaced() {
        Presentation bare = WeatherSettings.of(100, 100, 100, 0,
                WeatherSettings.BACKGROUND_DEFAULT, WeatherSettings.SCENE_AUTO);
        assertEquals(0f, bare.overlay, 0f);
        assertEquals(1f, bare.speed, 0f);
    }

    @Test
    public void theBackgroundModeDecidesWhatIsPaintedAtAll() {
        Presentation still = WeatherSettings.of(100, 100, 100, 100,
                WeatherSettings.BACKGROUND_STATIC, WeatherSettings.SCENE_AUTO);
        assertTrue(still.photo);
        assertFalse(still.particles);
        assertFalse(still.animate);

        Presentation sky = WeatherSettings.of(100, 100, 100, 100,
                WeatherSettings.BACKGROUND_ANIMATED, WeatherSettings.SCENE_AUTO);
        assertFalse(sky.photo);
        assertTrue(sky.particles);
        assertTrue(sky.animate);
    }

    @Test
    public void aHandPickedSceneReplacesWhatTheWeatherWouldHaveSent() {
        Presentation snow = WeatherSettings.of(100, 100, 100, 100,
                WeatherSettings.BACKGROUND_DEFAULT, Scene.SNOW.ordinal());
        assertEquals(Scene.SNOW, snow.scene);
        assertEquals(-1, WeatherSettings.SCENE_AUTO);
        assertNull(WeatherSettings.of(100, 100, 100, 100,
                WeatherSettings.BACKGROUND_DEFAULT, 999).scene);
    }

    @Test
    public void outsideValuesFallBackInsteadOfThrowing() {
        assertEquals(100, WeatherSettings.clamp(100, 25, 200, 100));
        assertEquals(25, WeatherSettings.clamp(25, 25, 200, 100));
        assertEquals(200, WeatherSettings.clamp(200, 25, 200, 100));
        assertEquals(100, WeatherSettings.clamp(201, 25, 200, 100));
        assertEquals(100, WeatherSettings.clamp(24, 25, 200, 100));
        assertEquals(0, WeatherSettings.clamp(0, 0, 120, 100));
    }

    @Test
    public void fahrenheitOnlyMovesTheNumbersTheUserReads() {
        assertEquals(32d, WeatherSettings.convert(0, true), 0d);
        assertEquals(212d, WeatherSettings.convert(100, true), 0d);
        assertEquals(21.5d, WeatherSettings.convert(21.5, false), 0d);
    }

    @Test
    public void followingTheSunBringsTheGoldenHoursAndSwitchingThemOffKeepsThePlainSky() {
        assertEquals(Phase.SUNRISE, WeatherSettings.phaseOf(
                SUNRISE + 10, SUNRISE, SUNSET, true, true, true));
        assertEquals(Phase.MORNING, WeatherSettings.phaseOf(
                SUNRISE + 10, SUNRISE, SUNSET, true, true, false));
        assertEquals(Phase.SUNSET, WeatherSettings.phaseOf(
                SUNSET, SUNRISE, SUNSET, true, true, true));
        assertEquals(Phase.DAY, WeatherSettings.phaseOf(
                SUNSET, SUNRISE, SUNSET, true, true, false));
        assertEquals(Phase.NIGHT, WeatherSettings.phaseOf(
                SUNRISE + 10, SUNRISE, SUNSET, false, true, true));
    }

    @Test
    public void theClockAloneStillKnowsDayFromNightWhenTheSunIsNotFollowed() {
        assertEquals(Phase.DAY, WeatherSettings.phaseOf(
                370, SUNRISE, SUNSET, true, false, true));
        assertEquals(Phase.NIGHT, WeatherSettings.phaseOf(
                1300, SUNRISE, SUNSET, false, false, true));
        // Without the sun, there is no sunrise window to fall into, so nothing to switch off.
        assertEquals(Phase.DAY, WeatherSettings.phaseOf(
                SUNRISE + 10, SUNRISE, SUNSET, false, false, false));
    }

    @Test
    public void savedCitiesComeBackWithTheirNamesAndNumbers() {
        List<City> cities = Arrays.asList(
                new City("Cairo", 30.0444, 31.2357),
                new City("Alexandria", 31.1974, 29.9191));
        List<City> again = WeatherSettings.decode(WeatherSettings.encode(cities));
        assertEquals(2, again.size());
        assertEquals("Cairo", again.get(0).name);
        assertEquals(30.0444, again.get(0).latitude, 0.0001);
        assertEquals(31.2357, again.get(0).longitude, 0.0001);
        assertEquals("Alexandria", again.get(1).name);
    }

    @Test
    public void separatorsCannotBreakTheStoredCityList() {
        List<City> cities = WeatherSettings.decode(WeatherSettings.encode(Arrays.asList(
                new City("Aswan; Upper Egypt|south", 24.0889, 32.8998))));
        assertEquals(1, cities.size());
        assertEquals("Aswan, Upper Egypt/south", cities.get(0).name);
    }

    @Test
    public void unreadableStoredCitiesAreDroppedOneAtATime() {
        assertEquals(0, WeatherSettings.decode(null).size());
        assertEquals(0, WeatherSettings.decode("").size());
        assertEquals(0, WeatherSettings.decode("Cairo|30.0").size());
        assertEquals(0, WeatherSettings.decode("Cairo|abc,def").size());
        assertEquals(0, WeatherSettings.decode("Cairo|91.0,31.0").size());
        assertEquals(0, WeatherSettings.decode("Cairo|30.0,181.0").size());
        assertEquals(0, WeatherSettings.decode("|30.0,31.0").size());
        List<City> mixed = WeatherSettings.decode("Cairo|30.04,31.23;Broken|;Also|1,2,3");
        assertEquals(1, mixed.size());
        assertEquals("Cairo", mixed.get(0).name);
    }

    @Test
    public void aCityThatMovedMetreIsTheSamePlaceTwiceSaved() {
        List<City> cities = Arrays.asList(new City("Cairo", 30.0444, 31.2357));
        assertEquals(0, WeatherSettings.indexOf(cities, new City("Al Qahirah", 30.0446, 31.2359)));
        assertEquals(-1, WeatherSettings.indexOf(cities, new City("Giza", 30.0044, 31.2357)));
        assertEquals(-1, WeatherSettings.indexOf(cities, new City("Cairo", 30.0444, 31.3357)));
    }

    @Test
    public void removingACityKeepsTheChoicePointingAtTheSamePlace() {
        assertEquals(1, WeatherSettings.shift(2, 0));
        assertEquals(0, WeatherSettings.shift(1, 0));
        assertEquals(WeatherSettings.CITY_AUTO, WeatherSettings.shift(WeatherSettings.CITY_AUTO, 0));
    }

    @Test
    public void anIntervalNobodyOfferedFallsBackToTheShippedRefresh() {
        assertEquals(0, WeatherSettings.refreshIndex(15));
        assertEquals(1, WeatherSettings.refreshIndex(30));
        assertEquals(4, WeatherSettings.refreshIndex(360));
        assertEquals(1, WeatherSettings.refreshIndex(45));
        assertEquals(1, WeatherSettings.refreshIndex(0));
    }
}
