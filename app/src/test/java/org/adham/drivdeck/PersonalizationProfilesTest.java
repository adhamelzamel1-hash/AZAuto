package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The rules behind personalization profiles, checked without Android. */
public final class PersonalizationProfilesTest {

    @Test
    public void defaults_match_the_shipped_choices() {
        JSONObject defaults = PersonalizationProfiles.defaultSettings();
        try {
            assertEquals("default",
                    defaults.getJSONObject("appearance").getString("accent"));
            assertEquals("default",
                    defaults.getJSONObject("appearance").getString("variant"));
            JSONObject weather = defaults.getJSONObject("weather");
            assertFalse(weather.getBoolean("fahrenheit"));
            assertEquals(0, weather.getInt("backgroundMode"));
            assertEquals(100, weather.getInt("speedPercent"));
            assertEquals(-1, weather.getInt("scene"));
            JSONObject news = defaults.getJSONObject("news");
            assertEquals(0, news.getJSONArray("categories").length());
            assertEquals("", news.getString("feeds"));
            assertEquals(NewsSettings.LANGUAGE_APP, news.getInt("languageMode"));
            JSONObject ticker = news.getJSONObject("ticker");
            assertTrue(ticker.getBoolean("enabled"));
            assertEquals(100, ticker.getInt("speedPercent"));
            assertEquals(NewsSettings.COLOR_THEME, ticker.getInt("color"));
            assertEquals(NewsSettings.SEPARATOR_BULLET, ticker.getInt("separator"));
            assertEquals(NewsSettings.TICKER_SCROLL, ticker.getInt("mode"));
            JSONObject playback = defaults.getJSONObject("playback");
            assertEquals(PlaybackPrefs.RESUME_AUTO, playback.getString("resume"));
            assertEquals(PlaybackPrefs.DEFAULT_SEEK_SECONDS,
                    playback.getInt("seekSeconds"));
            assertEquals(PlaybackPrefs.RETRY_STANDARD, playback.getString("retry"));
            assertEquals("", playback.getString("audioLanguage"));
            assertEquals(1.0, playback.getDouble("speed"), 0.0001);
            assertTrue(playback.getBoolean("autoNext"));
            assertFalse(playback.getBoolean("nextCountdown"));
            assertEquals("", defaults.getJSONObject("provider")
                    .getString("activeSourceId"));
            JSONObject cards = defaults.getJSONObject("home").getJSONObject("cards");
            assertTrue(cards.getBoolean(CarHomeCards.HERO));
            assertTrue(cards.getBoolean(CarHomeCards.CONTINUE));
            assertTrue(cards.getBoolean(CarHomeCards.RECENT));
            assertTrue(cards.getBoolean(CarHomeCards.NEWS));
            assertTrue(cards.getBoolean(CarHomeCards.WEATHER));
            JSONObject layout = defaults.getJSONObject("home").getJSONObject("layout");
            assertFalse(layout.getBoolean("enabled"));
            assertEquals(CarHomeLayout.BLOCKS.length, layout.getJSONArray("board").length());
            assertEquals("", defaults.getJSONObject("media").getString("folderUri"));
            assertEquals(0, defaults.getJSONObject("library").length());
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }

        JSONObject cleaned = PersonalizationProfiles.sanitizeSettings(null);
        assertEquals(defaults.toString(), cleaned.toString());
    }

