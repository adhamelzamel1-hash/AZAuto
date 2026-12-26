package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Optional local personalization profiles: one named bundle of the choices a driver switches
 * between (look, weather card, news, playback, visible categories, preferred provider, home
 * layout, local media folder). The built-in Default profile always exists and restores the
 * shipped choices. Profiles store ids and choices only, never provider credentials, and never
 * leave the phone unless the user exports one to a file of their own.
 */
public final class PersonalizationProfiles {
    public static final String PREFS = "azauto_profiles_v1";
    private static final String KEY_PROFILES = "profiles";
    public static final String EXPORT_SCHEMA = "azauto.profile";
    public static final int EXPORT_VERSION = 1;
    public static final int MAX_PROFILES = 12;
    private static final int MAX_IMPORT_CHARS = 512 * 1024;
    private static final int MAX_LIST = 1000;
    private static final int MAX_SOURCES = 50;
    private static final int MAX_ID_CHARS = 200;
    private static final int MAX_URI_CHARS = 2000;
    /** The stored and exported name of the built-in profile. */
    public static final String BUILT_IN_NAME = "Default";

    /** Result of saving or renaming a profile. */
    public static final int OK = 0;
    public static final int BAD_NAME = 1;
    public static final int EXISTS = 2;
    public static final int FULL = 3;

    private static final String[] CARD_KEYS = {
            CarHomeCards.HERO, CarHomeCards.CONTINUE, CarHomeCards.RECENT,
            CarHomeCards.NEWS, CarHomeCards.WEATHER};

    private PersonalizationProfiles() {
    }

    // ── the shipped profile ────────────────────────────────────────────────────────────────────

    /** The built-in Default profile: every covered group at the value the app shipped with. */
    public static JSONObject defaultSettings() {
        JSONObject root = new JSONObject();
        try {
            root.put("appearance", AppearancePrefs.sanitizeSettings(new JSONObject()));

            JSONObject weather = new JSONObject();
            weather.put("fahrenheit", false);
            weather.put("backgroundMode", WeatherSettings.BACKGROUND_DEFAULT);
            weather.put("speedPercent", 100);
            weather.put("densityPercent", 100);
            weather.put("brightnessPercent", 100);
            weather.put("overlayPercent", 100);
            weather.put("scene", WeatherSettings.SCENE_AUTO);
            root.put("weather", weather);

            JSONObject news = new JSONObject();
            news.put("categories", new JSONArray());
            news.put("feeds", "");
            news.put("languageMode", NewsSettings.LANGUAGE_APP);
            news.put("blocked", new JSONArray());
            news.put("priority", new JSONArray());
            news.put("feedOrder", new JSONArray());
            JSONObject ticker = new JSONObject();
            ticker.put("enabled", true);
            ticker.put("speedPercent", 100);
            ticker.put("textPercent", 100);
            ticker.put("color", NewsSettings.COLOR_THEME);
            ticker.put("backgroundPercent", 100);
            ticker.put("spacingDp", 0);
            ticker.put("separator", NewsSettings.SEPARATOR_BULLET);
            ticker.put("showSource", false);
            ticker.put("showTime", false);
            ticker.put("mode", NewsSettings.TICKER_SCROLL);
            ticker.put("bareText", false);
            news.put("ticker", ticker);
            root.put("news", news);

            root.put("playback", defaultPlayback());

            JSONObject provider = new JSONObject();
            provider.put("activeSourceId", "");
            root.put("provider", provider);

            JSONObject home = new JSONObject();
            JSONObject cards = new JSONObject();
            for (String key : CARD_KEYS) {
                cards.put(key, true);
            }
            home.put("cards", cards);
            JSONObject layout = new JSONObject();
            layout.put("enabled", false);
            layout.put("board", defaultBoardJson());
            home.put("layout", layout);
            root.put("home", home);

            root.put("library", new JSONObject());
            JSONObject media = new JSONObject();
            media.put("folderUri", "");
            media.put("folderName", "");
            root.put("media", media);
        } catch (JSONException ignored) {
        }
        return root;
    }

    private static JSONObject defaultPlayback() throws JSONException {
        JSONObject playback = new JSONObject();
        playback.put("resume", PlaybackPrefs.RESUME_AUTO);
        playback.put("seekSeconds", PlaybackPrefs.DEFAULT_SEEK_SECONDS);
        playback.put("retry", PlaybackPrefs.RETRY_STANDARD);
        playback.put("audioLanguage", "");
        playback.put("textLanguage", "");
        playback.put("speed", 1.0);
        playback.put("rememberFill", false);
        playback.put("fillValue", false);
        playback.put("autoNext", true);
        playback.put("nextCountdown", false);
        return playback;
    }

