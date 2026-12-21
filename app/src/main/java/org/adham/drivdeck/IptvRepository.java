package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class IptvRepository {
    private static final String PREFS = "drivedeck_secure";
    private static final String KEY = "iptv_sources_v1";
    private static final String FAVOURITES_KEY = "iptv_favourites_v1";
    private static final String DOWNLOADS_KEY = "iptv_downloads_v1";
    private static final String EPG_URLS_KEY = "iptv_epg_urls_v1";
    private final SharedPreferences preferences;
    private final SecureStore secureStore = new SecureStore();

    public IptvRepository(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized List<IptvSource> load() {
        List<IptvSource> sources = new ArrayList<>();
        String encrypted = preferences.getString(KEY, null);
        if (encrypted == null) {
            return sources;
        }
        try {
            JSONArray array = new JSONArray(secureStore.decrypt(encrypted));
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                sources.add(IptvSource.fromJson(object));
            }
        } catch (Exception ignored) {
            return sources;
        }
        return sources;
    }

    public synchronized void save(List<IptvSource> sources) throws Exception {
        JSONArray array = new JSONArray();
        for (IptvSource source : sources) {
            array.put(source.toJson());
        }
        String encrypted = secureStore.encrypt(array.toString());
        preferences.edit().putString(KEY, encrypted).apply();
    }

    public synchronized List<Favourite> loadFavourites() {
        List<Favourite> favourites = new ArrayList<>();
        String encrypted = preferences.getString(FAVOURITES_KEY, null);
        if (encrypted == null) {
            return favourites;
        }
        try {
            JSONArray array = new JSONArray(secureStore.decrypt(encrypted));
            for (int i = 0; i < array.length(); i++) {
                favourites.add(Favourite.fromJson(array.getJSONObject(i)));
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        return favourites;
    }

    public synchronized void saveFavourites(List<Favourite> favourites) throws Exception {
        JSONArray array = new JSONArray();
        for (Favourite favourite : favourites) {
            array.put(favourite.toJson());
        }
        String encrypted = secureStore.encrypt(array.toString());
        preferences.edit().putString(FAVOURITES_KEY, encrypted).apply();
    }

    /** Optional custom XMLTV URL per provider; encrypted because it may embed a token. */
    public synchronized String loadEpgUrl(String sourceId) {
        if (sourceId == null) {
            return "";
        }
        String encrypted = preferences.getString(EPG_URLS_KEY, null);
        if (encrypted == null) {
            return "";
        }
        try {
            return new JSONObject(secureStore.decrypt(encrypted)).optString(sourceId, "");
        } catch (Exception ignored) {
            return "";
        }
    }

    public synchronized void saveEpgUrl(String sourceId, String url) throws Exception {
        if (sourceId == null) {
            return;
        }
        JSONObject map = new JSONObject();
        String encrypted = preferences.getString(EPG_URLS_KEY, null);
        if (encrypted != null) {
            try {
                map = new JSONObject(secureStore.decrypt(encrypted));
            } catch (Exception ignored) {
            }
        }
        String value = url == null ? "" : url.trim();
        if (value.isEmpty()) {
            map.remove(sourceId);
        } else {
            map.put(sourceId, value);
        }
        preferences.edit().putString(EPG_URLS_KEY, secureStore.encrypt(map.toString())).apply();
    }

    public synchronized List<DownloadItem> loadDownloads() {
        List<DownloadItem> downloads = new ArrayList<>();
        String encrypted = preferences.getString(DOWNLOADS_KEY, null);
        if (encrypted == null) {
            return downloads;
        }
        try {
            JSONArray array = new JSONArray(secureStore.decrypt(encrypted));
            for (int i = 0; i < array.length(); i++) {
                downloads.add(DownloadItem.fromJson(array.getJSONObject(i)));
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        return downloads;
    }

    public synchronized void saveDownloads(List<DownloadItem> downloads) throws Exception {
        JSONArray array = new JSONArray();
        for (DownloadItem download : downloads) {
            array.put(download.toJson());
        }
        String encrypted = secureStore.encrypt(array.toString());
        preferences.edit().putString(DOWNLOADS_KEY, encrypted).apply();
    }

    public static final class DownloadItem {
        public final long downloadId;
        public final String sourceId;
        public final String mediaId;
        public final String title;
        public final String subtitle;
        public final String filePath;
        public final String mimeType;
        /** Stream address for queued or retryable tasks; empty for older download records. */
        public final String url;
        /** When the task entered the app queue; 0 for older download records. */
        public final long queuedAt;

        public DownloadItem(long downloadId, String sourceId, String mediaId, String title,
                            String subtitle, String filePath, String mimeType) {
            this(downloadId, sourceId, mediaId, title, subtitle, filePath, mimeType, "", 0L);
        }

        public DownloadItem(long downloadId, String sourceId, String mediaId, String title,
                            String subtitle, String filePath, String mimeType,
                            String url, long queuedAt) {
            this.downloadId = downloadId;
            this.sourceId = sourceId;
            this.mediaId = mediaId;
            this.title = title;
            this.subtitle = subtitle;
            this.filePath = filePath;
            this.mimeType = mimeType;
            this.url = url == null ? "" : url;
            this.queuedAt = queuedAt;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject json = new JSONObject()
                    .put("downloadId", downloadId)
                    .put("sourceId", sourceId)
                    .put("mediaId", mediaId)
                    .put("title", title)
                    .put("subtitle", subtitle)
                    .put("filePath", filePath)
                    .put("mimeType", mimeType);
            if (!url.isEmpty()) {
                json.put("url", url);
            }
            if (queuedAt > 0L) {
                json.put("queuedAt", queuedAt);
            }
            return json;
        }

        public static DownloadItem fromJson(JSONObject json) throws JSONException {
            return new DownloadItem(json.getLong("downloadId"), json.getString("sourceId"),
                    json.getString("mediaId"), json.getString("title"),
                    json.getString("subtitle"), json.getString("filePath"),
                    json.getString("mimeType"), json.optString("url", ""),
                    json.optLong("queuedAt", 0L));
        }
    }

    public static final class Favourite {
        public final String sourceId;
        public final String sourceName;
        public final String mediaId;
        public final String title;
        public final String subtitle;
        public final String uri;

        public Favourite(String sourceId, String sourceName, String mediaId, String title,
                         String subtitle, String uri) {
            this.sourceId = sourceId;
            this.sourceName = sourceName;
            this.mediaId = mediaId;
            this.title = title;
            this.subtitle = subtitle;
            this.uri = uri;
        }

        public String key() {
            return sourceId + "|" + mediaId;
        }

        public JSONObject toJson() throws JSONException {
            return new JSONObject()
                    .put("sourceId", sourceId)
                    .put("sourceName", sourceName)
                    .put("mediaId", mediaId)
                    .put("title", title)
                    .put("subtitle", subtitle)
                    .put("uri", uri);
        }

        public static Favourite fromJson(JSONObject json) throws JSONException {
            return new Favourite(json.getString("sourceId"), json.getString("sourceName"),
                    json.getString("mediaId"), json.getString("title"),
                    json.getString("subtitle"), json.getString("uri"));
        }
    }
}
