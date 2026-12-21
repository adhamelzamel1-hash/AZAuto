package org.adham.drivdeck;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure format rules for backup files: the envelope, the section layout, validation and the
 * merge/replace calculations. Nothing here touches storage, so a backup is fully checked before
 * anything on the phone can change.
 */
public final class BackupFormat {
    public static final String SCHEMA = "azauto.backup";
    public static final int VERSION = 1;
    public static final int MAX_BYTES = 4 * 1024 * 1024;

    public static final String GENERAL = "general";
    public static final String APPEARANCE = "appearance";
    public static final String PROFILES = "profiles";
    public static final String WEATHER = "weather";
    public static final String NEWS = "news";
    public static final String HOME = "home";
    public static final String LIBRARY = "library";
    public static final String FAV_GROUPS = "favgroups";
    public static final String COLLECTIONS = "collections";
    public static final String FAVOURITES = "favourites";
    public static final String HISTORY = "history";
    public static final String PROVIDERS = "providers";

    /** Order shown in the preview and restore list; providers only exist in encrypted backups. */
    public static final List<String> SECTIONS = Collections.unmodifiableList(Arrays.asList(
            GENERAL, APPEARANCE, PROFILES, WEATHER, NEWS, HOME, LIBRARY, FAV_GROUPS,
            COLLECTIONS, FAVOURITES, HISTORY, PROVIDERS));

    private static final List<String> OBJECT_SECTIONS = Arrays.asList(
            GENERAL, APPEARANCE, WEATHER, NEWS, HOME, LIBRARY);

    /**
     * Shared-preferences files a general section may read or write. Secret stores, playback
     * preferences (covered by the settings snapshot), caches and histories with links are kept
     * out on purpose.
     */
    public static final List<String> GENERAL_PREFS = Collections.unmodifiableList(Arrays.asList(
            "azauto_language", "azauto_autostart", "app_theme", "car_display_v1", "car_speed_v1",
            "car_youtube_prefs", "car_clock", "history_prefs_v1", "azauto_storage_v1",
            "azauto_news_weather", "azauto_provider_prefs_v1"));

    /** Per-provider organisation keys carried by the library section (never EPG or credentials). */
    public static final List<String> SOURCE_KEYS = Collections.unmodifiableList(Arrays.asList(
            "hidden", "hiddenCategories", "pinned", "order", "categoryOrder", "renames",
            "categoryRenames", "channelQuality", "preferredQuality", "groupDuplicates"));

    private static final List<String> SOURCE_LIST_KEYS = Arrays.asList(
            "hidden", "hiddenCategories", "pinned", "order", "categoryOrder");
    private static final List<String> SOURCE_MAP_KEYS = Arrays.asList(
            "renames", "categoryRenames", "channelQuality");

    public static final int ERR_NOT_BACKUP = 1;
    public static final int ERR_NEWER_VERSION = 2;
    public static final int ERR_PASSPHRASE_REQUIRED = 3;
    public static final int ERR_WRONG_PASSPHRASE = 4;
    public static final int ERR_CORRUPT = 5;

    private static final Set<String> HISTORY_KINDS = new HashSet<>(Arrays.asList(
            "IPTV", "LOCAL", "YOUTUBE"));

    public static final class InvalidBackupException extends Exception {
        public final int reason;

        InvalidBackupException(int reason, String message) {
            super(message);
            this.reason = reason;
        }
    }

    /** What a file says about itself before any passphrase is tried. */
    public static final class Header {
        public final boolean encrypted;
        public final int version;
        public final long createdAt;
        public final String app;

        Header(boolean encrypted, int version, long createdAt, String app) {
            this.encrypted = encrypted;
            this.version = version;
            this.createdAt = createdAt;
            this.app = app == null ? "" : app;
        }
    }

    private BackupFormat() {
    }

    // ── envelope and validation ──────────────────────────────────────────────────────────────

    public static String buildPlain(JSONObject sections, long createdAt, String app)
            throws Exception {
        return envelope(false, sections, createdAt, app, null);
    }

    public static String buildEncrypted(JSONObject sections, long createdAt, String app,
                                        String passphrase) throws Exception {
        return envelope(true, sections, createdAt, app, passphrase);
    }

