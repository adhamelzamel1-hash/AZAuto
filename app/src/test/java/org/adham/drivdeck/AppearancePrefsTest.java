package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

/** The rules behind the optional phone appearance, checked without Android. */
public final class AppearancePrefsTest {

    @Test
    public void unknown_or_broken_choices_fall_back_to_the_shipped_look() {
        assertEquals(AppearancePrefs.ACCENT_DEFAULT, AppearancePrefs.sanitizeAccent(null));
        assertEquals(AppearancePrefs.ACCENT_DEFAULT, AppearancePrefs.sanitizeAccent("neon"));
        assertEquals(AppearancePrefs.ACCENT_EMBER, AppearancePrefs.sanitizeAccent("ember"));
        assertEquals(AppearancePrefs.ACCENT_CUSTOM, AppearancePrefs.sanitizeAccent("custom"));

        assertEquals(AppearancePrefs.THEME_DEFAULT, AppearancePrefs.sanitizeVariant(""));
        assertEquals(AppearancePrefs.THEME_DEFAULT, AppearancePrefs.sanitizeVariant("pink"));
        assertEquals(AppearancePrefs.THEME_AMOLED, AppearancePrefs.sanitizeVariant("amoled"));
        assertEquals(AppearancePrefs.THEME_BLUE, AppearancePrefs.sanitizeVariant("blue"));
        assertEquals(AppearancePrefs.THEME_GRAPHITE, AppearancePrefs.sanitizeVariant("graphite"));

        assertEquals(30, AppearancePrefs.sanitizeOpacity(0));
        assertEquals(100, AppearancePrefs.sanitizeOpacity(400));
        assertEquals(30, AppearancePrefs.sanitizeOpacity(-5));
        assertEquals(60, AppearancePrefs.sanitizeOpacity(60));

        assertEquals(85, AppearancePrefs.sanitizeFont(10));
        assertEquals(130, AppearancePrefs.sanitizeFont(999));
        assertEquals(85, AppearancePrefs.sanitizeFont(-1));
        assertEquals(115, AppearancePrefs.sanitizeFont(115));

        assertEquals(100, AppearancePrefs.sanitizeAnimSpeed(0));
        assertEquals(50, AppearancePrefs.sanitizeAnimSpeed(50));
        assertEquals(150, AppearancePrefs.sanitizeAnimSpeed(150));
        assertEquals(25, AppearancePrefs.sanitizeAnimSpeed(5));
        assertEquals(200, AppearancePrefs.sanitizeAnimSpeed(900));
    }

    @Test
    public void colours_are_clean_hex_only() {
        assertEquals("#FF6B3D", AppearancePrefs.sanitizeHex(" ff6b3d "));
        assertEquals("#00D2FF", AppearancePrefs.sanitizeHex("#00d2ff"));
        assertEquals("", AppearancePrefs.sanitizeHex("cyan"));
        assertEquals("", AppearancePrefs.sanitizeHex("#12345"));
        assertEquals("", AppearancePrefs.sanitizeHex("#GGGGGG"));
        assertEquals("", AppearancePrefs.sanitizeHex(null));
    }

    @Test
    public void accent_picks_follow_the_theme_and_keep_the_default_when_unset() {
        int fallback = 0xFF00D2FF;
        assertEquals(fallback, AppearancePrefs.accentColor("default", "#123456", true, fallback));
        assertEquals(AppearancePrefs.EMBER_DARK,
                AppearancePrefs.accentColor("ember", "", true, fallback));
        assertEquals(AppearancePrefs.EMBER_DAY,
                AppearancePrefs.accentColor("ember", "", false, fallback));
        assertEquals(0xFF123456,
                AppearancePrefs.accentColor("custom", "#123456", true, fallback));
        assertEquals(fallback,
                AppearancePrefs.accentColor("custom", "nonsense", true, fallback));
        assertEquals(AppearancePrefs.INK_DARK,
                AppearancePrefs.accentForeground(AppearancePrefs.EMBER_DARK));
        assertEquals(AppearancePrefs.INK_LIGHT,
                AppearancePrefs.accentForeground(0xFF0B3D91));
    }

    @Test
    public void dark_variants_only_swap_the_dark_palette() {
        assertEquals(0xFF05070C, AppearancePrefs.darkOverride(
                AppearancePrefs.THEME_DEFAULT, R.color.deck_background, 0xFF05070C));
        assertEquals(0xFF000000, AppearancePrefs.darkOverride(
                AppearancePrefs.THEME_AMOLED, R.color.deck_background, 0xFF05070C));
        assertEquals(0xFF0A0A0A, AppearancePrefs.darkOverride(
                AppearancePrefs.THEME_AMOLED, R.color.deck_surface, 0xFF121826));
        assertEquals(0xFF06101F, AppearancePrefs.darkOverride(
                AppearancePrefs.THEME_BLUE, R.color.deck_background, 0xFF05070C));
        assertEquals(0xFF101010, AppearancePrefs.darkOverride(
                AppearancePrefs.THEME_GRAPHITE, R.color.deck_background, 0xFF05070C));
        assertEquals(0xFFF8FAFC, AppearancePrefs.darkOverride(
                AppearancePrefs.THEME_AMOLED, R.color.deck_text, 0xFFF8FAFC));
    }

    @Test
    public void opacity_scales_the_alpha_and_leaves_the_colour_alone() {
        assertEquals(0xFF121826, AppearancePrefs.applyOpacity(0xFF121826, 100));
        assertEquals(0x80121826, AppearancePrefs.applyOpacity(0xFF121826, 50));
        assertEquals(0xFF121826, AppearancePrefs.applyOpacity(0xFF121826, 400));
        assertEquals(0x4D121826, AppearancePrefs.applyOpacity(0xFF121826, 30));
    }

