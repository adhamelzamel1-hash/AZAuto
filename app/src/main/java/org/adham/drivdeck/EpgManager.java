package org.adham.drivdeck;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Orchestrates EPG loading, on-demand short EPG, the per-provider cache and automatic
 * refreshes. All network methods block and must be called off the main thread.
 */
public final class EpgManager {
    public static final long AUTO_REFRESH_INTERVAL_MS = 12L * 3_600_000L;
    /**
     * A provider guide can list hundreds of thousands of programmes. Parsing is stopped and
     * the import reported as partial once this many are collected, so memory and the cache
     * file stay bounded on a phone.
     */
    public static final int MAX_FULL_PROGRAMMES = 60_000;
    private static final int MAX_PROGRAMMES_PER_CHANNEL = 64;
    private static final String DIR = StorageAudit.GUIDE_DIR;
    private static final Map<String, EpgCache.Data> MEMORY = new HashMap<>();
    private static final Map<String, Long> STAMPS = new HashMap<>();
    private static final Object LOCK = new Object();

    public static final class RefreshResult {
        public final boolean success;
        public final int programmes;
        public final int channels;
        public final boolean truncated;
        public final String error;

        private RefreshResult(boolean success, int programmes, int channels, boolean truncated,
                              String error) {
            this.success = success;
            this.programmes = programmes;
            this.channels = channels;
            this.truncated = truncated;
            this.error = error == null ? "" : error;
        }

        static RefreshResult ok(int programmes, int channels) {
            return new RefreshResult(true, programmes, channels, false, "");
        }

        static RefreshResult ok(int programmes, int channels, boolean truncated) {
            return new RefreshResult(true, programmes, channels, truncated, "");
        }

        public static RefreshResult fail(String error) {
            return new RefreshResult(false, 0, 0, false, error);
        }
    }

    private EpgManager() {
    }

    private static File directory(Context context) {
        File dir = new File(context.getApplicationContext().getFilesDir(), DIR);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File cacheFile(Context context, String sourceId) {
        return EpgCache.fileFor(directory(context), sourceId);
    }

    private static long stampOf(File file) {
        return file.exists() ? file.lastModified() * 31L + file.length() : 0L;
    }

    /** In-memory view of the provider's cached guide, pruned of expired entries. */
    public static EpgCache.Data cached(Context context, String sourceId) {
        if (sourceId == null || sourceId.isEmpty()) {
            return new EpgCache.Data();
        }
        File file = cacheFile(context, sourceId);
        long stamp = stampOf(file);
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            EpgCache.Data data = MEMORY.get(sourceId);
            Long known = STAMPS.get(sourceId);
            if (data != null && known != null && known == stamp) {
                data.prune(now);
                return data;
            }
            data = EpgCache.read(file, now);
            MEMORY.put(sourceId, data);
            STAMPS.put(sourceId, stamp);
            return data;
        }
    }

    private static void store(Context context, String sourceId, EpgCache.Data data) {
        File file = cacheFile(context, sourceId);
        EpgCache.write(file, data, System.currentTimeMillis());
        long stamp = stampOf(file);
        synchronized (LOCK) {
            MEMORY.put(sourceId, data);
            STAMPS.put(sourceId, stamp);
        }
    }

    public static void clearCache(Context context, String sourceId) {
        if (sourceId == null || sourceId.isEmpty()) {
            return;
        }
        EpgCache.delete(cacheFile(context, sourceId));
        synchronized (LOCK) {
            MEMORY.remove(sourceId);
            STAMPS.remove(sourceId);
        }
    }

    /** Drops every provider's cached guide on disk and the in-memory copies that mirror it. */
    public static void clearAllCache(Context context) {
        File[] files = directory(context).listFiles();
        if (files != null) {
            for (File file : files) {
                EpgCache.delete(file);
            }
        }
        synchronized (LOCK) {
            MEMORY.clear();
            STAMPS.clear();
        }
    }

    public static long offsetMillis(Context context, String sourceId) {
        return LibraryPrefs.getEpgOffsetMinutes(context, sourceId) * 60_000L;
    }