    @Test
    public void damaged_values_fall_back_to_safe_choices() {
        JSONObject raw = new JSONObject();
        try {
            JSONObject weather = new JSONObject();
            weather.put("fahrenheit", "maybe");
            weather.put("backgroundMode", 9);
            weather.put("speedPercent", 5);
            weather.put("densityPercent", 999);
            weather.put("brightnessPercent", 10);
            weather.put("overlayPercent", 121);
            weather.put("scene", 99);
            raw.put("weather", weather);

            JSONObject ticker = new JSONObject();
            ticker.put("enabled", false);
            ticker.put("speedPercent", 999);
            ticker.put("textPercent", 10);
            ticker.put("color", 42);
            ticker.put("backgroundPercent", 500);
            ticker.put("spacingDp", -4);
            ticker.put("separator", 99);
            ticker.put("mode", 7);
            JSONObject news = new JSONObject();
            news.put("categories", new JSONArray(Arrays.asList(
                    "football", "bogus", "world", "world")));
            news.put("feeds", "bad|https://user:pass@example.com/rss;good|https://example.com/rss");
            news.put("languageMode", 9);
            news.put("blocked", new JSONArray(Arrays.asList("Bad", "bad", " ")));
            news.put("priority", new JSONArray(Arrays.asList("Cars")));
            news.put("ticker", ticker);
            raw.put("news", news);

            JSONObject playback = new JSONObject();
            playback.put("resume", "weird");
            playback.put("seekSeconds", 7);
            playback.put("retry", "x");
            playback.put("audioLanguage", "AR");
            playback.put("textLanguage", "not a tag");
            playback.put("speed", 1.3);
            playback.put("rememberFill", true);
            playback.put("autoNext", false);
            raw.put("playback", playback);

            raw.put("provider", new JSONObject().put("activeSourceId",
                    "  src\u0001 " + "z".repeat(300)));
            raw.put("media", new JSONObject()
                    .put("folderUri", "file:///sdcard/movies")
                    .put("folderName", "Movies"));

            JSONObject hidden = new JSONObject();
            JSONObject entry = new JSONObject();
            entry.put("categories", new JSONArray(Arrays.asList("c1", "c1", " ")));
            entry.put("channels", new JSONArray(Arrays.asList("ch1")));
            hidden.put("src1", entry);
            hidden.put("empty", new JSONObject());
            hidden.put("broken", "not an object");
            hidden.put("k".repeat(300), entry);
            raw.put("library", hidden);

            JSONObject home = new JSONObject();
            home.put("cards", new JSONObject().put(CarHomeCards.HERO, false));
            home.put("layout", new JSONObject().put("enabled", true)
                    .put("board", new JSONArray(Arrays.asList(1, 2, 3))));
            raw.put("home", home);
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }

        JSONObject clean = PersonalizationProfiles.sanitizeSettings(raw);
        try {
            JSONObject weather = clean.getJSONObject("weather");
            assertFalse(weather.getBoolean("fahrenheit"));
            assertEquals(WeatherSettings.BACKGROUND_DEFAULT, weather.getInt("backgroundMode"));
            assertEquals(100, weather.getInt("speedPercent"));
            assertEquals(100, weather.getInt("densityPercent"));
            assertEquals(100, weather.getInt("brightnessPercent"));
            assertEquals(100, weather.getInt("overlayPercent"));
            assertEquals(WeatherSettings.SCENE_AUTO, weather.getInt("scene"));

            JSONObject news = clean.getJSONObject("news");
            assertEquals("[\"world\",\"football\"]",
                    news.getJSONArray("categories").toString());
            assertEquals("good|https://example.com/rss", news.getString("feeds"));
            assertEquals(NewsSettings.LANGUAGE_APP, news.getInt("languageMode"));
            assertEquals("[\"bad\"]", news.getJSONArray("blocked").toString());
            assertEquals("[\"cars\"]", news.getJSONArray("priority").toString());
            JSONObject ticker = news.getJSONObject("ticker");
            assertFalse(ticker.getBoolean("enabled"));
            assertEquals(100, ticker.getInt("speedPercent"));
            assertEquals(100, ticker.getInt("textPercent"));
            assertEquals(NewsSettings.COLOR_THEME, ticker.getInt("color"));
            assertEquals(100, ticker.getInt("backgroundPercent"));
            assertEquals(0, ticker.getInt("spacingDp"));
            assertEquals(NewsSettings.SEPARATOR_BULLET, ticker.getInt("separator"));
            assertEquals(NewsSettings.TICKER_SCROLL, ticker.getInt("mode"));

            JSONObject playback = clean.getJSONObject("playback");
            assertEquals(PlaybackPrefs.RESUME_AUTO, playback.getString("resume"));
            assertEquals(PlaybackPrefs.DEFAULT_SEEK_SECONDS,
                    playback.getInt("seekSeconds"));
            assertEquals(PlaybackPrefs.RETRY_STANDARD, playback.getString("retry"));
            assertEquals("ar", playback.getString("audioLanguage"));
            assertEquals("", playback.getString("textLanguage"));
            assertEquals(1.0, playback.getDouble("speed"), 0.0001);
            assertTrue(playback.getBoolean("rememberFill"));
            assertFalse(playback.getBoolean("autoNext"));
            assertFalse(playback.getBoolean("nextCountdown"));

            String provider = clean.getJSONObject("provider").getString("activeSourceId");
            assertTrue(provider.length() <= 200);
            assertTrue(provider.startsWith("src"));

            JSONObject media = clean.getJSONObject("media");
            assertEquals("", media.getString("folderUri"));
            assertEquals("", media.getString("folderName"));

            JSONObject library = clean.getJSONObject("library");
            assertEquals(1, library.length());
            JSONObject kept = library.getJSONObject("src1");
            assertEquals("[\"c1\"]", kept.getJSONArray("categories").toString());
            assertEquals("[\"ch1\"]", kept.getJSONArray("channels").toString());

            JSONObject cards = clean.getJSONObject("home").getJSONObject("cards");
            assertFalse(cards.getBoolean(CarHomeCards.HERO));
            assertTrue(cards.getBoolean(CarHomeCards.CONTINUE));
            assertTrue(cards.getBoolean(CarHomeCards.RECENT));
            assertTrue(cards.getBoolean(CarHomeCards.NEWS));
            assertTrue(cards.getBoolean(CarHomeCards.WEATHER));
            JSONObject layout = clean.getJSONObject("home").getJSONObject("layout");
            assertTrue(layout.getBoolean("enabled"));
            assertEquals(PersonalizationProfiles.defaultSettings()
                    .getJSONObject("home").getJSONObject("layout")
                    .getJSONArray("board").toString(),
                    layout.getJSONArray("board").toString());
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }
    }