    @Test
    public void the_phone_background_is_untouched_until_something_is_picked() {
        int[] defaults = {0xFF0B1324, 0xFF05070C};
        int[] same = AppearancePrefs.gradientColors("default", 100, true, defaults);
        assertEquals(0xFF0B1324, same[0]);
        assertEquals(0xFF05070C, same[1]);
        assertTrue(same != defaults);

        int[] amoled = AppearancePrefs.gradientColors("amoled", 100, true, defaults);
        assertEquals(0xFF000000, amoled[1]);
        assertEquals(0xFF, (amoled[0] >>> 24) & 0xFF);
        assertTrue(amoled[0] != 0xFF000000);

        int[] faded = AppearancePrefs.gradientColors("default", 50, true, defaults);
        assertEquals(128, (faded[0] >>> 24) & 0xFF);
        assertEquals(128, (faded[1] >>> 24) & 0xFF);

        int[] day = AppearancePrefs.gradientColors("amoled", 100, false, new int[]{0xFFF8FAFD});
        assertEquals(0xFFF8FAFD, day[0]);
    }

    @Test
    public void an_export_round_trips_and_refuses_foreign_files() {
        JSONObject settings = new JSONObject();
        try {
            settings.put("accent", "custom");
            settings.put("customAccent", "#ff6b3d");
            settings.put("variant", "graphite");
            settings.put("backgroundOpacity", 80);
            settings.put("cardOpacity", 60);
            settings.put("fontPercent", 115);
            settings.put("animations", false);
            settings.put("animSpeedPercent", 150);
            JSONObject root = new JSONObject();
            root.put("schema", AppearancePrefs.EXPORT_SCHEMA);
            root.put("version", AppearancePrefs.EXPORT_VERSION);
            root.put("settings", settings);

            JSONObject parsed = AppearancePrefs.parseExport(root.toString());
            assertNotNull(parsed);
            assertEquals("custom", parsed.getString("accent"));
            assertEquals("#FF6B3D", parsed.getString("customAccent"));
            assertEquals("graphite", parsed.getString("variant"));
            assertEquals(80, parsed.getInt("backgroundOpacity"));
            assertEquals(60, parsed.getInt("cardOpacity"));
            assertEquals(115, parsed.getInt("fontPercent"));
            assertFalse(parsed.getBoolean("animations"));
            assertEquals(150, parsed.getInt("animSpeedPercent"));
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }
        assertNull(AppearancePrefs.parseExport(null));
        assertNull(AppearancePrefs.parseExport("not json"));
        assertNull(AppearancePrefs.parseExport("{\"schema\":\"other\",\"version\":1}"));
        assertNull(AppearancePrefs.parseExport(
                "{\"schema\":\"azauto.appearance\",\"version\":99,\"settings\":{}}"));
        assertNull(AppearancePrefs.parseExport(
                "{\"schema\":\"azauto.appearance\",\"version\":1}"));
    }

    @Test
    public void a_damaged_export_is_clamped_to_safe_values() {
        JSONObject raw = new JSONObject();
        try {
            raw.put("accent", "custom");
            raw.put("customAccent", "not-a-colour");
            raw.put("variant", "unknown");
            raw.put("backgroundOpacity", 5);
            raw.put("cardOpacity", 900);
            raw.put("fontPercent", 400);
            raw.put("animSpeedPercent", 7);
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }
        JSONObject clean = AppearancePrefs.sanitizeSettings(raw);
        try {
            assertEquals(AppearancePrefs.ACCENT_DEFAULT, clean.getString("accent"));
            assertEquals("", clean.getString("customAccent"));
            assertEquals(AppearancePrefs.THEME_DEFAULT, clean.getString("variant"));
            assertEquals(30, clean.getInt("backgroundOpacity"));
            assertEquals(100, clean.getInt("cardOpacity"));
            assertEquals(130, clean.getInt("fontPercent"));
            assertTrue(clean.getBoolean("animations"));
            assertEquals(25, clean.getInt("animSpeedPercent"));
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }
    }

    @Test
    public void saved_looks_keep_clean_unique_names_and_survive_bad_rows() {
        assertEquals("Night drive", AppearancePrefs.cleanProfileName("  Night   drive "));
        assertEquals("", AppearancePrefs.cleanProfileName("   "));
        assertEquals("", AppearancePrefs.cleanProfileName(null));
        assertEquals(40, AppearancePrefs.cleanProfileName("x".repeat(60)).length());

        try {
            JSONObject settings = new JSONObject().put("accent", "ember");
            JSONArray array = new JSONArray()
                    .put(new JSONObject().put("name", " Night ").put("settings", settings))
                    .put(new JSONObject().put("name", "night").put("settings", settings))
                    .put(new JSONObject().put("name", "  ").put("settings", settings))
                    .put(new JSONObject().put("name", "Broken"))
                    .put(new JSONObject().put("name", "Travel")
                            .put("settings", new JSONObject().put("variant", "blue")));
            List<AppearancePrefs.Profile> profiles =
                    AppearancePrefs.decodeProfiles(array.toString());
            assertEquals(2, profiles.size());
            assertEquals("Night", profiles.get(0).name);
            assertEquals("ember", profiles.get(0).settings.getString("accent"));
            assertEquals("Travel", profiles.get(1).name);
            assertEquals("blue", profiles.get(1).settings.getString("variant"));
        } catch (Exception failed) {
            throw new AssertionError(failed);
        }
        assertTrue(AppearancePrefs.decodeProfiles(null).isEmpty());
        assertTrue(AppearancePrefs.decodeProfiles("not json").isEmpty());
        assertTrue(AppearancePrefs.decodeProfiles("[]").isEmpty());
    }
}