    private static String envelope(boolean encrypted, JSONObject sections, long createdAt,
                                   String app, String passphrase) throws Exception {
        JSONObject root = new JSONObject();
        root.put("schema", SCHEMA);
        root.put("version", VERSION);
        root.put("createdAt", createdAt);
        root.put("app", app == null ? "" : app);
        root.put("encrypted", encrypted);
        if (encrypted) {
            JSONObject inner = new JSONObject().put("sections", sections);
            root.put("cipher", "AES-256-GCM");
            root.put("kdf", "PBKDF2WithHmacSHA256");
            root.put("iterations", BackupCrypto.ITERATIONS);
            root.put("data", BackupCrypto.encrypt(inner.toString(), passphrase));
        } else {
            root.put("sections", sections);
        }
        return root.toString(2);
    }

    public static Header inspect(String text) throws InvalidBackupException {
        JSONObject root = parseRoot(text);
        return new Header(root.optBoolean("encrypted", false), root.optInt("version", 0),
                root.optLong("createdAt", 0), root.optString("app", ""));
    }

    private static JSONObject parseRoot(String text) throws InvalidBackupException {
        if (text == null || text.trim().isEmpty()) {
            throw new InvalidBackupException(ERR_NOT_BACKUP, "empty");
        }
        JSONObject root;
        try {
            root = new JSONObject(text.trim());
        } catch (JSONException notJson) {
            throw new InvalidBackupException(ERR_NOT_BACKUP, "not json");
        }
        if (!SCHEMA.equals(root.optString("schema", ""))) {
            throw new InvalidBackupException(ERR_NOT_BACKUP, "schema");
        }
        int version = root.optInt("version", 0);
        if (version < 1) {
            throw new InvalidBackupException(ERR_NOT_BACKUP, "version");
        }
        if (version > VERSION) {
            throw new InvalidBackupException(ERR_NEWER_VERSION, "newer");
        }
        if (!root.optBoolean("encrypted", false) && root.optJSONObject("sections") == null) {
            throw new InvalidBackupException(ERR_CORRUPT, "sections");
        }
        return root;
    }

    /**
     * Validated sections of a backup. The passphrase is only needed for encrypted files; a file
     * that fails any check throws before the caller can touch stored data.
     */
    public static JSONObject sections(String text, String passphrase) throws InvalidBackupException {
        JSONObject root = parseRoot(text);
        boolean encrypted = root.optBoolean("encrypted", false);
        JSONObject sections;
        if (!encrypted) {
            sections = root.optJSONObject("sections");
        } else {
            if (passphrase == null || passphrase.isEmpty()) {
                throw new InvalidBackupException(ERR_PASSPHRASE_REQUIRED, "passphrase");
            }
            String plain;
            try {
                plain = BackupCrypto.decrypt(root.optString("data", ""), passphrase);
            } catch (BackupCrypto.DecryptException failed) {
                throw new InvalidBackupException(ERR_WRONG_PASSPHRASE, "decrypt");
            }
            try {
                JSONObject inner = new JSONObject(plain);
                sections = inner.optJSONObject("sections");
            } catch (JSONException bad) {
                sections = null;
            }
        }
        if (sections == null) {
            throw new InvalidBackupException(ERR_CORRUPT, "sections missing");
        }
        validateSections(sections, encrypted);
        return sections;
    }

