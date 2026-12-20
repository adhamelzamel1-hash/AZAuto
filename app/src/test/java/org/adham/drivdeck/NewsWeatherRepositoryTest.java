package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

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
    public void theSameStoryFromTwoFeedsIsOneStoryOnTheScreen() {
        List<NewsWeatherRepository.NewsItem> items = Arrays.asList(
                item("Cairo wins the derby", "https://a.example/1", "A"),
                item("cairo WINS the Derby!", "https://b.example/2", "B"),
                item("Cairo wins the derby", "https://a.example/1", "A"),
                item("Rain expected tomorrow", "https://c.example/3", "C"));
        List<NewsWeatherRepository.NewsItem> chosen = NewsWeatherRepository.select(
                items, Collections.<String>emptyList(), Collections.<String>emptyList(), 10);
        assertEquals(2, chosen.size());
        assertEquals("Cairo wins the derby", chosen.get(0).title);
        assertEquals("Rain expected tomorrow", chosen.get(1).title);
    }

    @Test
    public void aHeadlineWithoutWordsOrAnAddressIsNoHeadline() {
        List<NewsWeatherRepository.NewsItem> items = Arrays.asList(
                item("   ", "https://a.example/1", "A"),
                item(null, "https://a.example/2", "A"),
                item("Weather warning", "", "A"));
        List<NewsWeatherRepository.NewsItem> chosen = NewsWeatherRepository.select(
                items, Collections.<String>emptyList(), Collections.<String>emptyList(), 10);
        assertEquals(1, chosen.size());
        assertEquals("Weather warning", chosen.get(0).title);
    }

    @Test
    public void unwantedWordsKeepAStoryOffTheScreenAndChosenWordsPutItFirst() {
        List<NewsWeatherRepository.NewsItem> items = Arrays.asList(
                item("City derby ends in a draw", "https://a/1", "A"),
                item("New engine recall issued", "https://a/2", "B"),
                item("Celebrity divorce again", "https://a/3", "C"),
                item("Interest rates held", "https://a/4", "D"));
        List<NewsWeatherRepository.NewsItem> blocked = NewsWeatherRepository.select(items,
                NewsSettings.keywords("divorce"), Collections.<String>emptyList(), 10);
        assertEquals(3, blocked.size());
        for (NewsWeatherRepository.NewsItem item : blocked) {
            assertFalse(item.title.contains("divorce"));
        }

        List<NewsWeatherRepository.NewsItem> ordered = NewsWeatherRepository.select(items,
                Collections.<String>emptyList(), NewsSettings.keywords("rates, recall"), 10);
        assertEquals("Interest rates held", ordered.get(0).title);
        assertEquals("New engine recall issued", ordered.get(1).title);
        assertEquals("City derby ends in a draw", ordered.get(2).title);
    }

    @Test
    public void aShortListKeepsTheFrontOfTheOrderRatherThanTheWholeFeed() {
        List<NewsWeatherRepository.NewsItem> items = Arrays.asList(
                item("One", "https://a/1", "A"),
                item("Two", "https://a/2", "B"),
                item("Three", "https://a/3", "C"));
        assertEquals(2, NewsWeatherRepository.select(items,
                Collections.<String>emptyList(), Collections.<String>emptyList(), 2).size());
        assertEquals(3, NewsWeatherRepository.select(items,
                Collections.<String>emptyList(), Collections.<String>emptyList(), 9).size());
    }

    @Test
    public void aSearchAddressCarriesThePhraseTheCountryAndTheLanguageAskedFor() {
        assertEquals("https://news.google.com/rss/search?q=Saudi+Arabia"
                        + "&hl=en&gl=US&ceid=US%3Aen",
                NewsWeatherRepository.searchUrl("Saudi Arabia", "US", "en"));
        assertTrue(NewsWeatherRepository.searchUrl("", "EG", "ar")
                .startsWith("https://news.google.com/rss/search?q=&hl=ar&gl=EG"));
    }

    @Test
    public void bothKindsOfFeedDateCanBeReadAndNeitherInventsOne() {
        assertEquals(2026, year(NewsWeatherRepository.parsePubDate(
                "Tue, 20 Dec 2026 13:00:00 GMT")));
        assertEquals(2026, year(NewsWeatherRepository.parsePubDate(
                "2026-12-20T13:00:00-05:00")));
        assertEquals(2026, year(NewsWeatherRepository.parsePubDate(
                "2026-12-20T13:00:00Z")));
        assertEquals(2026, year(NewsWeatherRepository.parsePubDate("2026-12-20")));
        assertNull(NewsWeatherRepository.parsePubDate("not a date"));
        assertNull(NewsWeatherRepository.parsePubDate(null));
        assertTrue(NewsWeatherRepository.formatPubDate("2026-12-20T13:00:00-05:00")
                .startsWith("2026-12-2"));
    }

    private static int year(java.util.Date date) {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.setTime(date);
        return calendar.get(java.util.Calendar.YEAR);
    }

    private static NewsWeatherRepository.NewsItem item(String title, String link, String source) {
        return new NewsWeatherRepository.NewsItem(title, link, source, "");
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