    @Test
    public void valid_boards_survive_and_overlapping_ones_fall_back() {
        try {
            // Weather, ticker and sign as shipped; the hero and the clock trade places.
            JSONArray swapped = new JSONArray(Arrays.asList(
                    new JSONArray(Arrays.asList(0, 0, 5, 1)),
                    new JSONArray(Arrays.asList(5, 0, 19, 1)),
                    new JSONArray(Arrays.asList(13, 1, 11, 11)),
                    new JSONArray(Arrays.asList(0, 1, 13, 11)),
                    new JSONArray(Arrays.asList(21, 0, 2, 4))));
            assertEquals(swapped.toString(),
                    PersonalizationProfiles.sanitizeBoard(swapped).toString());

            // The sign floats over the cards, so resting on the hero is allowed.
            JSONArray floating = new JSONArray(Arrays.asList(
                    new JSONArray(Arrays.asList(0, 0, 5, 1)),
                    new JSONArray(Arrays.asList(5, 0, 19, 1)),
                    new JSONArray(Arrays.asList(0, 1, 13, 11)),
                    new JSONArray(Arrays.asList(13, 1, 11, 11)),
                    new JSONArray(Arrays.asList(2, 2, 2, 2))));
            assertEquals(floating.toString(),
                    PersonalizationProfiles.sanitizeBoard(floating).toString());

            String defaults = PersonalizationProfiles.defaultSettings()
                    .getJSONObject("home").getJSONObject("layout")
                    .getJSONArray("board").toString();
            JSONArray overlapping = new JSONArray(Arrays.asList(
                    new JSONArray(Arrays.asList(0, 0, 5, 1)),
                    new JSONArray(Arrays.asList(5, 0, 19, 1)),
                    new JSONArray(Arrays.asList(0, 1, 13, 11)),
                    new JSONArray(Arrays.asList(10, 1, 11, 11)),
                    new JSONArray(Arrays.asList(21, 0, 2, 4))));
            assertEquals(defaults,
                    PersonalizationProfiles.sanitizeBoard(overlapping).toString());
            assertEquals(defaults, PersonalizationProfiles.sanitizeBoard(null).toString());
            assertEquals(defaults, PersonalizationProfiles.sanitizeBoard(
                    new JSONArray(Arrays.asList(1, 2, 3))).toString());

            // An off-grid sign is pulled back inside the 24x12 board and kept small.
            JSONArray offGrid = new JSONArray(Arrays.asList(
                    new JSONArray(Arrays.asList(0, 0, 5, 1)),
                    new JSONArray(Arrays.asList(5, 0, 19, 1)),
                    new JSONArray(Arrays.asList(0, 1, 13, 11)),
                    new JSONArray(Arrays.asList(13, 1, 11, 11)),
                    new JSONArray(Arrays.asList(30, 30, 9, 9))));
            JSONArray capped = PersonalizationProfiles.sanitizeBoard(offGrid)
                    .optJSONArray(4);
            assertNotNull(capped);
            assertTrue(capped.getInt(0) >= 0 && capped.getInt(0) + capped.getInt(2) <= 24);
            assertTrue(capped.getInt(1) >= 0 && capped.getInt(1) + capped.getInt(3) <= 12);
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }
    }

