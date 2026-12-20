package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

public final class WeatherReportTest {
    private static final String ANSWER =
            "{\"latitude\":30.05,\"longitude\":31.24,\"timezone\":\"Africa/Cairo\","
            + "\"utc_offset_seconds\":7200,"
            + "\"current\":{\"time\":\"2026-12-21T08:00\",\"temperature_2m\":18.4,"
            + "\"relative_humidity_2m\":61,\"apparent_temperature\":17.9,\"is_day\":1,"
            + "\"precipitation\":0,\"weather_code\":2,\"cloud_cover\":42,\"pressure_msl\":1017,"
            + "\"wind_speed_10m\":9.4,\"wind_direction_10m\":315,\"wind_gusts_10m\":16.2},"
            + "\"hourly\":{\"time\":[\"2026-12-21T06:00\",\"2026-12-21T07:00\","
            + "\"2026-12-21T08:00\",\"2026-12-21T09:00\",\"2026-12-21T10:00\"],"
            + "\"temperature_2m\":[16,17,18,20,21],"
            + "\"weather_code\":[1,2,2,61,63],"
            + "\"is_day\":[1,1,1,1,1],"
            + "\"precipitation_probability\":[10,10,20,25,60],"
            + "\"visibility\":[9000,10000,24000,24000,20000],"
            + "\"uv_index\":[0.4,1.1,2.0,3.2,4.0]},"
            + "\"daily\":{\"time\":[\"2026-12-21\",\"2026-12-22\"],"
            + "\"sunrise\":[\"2026-12-21T06:42\",\"2026-12-22T06:42\"],"
            + "\"sunset\":[\"2026-12-21T17:05\",\"2026-12-22T17:06\"],"
            + "\"weather_code\":[2,61],"
            + "\"temperature_2m_max\":[21,19],\"temperature_2m_min\":[13,12],"
            + "\"precipitation_probability_max\":[25,80],\"uv_index_max\":[4.1,3.0]}}";

    @Test
    public void theSameAnswerCarriesTheWindAndTheAir() {
        WeatherReport report = WeatherReport.parse(ANSWER);
        assertEquals(315, report.windDirection, 0.001);
        assertEquals(16.2, report.windGust, 0.001);
        assertEquals(1017, report.pressure, 0.001);
        assertEquals(42, report.cloudCover, 0.001);
        assertEquals(24000, report.visibility, 0.001);
        assertEquals(2.0, report.uvIndex, 0.001);
        assertEquals(402, report.sunriseMinutes);
        assertEquals(1025, report.sunsetMinutes);
        assertEquals(480, report.minutesOfDay);
    }

    @Test
    public void hoursStartWhereTheProviderSaysItIsNow() {
        WeatherReport report = WeatherReport.parse(ANSWER);
        assertEquals(3, report.hours.size());
        WeatherReport.Hour now = report.hours.get(0);
        assertEquals(480, now.minutesOfDay);
        assertEquals(18, now.temperature, 0.001);
        assertEquals(2, now.code);
        assertTrue(now.isDay);
        assertEquals(20, now.rainChance);
        assertEquals(600, report.hours.get(2).minutesOfDay);
    }

    @Test
    public void daysKeepTheirOrderAndTheirNames() {
        WeatherReport report = WeatherReport.parse(ANSWER);
        assertEquals(2, report.days.size());
        WeatherReport.Day today = report.days.get(0);
        WeatherReport.Day tomorrow = report.days.get(1);
        assertTrue(today.today);
        assertFalse(tomorrow.today);
        assertEquals(13, today.minTemperature, 0.001);
        assertEquals(21, today.maxTemperature, 0.001);
        assertEquals(61, tomorrow.code);
        assertEquals(80, tomorrow.rainChance);
        assertEquals(1026, tomorrow.sunsetMinutes);
        assertEquals("Mon", today.dayName(Locale.US));
    }

    @Test
    public void aShortAnswerLosesTheDetailAndKeepsTheReading() {
        WeatherReport report = WeatherReport.parse(
                "{\"current\":{\"temperature_2m\":30,\"weather_code\":0,\"is_day\":1}}");
        assertFalse(report.hasDetail());
        assertEquals(WeatherReport.NONE.hours.size(), report.hours.size());
        assertEquals(-1, report.sunriseMinutes);
        assertEquals(0, report.windDirection, 0.001);
    }

    @Test
    public void brokenJsonIsNoReportAtAllRatherThanAFailure() {
        assertEquals(WeatherReport.NONE, WeatherReport.parse("{not json"));
        assertEquals(WeatherReport.NONE, WeatherReport.parse(""));
        assertEquals(WeatherReport.NONE, WeatherReport.parse(null));
    }

    @Test
    public void anHourThatCannotBeReadIsDropped() {
        assertEquals(-1, WeatherReport.minutesOf("2026-12-21"));
        assertEquals(-1, WeatherReport.minutesOf("later"));
        assertEquals(0, WeatherReport.minutesOf("2026-12-21T00:00"));
        assertEquals(1439, WeatherReport.minutesOf("2026-12-21T23:59"));
        assertEquals(-1, WeatherReport.minutesOf("2026-12-21T24:00"));
    }

    @Test
    public void theCurrentReadingCarriesItsReportAndItsAge() throws Exception {
        NewsWeatherRepository.Weather live = NewsWeatherRepository.parseWeather(ANSWER, 0);
        assertEquals(2, live.code);
        assertTrue(live.hasDetail());
        assertEquals(0, live.ageMinutes(System.currentTimeMillis()));

        long hourAgo = System.currentTimeMillis() - 60 * 60 * 1000L;
        NewsWeatherRepository.Weather cached =
                NewsWeatherRepository.parseWeather(ANSWER, 0, hourAgo);
        assertEquals(60, cached.ageMinutes(System.currentTimeMillis()));
        assertTrue(cached.isStale(System.currentTimeMillis(), 30));
        assertFalse(cached.isStale(System.currentTimeMillis(), 120));
        assertFalse(live.isStale(System.currentTimeMillis(), 0));
    }
}
