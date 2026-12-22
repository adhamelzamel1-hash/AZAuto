package org.adham.drivdeck;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class IptvNetwork {
    private static final int MAX_BYTES = 40 * 1024 * 1024;
    /** Where to book the bytes this call pulls; null counts nothing. */
    private final Context ledger;

    public IptvNetwork() {
        this(null);
    }

    public IptvNetwork(Context context) {
        ledger = context == null ? null : context.getApplicationContext();
    }

    public String fetch(String url, IptvSource source) throws IOException {
        HttpURLConnection connection = open(url, source);
        try (InputStream input = connection.getInputStream();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16 * 1024];
            int read;
            int total = 0;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BYTES) {
                    throw new IOException("Playlist response is too large");
                }
                output.write(buffer, 0, read);
            }
            DataLedger.add(ledger, DataLedger.CATALOG, total);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    /** Opens a response body as a stream and transparently decompresses gzip. */
    public InputStream openContent(String url, IptvSource source) throws IOException {
        final HttpURLConnection connection = open(url, source);
        try {
            InputStream raw = connection.getInputStream();
            BufferedInputStream buffered = new BufferedInputStream(raw, 64 * 1024);
            buffered.mark(2);
            int first = buffered.read();
            int second = buffered.read();
            buffered.reset();
            final InputStream content = (first == 0x1f && second == 0x8b)
                    ? new java.util.zip.GZIPInputStream(buffered, 64 * 1024) : buffered;
            return new java.io.FilterInputStream(content) {
                private long counted;

                @Override
                public int read() throws IOException {
                    int value = super.read();
                    if (value >= 0) {
                        counted++;
                    }
                    return value;
                }

                @Override
                public int read(byte[] buffer, int offset, int length) throws IOException {
                    int count = super.read(buffer, offset, length);
                    if (count > 0) {
                        counted += count;
                    }
                    return count;
                }

                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        DataLedger.add(ledger, DataLedger.GUIDE, counted);
                        connection.disconnect();
                    }
                }
            };
        } catch (IOException error) {
            connection.disconnect();
            throw error;
        }
    }

    /** Xtream on-demand short EPG for one live channel (stream id). */
    public String fetchShortEpg(IptvSource source, String streamId, int limit) throws Exception {
        return fetch(xtreamUrl(source, "get_short_epg", null, null)
                + "&stream_id=" + URLEncoder.encode(streamId, "UTF-8")
                + "&limit=" + Math.max(1, limit), source);
    }

    /** Xtream full XMLTV guide URL; credential-bearing, never log or display it. */
    public static String xtreamXmltvUrl(IptvSource source) throws Exception {
        String base = source.url.endsWith("/")
                ? source.url.substring(0, source.url.length() - 1) : source.url;
        return base + "/xmltv.php?username=" + URLEncoder.encode(source.username, "UTF-8")
                + "&password=" + URLEncoder.encode(source.password, "UTF-8");
    }

    public List<IptvParser.Category> loadCategories(IptvSource source) throws Exception {
        String content = fetch(xtreamUrl(source, "get_live_categories", null, null), source);
        return IptvParser.parseXtreamCategories(content);
    }

    public List<IptvParser.Channel> loadChannels(IptvSource source, String categoryId)
            throws Exception {
        return loadChannels(source, categoryId, null);
    }

    public List<IptvParser.Channel> loadChannels(IptvSource source, String categoryId,
                                                 IptvParser.ItemCounter counter)
            throws Exception {
        HttpURLConnection connection = open(
                xtreamUrl(source, "get_live_streams", categoryId, null), source);
        try (Reader reader = new InputStreamReader(connection.getInputStream(),
                StandardCharsets.UTF_8)) {
            return IptvParser.readXtreamChannels(reader, source, counter);
        } finally {
            connection.disconnect();
        }
    }

    public List<IptvParser.Category> loadVodCategories(IptvSource source) throws Exception {
        String content = fetch(xtreamUrl(source, "get_vod_categories", null, null), source);
        return IptvParser.parseXtreamCategories(content);
    }

    public List<IptvParser.Video> loadVod(IptvSource source, String categoryId)
            throws Exception {
        return loadVod(source, categoryId, null);
    }

    public List<IptvParser.Video> loadVod(IptvSource source, String categoryId,
                                          IptvParser.ItemCounter counter) throws Exception {
        HttpURLConnection connection = open(
                xtreamUrl(source, "get_vod_streams", categoryId, null), source);
        try (Reader reader = new InputStreamReader(connection.getInputStream(),
                StandardCharsets.UTF_8)) {
            return IptvParser.readXtreamVod(reader, source, counter);
        } finally {
            connection.disconnect();
        }
    }

    public List<IptvParser.Category> loadSeriesCategories(IptvSource source) throws Exception {
        String content = fetch(xtreamUrl(source, "get_series_categories", null, null), source);
        return IptvParser.parseXtreamCategories(content);
    }

    public List<IptvParser.Series> loadSeries(IptvSource source, String categoryId)
            throws Exception {
        return loadSeries(source, categoryId, null);
    }

    public List<IptvParser.Series> loadSeries(IptvSource source, String categoryId,
                                              IptvParser.ItemCounter counter) throws Exception {
        HttpURLConnection connection = open(
                xtreamUrl(source, "get_series", categoryId, null), source);
        try (Reader reader = new InputStreamReader(connection.getInputStream(),
                StandardCharsets.UTF_8)) {
            return IptvParser.readXtreamSeries(reader, source, counter);
        } finally {
            connection.disconnect();
        }
    }

    public List<IptvParser.Episode> loadEpisodes(IptvSource source, String seriesId)
            throws Exception {
        String content = fetch(xtreamUrl(source, "get_series_info", null, seriesId), source);
        return IptvParser.parseXtreamEpisodes(content, source, seriesId);
    }

    public String fetchAccount(IptvSource source) throws Exception {
        return fetch(xtreamUrl(source, null, null, null), source);
    }

    private static String xtreamUrl(IptvSource source, String action, String categoryId,
                                   String seriesId) throws Exception {
        String base = source.url.endsWith("/")
                ? source.url.substring(0, source.url.length() - 1) : source.url;
        StringBuilder url = new StringBuilder(base)
                .append("/player_api.php?username=")
                .append(URLEncoder.encode(source.username, "UTF-8"))
                .append("&password=")
                .append(URLEncoder.encode(source.password, "UTF-8"));
        if (action != null && !action.isEmpty()) {
            url.append("&action=")
                    .append(URLEncoder.encode(action, "UTF-8"));
        }
        if (categoryId != null && !categoryId.isEmpty()) {
            url.append("&category_id=").append(URLEncoder.encode(categoryId, "UTF-8"));
        }
        if (seriesId != null && !seriesId.isEmpty()) {
            url.append("&series_id=").append(URLEncoder.encode(seriesId, "UTF-8"));
        }
        return url.toString();
    }

    private static HttpURLConnection open(String url, IptvSource source) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return openOnce(url, source);
            } catch (java.net.UnknownHostException error) {
                last = error;
                if (attempt < 2) {
                    try {
                        Thread.sleep(400L * (attempt + 1));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw error;
                    }
                }
            }
        }
        throw last;
    }

    private static HttpURLConnection openOnce(String url, IptvSource source) throws IOException {
        URI current = URI.create(url);
        for (int redirect = 0; redirect < 6; redirect++) {
            validateScheme(current, source);
            HttpURLConnection connection = (HttpURLConnection) current.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(20_000);
            connection.setReadTimeout(20_000);
            connection.setRequestProperty("User-Agent", "AZAuto/0.4 (Android)");
            connection.setRequestProperty("Accept", "*/*");
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == 303
                    || code == 307
                    || code == 308) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null) {
                    throw new IOException("Redirect without a destination");
                }
                current = current.resolve(location);
                continue;
            }
            if (code != HttpURLConnection.HTTP_OK) {
                connection.disconnect();
                throw new IOException("HTTP " + code);
            }
            return connection;
        }
        throw new IOException("Too many redirects");
    }

    private static void validateScheme(URI uri, IptvSource source) throws IOException {
        String scheme = uri.getScheme();
        if (scheme == null) {
            throw new IOException("Invalid provider URL");
        }
        scheme = scheme.toLowerCase(java.util.Locale.US);
        if (scheme.equals("https")) {
            return;
        }
        if (scheme.equals("http") && source.allowHttp) {
            return;
        }
        if (scheme.equals("http")) {
            throw new IOException("HTTP is blocked. Enable the explicit HTTP option for this source.");
        }
        throw new IOException("Only HTTP and HTTPS provider URLs are supported");
    }
}
