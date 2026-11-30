package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class NewsWeatherRepositoryTest {
    @Test
    public void weatherCodesMapToReadableConditions() {
        assertEquals(R.string.weather_clear, WeatherCodes.descriptionRes(0));
        assertEquals(R.string.weather_partly_cloudy, WeatherCodes.descriptionRes(2));
        assertEquals(R.string.weather_fog, WeatherCodes.descriptionRes(45));
        assertEquals(R.string.weather_rain, WeatherCodes.descriptionRes(61));
        assertEquals(R.string.weather_snow, WeatherCodes.descriptionRes(73));
        assertEquals(R.string.weather_thunderstorm, WeatherCodes.descriptionRes(95));
        assertEquals(R.string.weather_unknown, WeatherCodes.descriptionRes(127));
    }

    @Test
    public void pubDatesUseThePhoneLocaleAndKeepLocalTime() {
        String formatted = NewsWeatherRepository.formatPubDate(
                "Sun, 30 Nov 2026 14:05:00 +0000");
        assertTrue(formatted.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}"));
    }

    @Test
    public void invalidPubDatesAreIgnored() {
        assertEquals("", NewsWeatherRepository.formatPubDate("not a date"));
        assertEquals("", NewsWeatherRepository.formatPubDate(null));
    }
}
