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
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class NewsWeatherRepository {
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final int TIMEOUT_MS = 12_000;
    /** How many places a city search keeps, which is more than anybody compares. */
    private static final int MAX_CITIES = 8;
    /** Where to book the bytes this repository pulls; the no-context constructor leaves it unset. */
    private final Context ledger;

    /** Counts nothing, for the call sites that only fetch once on a tap. */
    public NewsWeatherRepository() {
        this(null);
    }

    public NewsWeatherRepository(Context context) {
        this.ledger = context == null ? null : context.getApplicationContext();
    }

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
        return loadNews(java.util.Collections.singletonList(
                searchUrl(countryName, countryIso, language)));
    }

    /** The address the app has always used for a country's own stories. */
    public static String searchUrl(String phrase, String countryIso, String language) {
        return "https://news.google.com/rss/search?q=" + enc(phrase == null ? "" : phrase)
                + "&hl=" + enc(language)
                + "&gl=" + enc(countryIso)
                + "&ceid=" + enc(countryIso + ":" + language);
    }

    /** UTF-8 is always there, so the only way this fails is an address that was never valid. */
    private static String enc(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException error) {
            throw new IllegalStateException(error);
        }
    }

    /** One feed on its own, which is what testing an address the user typed in means. */
    public List<NewsItem> loadFeed(String url) throws IOException {
        return parseNews(get(url, DataLedger.NEWS));
    }

    /**
     * Several feeds as one list, in the order they were asked for, so the first paper the user trusts
     * keeps its place at the top. A feed that is down costs its own headlines and nothing else; only
     * a refresh where every single one failed is reported as a failure.
     */
    public List<NewsItem> loadNews(List<String> urls) throws IOException {
        List<NewsItem> items = new ArrayList<>();
        IOException failure = null;
        for (String url : urls) {
            if (url == null || url.isEmpty() || items.size() >= NewsSettings.MAX_HEADLINES) {
                continue;
            }
            try {
                items.addAll(parseNews(get(url, DataLedger.NEWS)));
            } catch (IOException error) {
                if (failure == null) {
                    failure = error;
                }
            }
        }
        if (items.isEmpty() && failure != null) {
            throw failure;
        }
        return items;
    }

    /**
     * The list a screen shows: the same story once, unwanted words gone, and the words the user cares
     * about pulled to the front while everything else keeps the order the feeds sent it in.
     */
    public static List<NewsItem> select(List<NewsItem> items, List<String> blocked,
            List<String> priority, int limit) {
        List<NewsItem> chosen = new ArrayList<>();
        List<String> seenTitles = new ArrayList<>();
        List<String> seenLinks = new ArrayList<>();
        for (NewsItem item : items) {
            if (item == null || item.title == null || item.title.trim().isEmpty()) {
                continue;
            }
            String title = normalize(item.title);
            String link = item.link == null ? "" : item.link.trim();
            if (seenTitles.contains(title) || (!link.isEmpty() && seenLinks.contains(link))) {
                continue;
            }
            if (containsAny(title, blocked)) {
                continue;
            }
            seenTitles.add(title);
            if (!link.isEmpty()) {
                seenLinks.add(link);
            }
            chosen.add(item);
            if (chosen.size() >= NewsSettings.MAX_HEADLINES) {
                break;
            }
        }
        List<NewsItem> ordered = bringForward(chosen, priority);
        return ordered.size() > limit ? new ArrayList<>(ordered.subList(0, limit)) : ordered;
    }

    /**
     * The stories that mention the chosen words, in the order the user typed them, and then everything
     * else as the feeds sent it.
     */
    public static List<NewsItem> bringForward(List<NewsItem> items, List<String> priority) {
        List<NewsItem> first = new ArrayList<>();
        List<NewsItem> rest = new ArrayList<>(items);
        if (priority == null || priority.isEmpty()) {
            return rest;
        }
        for (String word : priority) {
            for (NewsItem item : new ArrayList<>(rest)) {
                if (containsAny(normalize(item.title), Collections.singletonList(word))) {
                    first.add(item);
                    rest.remove(item);
                }
            }
        }
        first.addAll(rest);
        return first;
    }

    /** Lowercased, with the punctuation and the spacing that make two copies of one headline differ. */
    static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static boolean containsAny(String value, List<String> words) {
        if (words == null || words.isEmpty()) {
            return false;
        }
        for (String word : words) {
            if (!word.isEmpty() && value.contains(word)) {
                return true;
            }
        }
        return false;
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
        String json = get(url, DataLedger.WEATHER);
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
    private double loadDust(double latitude, double longitude) {
        try {
            String url = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude="
                    + String.format(Locale.US, "%.6f", latitude)
                    + "&longitude=" + String.format(Locale.US, "%.6f", longitude)
                    + "&current=pm10,dust&timezone=auto";
            JSONObject current = new JSONObject(get(url, DataLedger.WEATHER))
                    .getJSONObject("current");
            return Math.max(current.optDouble("pm10", 0), current.optDouble("dust", 0));
        } catch (Exception error) {
            return 0;
        }
    }

    /**
     * RSS and Atom as one list, because a feed the user pastes in can be either. RSS puts its stories
     * in an {@code item} with a text {@code link} and a {@code pubDate}; Atom uses an {@code entry}, a
     * {@code link} whose address is an attribute, and an ISO date, with the paper's name on the whole
     * feed instead of on each story.
     */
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
            String feedTitle = "";
            String pendingLink = "";
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    String name = parser.getName();
                    if ("item".equals(name) || "entry".equals(name)) {
                        inItem = true;
                        title = "";
                        link = "";
                        source = "";
                        publishedAt = "";
                        pendingLink = "";
                    } else if (inItem && "title".equals(name)) {
                        title = parser.nextText().trim();
                    } else if (inItem && "link".equals(name)) {
                        String href = parser.getAttributeValue(null, "href");
                        if (href != null && !href.trim().isEmpty()) {
                            // An entry can carry several links; the one you read beats the feed's own.
                            String rel = parser.getAttributeValue(null, "rel");
                            if (rel == null || "alternate".equals(rel)) {
                                link = href.trim();
                            } else if (link.isEmpty()) {
                                pendingLink = href.trim();
                            }
                        } else {
                            link = parser.nextText().trim();
                        }
                    } else if (inItem && "source".equals(name)) {
                        source = parser.nextText().trim();
                    } else if (inItem && ("pubDate".equals(name) || "published".equals(name)
                            || "updated".equals(name) || "date".equals(name))) {
                        if (publishedAt.isEmpty()) {
                            publishedAt = parser.nextText().trim();
                        }
                    } else if (!inItem && "title".equals(name)) {
                        feedTitle = parser.nextText().trim();
                    }
                } else if (event == XmlPullParser.END_TAG
                        && ("item".equals(parser.getName()) || "entry".equals(parser.getName()))
                        && inItem) {
                    if (link.isEmpty()) {
                        link = pendingLink;
                    }
                    if (!title.isEmpty() && !link.isEmpty()) {
                        items.add(new NewsItem(title, link,
                                source.isEmpty() ? feedTitle : source, publishedAt));
                    }
                    inItem = false;
                    if (items.size() >= NewsSettings.ITEMS_PER_FEED) {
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
        return parseCities(get(url, DataLedger.WEATHER));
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

    /**
     * When a story ran, as the list says it. RSS writes "Tue, 20 Dec 2026 13:00:00 GMT" and Atom writes
     * "2026-12-20T13:00:00-05:00", so both are tried before giving up on a date nobody can read.
     */
    public static String formatPubDate(String value) {
        Date date = parsePubDate(value);
        return date == null ? ""
                : new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(date);
    }

    /** The moment a story ran, or null when the feed said something that is not a date. */
    public static Date parsePubDate(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String text = value.trim();
        String[] patterns = {
                "EEE, dd MMM yyyy HH:mm:ss Z",
                "EEE, dd MMM yyyy HH:mm:ss z",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd",
        };
        for (String pattern : patterns) {
            try {
                // Lenient, because a feed that says "Sun" for a Monday is still a feed worth reading.
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
                Date parsed = format.parse(text);
                if (parsed != null) {
                    return parsed;
                }
            } catch (ParseException ignored) {
            }
        }
        return null;
    }

    /**
     * How long ago a story ran, in the short form the strip has room for. Nothing at all when the feed
     * did not say, because "0 min" reads like a mistake.
     */
    public static String ageOf(Date when, long nowMillis, Context context) {
        if (when == null) {
            return "";
        }
        long minutes = (nowMillis - when.getTime()) / 60_000L;
        if (minutes < 0) {
            minutes = 0;
        }
        if (minutes < 60) {
            return context.getString(R.string.news_age_minutes, Math.max(1, minutes));
        }
        if (minutes < 24 * 60) {
            return context.getString(R.string.news_age_hours, minutes / 60);
        }
        return context.getString(R.string.news_age_days, minutes / (24 * 60));
    }

    private String get(String url, String category) throws IOException {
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
                return readLimited(input, category);
            }
        } finally {
            connection.disconnect();
        }
    }

    private String readLimited(InputStream input, String category) throws IOException {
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
        DataLedger.add(ledger, category, total);
        return output.toString(StandardCharsets.UTF_8.name());
    }
}