    private static void validateSections(JSONObject sections, boolean encrypted)
            throws InvalidBackupException {
        Iterator<String> keys = sections.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            if (!SECTIONS.contains(id)) {
                continue;
            }
            if (PROVIDERS.equals(id) && !encrypted) {
                throw new InvalidBackupException(ERR_CORRUPT, "providers in plain backup");
            }
            Object value = sections.opt(id);
            boolean expectObject = OBJECT_SECTIONS.contains(id);
            if (value == null || (expectObject ? !(value instanceof JSONObject)
                    : !(value instanceof JSONArray))) {
                throw new InvalidBackupException(ERR_CORRUPT, id);
            }
        }
        // An encrypted file can only have come from the cipher, but its plain contents are still
        // bounded here so a crafted payload cannot slip in oversized or wrongly typed data.
        if (sections.has(GENERAL)) {
            sanitizeGeneral(sections.optJSONObject(GENERAL));
        }
    }

    /** Reads a whole backup file without letting an oversized file exhaust memory. */
    public static String readText(InputStream in, int maxBytes) {
        if (in == null) {
            return null;
        }
        try (InputStream source = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = source.read(buffer)) >= 0) {
                if (out.size() + read > maxBytes) {
                    return null;
                }
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception failed) {
            return null;
        }
    }

    // ── general settings (typed preference values) ───────────────────────────────────────────

    public static JSONObject typedValue(Object value) {
        try {
            if (value instanceof Boolean) {
                return new JSONObject().put("t", "b").put("v", value);
            }
            if (value instanceof Integer) {
                return new JSONObject().put("t", "i").put("v", value);
            }
            if (value instanceof Long) {
                return new JSONObject().put("t", "l").put("v", value);
            }
            if (value instanceof Float) {
                return new JSONObject().put("t", "f").put("v", ((Float) value).doubleValue());
            }
            if (value instanceof String) {
                if (((String) value).length() > 8000) {
                    return null;
                }
                return new JSONObject().put("t", "s").put("v", value);
            }
        } catch (JSONException ignored) {
        }
        return null;
    }

    public static Object typedValue(JSONObject typed) {
        if (typed == null) {
            return null;
        }
        String t = typed.optString("t", "");
        try {
            switch (t) {
                case "b":
                    return typed.getBoolean("v");
                case "i":
                    return typed.getInt("v");
                case "l":
                    return typed.getLong("v");
                case "f":
                    return (float) typed.getDouble("v");
                case "s":
                    Object value = typed.opt("v");
                    return value instanceof String ? (String) value : null;
                default:
                    return null;
            }
        } catch (Exception bad) {
            return null;
        }
    }

    /** Keeps only whitelisted preference files with well-formed typed values. */
    public static JSONObject sanitizeGeneral(JSONObject raw) {
        JSONObject clean = new JSONObject();
        if (raw == null) {
            return clean;
        }
        Iterator<String> files = raw.keys();
        while (files.hasNext()) {
            String file = files.next();
            if (!GENERAL_PREFS.contains(file)) {
                continue;
            }
            JSONObject values = raw.optJSONObject(file);
            if (values == null) {
                continue;
            }
            JSONObject kept = new JSONObject();
            Iterator<String> keys = values.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (key == null || key.isEmpty() || key.length() > 200) {
                    continue;
                }
                Object decoded = typedValue(values.optJSONObject(key));
                JSONObject typed = decoded == null ? null : typedValue(decoded);
                if (typed == null) {
                    continue;
                }
                try {
                    kept.put(key, typed);
                } catch (JSONException ignored) {
                }
            }
            try {
                clean.put(file, kept);
            } catch (JSONException ignored) {
            }
        }
        return clean;
    }

    // ── favourites (stream links only ever present in encrypted backups) ─────────────────────

    private static String clip(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static JSONObject cleanFavourite(JSONObject raw, boolean allowUri) {
        if (raw == null) {
            return null;
        }
        String sourceId = clip(raw.optString("sourceId", "").trim(), 200);
        String mediaId = clip(raw.optString("mediaId", "").trim(), 300);
        if (sourceId.isEmpty() || mediaId.isEmpty()) {
            return null;
        }
        try {
            JSONObject row = new JSONObject()
                    .put("sourceId", sourceId)
                    .put("sourceName", clip(raw.optString("sourceName", ""), 200))
                    .put("mediaId", mediaId)
                    .put("title", clip(raw.optString("title", ""), 300))
                    .put("subtitle", clip(raw.optString("subtitle", ""), 300));
            if (allowUri) {
                String uri = clip(raw.optString("uri", "").trim(), 4000);
                if (!uri.isEmpty()) {
                    row.put("uri", uri);
                }
            }
            return row;
        } catch (JSONException ignored) {
            return null;
        }
    }

    public static JSONArray cleanFavouriteRows(JSONArray raw, boolean allowUri) {
        JSONArray out = new JSONArray();
        if (raw == null) {
            return out;
        }
        for (int i = 0; i < raw.length() && i < 5000; i++) {
            JSONObject row = cleanFavourite(raw.optJSONObject(i), allowUri);
            if (row != null) {
                out.put(row);
            }
        }
        return out;
    }

    public static String favKey(JSONObject row) {
        return row.optString("sourceId", "") + "|" + row.optString("mediaId", "");
    }

    /**
     * Adds every playable backup favourite that is not already here. A plain backup carries no
     * stream link, so it can only confirm favourites already on the phone; entries that cannot
     * be played are skipped rather than added broken.
     */
    public static JSONArray mergeFavourites(JSONArray current, JSONArray incoming, boolean carryUris) {
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        JSONArray base = cleanFavouriteRows(current, true);
        for (int i = 0; i < base.length(); i++) {
            JSONObject row = base.optJSONObject(i);
            if (row == null) {
                continue;
            }
            out.put(row);
            seen.add(favKey(row));
        }
        JSONArray add = cleanFavouriteRows(incoming, carryUris);
        for (int i = 0; i < add.length(); i++) {
            JSONObject row = add.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String key = favKey(row);
            if (seen.contains(key) || row.optString("uri", "").isEmpty()) {
                continue;
            }
            out.put(row);
            seen.add(key);
        }
        return out;
    }

    /** Encrypted rows replace outright; plain rows keep only favourites that already play here. */
    public static JSONArray replaceFavourites(JSONArray current, JSONArray incoming,
                                              boolean carryUris) {
        JSONArray out = new JSONArray();
        JSONArray rows = cleanFavouriteRows(incoming, carryUris);
        Set<String> seen = new HashSet<>();
        if (carryUris) {
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null || row.optString("uri", "").isEmpty()) {
                    continue;
                }
                if (seen.add(favKey(row))) {
                    out.put(row);
                }
            }
            return out;
        }
        Map<String, JSONObject> existing = new LinkedHashMap<>();
        JSONArray base = cleanFavouriteRows(current, true);
        for (int i = 0; i < base.length(); i++) {
            JSONObject row = base.optJSONObject(i);
            if (row != null) {
                existing.put(favKey(row), row);
            }
        }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String key = favKey(row);
            JSONObject kept = existing.get(key);
            if (kept != null && seen.add(key)) {
                out.put(kept);
            }
        }
        return out;
    }

    // ── history rows ─────────────────────────────────────────────────────────────────────────

    private static JSONObject cleanHistory(JSONObject raw, boolean allowIptvUris) {
        if (raw == null) {
            return null;
        }
        String id = clip(raw.optString("id", "").trim(), 300);
        String kind = raw.optString("kind", "").trim().toUpperCase(Locale.US);
        if (id.isEmpty() || !HISTORY_KINDS.contains(kind)) {
            return null;
        }
        double fraction = raw.optDouble("fraction", 0);
        if (Double.isNaN(fraction)) {
            fraction = 0;
        }
        fraction = Math.max(0, Math.min(1, fraction));
        long updatedAt = Math.max(0, raw.optLong("updatedAt", 0));
        try {
            JSONObject row = new JSONObject()
                    .put("id", id)
                    .put("title", clip(raw.optString("title", ""), 300))
                    .put("subtitle", clip(raw.optString("subtitle", ""), 300))
                    .put("uri", "")
                    .put("kind", kind)
                    .put("fraction", fraction)
                    .put("updatedAt", updatedAt)
                    .put("watched", raw.optBoolean("watched", false));
            // An Xtream stream address carries the provider login, so a plain backup never has it.
            if (allowIptvUris || !"IPTV".equals(kind)) {
                String uri = clip(raw.optString("uri", "").trim(), 4000);
                row.put("uri", uri);
            }
            return row;
        } catch (JSONException ignored) {
            return null;
        }
    }

    public static JSONArray cleanHistoryRows(JSONArray raw, boolean allowIptvUris) {
        JSONArray out = new JSONArray();
        if (raw == null) {
            return out;
        }
        for (int i = 0; i < raw.length() && i < 5000; i++) {
            JSONObject row = cleanHistory(raw.optJSONObject(i), allowIptvUris);
            if (row != null) {
                out.put(row);
            }
        }
        return out;
    }

    private static int historyIndex(JSONArray rows, String id) {
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row != null && id.equals(row.optString("id", ""))) {
                return i;
            }
        }
        return -1;
    }

    private static JSONObject copyWithoutUri(JSONObject source) throws JSONException {
        return new JSONObject()
                .put("id", source.optString("id", ""))
                .put("title", source.optString("title", ""))
                .put("subtitle", source.optString("subtitle", ""))
                .put("uri", source.optString("uri", ""))
                .put("kind", source.optString("kind", ""))
                .put("fraction", source.optDouble("fraction", 0))
                .put("updatedAt", source.optLong("updatedAt", 0))
                .put("watched", source.optBoolean("watched", false));
    }

    /**
     * Keeps every row already here and folds in the backup's rows. A row matches by id: the newer
     * record wins, and the phone's stream link is kept when the backup row has none. Rows that
     * need a stream link and cannot get one are skipped.
     */
    public static JSONArray mergeHistory(JSONArray current, JSONArray incoming, boolean carryIptvUris) {
        JSONArray out = new JSONArray();
        JSONArray base = cleanHistoryRows(current, true);
        for (int i = 0; i < base.length(); i++) {
            JSONObject row = base.optJSONObject(i);
            if (row != null) {
                out.put(row);
            }
        }
        JSONArray add = cleanHistoryRows(incoming, carryIptvUris);
        for (int i = 0; i < add.length(); i++) {
            JSONObject row = add.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String id = row.optString("id", "");
            int index = historyIndex(out, id);
            try {
                if (index >= 0) {
                    JSONObject kept = out.optJSONObject(index);
                    if (kept != null && row.optLong("updatedAt", 0) > kept.optLong("updatedAt", 0)) {
                        JSONObject merged = copyWithoutUri(row);
                        if (merged.optString("uri", "").isEmpty()) {
                            merged.put("uri", kept.optString("uri", ""));
                        }
                        out.put(index, merged);
                    }
                } else if (!row.optString("uri", "").isEmpty()) {
                    out.put(row);
                }
            } catch (JSONException ignored) {
            }
        }
        return out;
    }

    /** Encrypted rows replace outright; plain rows resolve their stream link from the phone. */
    public static JSONArray replaceHistory(JSONArray current, JSONArray incoming,
                                           boolean carryIptvUris) {
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        Map<String, String> currentUris = new LinkedHashMap<>();
        JSONArray base = cleanHistoryRows(current, true);
        for (int i = 0; i < base.length(); i++) {
            JSONObject row = base.optJSONObject(i);
            if (row != null) {
                currentUris.put(row.optString("id", ""), row.optString("uri", ""));
            }
        }
        JSONArray rows = cleanHistoryRows(incoming, carryIptvUris);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String id = row.optString("id", "");
            try {
                String uri = row.optString("uri", "");
                if (uri.isEmpty()) {
                    uri = currentUris.getOrDefault(id, "");
                }
                if (uri.isEmpty() || !seen.add(id)) {
                    continue;
                }
                JSONObject copy = copyWithoutUri(row);
                copy.put("uri", uri);
                out.put(copy);
            } catch (JSONException ignored) {
            }
        }
        return out;
    }

    // ── providers (encrypted section only) ───────────────────────────────────────────────────

    public static JSONArray cleanProviderRows(JSONArray raw) {
        JSONArray out = new JSONArray();
        if (raw == null) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < raw.length() && out.length() < 50; i++) {
            JSONObject row = raw.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String id = clip(row.optString("id", "").trim(), 100);
            String name = clip(row.optString("name", "").trim(), 200);
            String type = row.optString("type", "").trim().toUpperCase(Locale.US);
            String url = clip(row.optString("url", "").trim(), 2000);
            if (id.isEmpty() || name.isEmpty() || url.isEmpty()
                    || !("M3U".equals(type) || "XTREAM".equals(type)) || !seen.add(id)) {
                continue;
            }
            try {
                out.put(new JSONObject()
                        .put("id", id)
                        .put("name", name)
                        .put("type", type)
                        .put("url", url)
                        .put("username", clip(row.optString("username", ""), 500))
                        .put("password", clip(row.optString("password", ""), 500))
                        .put("allowHttp", row.optBoolean("allowHttp", false)));
            } catch (JSONException ignored) {
            }
        }
        return out;
    }

    public static JSONArray mergeProviders(JSONArray current, JSONArray incoming) {
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        JSONArray base = cleanProviderRows(current);
        for (int i = 0; i < base.length(); i++) {
            JSONObject row = base.optJSONObject(i);
            if (row != null && seen.add(row.optString("id", ""))) {
                out.put(row);
            }
        }
        JSONArray add = cleanProviderRows(incoming);
        for (int i = 0; i < add.length(); i++) {
            JSONObject row = add.optJSONObject(i);
            if (row != null && seen.add(row.optString("id", ""))) {
                out.put(row);
            }
        }
        return out;
    }

    // ── profiles, favourite groups, collections ──────────────────────────────────────────────

    public static List<PersonalizationProfiles.Profile> mergeProfiles(
            List<PersonalizationProfiles.Profile> current, JSONArray incomingRaw) {
        List<PersonalizationProfiles.Profile> out = new ArrayList<>();
        if (current != null) {
            out.addAll(current);
        }
        List<PersonalizationProfiles.Profile> add = PersonalizationProfiles.importProfiles(incomingRaw);
        for (PersonalizationProfiles.Profile profile : add) {
            if (out.size() >= PersonalizationProfiles.MAX_PROFILES) {
                break;
            }
            boolean exists = false;
            for (PersonalizationProfiles.Profile kept : out) {
                if (kept.name.equalsIgnoreCase(profile.name)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                out.add(profile);
            }
        }
        return out;
    }

    public static List<FavouriteGroups.Group> mergeFavouriteGroups(
            List<FavouriteGroups.Group> current, JSONArray incomingRaw) {
        List<FavouriteGroups.Group> out = new ArrayList<>();
        if (current != null) {
            out.addAll(current);
        }
        List<FavouriteGroups.Group> add = FavouriteGroups.decode(
                incomingRaw == null ? "[]" : incomingRaw.toString());
        for (FavouriteGroups.Group group : add) {
            if (FavouriteGroups.indexOf(out, group.id) >= 0 || nameTaken(out, group.name)) {
                continue;
            }
            out.add(group);
        }
        return out;
    }

    public static List<MediaCollections.Group> decodeCollections(JSONArray raw) {
        return MediaCollections.decode(raw == null ? "[]" : raw.toString());
    }

    public static List<MediaCollections.Group> mergeCollections(
            List<MediaCollections.Group> current, JSONArray incomingRaw) {
        List<MediaCollections.Group> out = new ArrayList<>();
        if (current != null) {
            out.addAll(current);
        }
        List<MediaCollections.Group> add = decodeCollections(incomingRaw);
        for (MediaCollections.Group group : add) {
            if (out.size() >= MediaCollections.MAX_GROUPS) {
                break;
            }
            if (MediaCollections.indexOf(out, group.id) >= 0 || collectionsNameTaken(out, group.name)) {
                continue;
            }
            out.add(group);
        }
        return out;
    }

    private static boolean nameTaken(List<FavouriteGroups.Group> groups, String name) {
        for (FavouriteGroups.Group group : groups) {
            if (group.name.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean collectionsNameTaken(List<MediaCollections.Group> groups, String name) {
        for (MediaCollections.Group group : groups) {
            if (group.name.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    // ── channel organisation (library section) ───────────────────────────────────────────────

    /** Keeps only the organisation keys, bounded in size, for each named provider. */
    public static JSONObject cleanSources(JSONObject raw) {
        JSONObject out = new JSONObject();
        if (raw == null) {
            return out;
        }
        Iterator<String> ids = raw.keys();
        while (ids.hasNext()) {
            String id = ids.next();
            if (id == null || id.isEmpty() || id.length() > 200) {
                continue;
            }
            JSONObject data = raw.optJSONObject(id);
            if (data == null) {
                continue;
            }
            JSONObject kept = new JSONObject();
            Iterator<String> keys = data.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!SOURCE_KEYS.contains(key)) {
                    continue;
                }
                Object value = data.opt(key);
                try {
                    if (SOURCE_LIST_KEYS.contains(key)) {
                        List<String> list = cleanStrings(asArray(value));
                        if (!list.isEmpty()) {
                            kept.put(key, new JSONArray(list));
                        }
                    } else if (SOURCE_MAP_KEYS.contains(key)) {
                        JSONObject map = cleanMap(asObject(value));
                        if (map.length() > 0) {
                            kept.put(key, map);
                        }
                    } else if ("preferredQuality".equals(key) && value instanceof String) {
                        String text = clip(((String) value).trim(), 100);
                        if (!text.isEmpty()) {
                            kept.put(key, text);
                        }
                    } else if ("groupDuplicates".equals(key) && value instanceof Boolean) {
                        kept.put(key, value);
                    }
                } catch (JSONException ignored) {
                }
            }
            if (kept.length() > 0) {
                try {
                    out.put(id, kept);
                } catch (JSONException ignored) {
                }
            }
        }
        return out;
    }

    /** Union-style merge: what is on the phone stays first, what the backup adds is appended. */
    public static JSONObject mergeSources(JSONObject current, JSONObject incoming) {
        JSONObject out = cleanSources(current);
        JSONObject add = cleanSources(incoming);
        Iterator<String> ids = add.keys();
        while (ids.hasNext()) {
            String id = ids.next();
            JSONObject extra = add.optJSONObject(id);
            JSONObject kept = out.optJSONObject(id);
            if (extra == null) {
                continue;
            }
            try {
                if (kept == null) {
                    out.put(id, extra);
                } else {
                    out.put(id, mergeSourceEntry(kept, extra));
                }
            } catch (JSONException ignored) {
            }
        }
        return out;
    }

    private static JSONObject mergeSourceEntry(JSONObject kept, JSONObject extra)
            throws JSONException {
        JSONObject merged = new JSONObject();
        for (String key : SOURCE_KEYS) {
            if (!extra.has(key) && !kept.has(key)) {
                continue;
            }
            if (SOURCE_LIST_KEYS.contains(key)) {
                LinkedHashSet<String> union = new LinkedHashSet<>();
                collectStrings(kept.optJSONArray(key), union);
                collectStrings(extra.optJSONArray(key), union);
                if (!union.isEmpty()) {
                    merged.put(key, new JSONArray(union));
                }
            } else if (SOURCE_MAP_KEYS.contains(key)) {
                JSONObject map = new JSONObject();
                JSONObject first = kept.optJSONObject(key);
                if (first != null) {
                    Iterator<String> names = first.keys();
                    while (names.hasNext()) {
                        String name = names.next();
                        map.put(name, first.optString(name, ""));
                    }
                }
                JSONObject second = extra.optJSONObject(key);
                if (second != null) {
                    Iterator<String> names = second.keys();
                    while (names.hasNext()) {
                        String name = names.next();
                        if (!map.has(name)) {
                            map.put(name, second.optString(name, ""));
                        }
                    }
                }
                if (map.length() > 0) {
                    merged.put(key, map);
                }
            } else if (!kept.has(key) && extra.has(key)) {
                merged.put(key, extra.get(key));
            } else if (kept.has(key)) {
                merged.put(key, kept.get(key));
            }
        }
        return merged;
    }

    private static JSONArray asArray(Object value) {
        return value instanceof JSONArray ? (JSONArray) value : null;
    }

    private static JSONObject asObject(Object value) {
        return value instanceof JSONObject ? (JSONObject) value : null;
    }

    private static List<String> cleanStrings(JSONArray raw) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        collectStrings(raw, out);
        return new ArrayList<>(out);
    }

    private static void collectStrings(JSONArray raw, Set<String> into) {
        if (raw == null) {
            return;
        }
        for (int i = 0; i < raw.length() && into.size() < 5000; i++) {
            Object value = raw.opt(i);
            if (!(value instanceof String)) {
                continue;
            }
            String text = clip(((String) value).trim(), 300);
            if (!text.isEmpty()) {
                into.add(text);
            }
        }
    }

    private static JSONObject cleanMap(JSONObject raw) throws JSONException {
        JSONObject out = new JSONObject();
        if (raw == null) {
            return out;
        }
        Iterator<String> keys = raw.keys();
        int count = 0;
        while (keys.hasNext() && count < 5000) {
            String key = keys.next();
            Object value = raw.opt(key);
            if (key == null || key.isEmpty() || key.length() > 300 || !(value instanceof String)) {
                continue;
            }
            String text = clip(((String) value).trim(), 300);
            if (text.isEmpty()) {
                continue;
            }
            out.put(key, text);
            count++;
        }
        return out;
    }

    // ── preview counts ───────────────────────────────────────────────────────────────────────

    public static int count(String id, Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof JSONArray) {
            return ((JSONArray) value).length();
        }
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            if (GENERAL.equals(id)) {
                int total = 0;
                Iterator<String> files = object.keys();
                while (files.hasNext()) {
                    JSONObject values = object.optJSONObject(files.next());
                    if (values != null) {
                        total += values.length();
                    }
                }
                return total;
            }
            if (LIBRARY.equals(id)) {
                JSONObject sources = object.optJSONObject("sources");
                return sources == null ? 0 : sources.length();
            }
            return object.length();
        }
        return 0;
    }
}
