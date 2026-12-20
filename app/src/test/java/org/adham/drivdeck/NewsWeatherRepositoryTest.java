package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class NewsWeatherRepositoryTest {
    private static final WeatherCodes.Phase DAY = WeatherCodes.Phase.DAY;
    private static final WeatherCodes.Phase NIGHT = WeatherCodes.Phase.NIGHT;

    @Test
    public void weatherCodesMapToReadableConditions() {
        assertEquals(R.string.weather_clear, WeatherCodes.descriptionRes(0, 0));
        assertEquals(R.string.weather_partly_cloudy, WeatherCodes.descriptionRes(2, 0));
        assertEquals(R.string.weather_fog, WeatherCodes.descriptionRes(45, 0));
        assertEquals(R.string.weather_light_rain, WeatherCodes.descriptionRes(61, 0));
        assertEquals(R.string.weather_snow, WeatherCodes.descriptionRes(73, 0));
        assertEquals(R.string.weather_thunderstorm, WeatherCodes.descriptionRes(95, 0));
        assertEquals(R.string.weather_unknown, WeatherCodes.descriptionRes(127, 0));
    }

    @Test
    public void weatherBackdropsFollowConditionAndDaylight() {
        assertEquals(R.drawable.weather_sunny, WeatherCodes.backgroundRes(0, DAY, 0));
        assertEquals(R.drawable.weather_clear_night, WeatherCodes.backgroundRes(0, NIGHT, 0));
        assertEquals(R.drawable.weather_clear_night, WeatherCodes.backgroundRes(2, NIGHT, 0));
        assertEquals(R.drawable.weather_overcast, WeatherCodes.backgroundRes(3, DAY, 0));
        assertEquals(R.drawable.weather_fog, WeatherCodes.backgroundRes(45, DAY, 0));
        assertEquals(R.drawable.weather_rain, WeatherCodes.backgroundRes(61, DAY, 0));
        assertEquals(R.drawable.weather_snow, WeatherCodes.backgroundRes(73, DAY, 0));
        assertEquals(R.drawable.weather_thunder, WeatherCodes.backgroundRes(95, DAY, 0));
        assertEquals(R.drawable.weather_overcast, WeatherCodes.backgroundRes(127, DAY, 0));
    }

    @Test
    public void weatherParsingReadsDaylight() throws Exception {
        String json = "{\"current\":{\"temperature_2m\":21.4,\"apparent_temperature\":20.1,"
                + "\"relative_humidity_2m\":55,\"weather_code\":2,\"wind_speed_10m\":12.0,"
                + "\"is_day\":0}}";
        NewsWeatherRepository.Weather weather = NewsWeatherRepository.parseWeather(json, 0);
        assertFalse(weather.isDay);
        assertEquals(2, weather.code);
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
