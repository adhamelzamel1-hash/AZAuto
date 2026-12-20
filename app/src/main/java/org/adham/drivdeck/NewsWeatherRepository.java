package org.adham.drivdeck;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class NewsWeatherRepository {
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final int TIMEOUT_MS = 12_000;
    /** How many places a city search keeps, which is more than anybody compares. */
    private static final int MAX_CITIES = 8;

    public static final class NewsItem {
        public final String title;
        public final String link;
        public final String source;
        public final String publishedAt;

        NewsItem(String title, String link, String source, String publishedAt) {
            this.title = title;
            this.link = link;
            this.source = source;
            this.publishedAt = publishedAt;
        }
    }

    public static final class Weather {
        public final double temperature;
        public final double feelsLike;
        public final int humidity;
        public final int code;
        public final double windSpeed;
        public final boolean isDay;
        /** Airborne sand load in µg/m³, or zero when the air-quality feed had nothing. */
        public final double dust;
        /** The rest of the answer: hours, days and the two moments the sun crosses the horizon. */
        public final WeatherReport report;
        /** When this reading was taken, or zero for one that just came off the wire. */
        public final long savedAtMillis;

        Weather(double temperature, double feelsLike, int humidity, int code,
                double windSpeed, boolean isDay, double dust, WeatherReport report,
                long savedAtMillis) {
            this.temperature = temperature;
            this.feelsLike = feelsLike;
            this.humidity = humidity;
            this.code = code;
            this.windSpeed = windSpeed;
            this.isDay = isDay;
            this.dust = dust;
            this.report = report;
            this.savedAtMillis = savedAtMillis;
        }

        public boolean hasDetail() {
            return report != null && report.hasDetail();
        }

        /** Minutes the reading is old; zero for a live one. */
        public long ageMinutes(long nowMillis) {
            return savedAtMillis <= 0 || nowMillis <= savedAtMillis
                    ? 0 : (nowMillis - savedAtMillis) / 60_000L;
        }

        /** True once the reading is older than the refresh the user asked for. */
        public boolean isStale(long nowMillis, long refreshMinutes) {
            return savedAtMillis > 0 && ageMinutes(nowMillis) > refreshMinutes;
        }
    }

    public boolean hasInternet(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        if (manager == null) {
            return false;
        }
        Network network = manager.getActiveNetwork();
        if (network == null) {
            return false;
        }
        NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
        return capabilities != null
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    public List<NewsItem> loadNews(String countryIso, String countryName, String language)
            throws IOException {
        String url = "https://news.google.com/rss/search?q="
                + URLEncoder.encode(countryName, "UTF-8")
                + "&hl=" + URLEncoder.encode(language, "UTF-8")
                + "&gl=" + URLEncoder.encode(countryIso, "UTF-8")
                + "&ceid=" + URLEncoder.encode(countryIso + ":" + language, "UTF-8");
        String xml = get(url);
        return parseNews(xml);
    }

    /**
     * Weather for a place, keeping a copy of what worked so the next offline attempt can still show
     * something. The car screen and the phone card read the same answer; only the phone asks for the
     * hours and the days.
     */
    public Weather loadWeather(Context context, double latitude, double longitude)
            throws IOException {
        return loadWeather(context, latitude, longitude, true);
    }

    public Weather loadWeather(Context context, double latitude, double longitude,
            boolean withDetail) throws IOException {
        String url = forecastUrl(latitude, longitude, withDetail);
        String json = get(url);
        // The dust figure lives at another address, so battery saving is the moment to let it go.
        double dust = context != null && WeatherSettings.batterySaving(context)
                ? 0 : loadDust(latitude, longitude);
        Weather weather = parseWeather(json, dust);
        if (context != null) {
            WeatherCache.save(context, latitude, longitude, json, weather.dust);
        }
        return weather;
    }

    static String forecastUrl(double latitude, double longitude, boolean withDetail) {
        String url = "https://api.open-meteo.com/v1/forecast?latitude="
                + String.format(Locale.US, "%.6f", latitude)
                + "&longitude=" + String.format(Locale.US, "%.6f", longitude)
                + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,"
                + "weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,is_day,"
                + "precipitation,cloud_cover,pressure_msl";
        if (withDetail) {
            url += "&hourly=temperature_2m,weather_code,is_day,precipitation_probability,"
                    + "visibility,uv_index"
                    + "&daily=sunrise,sunset,weather_code,temperature_2m_max,"
                    + "temperature_2m_min,precipitation_probability_max,uv_index_max"
                    + "&forecast_days=7";
        }
        return url + "&timezone=auto";
    }

    /**
     * Sand storms carry no WMO code, so the air-quality feed is the only way to see them.
     * A missing or failing reading must not cost the caller its weather.
     */
    private static double loadDust(double latitude, double longitude) {
        try {
            String url = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude="
                    + String.format(Locale.US, "%.6f", latitude)
                    + "&longitude=" + String.format(Locale.US, "%.6f", longitude)
                    + "&current=pm10,dust&timezone=auto";
            JSONObject current = new JSONObject(get(url)).getJSONObject("current");
            return Math.max(current.optDouble("pm10", 0), current.optDouble("dust", 0));
        } catch (Exception error) {
            return 0;
        }
    }

    static List<NewsItem> parseNews(String xml) throws IOException {
        List<NewsItem> items = new ArrayList<>();
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(new StringReader(xml));
            boolean inItem = false;
            String title = "";
            String link = "";
            String source = "";
            String publishedAt = "";
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    String name = parser.getName();
                    if ("item".equals(name)) {
                        inItem = true;
                        title = "";
                        link = "";
                        source = "";
                        publishedAt = "";
                    } else if (inItem && "title".equals(name)) {
                        title = parser.nextText().trim();
                    } else if (inItem && "link".equals(name)) {
                        link = parser.nextText().trim();
                    } else if (inItem && "source".equals(name)) {
                        source = parser.nextText().trim();
                    } else if (inItem && "pubDate".equals(name)) {
                        publishedAt = parser.nextText().trim();
                    }
                } else if (event == XmlPullParser.END_TAG
                        && "item".equals(parser.getName()) && inItem) {
                    if (!title.isEmpty() && !link.isEmpty()) {
                        items.add(new NewsItem(title, link, source, publishedAt));
                    }
                    inItem = false;
                    if (items.size() >= 10) {
                        break;
                    }
                }
                event = parser.next();
            }
        } catch (Exception error) {
            if (error instanceof IOException) {
                throw (IOException) error;
            }
            throw new IOException(error);
        }
        return items;
    }

    static Weather parseWeather(String json, double dust) throws IOException {
        return parseWeather(json, dust, 0);
    }

    /** {@code savedAtMillis} is zero for a live reading and the stamp for one from the cache. */
    static Weather parseWeather(String json, double dust, long savedAtMillis) throws IOException {
        try {
            JSONObject current = new JSONObject(json).getJSONObject("current");
            double temperature = current.getDouble("temperature_2m");
            return new Weather(
                    temperature,
                    current.optDouble("apparent_temperature", temperature),
                    current.optInt("relative_humidity_2m", 0),
                    current.getInt("weather_code"),
                    current.optDouble("wind_speed_10m", 0),
                    current.optInt("is_day", 1) == 1,
                    dust,
                    WeatherReport.parse(json),
                    savedAtMillis);
        } catch (Exception error) {
            throw new IOException(error);
        }
    }

    /**
     * Places the user can pick instead of the phone's own position, so weather works on a head unit
     * that has no location of its own. The names come back in the language the phone is showing.
     */
    public List<WeatherSettings.City> searchCities(String query) throws IOException {
        if (query == null || query.trim().isEmpty()) {
            return new ArrayList<>();
        }
        String language = localeLanguage();
        String url = "https://geocoding-api.open-meteo.com/v1/search?name="
                + URLEncoder.encode(query.trim(), "UTF-8")
                + "&count=8&language=" + language + "&format=json";
        return parseCities(get(url));
    }

    /**
     * The geocoder's answer as cities: the place, then the region and country that tell apart the
     * dozen towns called Cairo. An unreadable answer is simply no places.
     */
    static List<WeatherSettings.City> parseCities(String json) {
        List<WeatherSettings.City> cities = new ArrayList<>();
        try {
            JSONArray results = new JSONObject(json).optJSONArray("results");
            if (results == null) {
                return cities;
            }
            for (int i = 0; i < results.length() && cities.size() < MAX_CITIES; i++) {
                JSONObject place = results.optJSONObject(i);
                if (place == null) {
                    continue;
                }
                String name = place.optString("name", "").trim();
                if (name.isEmpty()) {
                    continue;
                }
                double latitude = place.optDouble("latitude", Double.NaN);
                double longitude = place.optDouble("longitude", Double.NaN);
                if (Double.isNaN(latitude) || Double.isNaN(longitude)
                        || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
                    continue;
                }
                StringBuilder label = new StringBuilder(name);
                String region = place.optString("admin1", "").trim();
                String country = place.optString("country", "").trim();
                if (!region.isEmpty()) {
                    label.append(", ").append(region);
                } else if (!country.isEmpty()) {
                    label.append(", ").append(country);
                }
                cities.add(new WeatherSettings.City(label.toString(), latitude, longitude));
            }
        } catch (Exception ignored) {
        }
        return cities;
    }

    /** A language the geocoder answers in, from the one the app is showing. */
    static String localeLanguage() {
        String language = Locale.getDefault().getLanguage();
        return "ar".equals(language) || "de".equals(language) ? language : "en";
    }

    public static String formatPubDate(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        try {
            SimpleDateFormat input = new SimpleDateFormat(
                    "EEE, dd MMM yyyy HH:mm:ss Z", Locale.US);
            Date date = input.parse(value);
            if (date == null) {
                return "";
            }
            return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(date);
        } catch (ParseException error) {
            return "";
        }
    }

    private static String get(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "application/rss+xml, application/json, text/xml");
        connection.setRequestProperty("User-Agent", "AZAuto/0.5");
        try {
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            try (InputStream input = connection.getInputStream()) {
                return readLimited(input);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String readLimited(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > MAX_RESPONSE_BYTES) {
                throw new IOException("Response too large");
            }
            output.write(buffer, 0, read);
        }
        return output.toString(StandardCharsets.UTF_8.name());
    }
}
