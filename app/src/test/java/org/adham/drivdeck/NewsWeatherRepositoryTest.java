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

    @Test
    public void theCarAsksForLessWeatherThanThePhone() {
        String brief = NewsWeatherRepository.forecastUrl(30.0444, 31.2357, false);
        String full = NewsWeatherRepository.forecastUrl(30.0444, 31.2357, true);
        assertTrue(brief.contains("latitude=30.044400"));
        assertTrue(brief.contains("longitude=31.235700"));
        assertTrue(brief.contains("current="));
        assertFalse(brief.contains("hourly="));
        assertFalse(brief.contains("daily="));
        assertTrue(full.contains("hourly="));
        assertTrue(full.contains("daily="));
        assertTrue(full.contains("forecast_days=7"));
        assertTrue(brief.endsWith("&timezone=auto"));
    }

    @Test
    public void geocodedCitiesCarryTheRegionThatTellsThemApart() {
        String json = "{\"results\":[{\"name\":\"Cairo\",\"admin1\":\"Cairo\","
                + "\"country\":\"Egypt\",\"latitude\":30.0444,\"longitude\":31.2357},"
                + "{\"name\":\"Giza\",\"country\":\"Egypt\",\"latitude\":30.0131,"
                + "\"longitude\":31.2089}]}";
        java.util.List<WeatherSettings.City> cities = NewsWeatherRepository.parseCities(json);
        assertEquals(2, cities.size());
        assertEquals("Cairo, Cairo", cities.get(0).name);
        assertEquals(30.0444, cities.get(0).latitude, 0.0001);
        assertEquals("Giza, Egypt", cities.get(1).name);
    }

    @Test
    public void aGeocodedPlaceWithoutCoordinatesIsNoPlaceAtAll() {
        assertEquals(0, NewsWeatherRepository.parseCities(null).size());
        assertEquals(0, NewsWeatherRepository.parseCities("{}").size());
        assertEquals(0, NewsWeatherRepository.parseCities("{\"results\":[{}]}").size());
        assertEquals(0, NewsWeatherRepository.parseCities("not json").size());
        assertEquals(0, NewsWeatherRepository.parseCities(
                "{\"results\":[{\"name\":\"Nowhere\",\"latitude\":91.0,"
                + "\"longitude\":0.0}]}").size());
    }

    @Test
    public void aSearchNeverShowsMorePlacesThanSomebodyCouldCompare() {
        StringBuilder json = new StringBuilder("{\"results\":[");
        for (int i = 0; i < 20; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"name\":\"Saint Mary ").append(i)
                    .append("\",\"latitude\":").append(48.0 + i * 0.1)
                    .append(",\"longitude\":-6.0}");
        }
        json.append("]}");
        assertEquals(8, NewsWeatherRepository.parseCities(json.toString()).size());
    }

    @Test
    public void aSavedReadingKnowsHowOldItIsAndALiveOneIsNeverStale() throws Exception {
        String json = "{\"current\":{\"temperature_2m\":21.4,\"weather_code\":2,"
                + "\"is_day\":1}}";
        long saved = 1_000_000L;
        NewsWeatherRepository.Weather fresh = NewsWeatherRepository.parseWeather(json, 0);
        assertEquals(0L, fresh.ageMinutes(saved + 600_000L));
        assertFalse(fresh.isStale(saved + 600_000L, 1));

        NewsWeatherRepository.Weather old = NewsWeatherRepository.parseWeather(json, 0, saved);
        assertEquals(10L, old.ageMinutes(saved + 600_000L));
        assertTrue(old.isStale(saved + 600_000L, 5));
        assertFalse(old.isStale(saved + 600_000L, 30));
        assertEquals(0L, old.ageMinutes(saved - 1_000L));
        assertFalse(old.hasDetail());
    }
}
