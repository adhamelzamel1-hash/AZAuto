package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.adham.drivdeck.WeatherCodes.Phase;
import org.adham.drivdeck.WeatherCodes.Scene;
import org.junit.Test;

public final class WeatherCodesTest {
    @Test
    public void rainIsWeighedRatherThanNamedOnce() {
        assertEquals(Scene.RAIN_LIGHT, scene(61, true));
        assertEquals(Scene.RAIN_LIGHT, scene(80, true));
        assertEquals(Scene.RAIN_HEAVY, scene(63, true));
        assertEquals(Scene.RAIN_HEAVY, scene(82, true));
        assertEquals(Scene.RAIN_HEAVY, scene(67, false));
        assertEquals(Scene.THUNDER, scene(96, true));
    }

    @Test
    public void nightKeepsItsOwnScene() {
        assertEquals(Scene.NIGHT, scene(0, false));
        assertEquals(Scene.CLOUDY_NIGHT, scene(2, false));
        assertEquals(Scene.CLOUDY_NIGHT, scene(3, false));
        assertEquals(Scene.CLOUDS, scene(3, true));
        assertEquals(Scene.SNOW, scene(75, false));
        assertEquals(Scene.FOG, scene(48, true));
    }

    @Test
    public void dustOutranksAClearSkyCodeButNotARainingOne() {
        assertEquals(Scene.DUST, WeatherCodes.sceneFor(0, Phase.DAY, WeatherCodes.DUST_ONSET));
        assertEquals(Scene.DUST, WeatherCodes.sceneFor(3, Phase.NIGHT, 900));
        assertEquals(Scene.RAIN_HEAVY, WeatherCodes.sceneFor(65, Phase.DAY, 900));
        assertEquals(Scene.THUNDER, WeatherCodes.sceneFor(95, Phase.DAY, 900));
        assertEquals(Scene.SUNNY, WeatherCodes.sceneFor(0, Phase.DAY, WeatherCodes.DUST_ONSET - 1));
    }

    @Test
    public void aSandySkyIsNamedForWhatItIs() {
        assertEquals(R.string.weather_dust, WeatherCodes.descriptionRes(0, 200));
        assertEquals(R.string.weather_sandstorm,
                WeatherCodes.descriptionRes(1, WeatherCodes.SANDSTORM));
        assertEquals(R.string.weather_clear, WeatherCodes.descriptionRes(0, 0));
        assertEquals(R.string.weather_light_rain, WeatherCodes.descriptionRes(61, 900));
        assertEquals(R.string.weather_heavy_rain, WeatherCodes.descriptionRes(65, 0));
        assertEquals(R.string.weather_rain, WeatherCodes.descriptionRes(62, 0));
    }

    @Test
    public void thePartlyCloudyPhotoOnlyComesOutInDaylight() {
        assertEquals(R.drawable.weather_partly_cloudy,
                WeatherCodes.backgroundRes(2, Phase.DAY, 0));
        assertEquals(R.drawable.weather_clear_night,
                WeatherCodes.backgroundRes(2, Phase.NIGHT, 0));
        assertEquals(R.drawable.weather_fog, WeatherCodes.backgroundRes(0, Phase.DAY, 400));
        assertEquals(R.drawable.weather_rain, WeatherCodes.backgroundRes(61, Phase.SUNSET, 0));
    }

    @Test
    public void theDaybreaksAndEndsAroundTheReportedMoments() {
        assertEquals(Phase.SUNRISE, WeatherCodes.phaseFor(6 * 60 + 30, 400, 1050));
        assertEquals(Phase.MORNING, WeatherCodes.phaseFor(8 * 60, 400, 1050));
        assertEquals(Phase.DAY, WeatherCodes.phaseFor(13 * 60, 400, 1050));
        assertEquals(Phase.SUNSET, WeatherCodes.phaseFor(17 * 60 + 30, 400, 1050));
        assertEquals(Phase.NIGHT, WeatherCodes.phaseFor(22 * 60, 400, 1050));
        assertEquals(Phase.NIGHT, WeatherCodes.phaseFor(3 * 60, 400, 1050));
    }

