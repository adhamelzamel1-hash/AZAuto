package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class BackupFormatTest {
    private static JSONObject fav(String sourceId, String mediaId, String title, String uri)
            throws Exception {
        JSONObject row = new JSONObject()
                .put("sourceId", sourceId)
                .put("mediaId", mediaId)
                .put("title", title)
                .put("sourceName", "Home")
                .put("subtitle", "News");
        if (uri != null) {
            row.put("uri", uri);
        }
        return row;
    }

    private static JSONObject historyRow(String id, String kind, String uri, float fraction,
                                         long updatedAt) throws Exception {
        JSONObject row = new JSONObject()
                .put("id", id)
                .put("title", "Title " + id)
                .put("subtitle", "")
                .put("kind", kind)
                .put("fraction", (double) fraction)
                .put("updatedAt", updatedAt)
                .put("watched", false);
        if (uri != null) {
            row.put("uri", uri);
        }
        return row;
    }

    @Test
    public void plainBackupLeavesOutStreamLinksAndLogins() throws Exception {
        JSONArray rawFavs = new JSONArray()
                .put(fav("s1", "m1", "News", "http://u:p@host/live/u/p/1.ts"))
                .put(fav("s1", "", "Broken", "http://host/x"));
        JSONArray plain = BackupFormat.cleanFavouriteRows(rawFavs, false);
        assertEquals(1, plain.length());
        assertFalse(plain.getJSONObject(0).has("uri"));
        assertEquals("News", plain.getJSONObject(0).getString("title"));

        JSONArray rawHistory = new JSONArray()
                .put(historyRow("a", "IPTV", "http://u:p@host/live/u/p/1.ts", 0.5f, 10))
                .put(historyRow("b", "LOCAL", "content://media/1", 0.2f, 20));
        JSONArray plainHistory = BackupFormat.cleanHistoryRows(rawHistory, false);
        assertEquals(2, plainHistory.length());
        assertEquals("", plainHistory.getJSONObject(0).getString("uri"));
        assertEquals("content://media/1", plainHistory.getJSONObject(1).getString("uri"));

        JSONArray rawProviders = new JSONArray().put(new JSONObject()
                .put("id", "s1").put("name", "Home").put("type", "XTREAM")
                .put("url", "http://host").put("username", "u").put("password", "secret"));
        JSONObject plainSections = new JSONObject().put(BackupFormat.FAVOURITES, plain);
        String plainDocument = BackupFormat.buildPlain(plainSections, 1000L, "0.7.28");
        assertFalse(plainDocument.contains("u:p@host"));
        assertFalse(plainDocument.contains("secret"));
        JSONObject plainProviders = new JSONObject()
                .put(BackupFormat.PROVIDERS, rawProviders)
                .put(BackupFormat.FAVOURITES, plain);
        String crafted = BackupFormat.buildPlain(plainProviders, 1000L, "0.7.28");
        try {
            BackupFormat.sections(crafted, null);
            fail("a plain backup must not carry provider configurations");
        } catch (BackupFormat.InvalidBackupException expected) {
            assertEquals(BackupFormat.ERR_CORRUPT, expected.reason);
        }
    }

    @Test
    public void encryptedBackupRoundTripsAndNeedsTheRightPassphrase() throws Exception {
        JSONObject inner = new JSONObject();
        inner.put(BackupFormat.FAVOURITES, new JSONArray()
                .put(fav("s1", "m1", "News", "http://u:p@host/live/u/p/1.ts")));
        inner.put(BackupFormat.PROVIDERS, new JSONArray().put(new JSONObject()
                .put("id", "s1").put("name", "Home").put("type", "XTREAM")
                .put("url", "http://host").put("username", "u").put("password", "secret")));
        inner.put(BackupFormat.HISTORY, new JSONArray()
                .put(historyRow("a", "IPTV", "http://u:p@host/live/1.ts", 0.4f, 5)));
        String document = BackupFormat.buildEncrypted(inner, 2000L, "0.7.28", "open sesame");
        assertFalse(document.contains("secret"));
        assertFalse(document.contains("http://u:p@host"));

        BackupFormat.Header header = BackupFormat.inspect(document);
        assertTrue(header.encrypted);
        assertEquals(1, header.version);
        assertEquals(2000L, header.createdAt);
        assertEquals("0.7.28", header.app);

        try {
            BackupFormat.sections(document, null);
            fail("passphrase required");
        } catch (BackupFormat.InvalidBackupException expected) {
            assertEquals(BackupFormat.ERR_PASSPHRASE_REQUIRED, expected.reason);
        }
        try {
            BackupFormat.sections(document, "wrong");
            fail("wrong passphrase must be rejected");
        } catch (BackupFormat.InvalidBackupException expected) {
            assertEquals(BackupFormat.ERR_WRONG_PASSPHRASE, expected.reason);
        }
        JSONObject opened = BackupFormat.sections(document, "open sesame");
        assertEquals("http://u:p@host/live/u/p/1.ts", opened.getJSONArray(BackupFormat.FAVOURITES)
                .getJSONObject(0).getString("uri"));
        assertEquals("secret", opened.getJSONArray(BackupFormat.PROVIDERS)
                .getJSONObject(0).getString("password"));

        // Flipping one character of the sealed payload must fail authentication.
        JSONObject root = new JSONObject(document);
        String data = root.getString("data");
        char flipped = data.charAt(data.length() - 3) == 'A' ? 'B' : 'A';
        root.put("data", data.substring(0, data.length() - 3) + flipped
                + data.substring(data.length() - 2));
        try {
            BackupFormat.sections(root.toString(), "open sesame");
            fail("tampered payload must be rejected");
        } catch (BackupFormat.InvalidBackupException expected) {
            assertEquals(BackupFormat.ERR_WRONG_PASSPHRASE, expected.reason);
        }
    }

    @Test
    public void cryptoRejectsWrongPassphraseAndAlteredBytes() throws Exception {
        String sealed = BackupCrypto.encrypt("hello backup", "pass one");
        assertEquals("hello backup", BackupCrypto.decrypt(sealed, "pass one"));
        assertFalse(sealed.contains("hello"));
        String[] parts = sealed.split(":");
        assertEquals(4, parts.length);
        String altered = parts[0] + ":" + parts[1] + ":" + parts[2] + ":" + parts[3]
                .substring(0, parts[3].length() - 2) + "AA";
        try {
            BackupCrypto.decrypt(altered, "pass one");
            fail("altered ciphertext must not decrypt");
        } catch (BackupCrypto.DecryptException expected) {
            // expected
        }
        try {
            BackupCrypto.decrypt(sealed, "pass two");
            fail("wrong passphrase must not decrypt");
        } catch (BackupCrypto.DecryptException expected) {
            // expected
        }
        assertEquals(false, sealed.equals(BackupCrypto.encrypt("hello backup", "pass one")));
    }

    @Test
    public void validationRejectsForeignAndNewerFiles() throws Exception {
        try {
            BackupFormat.inspect("not json");
            fail();
        } catch (BackupFormat.InvalidBackupException expected) {
            assertEquals(BackupFormat.ERR_NOT_BACKUP, expected.reason);
        }
        try {
            BackupFormat.inspect("{\"schema\":\"azauto.profile\",\"version\":1}");
            fail();
        } catch (BackupFormat.InvalidBackupException expected) {
            assertEquals(BackupFormat.ERR_NOT_BACKUP, expected.reason);
        }
        assertThrows(BackupFormat.ERR_NEWER_VERSION, () -> BackupFormat.inspect(
                "{\"schema\":\"azauto.backup\",\"version\":99,\"sections\":{}}"));
        assertThrows(BackupFormat.ERR_CORRUPT, () -> BackupFormat.inspect(
                "{\"schema\":\"azauto.backup\",\"version\":1}"));
        assertThrows(BackupFormat.ERR_CORRUPT, () -> BackupFormat.sections(
                "{\"schema\":\"azauto.backup\",\"version\":1,\"sections\":"
                        + "{\"favourites\":{}}}", null));

        JSONObject sections = new JSONObject()
                .put(BackupFormat.FAVOURITES, new JSONArray())
                .put("something_future", new JSONArray().put("x"));
        JSONObject opened = BackupFormat.sections(
                BackupFormat.buildPlain(sections, 1L, "0.7.28"), null);
        assertTrue(opened.has(BackupFormat.FAVOURITES));
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void assertThrows(int reason, Action action) throws Exception {
        try {
            action.run();
            fail("expected backup error " + reason);
        } catch (BackupFormat.InvalidBackupException expected) {
            assertEquals(reason, expected.reason);
        }
    }

    @Test
    public void generalSectionKeepsOnlyWhitelistedPrefsAndTypes() throws Exception {
        JSONObject typedValues = new JSONObject()
                .put("theme", BackupFormat.typedValue("dark"))
                .put("count", BackupFormat.typedValue(7))
                .put("flag", BackupFormat.typedValue(true))
                .put("big", BackupFormat.typedValue(1234567890123L))
                .put("speed", BackupFormat.typedValue(1.5f))
                .put("bad", new JSONObject().put("t", "b").put("v", "not-a-bool"))
                .put("unknown", new JSONObject().put("t", "z").put("v", 1));
        JSONObject raw = new JSONObject()
                .put("azauto_language", typedValues)
                .put("drivedeck_secure", new JSONObject().put("iptv_sources_v1",
                        BackupFormat.typedValue("sealed")))
                .put("youtube_auth", new JSONObject().put("token",
                        BackupFormat.typedValue("secret")))
                .put("azauto_history_v1", new JSONObject().put("entries_enc",
                        BackupFormat.typedValue("sealed")));
        JSONObject clean = BackupFormat.sanitizeGeneral(raw);
        assertFalse(clean.has("drivedeck_secure"));
        assertFalse(clean.has("youtube_auth"));
        assertFalse(clean.has("azauto_history_v1"));
        JSONObject kept = clean.getJSONObject("azauto_language");
        assertEquals("dark", BackupFormat.typedValue(kept.getJSONObject("theme")));
        assertEquals(Integer.valueOf(7), BackupFormat.typedValue(kept.getJSONObject("count")));
        assertEquals(Boolean.TRUE, BackupFormat.typedValue(kept.getJSONObject("flag")));
        assertEquals(1234567890123L, BackupFormat.typedValue(kept.getJSONObject("big")));
        assertEquals(1.5f, (Float) BackupFormat.typedValue(kept.getJSONObject("speed")), 0f);
        assertFalse(kept.has("bad"));
        assertFalse(kept.has("unknown"));
        assertFalse(BackupFormat.GENERAL_PREFS.contains("drivedeck_secure"));
        assertFalse(BackupFormat.GENERAL_PREFS.contains("youtube_auth"));
    }

    @Test
    public void favouriteMergeAndReplaceRules() throws Exception {
        JSONArray current = new JSONArray()
                .put(fav("s1", "m1", "One", "http://host/1.ts"))
                .put(fav("s1", "m2", "Two", "http://host/2.ts"));

        JSONArray plainIncoming = new JSONArray()
                .put(fav("s1", "m1", "One renamed", null))
                .put(fav("s1", "m3", "Three no link", null));
        JSONArray mergedPlain = BackupFormat.mergeFavourites(current, plainIncoming, false);
        assertEquals(2, mergedPlain.length());
        assertEquals("http://host/1.ts", mergedPlain.getJSONObject(0).getString("uri"));
        assertEquals("One", mergedPlain.getJSONObject(0).getString("title"));

        JSONArray encryptedIncoming = new JSONArray()
                .put(fav("s1", "m1", "dup", "http://host/x.ts"))
                .put(fav("s1", "m3", "Three", "http://host/3.ts"));
        JSONArray mergedEncrypted = BackupFormat.mergeFavourites(current, encryptedIncoming, true);
        assertEquals(3, mergedEncrypted.length());
        assertEquals("http://host/1.ts", mergedEncrypted.getJSONObject(0).getString("uri"));
        assertEquals("http://host/3.ts", mergedEncrypted.getJSONObject(2).getString("uri"));

        JSONArray replacedPlain = BackupFormat.replaceFavourites(current, plainIncoming, false);
        assertEquals(1, replacedPlain.length());
        assertEquals("s1|m1", BackupFormat.favKey(replacedPlain.getJSONObject(0)));
        assertEquals("http://host/1.ts", replacedPlain.getJSONObject(0).getString("uri"));

        JSONArray replacedEncrypted = BackupFormat.replaceFavourites(current, encryptedIncoming,
                true);
        assertEquals(2, replacedEncrypted.length());
        assertEquals("s1|m3", BackupFormat.favKey(replacedEncrypted.getJSONObject(1)));
        assertEquals("http://host/3.ts", replacedEncrypted.getJSONObject(1).getString("uri"));
    }

    @Test
    public void historyMergeKeepsNewerProgressAndPhoneLinks() throws Exception {
        JSONArray current = new JSONArray()
                .put(historyRow("a", "IPTV", "http://host/a", 0.2f, 100))
                .put(historyRow("b", "IPTV", "http://host/b", 0.9f, 50));

        JSONArray plainIncoming = new JSONArray()
                .put(historyRow("a", "IPTV", null, 0.6f, 200))
                .put(historyRow("b", "IPTV", null, 0.1f, 10))
                .put(historyRow("c", "IPTV", null, 0.3f, 300))
                .put(historyRow("d", "LOCAL", "content://media/9", 0.4f, 400));
        JSONArray merged = BackupFormat.mergeHistory(current, plainIncoming, false);
        assertEquals(3, merged.length());
        JSONObject a = null;
        JSONObject b = null;
        for (int i = 0; i < merged.length(); i++) {
            String id = merged.getJSONObject(i).getString("id");
            if ("a".equals(id)) {
                a = merged.getJSONObject(i);
            } else if ("b".equals(id)) {
                b = merged.getJSONObject(i);
            }
        }
        assertNotNull(a);
        assertNotNull(b);
        assertEquals(0.6f, (float) a.getDouble("fraction"), 0.001f);
        assertEquals("http://host/a", a.getString("uri"));
        assertEquals(0.9f, (float) b.getDouble("fraction"), 0.001f);
        assertEquals(200L, a.getLong("updatedAt"));
        assertEquals("content://media/9", merged.getJSONObject(2).getString("uri"));

        JSONArray replacedPlain = BackupFormat.replaceHistory(current, plainIncoming, false);
        assertEquals(3, replacedPlain.length());
        assertEquals("http://host/a", replacedPlain.getJSONObject(0).getString("uri"));
        assertEquals(0.6f, (float) replacedPlain.getJSONObject(0).getDouble("fraction"), 0.001f);
        assertEquals("http://host/b", replacedPlain.getJSONObject(1).getString("uri"));
        assertEquals("content://media/9", replacedPlain.getJSONObject(2).getString("uri"));

        JSONArray encryptedIncoming = new JSONArray()
                .put(historyRow("e", "IPTV", "http://host/e", 0.1f, 5));
        JSONArray replacedEncrypted = BackupFormat.replaceHistory(current, encryptedIncoming, true);
        assertEquals(1, replacedEncrypted.length());
        assertEquals("http://host/e", replacedEncrypted.getJSONObject(0).getString("uri"));
    }

    @Test
    public void providersAndSourcesMergeWithoutDuplicates() throws Exception {
        JSONArray providersA = new JSONArray()
                .put(new JSONObject().put("id", "p1").put("name", "One").put("type", "XTREAM")
                        .put("url", "http://a").put("username", "u").put("password", "a"))
                .put(new JSONObject().put("id", "p2").put("name", "Bad").put("type", "OTHER")
                        .put("url", "http://b"));
        JSONArray providersB = new JSONArray()
                .put(new JSONObject().put("id", "p1").put("name", "Changed").put("type", "xtream")
                        .put("url", "http://a2"))
                .put(new JSONObject().put("id", "p3").put("name", "Three").put("type", "M3U")
                        .put("url", "http://c.m3u"));
        JSONArray merged = BackupFormat.mergeProviders(providersA, providersB);
        assertEquals(2, merged.length());
        assertEquals("p1", merged.getJSONObject(0).getString("id"));
        assertEquals("One", merged.getJSONObject(0).getString("name"));
        assertEquals("p3", merged.getJSONObject(1).getString("id"));
        assertEquals("M3U", merged.getJSONObject(1).getString("type"));
    }

    @Test
    public void librarySourcesStayInTheirOrganisationKeys() throws Exception {
        JSONObject current = new JSONObject().put("p1", new JSONObject()
                .put("hidden", new JSONArray().put("c1"))
                .put("order", new JSONArray().put("c2"))
                .put("renames", new JSONObject().put("c1", "My one"))
                .put("epgOffset", 60));
        JSONObject incoming = new JSONObject().put("p1", new JSONObject()
                .put("hidden", new JSONArray().put("c1").put("c3"))
                .put("order", new JSONArray().put("c4"))
                .put("renames", new JSONObject().put("c1", "Theirs").put("c5", "Five"))
                .put("preferredQuality", "hd")
                .put("epgOffset", -30))
                .put("p2", new JSONObject().put("hiddenCategories", new JSONArray().put("cat1")));

        JSONObject merged = BackupFormat.mergeSources(current, incoming);
        JSONObject p1 = merged.getJSONObject("p1");
        assertEquals("[\"c1\",\"c3\"]", p1.getJSONArray("hidden").toString());
        assertEquals("[\"c2\",\"c4\"]", p1.getJSONArray("order").toString());
        assertEquals("My one", p1.getJSONObject("renames").getString("c1"));
        assertEquals("Five", p1.getJSONObject("renames").getString("c5"));
        assertEquals("hd", p1.getString("preferredQuality"));
        assertFalse(p1.has("epgOffset"));
        assertEquals("[\"cat1\"]", merged.getJSONObject("p2")
                .getJSONArray("hiddenCategories").toString());
        assertFalse(merged.has("epgOffset"));

        JSONObject cleaned = BackupFormat.cleanSources(incoming);
        assertFalse(cleaned.getJSONObject("p1").has("epgOffset"));
        assertEquals(2, BackupFormat.count(BackupFormat.LIBRARY,
                new JSONObject().put("sources", cleaned).put("fallback", true)));
    }

    @Test
    public void groupsCollectionsAndProfilesSkipWhatAlreadyExists() throws Exception {
        List<FavouriteGroups.Group> groups = new ArrayList<>();
        groups.add(new FavouriteGroups.Group("g1", "News", Arrays.asList("s|1")));
        JSONArray incomingGroups = new JSONArray()
                .put(new JSONObject().put("id", "g1").put("name", "Other")
                        .put("keys", new JSONArray().put("s|9")))
                .put(new JSONObject().put("id", "g2").put("name", "news")
                        .put("keys", new JSONArray().put("s|2")))
                .put(new JSONObject().put("id", "g3").put("name", "Sports")
                        .put("keys", new JSONArray().put("s|3")));
        List<FavouriteGroups.Group> mergedGroups = BackupFormat.mergeFavouriteGroups(groups,
                incomingGroups);
        assertEquals(2, mergedGroups.size());
        assertEquals("g1", mergedGroups.get(0).id);
        assertEquals("Sports", mergedGroups.get(1).name);

        List<MediaCollections.Group> shelves = new ArrayList<>();
        shelves.add(new MediaCollections.Group("c1", "Watch later", Arrays.asList("s|1")));
        JSONArray incomingShelves = new JSONArray()
                .put(new JSONObject().put("id", "c1").put("name", "Dup id")
                        .put("keys", new JSONArray().put("s|9")))
                .put(new JSONObject().put("id", "c2").put("name", "WATCH LATER")
                        .put("keys", new JSONArray().put("s|2")))
                .put(new JSONObject().put("id", "c3").put("name", "Trips")
                        .put("keys", new JSONArray().put("s|3")));
        List<MediaCollections.Group> mergedShelves = BackupFormat.mergeCollections(shelves,
                incomingShelves);
        assertEquals(2, mergedShelves.size());
        assertEquals("Trips", mergedShelves.get(1).name);

        List<PersonalizationProfiles.Profile> existing = new ArrayList<>();
        existing.add(new PersonalizationProfiles.Profile("Work", new JSONObject()));
        JSONArray incomingProfiles = new JSONArray()
                .put(new JSONObject().put("name", "work").put("settings", new JSONObject()))
                .put(new JSONObject().put("name", "Default").put("settings", new JSONObject()))
                .put(new JSONObject().put("name", "Night").put("settings", new JSONObject()));
        List<PersonalizationProfiles.Profile> mergedProfiles = BackupFormat.mergeProfiles(
                existing, incomingProfiles);
        assertEquals(2, mergedProfiles.size());
        assertEquals("Work", mergedProfiles.get(0).name);
        assertEquals("Night", mergedProfiles.get(1).name);
    }

    @Test
    public void previewCountsAndOversizedFiles() throws Exception {
        JSONObject general = new JSONObject()
                .put("azauto_language", new JSONObject()
                        .put("lang", BackupFormat.typedValue("ar"))
                        .put("mode", BackupFormat.typedValue(2)))
                .put("app_theme", new JSONObject().put("dark", BackupFormat.typedValue(true)));
        JSONArray favourites = new JSONArray().put(fav("s", "m", "T", null));
        assertEquals(3, BackupFormat.count(BackupFormat.GENERAL, general));
        assertEquals(1, BackupFormat.count(BackupFormat.FAVOURITES, favourites));
        assertEquals(0, BackupFormat.count(BackupFormat.HISTORY, null));

        byte[] bytes = "hello backup".getBytes(StandardCharsets.UTF_8);
        assertEquals("hello backup", BackupFormat.readText(new ByteArrayInputStream(bytes), 100));
        assertEquals(null, BackupFormat.readText(new ByteArrayInputStream(bytes), 5));
        assertEquals(null, BackupFormat.readText(null, 100));
    }

    @Test
    public void plainEnvelopeHasVersionedHeaderAndReadableSections() throws Exception {
        JSONObject sections = new JSONObject()
                .put(BackupFormat.FAVOURITES, new JSONArray())
                .put(BackupFormat.GENERAL, new JSONObject());
        String document = BackupFormat.buildPlain(sections, 5000L, "0.7.28");
        BackupFormat.Header header = BackupFormat.inspect(document);
        assertFalse(header.encrypted);
        assertEquals(BackupFormat.VERSION, header.version);
        assertEquals(5000L, header.createdAt);
        assertEquals("0.7.28", header.app);
        JSONObject opened = BackupFormat.sections(document, null);
        assertEquals(0, opened.getJSONArray(BackupFormat.FAVOURITES).length());
        assertTrue(Collections.emptyList().isEmpty());
    }
}