    /** Provider server timezone reported by Xtream account info; UTC when unknown. */
    public static TimeZone providerZone(Context context, String sourceId) {
        JSONObject prefs = ProviderPrefs.getSource(context, sourceId);
        String zone = prefs.optString("timezone", "");
        if (zone != null && !zone.trim().isEmpty()) {
            try {
                return TimeZone.getTimeZone(zone.trim());
            } catch (Exception ignored) {
            }
        }
        return TimeZone.getTimeZone("UTC");
    }

    public static boolean dueForAutoRefresh(Context context, String sourceId, EpgCache.Data data) {
        if (!LibraryPrefs.isEpgAutoRefresh(context, sourceId)) {
            return false;
        }
        long updated = data == null ? 0L : data.updatedAt();
        return updated <= 0 || System.currentTimeMillis() - updated >= AUTO_REFRESH_INTERVAL_MS;
    }

    /**
     * Fetches the full XMLTV guide (custom URL, or the provider's xmltv.php for Xtream) and
     * stores programmes for channels referenced by the playlist.
     */
    public static RefreshResult refreshFull(Context context, IptvSource source,
                                            List<IptvParser.Channel> channels) {
        if (source == null) {
            return RefreshResult.fail("");
        }
        if (channels == null || channels.isEmpty()) {
            return RefreshResult.fail(context.getString(R.string.epg_err_no_channels));
        }
        long now = System.currentTimeMillis();
        String customUrl = new IptvRepository(context).loadEpgUrl(source.id);
        String url;
        try {
            if (customUrl != null && !customUrl.isEmpty()) {
                url = customUrl;
            } else if (source.type == IptvSource.Type.XTREAM) {
                url = IptvNetwork.xtreamXmltvUrl(source);
            } else {
                return RefreshResult.fail(context.getString(R.string.epg_err_no_source));
            }
        } catch (Exception error) {
            return RefreshResult.fail(message(error));
        }
        Map<String, String> manual = LibraryPrefs.loadEpgMappings(context, source.id);
        EpgXmltv.Filter filter = EpgMatcher.buildFilter(channels, manual);
        final Map<String, List<EpgProgramme>> found = new LinkedHashMap<>();
        final Map<String, List<String>> names = new LinkedHashMap<>();
        final int[] total = {0};
        boolean capped = false;
        try (InputStream stream = new IptvNetwork().openContent(url, source)) {
            EpgXmltv.parse(stream, new EpgXmltv.Sink() {
                @Override
                public void onChannel(String id, List<String> display) {
                    names.put(id, new ArrayList<>(display));
                }

                @Override
                public void onProgramme(EpgProgramme programme) {
                    if (total[0] >= MAX_FULL_PROGRAMMES) {
                        throw new IllegalStateException("programme guide cap reached");
                    }
                    List<EpgProgramme> list = found.get(programme.channelId);
                    if (list == null) {
                        list = new ArrayList<>();
                        found.put(programme.channelId, list);
                    }
                    if (list.size() >= MAX_PROGRAMMES_PER_CHANNEL) {
                        return;
                    }
                    list.add(programme);
                    total[0]++;
                }
            }, filter, now - EpgCache.RETENTION_MS);
        } catch (Exception error) {
            if (total[0] < MAX_FULL_PROGRAMMES) {
                if (Thread.currentThread().isInterrupted()) {
                    return RefreshResult.fail(context.getString(R.string.epg_cancelled));
                }
                return RefreshResult.fail(message(error));
            }
            capped = true;
        }
        if (Thread.currentThread().isInterrupted()) {
            return RefreshResult.fail(context.getString(R.string.epg_cancelled));
        }
        EpgCache.Data data = cached(context, source.id);
        data.setUpdatedAt(now);
        for (Map.Entry<String, List<String>> entry : names.entrySet()) {
            data.putNames(entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, List<EpgProgramme>> entry : found.entrySet()) {
            data.putChannel(entry.getKey(), entry.getValue());
        }
        store(context, source.id, data);
        return RefreshResult.ok(total[0], found.size(), capped);
    }

    /** On-demand Xtream short EPG for one live channel, merged into the provider cache. */
    public static RefreshResult refreshShortForChannel(Context context, IptvSource source,
                                                       IptvParser.Channel channel) {
        if (source == null || channel == null || source.type != IptvSource.Type.XTREAM
                || channel.streamId == null || channel.streamId.isEmpty()) {
            return RefreshResult.fail("");
        }
        long now = System.currentTimeMillis();
        EpgCache.Data data = cached(context, source.id);
        String key = EpgMatcher.resolveEpgId(channel, data,
                LibraryPrefs.loadEpgMappings(context, source.id));
        if (key.isEmpty()) {
            key = "stream:" + channel.streamId;
        }
        try {
            String body = new IptvNetwork().fetchShortEpg(source, channel.streamId, 24);
            List<EpgProgramme> listings = EpgListings.parse(body, key,
                    now - EpgCache.RETENTION_MS);
            List<EpgProgramme> rekeyed = new ArrayList<>();
            for (EpgProgramme programme : listings) {
                rekeyed.add(new EpgProgramme(key, programme.title, programme.description,
                        programme.startMillis, programme.endMillis));
            }
            if (rekeyed.isEmpty()) {
                return RefreshResult.fail(context.getString(R.string.epg_err_empty));
            }
            data.putChannel(key, rekeyed);
            store(context, source.id, data);
            return RefreshResult.ok(rekeyed.size(), 1);
        } catch (Exception error) {
            if (Thread.currentThread().isInterrupted()) {
                return RefreshResult.fail(context.getString(R.string.epg_cancelled));
            }
            return RefreshResult.fail(message(error));
        }
    }

    /** Live channels of a provider, used by background auto-refresh. */
    public static List<IptvParser.Channel> loadLiveChannels(Context context, IptvSource source)
            throws Exception {
        if (source.type == IptvSource.Type.M3U) {
            String content = PlaylistCache.read(context, source.id);
            if (content == null) {
                content = new IptvNetwork().fetch(source.url, source);
                PlaylistCache.write(context, source.id, content);
            }
            return IptvParser.parseM3u(content, source.url, source.id, source.allowHttp);
        }
        return new IptvNetwork().loadChannels(source, null);
    }

    /** Runs due automatic EPG refreshes. Blocking; call from a background job thread. */
    public static void runAutoRefreshBlocking(Context context) {
        if (!ProviderMaintenance.isOnline(context)) {
            return;
        }
        boolean wifi = ProviderMaintenance.isOnWifi(context);
        long now = System.currentTimeMillis();
        for (IptvSource source : new IptvRepository(context).load()) {
            if (!LibraryPrefs.isEpgAutoRefresh(context, source.id)) {
                continue;
            }
            JSONObject prefs = ProviderPrefs.getSource(context, source.id);
            if (prefs.optBoolean("wifiOnly", false) && !wifi) {
                continue;
            }
            EpgCache.Data data = cached(context, source.id);
            if (data.updatedAt() > 0 && now - data.updatedAt() < AUTO_REFRESH_INTERVAL_MS) {
                continue;
            }
            try {
                List<IptvParser.Channel> channels = loadLiveChannels(context, source);
                refreshFull(context, source, channels);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Single-line "now / next" summary used by list rows. Takes the cached programme list and
     * the manual correction so large guides never need shifted copies; empty when nothing is
     * scheduled.
     */
    public static String compactLine(Context context, List<EpgProgramme> programmes, long now,
                                     long offsetMillis) {
        if (programmes == null || programmes.isEmpty()) {
            return "";
        }
        long providerNow = now - offsetMillis;
        EpgProgramme current = null;
        EpgProgramme upcoming = null;
        for (EpgProgramme programme : programmes) {
            if (current == null && programme.contains(providerNow)) {
                current = programme;
            }
            if (upcoming == null && programme.startMillis > providerNow) {
                upcoming = programme;
            }
            if (current != null && upcoming != null) {
                break;
            }
        }
        if (current == null && upcoming == null) {
            return "";
        }
        SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.getDefault());
        StringBuilder text = new StringBuilder();
        if (current != null) {
            text.append(context.getString(R.string.epg_now_line, current.title,
                    clock.format(new Date(current.startMillis + offsetMillis))));
        }
        if (upcoming != null) {
            if (text.length() > 0) {
                text.append(" · ");
            }
            text.append(context.getString(R.string.epg_next_line, upcoming.title,
                    clock.format(new Date(upcoming.startMillis + offsetMillis))));
        }
        return text.toString();
    }

    private static String message(Exception error) {
        String message = error == null ? null : error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return error == null ? "" : error.getClass().getSimpleName();
        }
        return message;
    }
}
