package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class WeatherCacheTest {
    private static final long MINUTE = 60_000L;
    private static final long HOUR = 60 * MINUTE;

    @Test
    public void aReadingIsUsableUntilTheDayIsDone() {
        long now = 1_700_000_000_000L;
        assertTrue(WeatherCache.fresh(now - 25 * MINUTE, now, 24 * HOUR));
        assertTrue(WeatherCache.fresh(now - 23 * HOUR, now, 24 * HOUR));
        assertFalse(WeatherCache.fresh(now - 25 * HOUR, now, 24 * HOUR));
        assertFalse(WeatherCache.fresh(0, now, 24 * HOUR));
        assertFalse("a clock that went backwards is not a fresh reading",
                WeatherCache.fresh(now + HOUR, now, 24 * HOUR));
    }

    @Test
    public void aMovedPhoneLeavesTheOldPlaceBehind() {
        assertTrue(WeatherCache.samePlace(30.05, 31.24, 30.06, 31.24));
        assertFalse(WeatherCache.samePlace(30.15, 31.24, 30.05, 31.24));
        assertFalse(WeatherCache.samePlace(30.05, 31.45, 30.05, 31.24));
    }

    @Test
    public void theDetailRequestIsOnlyMadeForTheScreenThatShowsIt() {
        String phone = NewsWeatherRepository.forecastUrl(30.05, 31.24, true);
        String car = NewsWeatherRepository.forecastUrl(30.05, 31.24, false);
        assertTrue(phone.contains("daily=sunrise"));
        assertTrue(phone.contains("hourly=temperature_2m"));
        assertFalse(car.contains("hourly="));
        assertFalse(car.contains("daily="));
        assertTrue(car.contains("wind_direction_10m"));
        assertTrue(car.contains("timezone=auto"));
        assertEquals("https://api.open-meteo.com/v1/forecast?latitude=30.050000&longitude=31.240000",
                car.substring(0, car.indexOf("&current=")));
    }
}