    @Test
    public void export_round_trips_and_refuses_foreign_documents() {
        JSONObject settings = new JSONObject();
        try {
            settings.put("appearance", new JSONObject()
                    .put("accent", "ember").put("fontPercent", 115));
            settings.put("weather", new JSONObject()
                    .put("fahrenheit", true).put("overlayPercent", 120).put("scene", 3));
            settings.put("news", new JSONObject()
                    .put("categories", new JSONArray(Arrays.asList("technology")))
                    .put("feeds", "Cars|https://example.com/cars.rss")
                    .put("ticker", new JSONObject()
                            .put("mode", NewsSettings.TICKER_ROTATE)
                            .put("showSource", true)));
            settings.put("playback", new JSONObject()
                    .put("resume", PlaybackPrefs.RESUME_ASK)
                    .put("seekSeconds", 30)
                    .put("speed", 1.5)
                    .put("autoNext", false));
            settings.put("provider", new JSONObject().put("activeSourceId", "src_2"));
            settings.put("media", new JSONObject()
                    .put("folderUri", "content://com.android.externalstorage.documents/tree/primary%3AMovies")
                    .put("folderName", "Movies"));
            settings.put("library", new JSONObject().put("src_1", new JSONObject()
                    .put("categories", new JSONArray(Arrays.asList("sports")))
                    .put("channels", new JSONArray(Arrays.asList("ch_9")))));
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }

        String document = PersonalizationProfiles.encodeExport("  Night   drive ", settings);
        PersonalizationProfiles.Profile parsed = PersonalizationProfiles.parseExport(document);
        assertNotNull(parsed);
        assertEquals("Night drive", parsed.name);
        try {
            JSONObject out = parsed.settings;
            assertEquals("ember", out.getJSONObject("appearance").getString("accent"));
            assertEquals(115, out.getJSONObject("appearance").getInt("fontPercent"));
            assertEquals(120, out.getJSONObject("weather").getInt("overlayPercent"));
            assertEquals(3, out.getJSONObject("weather").getInt("scene"));
            assertEquals("Cars|https://example.com/cars.rss",
                    out.getJSONObject("news").getString("feeds"));
            assertEquals(NewsSettings.TICKER_ROTATE,
                    out.getJSONObject("news").getJSONObject("ticker").getInt("mode"));
            assertEquals(30, out.getJSONObject("playback").getInt("seekSeconds"));
            assertFalse(out.getJSONObject("playback").getBoolean("autoNext"));
            assertEquals("src_2", out.getJSONObject("provider").getString("activeSourceId"));
            assertEquals("Movies", out.getJSONObject("media").getString("folderName"));
            assertEquals("[\"sports\"]", out.getJSONObject("library").getJSONObject("src_1")
                    .getJSONArray("categories").toString());
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }

        assertNull(PersonalizationProfiles.parseExport(null));
        assertNull(PersonalizationProfiles.parseExport("not json"));
        assertNull(PersonalizationProfiles.parseExport("{\"schema\":\"azauto.appearance\",\"version\":1,\"settings\":{}}"));
        assertNull(PersonalizationProfiles.parseExport(
                "{\"schema\":\"azauto.profile\",\"version\":99,\"settings\":{}}"));
        assertNull(PersonalizationProfiles.parseExport(
                "{\"schema\":\"azauto.profile\",\"version\":1}"));
        assertNull(PersonalizationProfiles.parseExport("x".repeat(600 * 1024)));
    }

