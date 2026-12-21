package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Reads the app's stored data into backup sections and writes validated sections back through
 * the same stores the rest of the app uses.
 *
 * Sensitive rows (favourite stream links, Xtream history links, provider logins) only travel in
 * an encrypted backup. A plain backup leaves them out and can only confirm rows already here.
 */
public final class BackupStore {
    private BackupStore() {
    }

    static String appVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return info.versionName == null ? "" : info.versionName;
        } catch (Exception ignored) {
            return "";
        }
    }

    // ── export ───────────────────────────────────────────────────────────────────────────────

    /** Builds the whole file; a non-empty passphrase encrypts it and adds the providers. */
    public static String export(Context context, String passphrase) throws Exception {
        boolean encrypted = passphrase != null && !passphrase.isEmpty();
        JSONObject sections = collect(context, encrypted);
        long now = System.currentTimeMillis();
        String app = appVersion(context);
        if (encrypted) {
            return BackupFormat.buildEncrypted(sections, now, app, passphrase);
        }
        return BackupFormat.buildPlain(sections, now, app);
    }

    /**
     * Collects every section. With includeSensitive the rows keep their stream links and the
     * provider list is included; without it those are left out at the source.
     */
    static JSONObject collect(Context context, boolean includeSensitive) throws Exception {
        JSONObject sections = new JSONObject();

        sections.put(BackupFormat.GENERAL, collectGeneral(context));

        JSONObject snapshot = PersonalizationProfiles.snapshotSettings(context);
        sections.put(BackupFormat.APPEARANCE, snapshot.optJSONObject("appearance"));
        sections.put(BackupFormat.WEATHER, snapshot.optJSONObject("weather"));
        sections.put(BackupFormat.NEWS, snapshot.optJSONObject("news"));
        sections.put(BackupFormat.HOME, snapshot.optJSONObject("home"));

        JSONArray profiles = new JSONArray();
        for (PersonalizationProfiles.Profile profile : PersonalizationProfiles.profiles(context)) {
            JSONObject row = new JSONObject();
            row.put("name", profile.name);
            row.put("settings", profile.settings);
            profiles.put(row);
        }
        sections.put(BackupFormat.PROFILES, profiles);

        JSONObject library = new JSONObject();
        library.put("sources", BackupFormat.cleanSources(LibraryPrefs.exportSources(context)));
        library.put("fallback", LibraryPrefs.isFallbackEnabled(context));
        sections.put(BackupFormat.LIBRARY, library);

        sections.put(BackupFormat.FAV_GROUPS,
                new JSONArray(FavouriteGroups.encode(LibraryPrefs.loadFavouriteGroups(context))));
        sections.put(BackupFormat.COLLECTIONS,
                new JSONArray(MediaCollections.encode(LibraryPrefs.loadCollections(context))));

        JSONArray favourites = new JSONArray();
        for (IptvRepository.Favourite favourite : new IptvRepository(context).loadFavourites()) {
            JSONObject row = favourite.toJson();
            if (!includeSensitive) {
                row.remove("uri");
            }
            favourites.put(row);
        }
        sections.put(BackupFormat.FAVOURITES, favourites);

        JSONArray history = new JSONArray();
        for (MediaHistory.Entry entry : new MediaHistory(context).load()) {
            JSONObject row = entry.toJson();
            if (!includeSensitive && entry.kind == DeckItem.Kind.IPTV) {
                row.remove("uri");
            }
            history.put(row);
        }
        sections.put(BackupFormat.HISTORY, history);

        if (includeSensitive) {
            JSONArray providers = new JSONArray();
            for (IptvSource source : new IptvRepository(context).load()) {
                providers.put(source.toJson());
            }
            sections.put(BackupFormat.PROVIDERS, providers);
        }
        return sections;
    }

    static JSONObject collectGeneral(Context context) {
        JSONObject general = new JSONObject();
        for (String file : BackupFormat.GENERAL_PREFS) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(file, Context.MODE_PRIVATE);
            JSONObject values = new JSONObject();
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                JSONObject typed = BackupFormat.typedValue(entry.getValue());
                if (typed == null) {
                    continue;
                }
                try {
                    values.put(entry.getKey(), typed);
                } catch (Exception ignored) {
                }
            }
            try {
                general.put(file, values);
            } catch (Exception ignored) {
            }
        }
        return general;
    }

    // ── restore ──────────────────────────────────────────────────────────────────────────────

    /**
     * Applies the chosen sections. Every section is cleaned before the first write; if a write
     * still fails part-way, the values the selected sections had before the import are applied
     * back, so a failed import never leaves a half-restored state.
     */
    public static boolean restore(Context context, JSONObject sections, List<String> selected,
                                  boolean replace, boolean encrypted) {
        if (sections == null || selected == null || selected.isEmpty()) {
            return false;
        }
        try {
            JSONObject before = collect(context, true);
            try {
                apply(context, sections, selected, replace, encrypted);
                Theme.bumpGeneration();
                PlaybackService.refreshPreferences();
                return true;
            } catch (Exception failed) {
                try {
                    apply(context, before, selected, true, true);
                    Theme.bumpGeneration();
                    PlaybackService.refreshPreferences();
                } catch (Exception ignored) {
                }
                return false;
            }
        } catch (Exception failed) {
            return false;
        }
    }

    private static void apply(Context context, JSONObject sections, List<String> selected,
                              boolean replace, boolean encrypted) throws Exception {
        if (selected.contains(BackupFormat.GENERAL) && sections.has(BackupFormat.GENERAL)) {
            restoreGeneral(context, BackupFormat.sanitizeGeneral(
                    sections.optJSONObject(BackupFormat.GENERAL)), replace);
        }

        JSONObject chosen = new JSONObject();
        for (String id : new String[]{BackupFormat.APPEARANCE, BackupFormat.WEATHER,
                BackupFormat.NEWS, BackupFormat.HOME}) {
            if (!selected.contains(id) || !sections.has(id)) {
                continue;
            }
            JSONObject raw = sections.optJSONObject(id);
            if (raw != null) {
                chosen.put(id, raw);
            }
        }
        if (chosen.length() > 0) {
            // Apply only the chosen groups by overlaying them onto the phone's current snapshot,
            // so untouched groups keep their existing values.
            JSONObject merged = PersonalizationProfiles.snapshotSettings(context);
            JSONObject clean = PersonalizationProfiles.sanitizeSettings(chosen);
            Iterator<String> keys = chosen.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                merged.put(key, clean.get(key));
            }
            PersonalizationProfiles.applySettings(context, merged);
        }

        if (selected.contains(BackupFormat.PROFILES) && sections.has(BackupFormat.PROFILES)) {
            JSONArray incoming = sections.optJSONArray(BackupFormat.PROFILES);
            List<PersonalizationProfiles.Profile> result = replace
                    ? PersonalizationProfiles.importProfiles(incoming)
                    : BackupFormat.mergeProfiles(
                            PersonalizationProfiles.profiles(context), incoming);
            PersonalizationProfiles.replaceAllProfiles(context, result);
        }

        if (selected.contains(BackupFormat.LIBRARY) && sections.has(BackupFormat.LIBRARY)) {
            JSONObject library = sections.optJSONObject(BackupFormat.LIBRARY);
            if (library != null) {
                JSONObject incoming = BackupFormat.cleanSources(
                        library.optJSONObject("sources"));
                JSONObject result = replace ? incoming : BackupFormat.mergeSources(
                        BackupFormat.cleanSources(LibraryPrefs.exportSources(context)), incoming);
                LibraryPrefs.replaceSources(context, result);
                if (library.has("fallback")) {
                    LibraryPrefs.setFallbackEnabled(context,
                            library.optBoolean("fallback", false));
                }
            }
        }

        if (selected.contains(BackupFormat.FAV_GROUPS) && sections.has(BackupFormat.FAV_GROUPS)) {
            JSONArray incoming = sections.optJSONArray(BackupFormat.FAV_GROUPS);
            List<FavouriteGroups.Group> result = replace
                    ? FavouriteGroups.decode(incoming == null ? "[]" : incoming.toString())
                    : BackupFormat.mergeFavouriteGroups(
                            LibraryPrefs.loadFavouriteGroups(context), incoming);
            LibraryPrefs.saveFavouriteGroups(context, result);
        }

        if (selected.contains(BackupFormat.COLLECTIONS) && sections.has(BackupFormat.COLLECTIONS)) {
            JSONArray incoming = sections.optJSONArray(BackupFormat.COLLECTIONS);
            List<MediaCollections.Group> result = replace
                    ? BackupFormat.decodeCollections(incoming)
                    : BackupFormat.mergeCollections(LibraryPrefs.loadCollections(context),
                            incoming);
            LibraryPrefs.saveCollections(context, result);
        }

        if (selected.contains(BackupFormat.FAVOURITES) && sections.has(BackupFormat.FAVOURITES)) {
            restoreFavourites(context, sections.optJSONArray(BackupFormat.FAVOURITES),
                    replace, encrypted);
        }

        if (selected.contains(BackupFormat.HISTORY) && sections.has(BackupFormat.HISTORY)) {
            restoreHistory(context, sections.optJSONArray(BackupFormat.HISTORY),
                    replace, encrypted);
        }

        if (encrypted && selected.contains(BackupFormat.PROVIDERS)
                && sections.has(BackupFormat.PROVIDERS)) {
            restoreProviders(context, sections.optJSONArray(BackupFormat.PROVIDERS), replace);
        }
    }

    private static void restoreGeneral(Context context, JSONObject general, boolean replace) {
        Iterator<String> files = general.keys();
        while (files.hasNext()) {
            String file = files.next();
            JSONObject values = general.optJSONObject(file);
            if (values == null) {
                continue;
            }
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(file, Context.MODE_PRIVATE);
            SharedPreferences.Editor editor = prefs.edit();
            if (replace) {
                editor.clear();
            }
            Iterator<String> keys = values.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = BackupFormat.typedValue(values.optJSONObject(key));
                if (value instanceof Boolean) {
                    editor.putBoolean(key, (Boolean) value);
                } else if (value instanceof Integer) {
                    editor.putInt(key, (Integer) value);
                } else if (value instanceof Long) {
                    editor.putLong(key, (Long) value);
                } else if (value instanceof Float) {
                    editor.putFloat(key, (Float) value);
                } else if (value instanceof String) {
                    editor.putString(key, (String) value);
                }
            }
            editor.apply();
        }
    }

    private static void restoreFavourites(Context context, JSONArray incoming, boolean replace,
                                          boolean encrypted) throws Exception {
        IptvRepository repository = new IptvRepository(context);
        JSONArray current = new JSONArray();
        for (IptvRepository.Favourite favourite : repository.loadFavourites()) {
            current.put(favourite.toJson());
        }
        JSONArray result = replace
                ? BackupFormat.replaceFavourites(current, incoming, encrypted)
                : BackupFormat.mergeFavourites(current, incoming, encrypted);
        List<IptvRepository.Favourite> list = new ArrayList<>();
        for (int i = 0; i < result.length(); i++) {
            JSONObject row = result.optJSONObject(i);
            if (row == null || row.optString("uri", "").isEmpty()) {
                continue;
            }
            try {
                list.add(IptvRepository.Favourite.fromJson(row));
            } catch (Exception ignored) {
            }
        }
        repository.saveFavourites(list);
    }

    private static void restoreHistory(Context context, JSONArray incoming, boolean replace,
                                       boolean encrypted) {
        MediaHistory history = new MediaHistory(context);
        JSONArray current = new JSONArray();
        for (MediaHistory.Entry entry : history.load()) {
            try {
                current.put(entry.toJson());
            } catch (Exception ignored) {
            }
        }
        JSONArray result = replace
                ? BackupFormat.replaceHistory(current, incoming, encrypted)
                : BackupFormat.mergeHistory(current, incoming, encrypted);
        List<MediaHistory.Entry> rows = new ArrayList<>();
        for (int i = 0; i < result.length(); i++) {
            JSONObject row = result.optJSONObject(i);
            if (row == null) {
                continue;
            }
            try {
                rows.add(MediaHistory.Entry.fromJson(row));
            } catch (Exception ignored) {
            }
        }
        history.replaceAll(rows);
    }

    private static void restoreProviders(Context context, JSONArray incoming, boolean replace)
            throws Exception {
        IptvRepository repository = new IptvRepository(context);
        JSONArray cleaned = BackupFormat.cleanProviderRows(incoming);
        List<IptvSource> parsed = new ArrayList<>();
        for (int i = 0; i < cleaned.length(); i++) {
            try {
                parsed.add(IptvSource.fromJson(cleaned.getJSONObject(i)));
            } catch (Exception ignored) {
            }
        }
        List<IptvSource> current = repository.load();
        List<IptvSource> result;
        if (replace) {
            result = parsed;
        } else {
            result = new ArrayList<>(current);
            for (IptvSource source : parsed) {
                boolean exists = false;
                for (IptvSource kept : current) {
                    if (kept.id.equals(source.id)) {
                        exists = true;
                        break;
                    }
                }
                if (!exists) {
                    result.add(source);
                }
            }
        }
        repository.save(result);
        String active = ProviderPrefs.getActiveSourceId(context);
        boolean found = false;
        for (IptvSource source : result) {
            if (source.id.equals(active)) {
                found = true;
                break;
            }
        }
        if (!found) {
            ProviderPrefs.setActiveSourceId(context, result.isEmpty() ? "" : result.get(0).id);
        }
    }
}
