package org.adham.drivdeck;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Street speed limits read from OpenStreetMap for the live driving sign. The car moves a few
 * hundred metres and the map is asked once what the limit is on the road under it; the answer is
 * kept for nearby fixes so a slow crawl does not ask again. When the street has no mapped limit,
 * or when the map cannot be reached, there is simply no answer and the manual limit stays on the
 * sign. Nothing here runs unless the user switches the option on.
 */
public final class MapSpeedLimit {
    /** Told on the main thread whenever the limit or the status changed. */
    public interface Listener {
        void onLimitChanged();
    }

    /** Nothing asked yet. */
    public static final int WAITING = 0;
    /** A lookup is on its way and there is no settled answer yet. */
    public static final int LOADING = 1;
    /** The nearest road has a mapped limit. */
    public static final int KNOWN = 2;
    /** The map answered and the nearest road has no limit mapped. */
    public static final int UNMAPPED = 3;
    /** The map could not be reached; any earlier answer stays until the next one arrives. */
    public static final int UNAVAILABLE = 4;
    /** The data saver is holding the question until a network that does not meter arrives. */
    public static final int HELD = 5;

    /** How far the car must travel before the next street is asked about. */
    static final double STEP_METERS = 250.0;
    /** A settled answer is reused for a fix this close to where it was asked. */
    static final double CACHED_RADIUS_METERS = 70.0;
    static final long CACHED_TTL_MS = 10 * 60_000L;
    /** An unmapped street is remembered briefly, enough to stop a crawl from asking again. */
    static final long UNMAPPED_TTL_MS = 3 * 60_000L;
    /** Even a fast car gets at most one question per this long. */
    static final long MIN_INTERVAL_MS = 6_000L;
    /** A road is only taken as ours if its line on the map runs this close to the car. */
    static final double SEARCH_RADIUS_METERS = 35.0;
    static final long BACKOFF_START_MS = 15_000L;
    static final long BACKOFF_MAX_MS = 120_000L;
    /** An endpoint that just failed rests this long before it is tried ahead of the others. */
    static final long ENDPOINT_REST_MS = 180_000L;
    private static final int CONNECT_TIMEOUT_MS = 3_500;
    private static final int READ_TIMEOUT_MS = 6_000;
    private static final int MAX_BYTES = 600 * 1024;
    /** Half height of the bounding box asked of the OSM API: about 67 m either side. */
    private static final double OSM_BOX_DEGREES = 0.0006;

    private static final String OVERPASS_MAIN = "https://overpass-api.de/api/interpreter";
    private static final String OVERPASS_KUMI = "https://overpass.kumi.systems/api/interpreter";
    private static final String OVERPASS_COFFEE = "https://overpass.private.coffee/api/interpreter";
    private static final String OSM_MAP = "https://api.openstreetmap.org/api/0.6/map.json?bbox=";

    /** Roads a car can drive on; footways and paths are never the limit the driver is under. */
    static final String[] DRIVABLE = {
            "motorway", "trunk", "primary", "secondary", "tertiary", "unclassified",
            "residential", "living_street", "service", "road", "motorway_link", "trunk_link",
            "primary_link", "secondary_link", "tertiary_link"
    };
    private static final Set<String> DRIVABLE_SET =
            new HashSet<>(Arrays.asList(DRIVABLE));
    private static final Pattern SPEED = Pattern.compile(
            "^(\\d+(?:\\.\\d+)?)\\s*(km/h|kmh|kph|mph)?$");

    private static final class Endpoint {
        final String url;
        final boolean overpass;
        long restUntil;

        Endpoint(String url, boolean overpass) {
            this.url = url;
            this.overpass = overpass;
        }
    }

    private static final class Cached {
        final double latitude;
        final double longitude;
        final int limit;
        final long at;