    @Test
    public void profile_list_keeps_clean_unique_names_and_drops_bad_rows() {
        JSONObject night = new JSONObject();
        JSONObject travel = new JSONObject();
        try {
            night.put("appearance", new JSONObject().put("accent", "ember"));
            travel.put("appearance", new JSONObject().put("variant", "blue"));
            JSONArray rows = new JSONArray();
            rows.put(new JSONObject().put("name", " Night ").put("settings", night));
            rows.put(new JSONObject().put("name", "night").put("settings", night));
            rows.put(new JSONObject().put("name", "  ").put("settings", night));
            rows.put(new JSONObject().put("name", "Default").put("settings", night));
            rows.put(new JSONObject().put("name", "Broken"));
            rows.put("not an object");
            rows.put(new JSONObject().put("name", "Travel").put("settings", travel));

            List<PersonalizationProfiles.Profile> profiles =
                    PersonalizationProfiles.decodeProfiles(rows.toString());
            assertEquals(2, profiles.size());
            assertEquals("Night", profiles.get(0).name);
            assertEquals("ember",
                    profiles.get(0).settings.getJSONObject("appearance").getString("accent"));
            assertEquals("Travel", profiles.get(1).name);
            assertEquals("blue",
                    profiles.get(1).settings.getJSONObject("appearance").getString("variant"));

            JSONArray many = new JSONArray();
            for (int i = 0; i < 20; i++) {
                many.put(new JSONObject().put("name", "Look " + i)
                        .put("settings", new JSONObject()));
            }
            assertEquals(PersonalizationProfiles.MAX_PROFILES,
                    PersonalizationProfiles.decodeProfiles(many.toString()).size());
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }
        assertTrue(PersonalizationProfiles.decodeProfiles(null).isEmpty());
        assertTrue(PersonalizationProfiles.decodeProfiles("not json").isEmpty());
        assertTrue(PersonalizationProfiles.decodeProfiles("[]").isEmpty());
    }

    @Test
    public void suggested_names_never_shadow_the_built_in_choice() {
        assertEquals("Default (2)",
                PersonalizationProfiles.uniqueName(new ArrayList<>(), "Default"));
        assertEquals("default (2)",
                PersonalizationProfiles.uniqueName(new ArrayList<>(), "default"));
        assertEquals("Night (2)",
                PersonalizationProfiles.uniqueName(Arrays.asList("Night"), "Night"));
        assertEquals("night (2)",
                PersonalizationProfiles.uniqueName(Arrays.asList("nIgHt"), "night"));
        assertEquals("Night (3)",
                PersonalizationProfiles.uniqueName(Arrays.asList("Night", "Night (2)"), "Night"));
        assertEquals("", PersonalizationProfiles.uniqueName(new ArrayList<>(), "   "));
        String longName = "x".repeat(60);
        String suggested = PersonalizationProfiles.uniqueName(
                Arrays.asList("x".repeat(40)), longName);
        assertTrue(suggested.length() <= 40);
        assertTrue(suggested.endsWith(" (2)"));
    }
}
