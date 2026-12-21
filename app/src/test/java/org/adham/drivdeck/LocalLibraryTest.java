package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class LocalLibraryTest {
    private static final long NOW = 1_700_000_000_000L;
    private static final long DAY = 24L * 60L * 60L * 1000L;

    private static LocalVideo video(String id, String name, long duration, long size,
                                    String folder, long addedAt) {
        return new LocalVideo(id, name, null, duration, size, folder, addedAt, null);
    }

    private static List<String> ids(List<LocalVideo> videos) {
        List<String> result = new ArrayList<>();
        for (LocalVideo video : videos) {
            result.add(video.id);
        }
        return result;
    }

    private static List<LocalVideo> sample() {
        List<LocalVideo> all = new ArrayList<>();
        all.add(video("1", "Beta.mp4", 3000, 900, "Movies", NOW - 100 * DAY));
        all.add(video("2", "alpha.mp4", 9000, 300, "Series", NOW - 10 * DAY));
        all.add(video("3", "Gamma.mp4", 6000, 600, "Movies/Clips", NOW - 2 * DAY));
        return all;
    }

    private static List<LocalVideo> view(List<LocalVideo> all, String query, String sort,
                                         String filter, Set<String> hidden, Set<String> pinned,
                                         Set<String> favourites, Map<String, LocalLibrary.Watch> watch,
                                         boolean duplicatesOnly, Set<String> duplicateIds) {
        return LocalLibrary.view(all, query, sort, filter, hidden, pinned, favourites, watch,
                duplicatesOnly, duplicateIds, NOW);
    }

    @Test
    public void defaultSortKeepsLibraryOrder() {
        assertEquals(Arrays.asList("1", "2", "3"), ids(view(sample(), "", "", "", null, null,
                null, null, false, null)));
        assertEquals(Arrays.asList("1", "2", "3"), ids(view(sample(), "", "unknown", "bogus", null,
                null, null, null, false, null)));
    }

    @Test
    public void sortsByNameDurationSizeAndDateAdded() {
        assertEquals(Arrays.asList("2", "1", "3"), ids(view(sample(), "", "name", "", null, null,
                null, null, false, null)));
        assertEquals(Arrays.asList("2", "3", "1"), ids(view(sample(), "", "duration", "", null,
                null, null, null, false, null)));
        assertEquals(Arrays.asList("1", "3", "2"), ids(view(sample(), "", "size", "", null, null,
                null, null, false, null)));
        assertEquals(Arrays.asList("3", "2", "1"), ids(view(sample(), "", "added", "", null, null,
                null, null, false, null)));
    }

    @Test
    public void sortsByLastWatchedWithUnwatchedLast() {
        Map<String, LocalLibrary.Watch> watch = new HashMap<>();
        watch.put("1", new LocalLibrary.Watch(0.5f, false, NOW - 5000));
        watch.put("3", new LocalLibrary.Watch(1f, true, NOW - 1000));
        assertEquals(Arrays.asList("3", "1", "2"), ids(view(sample(), "", "watched", "", null,
                null, null, watch, false, null)));
    }

    @Test
    public void searchMatchesNameAndFolder() {
        assertEquals(Arrays.asList("2"), ids(view(sample(), "ALP", "", "", null, null, null, null,
                false, null)));
        assertEquals(Arrays.asList("3"), ids(view(sample(), "clips", "", "", null, null, null,
                null, false, null)));
        assertTrue(view(sample(), "nothing-like-this", "", "", null, null, null, null, false,
                null).isEmpty());
    }

    @Test
    public void hiddenFoldersAreExcluded() {
        Set<String> hidden = new HashSet<>(Collections.singletonList("Movies"));
        assertEquals(Arrays.asList("2", "3"), ids(view(sample(), "", "", "", hidden, null, null,
                null, false, null)));
        assertEquals(Arrays.asList("2", "3"), ids(LocalLibrary.applyVisibility(sample(), hidden)));
    }

    @Test
    public void pinnedAndFavouriteFoldersSortFirst() {
        Set<String> pinned = new HashSet<>(Collections.singletonList("Movies/Clips"));
        assertEquals(Arrays.asList("3", "1", "2"), ids(view(sample(), "", "", "", null, pinned,
                null, null, false, null)));
        Set<String> favourites = new HashSet<>(Collections.singletonList("Series"));
        assertEquals(Arrays.asList("2", "1", "3"), ids(view(sample(), "", "", "", null, null,
                favourites, null, false, null)));
        Map<String, LocalLibrary.Watch> watch = new HashMap<>();
        watch.put("1", new LocalLibrary.Watch(0f, true, NOW));
        List<LocalVideo> all = new ArrayList<>();
        all.add(video("a", "A.mp4", 1000, 10, "Fav", NOW));
        all.add(video("b", "B.mp4", 2000, 20, "Pin", NOW));
        all.add(video("c", "C.mp4", 3000, 30, "Other", NOW));
        Set<String> pin = new HashSet<>(Collections.singletonList("Pin"));
        Set<String> fav = new HashSet<>(Collections.singletonList("Fav"));
        assertEquals(Arrays.asList("b", "a", "c"), ids(view(all, "", "", "", null, pin, fav, null,
                false, null)));
    }

    @Test
    public void filtersWatchedUnwatchedAndRecent() {
        Map<String, LocalLibrary.Watch> watch = new HashMap<>();
        watch.put("1", new LocalLibrary.Watch(1f, true, NOW));
        watch.put("2", new LocalLibrary.Watch(0.4f, false, NOW));
        assertEquals(Arrays.asList("1"), ids(view(sample(), "", "", "watched", null, null, null,
                watch, false, null)));
        assertEquals(Arrays.asList("2", "3"), ids(view(sample(), "", "", "unwatched", null, null,
                null, watch, false, null)));
        assertEquals(Arrays.asList("2", "3"), ids(view(sample(), "", "", "recent", null, null,
                null, watch, false, null)));
    }

    @Test
    public void duplicateDetectionUsesNameSizeAndDuration() {
        List<LocalVideo> all = new ArrayList<>();
        all.add(video("a", "Movie.mp4", 5000, 100, "Movies", 0));
        all.add(video("b", "movie.mp4", 5000, 100, "Copy", 0));
        all.add(video("c", "Other.mp4", 5000, 100, "Movies", 0));
        all.add(video("d", "Movie.mp4", 6000, 100, "Movies", 0));
        Set<String> duplicates = LocalLibrary.duplicateIds(all);
        assertTrue(duplicates.contains("a"));
        assertTrue(duplicates.contains("b"));
        assertFalse(duplicates.contains("c"));
        assertFalse(duplicates.contains("d"));
        assertEquals(Arrays.asList("a", "b"),
                ids(view(all, "", "", "", null, null, null, null, true, duplicates)));
        all.add(video("e", "Solo.mp4", 0, 0, "Movies", 0));
        assertFalse(LocalLibrary.duplicateIds(all).contains("e"));
    }

    @Test
    public void completionPercentIsClampedAndRounded() {
        assertEquals(0, LocalLibrary.completionPercent(Float.NaN));
        assertEquals(0, LocalLibrary.completionPercent(-1f));
        assertEquals(100, LocalLibrary.completionPercent(4f));
        assertEquals(33, LocalLibrary.completionPercent(0.333f));
        assertEquals(100, LocalLibrary.completionPercent(1f));
        assertEquals(0, LocalLibrary.completionPercent(0f));
    }

    @Test
    public void foldersListCountsAndLabels() {
        List<LocalLibrary.FolderInfo> folders = LocalLibrary.folders(sample());
        assertEquals(3, folders.size());
        Map<String, LocalLibrary.FolderInfo> byKey = new HashMap<>();
        for (LocalLibrary.FolderInfo folder : folders) {
            byKey.put(folder.key, folder);
        }
        assertEquals("Movies", byKey.get("Movies").label);
        assertEquals("Clips", byKey.get("Movies/Clips").label);
        assertEquals(1, byKey.get("Movies").count);
        assertEquals("", LocalLibrary.folderLabel(""));
        assertEquals("Movies", LocalLibrary.folderLabel("Movies/"));
        assertEquals("Clips", LocalLibrary.folderLabel("Movies/Clips/"));
    }

    @Test
    public void subtitleFilesAndLanguagesAreRecognised() {
        assertTrue(LocalLibrary.isSubtitleFile("Movie.srt", "application/x-subrip"));
        assertTrue(LocalLibrary.isSubtitleFile("Movie.ar.vtt", "text/plain"));
        assertTrue(LocalLibrary.isSubtitleFile("Movie.ass", null));
        assertTrue(LocalLibrary.isSubtitleFile("Movie.ttml", null));
        assertFalse(LocalLibrary.isSubtitleFile("Movie.mp4", "video/mp4"));
        assertFalse(LocalLibrary.isSubtitleFile("Movie", null));

        assertEquals("ar", LocalLibrary.subtitleLanguage("Movie.ar.srt", "Movie.mp4"));
        assertEquals("en-us", LocalLibrary.subtitleLanguage("Movie.en-US.vtt", "Movie.mp4"));
        assertEquals("fr", LocalLibrary.subtitleLanguage("Movie.french.forced.srt", "Movie.mp4"));
        assertEquals("", LocalLibrary.subtitleLanguage("Movie.srt", "Movie.mp4"));
        assertEquals("", LocalLibrary.subtitleLanguage("Other.ar.srt", "Movie.mp4"));
        assertEquals("en", LocalLibrary.subtitleLanguage("episode.2.english.srt", "episode.2.mkv"));

        assertTrue(LocalLibrary.subtitleBaseMatches("Movie.mp4", "Movie.ar.srt"));
        assertTrue(LocalLibrary.subtitleBaseMatches("Movie.mkv", "movie.srt"));
        assertFalse(LocalLibrary.subtitleBaseMatches("Movie.mp4", "Movie2.srt"));

        assertTrue(LocalLibrary.languageMatches("en-US", "en"));
        assertTrue(LocalLibrary.languageMatches("AR", "ar"));
        assertFalse(LocalLibrary.languageMatches("de", "en"));
        assertFalse(LocalLibrary.languageMatches("", "en"));
    }

    @Test
    public void subtitlePreferencesPickInOrder() {
        LocalVideo.Subtitle arabic = new LocalVideo.Subtitle("Movie.ar.srt", "content://s/ar", "ar");
        LocalVideo.Subtitle english = new LocalVideo.Subtitle("Movie.en.vtt", "content://s/en", "en");
        LocalVideo.Subtitle german = new LocalVideo.Subtitle("Movie.de.ass", "content://s/de", "de");
        List<LocalVideo.Subtitle> subs = Arrays.asList(arabic, english, german);

        assertEquals(arabic, LocalLibrary.pickSubtitle(subs, Arrays.asList("ar", "en")));
        assertEquals(english, LocalLibrary.pickSubtitle(subs, Arrays.asList("fr", "en", "ar")));
        assertNull(LocalLibrary.pickSubtitle(subs, Arrays.asList("es")));
        assertNull(LocalLibrary.pickSubtitle(subs, Collections.<String>emptyList()));

        List<LocalVideo.Subtitle> ordered = LocalLibrary.orderedSubtitles(subs,
                Arrays.asList("en", "ar"), 2);
        assertEquals(2, ordered.size());
        assertEquals(english, ordered.get(0));
        assertEquals(arabic, ordered.get(1));
        assertEquals(arabic, LocalLibrary.subtitleByUri(subs, "content://s/ar"));
        assertNull(LocalLibrary.subtitleByUri(subs, "content://s/missing"));
        assertNull(LocalLibrary.subtitleByUri(subs, null));
    }

    @Test
    public void languageListParsingNormalisesAndDeduplicates() {
        assertEquals(Arrays.asList("ar", "en", "fr"),
                LocalLibrary.parseLanguages(" Arabic, EN; en ar french "));
        assertEquals("ar, en", LocalLibrary.joinLanguages(Arrays.asList("ar", "en")));
        assertTrue(LocalLibrary.parseLanguages("").isEmpty());
        assertTrue(LocalLibrary.parseLanguages(null).isEmpty());
        assertEquals(8, LocalLibrary.parseLanguages("ar,en,fr,de,es,tr,it,ru,hi,ur").size());
    }

    @Test
    public void playlistsAddRemoveEncodeAndDetectMissing() {
        LocalLibrary.Playlist playlist = LocalLibrary.newPlaylist("pl-1", "  Trip  ");
        assertEquals("Trip", playlist.name);
        List<LocalVideo> all = sample();
        assertTrue(LocalLibrary.addToPlaylist(playlist, all.get(0)));
        assertFalse(LocalLibrary.addToPlaylist(playlist, all.get(0)));
        assertTrue(LocalLibrary.addToPlaylist(playlist, all.get(1)));
        assertEquals(2, playlist.entries.size());
        assertEquals("1", playlist.entries.get(0).videoId);

        List<LocalLibrary.Playlist> saved = LocalLibrary.decodePlaylists(
                LocalLibrary.encodePlaylists(Collections.singletonList(playlist)));
        assertEquals(1, saved.size());
        assertEquals("pl-1", saved.get(0).id);
        assertEquals("Trip", saved.get(0).name);
        assertEquals(2, saved.get(0).entries.size());
        assertEquals("alpha.mp4", saved.get(0).entries.get(1).name);

        Set<String> available = new HashSet<>(Collections.singletonList("1"));
        List<LocalLibrary.PlaylistEntry> missing = LocalLibrary.missingEntries(saved.get(0),
                available);
        assertEquals(1, missing.size());
        assertEquals("2", missing.get(0).videoId);

        assertTrue(LocalLibrary.removeFromPlaylist(saved.get(0), "1"));
        assertFalse(LocalLibrary.removeFromPlaylist(saved.get(0), "1"));
        assertEquals(1, saved.get(0).entries.size());
        assertNotNull(LocalLibrary.findPlaylist(saved, "pl-1"));
        assertNull(LocalLibrary.findPlaylist(saved, "nope"));

        assertTrue(LocalLibrary.decodePlaylists("not json").isEmpty());
        assertTrue(LocalLibrary.decodePlaylists(null).isEmpty());
        LocalLibrary.Playlist full = LocalLibrary.newPlaylist("pl-full", "Full");
        for (int i = 0; i < LocalLibrary.MAX_PLAYLIST_ENTRIES; i++) {
            full.entries.add(new LocalLibrary.PlaylistEntry("v" + i, "V" + i, ""));
        }
        assertFalse(LocalLibrary.addToPlaylist(full, all.get(2)));
    }
}