    private static JSONArray defaultBoardJson() throws JSONException {
        JSONArray board = new JSONArray();
        for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
            board.put(rectJson(CarHomeLayout.defaultRect(i)));
        }
        return board;
    }

    private static JSONArray rectJson(int[] rect) throws JSONException {
        JSONArray out = new JSONArray();
        for (int value : rect) {
            out.put(value);
        }
        return out;
    }

    // ── validation, kept pure so it can be tested without Android ─────────────────────────────

    /** Validates and normalises one profile settings object; missing or bad values take defaults. */
    public static JSONObject sanitizeSettings(JSONObject raw) {
        JSONObject source = raw == null ? new JSONObject() : raw;
        JSONObject out = new JSONObject();
        try {
            JSONObject appearance = source.optJSONObject("appearance");
            out.put("appearance", AppearancePrefs.sanitizeSettings(
                    appearance == null ? new JSONObject() : appearance));
            out.put("weather", sanitizeWeather(source.optJSONObject("weather")));
            out.put("news", sanitizeNews(source.optJSONObject("news")));
            out.put("playback", sanitizePlayback(source.optJSONObject("playback")));
            out.put("provider", sanitizeProvider(source.optJSONObject("provider")));
            out.put("home", sanitizeHome(source.optJSONObject("home")));
            out.put("library", sanitizeHidden(source.optJSONObject("library")));
            out.put("media", sanitizeMedia(source.optJSONObject("media")));
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static JSONObject sanitizeWeather(JSONObject raw) throws JSONException {
        JSONObject source = raw == null ? new JSONObject() : raw;
        JSONObject out = new JSONObject();
        out.put("fahrenheit", source.optBoolean("fahrenheit", false));
        int mode = source.optInt("backgroundMode", WeatherSettings.BACKGROUND_DEFAULT);
        out.put("backgroundMode", mode == WeatherSettings.BACKGROUND_STATIC
                || mode == WeatherSettings.BACKGROUND_ANIMATED
                ? mode : WeatherSettings.BACKGROUND_DEFAULT);
        out.put("speedPercent", clamp(source.optInt("speedPercent", 100),
                WeatherSettings.SPEED_MIN, WeatherSettings.SPEED_MAX, 100));
        out.put("densityPercent", clamp(source.optInt("densityPercent", 100),
                WeatherSettings.DENSITY_MIN, WeatherSettings.DENSITY_MAX, 100));
        out.put("brightnessPercent", clamp(source.optInt("brightnessPercent", 100),
                WeatherSettings.BRIGHT_MIN, WeatherSettings.BRIGHT_MAX, 100));
        out.put("overlayPercent", clamp(source.optInt("overlayPercent", 100),
                WeatherSettings.OVERLAY_MIN, WeatherSettings.OVERLAY_MAX, 100));
        int scene = source.optInt("scene", WeatherSettings.SCENE_AUTO);
        out.put("scene", scene >= -1 && scene < WeatherCodes.Scene.values().length
                ? scene : WeatherSettings.SCENE_AUTO);
        return out;
    }

    private static int clamp(int value, int min, int max, int fallback) {
        return value < min || value > max ? fallback : value;
    }

    private static JSONObject sanitizeNews(JSONObject raw) throws JSONException {
        JSONObject source = raw == null ? new JSONObject() : raw;
        JSONObject out = new JSONObject();

        Set<String> asked = new LinkedHashSet<>(stringList(source.optJSONArray("categories"),
                200, MAX_ID_CHARS));
        JSONArray categories = new JSONArray();
        for (NewsSettings.Category category : NewsSettings.CATEGORIES) {
            if (asked.contains(category.id)) {
                categories.put(category.id);
            }
        }
        out.put("categories", categories);
        out.put("feeds", NewsSettings.encodeFeeds(
                NewsSettings.decodeFeeds(source.optString("feeds", ""))));
        int language = source.optInt("languageMode", NewsSettings.LANGUAGE_APP);
        out.put("languageMode", language < NewsSettings.LANGUAGE_APP
                || language > NewsSettings.LANGUAGE_BOTH ? NewsSettings.LANGUAGE_APP : language);
        out.put("blocked", keywordList(source.optJSONArray("blocked")));
        out.put("priority", keywordList(source.optJSONArray("priority")));
        out.put("feedOrder", new JSONArray(stringList(source.optJSONArray("feedOrder"),
                200, 500)));
        out.put("ticker", sanitizeTicker(source.optJSONObject("ticker")));
        return out;
    }

    private static JSONArray keywordList(JSONArray raw) throws JSONException {
        List<String> joined = new ArrayList<>();
        for (String word : stringList(raw, 200, MAX_ID_CHARS)) {
            joined.add(word);
        }
        JSONArray out = new JSONArray();
        for (String word : NewsSettings.keywords(String.join(",", joined))) {
            out.put(word);
        }
        return out;
    }

    private static JSONObject sanitizeTicker(JSONObject raw) throws JSONException {
        JSONObject source = raw == null ? new JSONObject() : raw;
        JSONObject out = new JSONObject();
        out.put("enabled", source.optBoolean("enabled", true));
        out.put("speedPercent", NewsSettings.clamp(source.optInt("speedPercent", 100),
                NewsSettings.SPEED_MIN, NewsSettings.SPEED_MAX, 100));
        out.put("textPercent", NewsSettings.clamp(source.optInt("textPercent", 100),
                NewsSettings.TEXT_MIN, NewsSettings.TEXT_MAX, 100));
        out.put("color", NewsSettings.clamp(source.optInt("color", NewsSettings.COLOR_THEME),
                NewsSettings.COLOR_THEME, NewsSettings.COLOR_LIGHT, NewsSettings.COLOR_THEME));
        out.put("backgroundPercent", NewsSettings.clamp(
                source.optInt("backgroundPercent", 100),
                NewsSettings.BACKGROUND_MIN, NewsSettings.BACKGROUND_MAX, 100));
        out.put("spacingDp", NewsSettings.clamp(source.optInt("spacingDp", 0),
                NewsSettings.SPACING_MIN, NewsSettings.SPACING_MAX, 0));
        out.put("separator", NewsSettings.clamp(
                source.optInt("separator", NewsSettings.SEPARATOR_BULLET),
                NewsSettings.SEPARATOR_BULLET, NewsSettings.SEPARATOR_NONE,
                NewsSettings.SEPARATOR_BULLET));
        out.put("showSource", source.optBoolean("showSource", false));
        out.put("showTime", source.optBoolean("showTime", false));
        out.put("mode", source.optInt("mode", NewsSettings.TICKER_SCROLL)
                == NewsSettings.TICKER_ROTATE ? NewsSettings.TICKER_ROTATE
                : NewsSettings.TICKER_SCROLL);
        out.put("bareText", source.optBoolean("bareText", false));
        return out;
    }

    private static JSONObject sanitizePlayback(JSONObject raw) throws JSONException {
        JSONObject source = raw == null ? new JSONObject() : raw;
        JSONObject out = new JSONObject();
        out.put("resume", PlaybackPrefs.sanitizeResume(
                source.optString("resume", PlaybackPrefs.RESUME_AUTO)));
        out.put("seekSeconds", PlaybackPrefs.sanitizeSeek(
                source.optInt("seekSeconds", PlaybackPrefs.DEFAULT_SEEK_SECONDS)));
        out.put("retry", PlaybackPrefs.sanitizeRetry(
                source.optString("retry", PlaybackPrefs.RETRY_STANDARD)));
        out.put("audioLanguage", PlaybackPrefs.sanitizeLanguage(
                source.optString("audioLanguage", "")));
        out.put("textLanguage", PlaybackPrefs.sanitizeLanguage(
                source.optString("textLanguage", "")));
        out.put("speed", (double) PlaybackPrefs.sanitizeSpeed(
                (float) source.optDouble("speed", 1.0)));
        out.put("rememberFill", source.optBoolean("rememberFill", false));
        out.put("fillValue", source.optBoolean("fillValue", false));
        out.put("autoNext", source.optBoolean("autoNext", true));
        out.put("nextCountdown", source.optBoolean("nextCountdown", false));
        return out;
    }

    private static JSONObject sanitizeProvider(JSONObject raw) throws JSONException {
        JSONObject source = raw == null ? new JSONObject() : raw;
        JSONObject out = new JSONObject();
        out.put("activeSourceId", cleanText(source.optString("activeSourceId", ""),
                MAX_ID_CHARS));
        return out;
    }

    private static JSONObject sanitizeHome(JSONObject raw) throws JSONException {
        JSONObject source = raw == null ? new JSONObject() : raw;
        JSONObject out = new JSONObject();
        JSONObject rawCards = source.optJSONObject("cards");
        JSONObject cards = new JSONObject();
        for (String key : CARD_KEYS) {
            cards.put(key, rawCards == null || rawCards.optBoolean(key, true));
        }
        out.put("cards", cards);
        JSONObject rawLayout = source.optJSONObject("layout");
        JSONObject layout = new JSONObject();
        JSONObject layoutSource = rawLayout == null ? new JSONObject() : rawLayout;
        layout.put("enabled", layoutSource.optBoolean("enabled", false));
        layout.put("board", sanitizeBoard(layoutSource.optJSONArray("board")));
        out.put("layout", layout);
        return out;
    }

    /**
     * Keeps a saved board only when every block parses and the tiled cards do not overlap;
     * anything else falls back to the stacked board the app shipped with.
     */
    static JSONArray sanitizeBoard(JSONArray raw) throws JSONException {
        int count = CarHomeLayout.BLOCKS.length;
        int[][] board = new int[count][];
        boolean valid = raw != null && raw.length() == count;
        for (int i = 0; valid && i < count; i++) {
            JSONArray entry = raw.optJSONArray(i);
            if (entry == null || entry.length() != 4) {
                valid = false;
                break;
            }
            int[] rect = new int[4];
            for (int j = 0; j < 4; j++) {
                Object value = entry.opt(j);
                if (!(value instanceof Number)) {
                    valid = false;
                    break;
                }
                rect[j] = ((Number) value).intValue();
            }
            if (!valid) {
                break;
            }
            board[i] = CarHomeLayout.clamp(i, rect);
        }
        if (valid) {
            for (int a = 0; a < count && valid; a++) {
                for (int b = a + 1; b < count && valid; b++) {
                    if (!CarHomeLayout.floating(a) && !CarHomeLayout.floating(b)
                            && CarHomeLayout.collides(board[a], board[b])) {
                        valid = false;
                    }
                }
            }
        }
        JSONArray out = new JSONArray();
        for (int i = 0; i < count; i++) {
            out.put(rectJson(valid ? board[i] : CarHomeLayout.defaultRect(i)));
        }
        return out;
    }

    private static JSONObject sanitizeHidden(JSONObject raw) throws JSONException {
        JSONObject out = new JSONObject();
        if (raw == null) {
            return out;
        }
        int sources = 0;
        Iterator<String> keys = raw.keys();
        while (keys.hasNext() && sources < MAX_SOURCES) {
            String key = keys.next();
            JSONObject entry = raw.optJSONObject(key);
            if (key == null || key.length() > MAX_ID_CHARS || entry == null) {
                continue;
            }
            String id = cleanText(key, MAX_ID_CHARS);
            if (id.isEmpty()) {
                continue;
            }
            JSONObject clean = new JSONObject();
            clean.put("categories", new JSONArray(stringList(
                    entry.optJSONArray("categories"), MAX_LIST, MAX_ID_CHARS)));
            clean.put("channels", new JSONArray(stringList(
                    entry.optJSONArray("channels"), MAX_LIST, MAX_ID_CHARS)));
            if (((JSONArray) clean.get("categories")).length() == 0
                    && ((JSONArray) clean.get("channels")).length() == 0) {
                continue;
            }
            out.put(id, clean);
            sources++;
        }
        return out;
    }

    private static JSONObject sanitizeMedia(JSONObject raw) throws JSONException {
        JSONObject source = raw == null ? new JSONObject() : raw;
        JSONObject out = new JSONObject();
        String uri = cleanText(source.optString("folderUri", ""), MAX_URI_CHARS);
        if (!uri.isEmpty() && (!uri.startsWith("content://") || uri.contains(" "))) {
            uri = "";
        }
        out.put("folderUri", uri);
        out.put("folderName", uri.isEmpty() ? ""
                : cleanText(source.optString("folderName", ""), 80));
        return out;
    }

    /** Trimmed single-line text capped at {@code max} characters; "" when nothing is left. */
    private static String cleanText(String value, int max) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length() && out.length() < max; i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c)) {
                continue;
            }
            out.append(c);
        }
        String clean = out.toString().trim();
        return clean.length() > max ? clean.substring(0, max).trim() : clean;
    }

    private static List<String> stringList(JSONArray array, int max, int maxChars) {
        Set<String> seen = new LinkedHashSet<>();
        if (array != null) {
            for (int i = 0; i < array.length() && seen.size() < max; i++) {
                Object item = array.opt(i);
                if (!(item instanceof String)) {
                    continue;
                }
                String clean = cleanText((String) item, maxChars);
                if (!clean.isEmpty()) {
                    seen.add(clean);
                }
            }
        }
        return new ArrayList<>(seen);
    }

    private static List<String> jsonList(JSONArray array) {
        List<String> out = new ArrayList<>();
        if (array == null) {
            return out;
        }
        for (int i = 0; i < array.length(); i++) {
            Object item = array.opt(i);
            if (item instanceof String) {
                out.add((String) item);
            }
        }
        return out;
    }

    // ── reading and applying on the phone ─────────────────────────────────────────────────────

    /** Reads every covered choice out of the app's own settings as one settings object. */
    public static JSONObject snapshotSettings(Context context) {
        JSONObject root = new JSONObject();
        try {
            root.put("appearance", AppearancePrefs.toJson(context));

            WeatherSettings.Look look = WeatherSettings.look(context);
            JSONObject weather = new JSONObject();
            weather.put("fahrenheit", look.fahrenheit);
            weather.put("backgroundMode", look.backgroundMode);
            weather.put("speedPercent", look.speedPercent);
            weather.put("densityPercent", look.densityPercent);
            weather.put("brightnessPercent", look.brightnessPercent);
            weather.put("overlayPercent", look.overlayPercent);
            weather.put("scene", look.sceneOrdinal);
            root.put("weather", weather);

            JSONObject news = new JSONObject();
            JSONArray categories = new JSONArray();
            for (NewsSettings.Category category : NewsSettings.enabledCategories(context)) {
                categories.put(category.id);
            }
            news.put("categories", categories);
            news.put("feeds", NewsSettings.encodeFeeds(NewsSettings.customFeeds(context)));
            news.put("languageMode", NewsSettings.languageMode(context));
            news.put("blocked", new JSONArray(NewsSettings.blocked(context)));
            news.put("priority", new JSONArray(NewsSettings.priority(context)));
            news.put("feedOrder", new JSONArray(NewsSettings.sourceOrder(context)));
            NewsSettings.Ticker ticker = NewsSettings.ticker(context);
            JSONObject tickerJson = new JSONObject();
            tickerJson.put("enabled", ticker.enabled);
            tickerJson.put("speedPercent", Math.round(ticker.speed * 100f));
            tickerJson.put("textPercent", Math.round(ticker.textScale * 100f));
            tickerJson.put("color", ticker.color);
            tickerJson.put("backgroundPercent", Math.round(ticker.background * 100f));
            tickerJson.put("spacingDp", ticker.spacingDp);
            tickerJson.put("separator", ticker.separator);
            tickerJson.put("showSource", ticker.showSource);
            tickerJson.put("showTime", ticker.showTime);
            tickerJson.put("mode", ticker.rotate ? NewsSettings.TICKER_ROTATE
                    : NewsSettings.TICKER_SCROLL);
            tickerJson.put("bareText", ticker.bare);
            news.put("ticker", tickerJson);
            root.put("news", news);

            JSONObject playback = new JSONObject();
            playback.put("resume", PlaybackPrefs.resumeMode(context));
            playback.put("seekSeconds", PlaybackPrefs.seekSeconds(context));
            playback.put("retry", PlaybackPrefs.retryMode(context));
            playback.put("audioLanguage", PlaybackPrefs.audioLanguage(context));
            playback.put("textLanguage", PlaybackPrefs.textLanguage(context));
            playback.put("speed", (double) PlaybackPrefs.playbackSpeed(context));
            playback.put("rememberFill", PlaybackPrefs.rememberFill(context));
            playback.put("fillValue", PlaybackPrefs.fillValue(context));
            playback.put("autoNext", PlaybackPrefs.autoNext(context));
            playback.put("nextCountdown", PlaybackPrefs.nextCountdown(context));
            root.put("playback", playback);

            JSONObject provider = new JSONObject();
            provider.put("activeSourceId", ProviderPrefs.getActiveSourceId(context));
            root.put("provider", provider);

            JSONObject home = new JSONObject();
            JSONObject cards = new JSONObject();
            for (String key : CARD_KEYS) {
                cards.put(key, CarHomeCards.shown(context, key));
            }
            home.put("cards", cards);
            JSONObject layout = new JSONObject();
            layout.put("enabled", CarHomeLayout.enabled(context));
            JSONArray board = new JSONArray();
            for (int[] rect : CarHomeLayout.board(context)) {
                board.put(rectJson(rect));
            }
            layout.put("board", board);
            home.put("layout", layout);
            root.put("home", home);

            JSONObject hidden = new JSONObject();
            for (String id : LibraryPrefs.sourceIds(context)) {
                ChannelOrganizer.Options options = LibraryPrefs.loadOptions(context, id);
                if (options.hiddenIds.isEmpty() && options.hiddenCategories.isEmpty()) {
                    continue;
                }
                JSONObject entry = new JSONObject();
                entry.put("categories", new JSONArray(new ArrayList<>(options.hiddenCategories)));
                entry.put("channels", new JSONArray(new ArrayList<>(options.hiddenIds)));
                hidden.put(id, entry);
            }
            root.put("library", hidden);

            JSONObject media = new JSONObject();
            String folder = LocalMediaLibrary.getSelectedFolder(context) == null
                    ? "" : LocalMediaLibrary.getSelectedFolder(context).toString();
            media.put("folderUri", folder);
            media.put("folderName", LocalMediaLibrary.getSelectedFolderName(context));
            root.put("media", media);
        } catch (JSONException ignored) {
        }
        return sanitizeSettings(root);
    }

    /** Writes a validated settings object over the app's settings through their usual setters. */
    public static void applySettings(Context context, JSONObject raw) {
        JSONObject clean = sanitizeSettings(raw);

        AppearancePrefs.applySettings(context, clean.optJSONObject("appearance"));

        JSONObject weather = clean.optJSONObject("weather");
        if (weather != null) {
            WeatherSettings.setLook(context, new WeatherSettings.Look(
                    weather.optBoolean("fahrenheit", false),
                    weather.optInt("backgroundMode", WeatherSettings.BACKGROUND_DEFAULT),
                    weather.optInt("speedPercent", 100),
                    weather.optInt("densityPercent", 100),
                    weather.optInt("brightnessPercent", 100),
                    weather.optInt("overlayPercent", 100),
                    weather.optInt("scene", WeatherSettings.SCENE_AUTO)));
        }

        JSONObject news = clean.optJSONObject("news");
        if (news != null) {
            NewsSettings.setCategories(context, jsonList(news.optJSONArray("categories")));
            NewsSettings.setCustomFeeds(context,
                    NewsSettings.decodeFeeds(news.optString("feeds", "")));
            NewsSettings.setLanguageMode(context,
                    news.optInt("languageMode", NewsSettings.LANGUAGE_APP));
            NewsSettings.setKeywords(context,
                    String.join(", ", jsonList(news.optJSONArray("blocked"))),
                    String.join(", ", jsonList(news.optJSONArray("priority"))));
            NewsSettings.setSourceOrder(context, jsonList(news.optJSONArray("feedOrder")));
            JSONObject ticker = news.optJSONObject("ticker");
            if (ticker != null) {
                NewsSettings.setTicker(context, NewsSettings.ticker(
                        ticker.optInt("speedPercent", 100),
                        ticker.optInt("textPercent", 100),
                        ticker.optInt("color", NewsSettings.COLOR_THEME),
                        ticker.optInt("backgroundPercent", 100),
                        ticker.optInt("spacingDp", 0),
                        ticker.optInt("separator", NewsSettings.SEPARATOR_BULLET),
                        ticker.optBoolean("showSource", false),
                        ticker.optBoolean("showTime", false),
                        ticker.optInt("mode", NewsSettings.TICKER_SCROLL),
                        ticker.optBoolean("enabled", true),
                        ticker.optBoolean("bareText", false)));
            }
        }

        JSONObject playback = clean.optJSONObject("playback");
        if (playback != null) {
            PlaybackPrefs.setResumeMode(context,
                    playback.optString("resume", PlaybackPrefs.RESUME_AUTO));
            PlaybackPrefs.setSeekSeconds(context,
                    playback.optInt("seekSeconds", PlaybackPrefs.DEFAULT_SEEK_SECONDS));
            PlaybackPrefs.setRetryMode(context,
                    playback.optString("retry", PlaybackPrefs.RETRY_STANDARD));
            PlaybackPrefs.setAudioLanguage(context, playback.optString("audioLanguage", ""));
            PlaybackPrefs.setTextLanguage(context, playback.optString("textLanguage", ""));
            PlaybackPrefs.setPlaybackSpeed(context, (float) playback.optDouble("speed", 1.0));
            PlaybackPrefs.setRememberFill(context, playback.optBoolean("rememberFill", false));
            PlaybackPrefs.setFillValue(context, playback.optBoolean("fillValue", false));
            PlaybackPrefs.setAutoNext(context, playback.optBoolean("autoNext", true));
            PlaybackPrefs.setNextCountdown(context,
                    playback.optBoolean("nextCountdown", false));
        }

        JSONObject provider = clean.optJSONObject("provider");
        if (provider != null) {
            ProviderPrefs.setActiveSourceId(context, provider.optString("activeSourceId", ""));
        }

        JSONObject home = clean.optJSONObject("home");
        if (home != null) {
            JSONObject cards = home.optJSONObject("cards");
            if (cards != null) {
                for (String key : CARD_KEYS) {
                    CarHomeCards.setShown(context, key, cards.optBoolean(key, true));
                }
            }
            JSONObject layout = home.optJSONObject("layout");
            if (layout != null) {
                CarHomeLayout.setEnabled(context, layout.optBoolean("enabled", false));
                int[][] board = boardFrom(layout.optJSONArray("board"));
                if (board != null) {
                    CarHomeLayout.setBoard(context, board);
                }
            }
        }

        JSONObject library = clean.optJSONObject("library");
        if (library != null) {
            Set<String> ids = new LinkedHashSet<>(LibraryPrefs.sourceIds(context));
            Iterator<String> keys = library.keys();
            while (keys.hasNext()) {
                ids.add(keys.next());
            }
            for (String id : ids) {
                JSONObject entry = library.optJSONObject(id);
                LibraryPrefs.replaceHidden(context, id,
                        entry == null ? new ArrayList<>()
                                : jsonList(entry.optJSONArray("channels")),
                        entry == null ? new ArrayList<>()
                                : jsonList(entry.optJSONArray("categories")));
            }
        }

        JSONObject media = clean.optJSONObject("media");
        if (media != null) {
            LocalMediaLibrary.restoreFolder(context, media.optString("folderUri", ""),
                    media.optString("folderName", ""));
        }

        Theme.bumpGeneration();
        PlaybackService.refreshPreferences();
    }

    private static int[][] boardFrom(JSONArray raw) {
        if (raw == null) {
            return null;
        }
        int count = CarHomeLayout.BLOCKS.length;
        if (raw.length() != count) {
            return null;
        }
        int[][] board = new int[count][];
        for (int i = 0; i < count; i++) {
            JSONArray entry = raw.optJSONArray(i);
            if (entry == null || entry.length() != 4) {
                return null;
            }
            board[i] = new int[]{entry.optInt(0), entry.optInt(1),
                    entry.optInt(2), entry.optInt(3)};
        }
        return board;
    }

    // ── stored profiles ───────────────────────────────────────────────────────────────────────

    public static final class Profile {
        public final String name;
        public final JSONObject settings;

        Profile(String name, JSONObject settings) {
            this.name = AppearancePrefs.cleanProfileName(name);
            this.settings = sanitizeSettings(settings);
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** True for the built-in profile, which cannot be renamed, replaced or deleted. */
    public static boolean isBuiltIn(String name) {
        return BUILT_IN_NAME.equalsIgnoreCase(AppearancePrefs.cleanProfileName(name));
    }

    /** The saved profiles without the built-in Default, which the screen always shows on top. */
    public static List<Profile> profiles(Context context) {
        return decodeProfiles(preferences(context).getString(KEY_PROFILES, "[]"));
    }

    /** Reads profile rows from a backup with the same cleaning as stored profiles. */
    public static List<Profile> importProfiles(JSONArray rows) {
        return decodeProfiles(rows == null ? "[]" : rows.toString());
    }

    /** Replaces every saved profile (the built-in Default is never stored) after a restore. */
    public static void replaceAllProfiles(Context context, List<Profile> list) {
        saveProfiles(context, list == null ? new ArrayList<Profile>() : list);
    }

    /** Bad rows, empty names, duplicates and attempts to shadow Default are dropped. */
    public static List<Profile> decodeProfiles(String stored) {
        List<Profile> out = new ArrayList<>();
        if (stored == null || stored.trim().isEmpty() || stored.length() > MAX_IMPORT_CHARS) {
            return out;
        }
        try {
            JSONArray array = new JSONArray(stored);
            for (int i = 0; i < array.length() && out.size() < MAX_PROFILES; i++) {
                JSONObject row = array.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                String name = AppearancePrefs.cleanProfileName(row.optString("name", ""));
                if (name.isEmpty() || isBuiltIn(name)) {
                    continue;
                }
                JSONObject settings = row.optJSONObject("settings");
                if (settings == null) {
                    continue;
                }
                boolean duplicate = false;
                for (Profile existing : out) {
                    if (existing.name.equalsIgnoreCase(name)) {
                        duplicate = true;
                        break;
                    }
                }
                if (duplicate) {
                    continue;
                }
                out.add(new Profile(name, settings));
            }
        } catch (JSONException notJson) {
            return new ArrayList<>();
        }
        return out;
    }

    private static String encodeProfiles(List<Profile> list) {
        JSONArray array = new JSONArray();
        for (Profile profile : list) {
            try {
                JSONObject row = new JSONObject();
                row.put("name", profile.name);
                row.put("settings", profile.settings);
                array.put(row);
            } catch (JSONException ignored) {
            }
        }
        return array.toString();
    }

    private static void saveProfiles(Context context, List<Profile> list) {
        preferences(context).edit().putString(KEY_PROFILES, encodeProfiles(list)).apply();
    }

    private static Profile findProfile(Context context, String name) {
        String clean = AppearancePrefs.cleanProfileName(name);
        for (Profile profile : profiles(context)) {
            if (profile.name.equalsIgnoreCase(clean)) {
                return profile;
            }
        }
        return null;
    }

    /** A free name close to {@code base}: the name itself, else the name with " (2)", " (3)"… */
    public static String uniqueName(List<String> taken, String base) {
        String clean = AppearancePrefs.cleanProfileName(base);
        if (clean.isEmpty()) {
            return "";
        }
        String candidate = clean;
        int number = 2;
        while (isTaken(taken, candidate) && number < 1000) {
            String suffix = " (" + number + ")";
            int room = Math.max(1, 40 - suffix.length());
            candidate = (clean.length() > room ? clean.substring(0, room).trim() : clean)
                    + suffix;
            number++;
        }
        return isTaken(taken, candidate) ? "" : candidate;
    }

    private static boolean isTaken(List<String> taken, String candidate) {
        if (isBuiltIn(candidate)) {
            return true;
        }
        for (String name : taken) {
            if (name != null && name.equalsIgnoreCase(candidate)) {
                return true;
            }
        }
        return false;
    }

    /** A free name for an imported or copied profile against the profiles stored now. */
    public static String freeName(Context context, String base) {
        List<String> taken = new ArrayList<>();
        for (Profile profile : profiles(context)) {
            taken.add(profile.name);
        }
        return uniqueName(taken, base);
    }

    /** Saves the current choices under a free name. */
    public static int saveCurrent(Context context, String rawName) {
        return saveNamed(context, rawName, snapshotSettings(context));
    }

    /** Stores the given settings under a free name. */
    public static int saveNamed(Context context, String rawName, JSONObject settings) {
        String name = AppearancePrefs.cleanProfileName(rawName);
        if (name.isEmpty()) {
            return BAD_NAME;
        }
        if (isBuiltIn(name) || findProfile(context, name) != null) {
            return EXISTS;
        }
        List<Profile> list = profiles(context);
        if (list.size() >= MAX_PROFILES) {
            return FULL;
        }
        list.add(new Profile(name, settings));
        saveProfiles(context, list);
        return OK;
    }

    public static int renameProfile(Context context, String from, String rawTo) {
        List<Profile> list = profiles(context);
        int index = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equalsIgnoreCase(AppearancePrefs.cleanProfileName(from))) {
                index = i;
                break;
            }
        }
        if (index < 0) {
            return BAD_NAME;
        }
        String target = AppearancePrefs.cleanProfileName(rawTo);
        if (target.isEmpty()) {
            return BAD_NAME;
        }
        if (isBuiltIn(target)) {
            return EXISTS;
        }
        if (target.equalsIgnoreCase(list.get(index).name)) {
            return OK;
        }
        for (int i = 0; i < list.size(); i++) {
            if (i != index && list.get(i).name.equalsIgnoreCase(target)) {
                return EXISTS;
            }
        }
        Profile old = list.get(index);
        list.set(index, new Profile(target, old.settings));
        saveProfiles(context, list);
        return OK;
    }

    /** Copies any profile (the built-in Default included) under a free name. */
    public static int duplicateProfile(Context context, String from, String rawTo) {
        JSONObject settings = settingsFor(context, from);
        if (settings == null) {
            return BAD_NAME;
        }
        return saveNamed(context, rawTo, settings);
    }

    public static boolean deleteProfile(Context context, String name) {
        if (isBuiltIn(name)) {
            return false;
        }
        List<Profile> list = profiles(context);
        String clean = AppearancePrefs.cleanProfileName(name);
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).name.equalsIgnoreCase(clean)) {
                list.remove(i);
                removed = true;
            }
        }
        if (removed) {
            saveProfiles(context, list);
        }
        return removed;
    }

    /** The settings a stored profile would apply, or the shipped defaults for Default; null if missing. */
    public static JSONObject settingsFor(Context context, String name) {
        if (isBuiltIn(name)) {
            return defaultSettings();
        }
        Profile profile = findProfile(context, name);
        return profile == null ? null : profile.settings;
    }

    /** Makes a profile's choices the current ones. Returns false when the profile is gone. */
    public static boolean applyProfile(Context context, String name) {
        JSONObject settings = settingsFor(context, name);
        if (settings == null) {
            return false;
        }
        applySettings(context, settings);
        return true;
    }

    // ── export and import ─────────────────────────────────────────────────────────────────────

    public static String encodeExport(String name, JSONObject settings) {
        JSONObject root = new JSONObject();
        try {
            root.put("schema", EXPORT_SCHEMA);
            root.put("version", EXPORT_VERSION);
            root.put("name", AppearancePrefs.cleanProfileName(name));
            root.put("settings", sanitizeSettings(settings));
        } catch (JSONException ignored) {
        }
        return root.toString();
    }

    /** One profile as a portable document; null when it no longer exists. */
    public static String encodeExport(Context context, String name) {
        JSONObject settings = settingsFor(context, name);
        if (settings == null) {
            return null;
        }
        return encodeExport(isBuiltIn(name) ? BUILT_IN_NAME : name, settings);
    }

    /** Parses an exported profile document; null when it is not a valid AZAuto profile file. */
    public static Profile parseExport(String text) {
        if (text == null || text.trim().isEmpty() || text.length() > MAX_IMPORT_CHARS) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(text.trim());
            if (!EXPORT_SCHEMA.equals(root.optString("schema", ""))) {
                return null;
            }
            int version = root.optInt("version", 0);
            if (version < 1 || version > EXPORT_VERSION) {
                return null;
            }
            JSONObject settings = root.optJSONObject("settings");
            if (settings == null) {
                return null;
            }
            return new Profile(AppearancePrefs.cleanProfileName(root.optString("name", "")),
                    settings);
        } catch (JSONException notJson) {
            return null;
        }
    }
}