        Cached(double latitude, double longitude, int limit, long at) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.limit = limit;
            this.at = at;
        }
    }

    private static final class Answer {
        final int limit;
        final String source;
        final boolean reachable;

        Answer(int limit, String source, boolean reachable) {
            this.limit = limit;
            this.source = source;
            this.reachable = reachable;
        }
    }

    private final Context app;
    private final String userAgent;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<Cached> cache = new ArrayList<>();
    private final Endpoint[] endpoints = {
            new Endpoint(OVERPASS_MAIN, true),
            new Endpoint(OVERPASS_KUMI, true),
            new Endpoint(OVERPASS_COFFEE, true),
            new Endpoint(OSM_MAP, false)
    };

    private volatile boolean running;
    private Listener listener;
    private int status = WAITING;
    private int limit;
    private int failures;
    private boolean inFlight;
    private boolean lastAttemptFailed;
    private long lastAttemptAt;
    private double lastAttemptLatitude;
    private double lastAttemptLongitude;
    private long nextAttemptAt;

    public MapSpeedLimit(Context context) {
        app = context.getApplicationContext();
        userAgent = userAgent(app);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void start() {
        if (running || worker.isShutdown()) {
            return;
        }
        running = true;
        status = WAITING;
        limit = 0;
        failures = 0;
        inFlight = false;
        lastAttemptAt = 0;
        lastAttemptFailed = false;
        nextAttemptAt = 0;
        cache.clear();
        CarDiagnostics.log(app, "map limit start");
    }

    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        listener = null;
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        CarDiagnostics.log(app, "map limit stop");
    }

    /** The mapped limit in km/h, or zero when the map has nothing for the road under the car. */
    public int limit() {
        return status == KNOWN || status == UNAVAILABLE ? limit : 0;
    }

    public int status() {
        return status;
    }

    public boolean isLoading() {
        return inFlight;
    }

    /**
     * Offers the car's position. On the main thread: fixes arrive there and so does the poll of the
     * phone screen. Decides whether the map has to be asked again, or whether a kept answer or the
     * wait for the next step is enough.
     */
    public void observe(double latitude, double longitude, long now) {
        if (!running || Double.isNaN(latitude) || Double.isNaN(longitude)) {
            return;
        }
        Cached hit = nearestCached(latitude, longitude);
        if (hit != null) {
            boolean fresh = hit.limit > 0
                    ? now - hit.at <= CACHED_TTL_MS
                    : now - hit.at <= UNMAPPED_TTL_MS;
            if (fresh) {
                lastAttemptAt = now;
                lastAttemptLatitude = latitude;
                lastAttemptLongitude = longitude;
                lastAttemptFailed = false;
                settle(hit.limit);
                return;
            }
        }
        if (inFlight || now < nextAttemptAt) {
            return;
        }
        if (!DataSaver.mayFetch(app)) {
            hold();
            return;
        }
        if (lastAttemptAt != 0) {
            if (!lastAttemptFailed && now - lastAttemptAt < MIN_INTERVAL_MS) {
                return;
            }
            if (!lastAttemptFailed && distanceMeters(latitude, longitude,
                    lastAttemptLatitude, lastAttemptLongitude) < STEP_METERS) {
                return;
            }
        }
        inFlight = true;
        lastAttemptAt = now;
        lastAttemptLatitude = latitude;
        lastAttemptLongitude = longitude;
        lastAttemptFailed = false;
        if (status == WAITING) {
            status = LOADING;
            notifyListener();
        }
        worker.execute(() -> {
            Answer answer = lookup(latitude, longitude);
            main.post(() -> {
                if (running) {
                    complete(latitude, longitude, answer, SystemClock.uptimeMillis());
                }
            });
        });
    }

    private void complete(double latitude, double longitude, Answer answer, long now) {
        inFlight = false;
        if (!answer.reachable) {
            failures++;
            lastAttemptFailed = true;
            nextAttemptAt = now + Math.min(BACKOFF_MAX_MS,
                    BACKOFF_START_MS << Math.min(failures - 1, 4));
            int before = status;
            status = UNAVAILABLE;
            CarDiagnostics.log(app, "map limit unavailable (attempt " + failures + ")");
            if (before != status) {
                notifyListener();
            }
            return;
        }
        failures = 0;
        nextAttemptAt = 0;
        lastAttemptFailed = false;
        cache.add(new Cached(latitude, longitude, answer.limit, now));
        pruneCache(now);
        CarDiagnostics.log(app, answer.limit > 0
                ? "map limit " + answer.limit + " km/h via " + answer.source
                : "map limit none via " + answer.source);
        settle(answer.limit);
    }

    /**
     * The saver is on and the only network meters traffic. An answer the map already gave stays on
     * the sign; a sign that has never had one says the lookup is being held rather than loading.
     */
    private void hold() {
        if (status == KNOWN || status == UNMAPPED || status == UNAVAILABLE
                || status == HELD) {
            return;
        }
        status = HELD;
        notifyListener();
    }

    /** Applies an answer (a limit, or zero for an unmapped road) and tells the listener if it moved. */
    private void settle(int answered) {
        int nextStatus = answered > 0 ? KNOWN : UNMAPPED;
        if (status == nextStatus && limit == answered) {
            return;
        }
        status = nextStatus;
        limit = answered;
        notifyListener();
    }

    private void notifyListener() {
        Listener current = listener;
        if (current != null) {
            current.onLimitChanged();
        }
    }

    private Cached nearestCached(double latitude, double longitude) {
        Cached best = null;
        double bestDistance = CACHED_RADIUS_METERS;
        for (Cached entry : cache) {
            double distance = distanceMeters(latitude, longitude,
                    entry.latitude, entry.longitude);
            if (distance <= bestDistance) {
                best = entry;
                bestDistance = distance;
            }
        }
        return best;
    }

    private void pruneCache(long now) {
        for (int i = cache.size() - 1; i >= 0; i--) {
            if (now - cache.get(i).at > CACHED_TTL_MS) {
                cache.remove(i);
            }
        }
    }

    /**
     * Asks the map servers in turn. Overpass is built for questions like this, so it goes first;
     * the OSM API's own map call answers for a box the size of a junction and stands in when the
     * shared Overpass servers are busy. A server that failed rests so later lookups do not wait on
     * it again and again.
     */
    private Answer lookup(double latitude, double longitude) {
        for (Endpoint endpoint : endpoints) {
            long now = SystemClock.elapsedRealtime();
            if (endpoint.restUntil > now) {
                continue;
            }
            try {
                if (endpoint.overpass) {
                    String body = post(endpoint.url, "data="
                            + URLEncoder.encode(overpassQuery(latitude, longitude), "UTF-8"));
                    return new Answer(nearestLimitFromOverpass(body, latitude, longitude),
                            endpoint.url, true);
                }
                String body = get(OSM_MAP + bbox(latitude, longitude));
                return new Answer(nearestLimitFromOsmMap(body, latitude, longitude), "osm", true);
            } catch (Exception error) {
                endpoint.restUntil = SystemClock.elapsedRealtime() + ENDPOINT_REST_MS;
            }
        }
        return new Answer(0, null, false);
    }

    private String post(String url, String body) throws IOException {
        HttpURLConnection connection = open(url, "POST");
        try {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type",
                    "application/x-www-form-urlencoded; charset=UTF-8");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            return read(connection);
        } finally {
            connection.disconnect();
        }
    }

    private String get(String url) throws IOException {
        HttpURLConnection connection = open(url, "GET");
        try {
            return read(connection);
        } finally {
            connection.disconnect();
        }
    }

    private HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestMethod(method);
        connection.setRequestProperty("User-Agent", userAgent);
        connection.setRequestProperty("Accept", "application/json");
        connection.setUseCaches(false);
        return connection;
    }

    private String read(HttpURLConnection connection) throws IOException {
        int code = connection.getResponseCode();
        if (code != HttpURLConnection.HTTP_OK) {
            throw new IOException("HTTP " + code);
        }
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) >= 0) {
                if (out.size() + count > MAX_BYTES) {
                    DataLedger.add(app, DataLedger.MAP, out.size());
                    throw new IOException("response too large");
                }
                out.write(buffer, 0, count);
            }
            DataLedger.add(app, DataLedger.MAP, out.size());
            return out.toString("UTF-8");
        }
    }

    private static String userAgent(Context context) {
        String version = "0";
        try {
            String name = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
            if (name != null && !name.isEmpty()) {
                version = name;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return "AZAuto/" + version + " (Android; https://github.com/adhamelzamel1-hash/AZAuto)";
    }

    // ---- What gets asked, and how the answers are read. Kept static so they can be checked
    // ---- without a phone, a road or a working Overpass server.

    static String overpassQuery(double latitude, double longitude) {
        return String.format(Locale.US,
                "[out:json][timeout:6];way(around:%d,%.6f,%.6f)[\"highway\"~\"^(%s)$\"];"
                        + "out tags geom;",
                (int) Math.ceil(SEARCH_RADIUS_METERS), latitude, longitude,
                String.join("|", DRIVABLE));
    }

    static String bbox(double latitude, double longitude) {
        double dLat = OSM_BOX_DEGREES;
        double dLon = dLat / Math.max(0.2, Math.cos(Math.toRadians(latitude)));
        return String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f",
                longitude - dLon, latitude - dLat, longitude + dLon, latitude + dLat);
    }

    /**
     * "50", "50 km/h", "30 mph", "50; 60" - the first number with its unit. Words like "none",
     * "signals" or a country code are not a number a sign can show, so they mean no limit.
     */
    static int parseMaxspeed(String raw) {
        if (raw == null) {
            return 0;
        }
        String text = raw.trim().toLowerCase(Locale.US);
        int separator = text.indexOf(';');
        if (separator >= 0) {
            text = text.substring(0, separator).trim();
        }
        Matcher matcher = SPEED.matcher(text);
        if (!matcher.matches()) {
            return 0;
        }
        double value;
        try {
            value = Double.parseDouble(matcher.group(1));
        } catch (NumberFormatException error) {
            return 0;
        }
        if ("mph".equals(matcher.group(2))) {
            value *= 1.609344;
        }
        return CarSpeedPrefs.clampLimit((int) Math.round(value));
    }

    /**
     * Picks the road the car is on: the nearest drivable way inside the search radius, and only
     * that one. A service lane without a tag does not borrow the limit of the highway beside it,
     * because the driver is on the service lane.
     */
    static int nearestLimitFromOverpass(String json, double latitude, double longitude)
            throws IOException {
        try {
            JSONObject root = new JSONObject(json);
            String remark = root.optString("remark", "");
            if (!remark.isEmpty()) {
                throw new IOException("overpass: " + remark);
            }
            JSONArray elements = root.optJSONArray("elements");
            if (elements == null) {
                throw new IOException("overpass: no elements");
            }
            double bestDistance = SEARCH_RADIUS_METERS;
            boolean found = false;
            String bestMaxspeed = null;
            for (int i = 0; i < elements.length(); i++) {
                JSONObject element = elements.optJSONObject(i);
                if (element == null || !"way".equals(element.optString("type"))) {
                    continue;
                }
                JSONObject tags = element.optJSONObject("tags");
                if (tags == null || !DRIVABLE_SET.contains(tags.optString("highway", ""))) {
                    continue;
                }
                JSONArray geometry = element.optJSONArray("geometry");
                if (geometry == null) {
                    continue;
                }
                double distance = distanceToGeometry(latitude, longitude, geometry);
                if (distance > bestDistance) {
                    continue;
                }
                bestDistance = distance;
                found = true;
                bestMaxspeed = tags.has("maxspeed") && !tags.isNull("maxspeed")
                        ? tags.optString("maxspeed", null) : null;
            }
            return found ? parseMaxspeed(bestMaxspeed) : 0;
        } catch (JSONException error) {
            throw new IOException("overpass: bad json", error);
        }
    }

    private static double distanceToGeometry(double latitude, double longitude,
                                             JSONArray geometry) {
        double best = Double.MAX_VALUE;
        double previousLat = Double.NaN;
        double previousLon = Double.NaN;
        for (int i = 0; i < geometry.length(); i++) {
            JSONObject point = geometry.optJSONObject(i);
            if (point == null) {
                continue;
            }
            double lat = point.optDouble("lat", Double.NaN);
            double lon = point.optDouble("lon", Double.NaN);
            if (Double.isNaN(lat) || Double.isNaN(lon)) {
                continue;
            }
            if (i == 0 || Double.isNaN(previousLat)) {
                best = Math.min(best, distanceMeters(latitude, longitude, lat, lon));
            } else {
                best = Math.min(best, distanceToSegmentMeters(latitude, longitude,
                        previousLat, previousLon, lat, lon));
            }
            previousLat = lat;
            previousLon = lon;
        }
        return best;
    }

    /** The same choice from the OSM API's map call: nodes by id, ways pointing at them. */
    static int nearestLimitFromOsmMap(String json, double latitude, double longitude)
            throws IOException {
        try {
            JSONObject root = new JSONObject(json);
            JSONArray elements = root.optJSONArray("elements");
            if (elements == null) {
                throw new IOException("osm: no elements");
            }
            HashMap<Long, double[]> nodes = new HashMap<>();
            for (int i = 0; i < elements.length(); i++) {
                JSONObject element = elements.optJSONObject(i);
                if (element != null && "node".equals(element.optString("type"))) {
                    nodes.put(element.optLong("id"), new double[]{
                            element.optDouble("lat", Double.NaN),
                            element.optDouble("lon", Double.NaN)});
                }
            }
            double bestDistance = SEARCH_RADIUS_METERS;
            boolean found = false;
            String bestMaxspeed = null;
            for (int i = 0; i < elements.length(); i++) {
                JSONObject element = elements.optJSONObject(i);
                if (element == null || !"way".equals(element.optString("type"))) {
                    continue;
                }
                JSONObject tags = element.optJSONObject("tags");
                if (tags == null || !DRIVABLE_SET.contains(tags.optString("highway", ""))) {
                    continue;
                }
                JSONArray ids = element.optJSONArray("nodes");
                if (ids == null) {
                    continue;
                }
                double distance = distanceToWay(latitude, longitude, ids, nodes);
                if (distance > bestDistance) {
                    continue;
                }
                bestDistance = distance;
                found = true;
                bestMaxspeed = tags.has("maxspeed") && !tags.isNull("maxspeed")
                        ? tags.optString("maxspeed", null) : null;
            }
            return found ? parseMaxspeed(bestMaxspeed) : 0;
        } catch (JSONException error) {
            throw new IOException("osm: bad json", error);
        }
    }

    private static double distanceToWay(double latitude, double longitude, JSONArray ids,
                                        HashMap<Long, double[]> nodes) {
        double best = Double.MAX_VALUE;
        double previousLat = Double.NaN;
        double previousLon = Double.NaN;
        for (int i = 0; i < ids.length(); i++) {
            double[] point = nodes.get(ids.optLong(i));
            if (point == null || Double.isNaN(point[0]) || Double.isNaN(point[1])) {
                continue;
            }
            if (Double.isNaN(previousLat)) {
                best = Math.min(best, distanceMeters(latitude, longitude, point[0], point[1]));
            } else {
                best = Math.min(best, distanceToSegmentMeters(latitude, longitude,
                        previousLat, previousLon, point[0], point[1]));
            }
            previousLat = point[0];
            previousLon = point[1];
        }
        return best;
    }

    /** Metres between two nearby points, flat over the few hundred metres this class works in. */
    static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double ky = 110540.0;
        double kx = Math.cos(Math.toRadians((lat1 + lat2) / 2.0)) * 111320.0;
        double dx = (lon2 - lon1) * kx;
        double dy = (lat2 - lat1) * ky;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /** Distance from a point to the nearest point of the segment a-b. */
    static double distanceToSegmentMeters(double lat, double lon,
                                          double aLat, double aLon, double bLat, double bLon) {
        double ky = 110540.0;
        double kx = Math.cos(Math.toRadians(lat)) * 111320.0;
        double ax = (aLon - lon) * kx;
        double ay = (aLat - lat) * ky;
        double bx = (bLon - lon) * kx;
        double by = (bLat - lat) * ky;
        double dx = bx - ax;
        double dy = by - ay;
        double length = dx * dx + dy * dy;
        double t = length == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / length));
        double px = ax + t * dx;
        double py = ay + t * dy;
        return Math.sqrt(px * px + py * py);
    }
}