    @Test
    public void aDayWithoutReportedSunTimesStillSplitsInTwo() {
        assertEquals(Phase.DAY, WeatherCodes.phaseFor(12 * 60, -1, -1));
        assertEquals(Phase.NIGHT, WeatherCodes.phaseFor(2 * 60, -1, -1));
        assertEquals(Phase.NIGHT, WeatherCodes.phaseFor(12 * 60, 400, 1050, false));
    }

    @Test
    public void daylightPastTheClockWindowIsNotNight() {
        // A northern summer where the sun is still up at eleven: the provider says day, so it is day.
        assertEquals(Phase.DAY, WeatherCodes.phaseFor(23 * 60, 240, 22 * 60, true));
        assertEquals(Phase.SUNSET, WeatherCodes.phaseFor(22 * 60, 240, 22 * 60, true));
    }

    @Test
    public void dustStrengthSaturatesWhereTheSkyIsFull() {
        assertEquals(0f, WeatherCodes.dustStrength(0), 0.001f);
        assertEquals(0f, WeatherCodes.dustStrength(WeatherCodes.DUST_ONSET - 1), 0.001f);
        assertEquals(1f, WeatherCodes.dustStrength(WeatherCodes.DUST_FULL * 4), 0.001f);
        assertEquals(0.5f, WeatherCodes.dustStrength(310), 0.02f);
    }

    @Test
    public void onlyTheEndsOfTheDayGetAWarmVeil() {
        assertEquals(3, WeatherCodes.skyTint(Phase.SUNSET).length);
        assertEquals(3, WeatherCodes.skyTint(Phase.SUNRISE).length);
        assertNull(WeatherCodes.skyTint(Phase.DAY));
    }

    @Test
    public void rainCodesStayInsideTheTableThePhotoUses() {
        assertTrue(WeatherCodes.isRain(51));
        assertTrue(WeatherCodes.isRain(82));
        assertFalse(WeatherCodes.isRain(71));
        assertFalse(WeatherCodes.isRain(95));
        assertTrue(WeatherCodes.heavyRain(55));
        assertFalse(WeatherCodes.heavyRain(53));
    }

    @Test
    public void everySceneHasAPhotoOfItsOwnEvenAtNight() {
        assertEquals(R.drawable.weather_sunny, WeatherCodes.photoFor(Scene.SUNNY, true));
        assertEquals(R.drawable.weather_clear_night, WeatherCodes.photoFor(Scene.SUNNY, false));
        assertEquals(R.drawable.weather_clear_night, WeatherCodes.photoFor(Scene.NIGHT, true));
        assertEquals(R.drawable.weather_partly_cloudy, WeatherCodes.photoFor(Scene.CLOUDS, false));
        assertEquals(R.drawable.weather_fog, WeatherCodes.photoFor(Scene.DUST, true));
        assertEquals(R.drawable.weather_rain, WeatherCodes.photoFor(Scene.RAIN_HEAVY, false));
        assertEquals(R.drawable.weather_snow, WeatherCodes.photoFor(Scene.SNOW, true));
        assertEquals(R.drawable.weather_thunder, WeatherCodes.photoFor(Scene.THUNDER, false));
    }

    @Test
    public void theSkyHasTwoColoursForEveryMomentOfTheDay() {
        assertEquals(2, WeatherCodes.skyColors(Phase.SUNRISE).length);
        assertEquals(2, WeatherCodes.skyColors(Phase.SUNSET).length);
        assertEquals(2, WeatherCodes.skyColors(Phase.MORNING).length);
        assertEquals(2, WeatherCodes.skyColors(Phase.NIGHT).length);
        assertEquals(2, WeatherCodes.skyColors(Phase.DAY).length);
        assertEquals(0xFF0A1224, WeatherCodes.skyColors(Phase.NIGHT)[0]);
        assertEquals(0xFF8FC4F0, WeatherCodes.skyColors(Phase.DAY)[0]);
        assertFalse(WeatherCodes.skyColors(Phase.SUNRISE)[0]
                == WeatherCodes.skyColors(Phase.SUNSET)[0]);
    }

    private static Scene scene(int code, boolean isDay) {
        return WeatherCodes.sceneFor(code, isDay ? Phase.DAY : Phase.NIGHT, 0);
    }
}
