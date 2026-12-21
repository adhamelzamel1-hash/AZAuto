package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** One search box over everything the car can play, folded so Arabic is typed the way people type it. */
public final class UniversalSearchTest {

    private static DeckItem item(String id, String title) {
        return new DeckItem(id, title, "Provider", "https://example.invalid/" + id,
                DeckItem.Kind.IPTV);
    }

    private static UniversalSearch.Hit hit(UniversalSearch.Group group, String id, String title) {
        assertNotNull(id);
        return UniversalSearch.Hit.media(group, item(id, title));
    }

    @Test
    public void folding_drops_diacritics_tatweel_and_hamza_and_unifies_the_letter_shapes() {
        assertEquals("الحلقه", SearchText.fold("الْحَلْقَة"));
        assertEquals("احمد", SearchText.fold("أَحْمَد"));
        assertEquals("احمد", SearchText.fold("إحمد"));
        assertEquals("احمد", SearchText.fold("آحمد"));
        assertEquals("علي", SearchText.fold("على"));
        assertEquals("مومن", SearchText.fold("مؤمن"));
        assertEquals("سايل", SearchText.fold("سائل"));
        assertEquals("سما", SearchText.fold("سماء"));
        assertEquals("مسلسل", SearchText.fold("مســـلسل"));
        assertEquals("", SearchText.fold(null));
        assertEquals("", SearchText.fold("َُِ"));
    }

    @Test
    public void folding_reads_arabic_indic_digits_as_latin_ones() {
        assertEquals("قناه 123", SearchText.fold("قناة ١٢٣"));
        assertEquals("قناه 456", SearchText.fold("قناه ۴۵۶"));
    }

    @Test
    public void folding_lowercases_latin_and_collapses_whitespace() {
        assertEquals("the dark knight", SearchText.fold("  The   Dark\tKnight  "));
        assertEquals("northstar", SearchText.fold("North\u200bStar"));
        assertEquals("starwars", SearchText.fold("Star\u200fWars"));
    }

    @Test
    public void tokens_split_on_spaces_and_blank_queries_have_none() {
        assertEquals(List.of("dark", "knight"), SearchText.tokens("  Dark   Knight "));
        assertTrue(SearchText.tokens("").isEmpty());
        assertTrue(SearchText.tokens("   ").isEmpty());
        assertTrue(SearchText.tokens(null).isEmpty());
        assertTrue(SearchText.tokens("َ").isEmpty());
    }

    @Test
    public void matching_needs_every_token_in_any_order() {
        List<String> tokens = SearchText.tokens("knight dark");
        assertTrue(SearchText.matches("the dark knight", tokens));
        assertFalse(SearchText.matches("the dark knight", SearchText.tokens("dark prince")));
        assertFalse(SearchText.matches("the dark knight", SearchText.tokens("  ")));
        assertFalse(SearchText.matches("", SearchText.tokens("dark")));
        assertFalse(SearchText.matches(null, SearchText.tokens("dark")));
        assertFalse(SearchText.matches("the dark knight", null));
    }

    @Test
    public void an_arabic_query_without_diacritics_finds_the_provider_spelling() {
        UniversalSearch.Index index = new UniversalSearch.Index();
        assertTrue(index.add(hit(UniversalSearch.Group.MOVIE, "m1", "الحلقة ١")));
        List<UniversalSearch.Hit> found = index.find("الحلقه 1", null, 5);
        assertEquals(1, found.size());
        assertEquals("m1", found.get(0).item.id);
    }

    @Test
    public void the_same_identity_is_indexed_once_and_a_title_without_letters_is_skipped() {
        UniversalSearch.Index index = new UniversalSearch.Index();
        assertTrue(index.add(hit(UniversalSearch.Group.LIVE, "c1", "News")));
        assertFalse(index.add(hit(UniversalSearch.Group.LIVE, "c1", "News HD")));
        assertTrue(index.add(hit(UniversalSearch.Group.MOVIE, "c1", "News")));
        assertFalse(index.add(hit(UniversalSearch.Group.LIVE, "c2", "  َُ  ")));
        assertEquals(2, index.size());
        index.clear();
        assertEquals(0, index.size());
        assertTrue(index.find("news", null, 5).isEmpty());
    }

    @Test
    public void hits_are_grouped_in_library_order_and_a_filter_keeps_one_group() {
        UniversalSearch.Index index = new UniversalSearch.Index();
        index.add(hit(UniversalSearch.Group.YOUTUBE, "y1", "News live"));
        index.add(hit(UniversalSearch.Group.MOVIE, "m1", "News movie"));
        index.add(hit(UniversalSearch.Group.FAVOURITE, "f1", "News radio"));
        index.add(hit(UniversalSearch.Group.LIVE, "c1", "News channel"));

        List<UniversalSearch.Hit> all = index.find("news", null, 5);
        assertEquals(4, all.size());
        assertEquals(UniversalSearch.Group.FAVOURITE, all.get(0).group);
        assertEquals(UniversalSearch.Group.LIVE, all.get(1).group);
        assertEquals(UniversalSearch.Group.MOVIE, all.get(2).group);
        assertEquals(UniversalSearch.Group.YOUTUBE, all.get(3).group);

        List<UniversalSearch.Hit> movies = index.find("news", UniversalSearch.Group.MOVIE, 5);
        assertEquals(1, movies.size());
        assertEquals("m1", movies.get(0).item.id);
        assertTrue(index.find("news", UniversalSearch.Group.SERIES, 5).isEmpty());
    }

    @Test
    public void each_group_is_capped_on_its_own() {
        UniversalSearch.Index index = new UniversalSearch.Index();
        index.add(hit(UniversalSearch.Group.LIVE, "c1", "News one"));
        index.add(hit(UniversalSearch.Group.LIVE, "c2", "News two"));
        index.add(hit(UniversalSearch.Group.LIVE, "c3", "News three"));
        index.add(hit(UniversalSearch.Group.MOVIE, "m1", "News film"));
        index.add(hit(UniversalSearch.Group.MOVIE, "m2", "News film two"));
        List<UniversalSearch.Hit> found = index.find("news", null, 2);
        assertEquals(4, found.size());
        long live = found.stream().filter(h -> h.group == UniversalSearch.Group.LIVE).count();
        assertEquals(2, live);
    }

    @Test
    public void a_word_beginning_with_the_query_comes_before_one_that_only_contains_it() {
        UniversalSearch.Index index = new UniversalSearch.Index();
        index.add(hit(UniversalSearch.Group.MOVIE, "m1", "Renews Daily"));
        index.add(hit(UniversalSearch.Group.MOVIE, "m2", "Morning Newsflash"));
        index.add(hit(UniversalSearch.Group.MOVIE, "m3", "Newsroom"));
        List<UniversalSearch.Hit> found = index.find("news", null, 5);
        assertEquals(3, found.size());
        assertEquals("m2", found.get(0).item.id);
        assertEquals("m3", found.get(1).item.id);
        assertEquals("m1", found.get(2).item.id);
    }

    @Test
    public void a_series_hit_keeps_its_provider_and_has_no_stream_yet() {
        UniversalSearch.Hit series = UniversalSearch.Hit.series("s1", "Provider", "p-9", "Al Hayba");
        assertEquals(UniversalSearch.Group.SERIES, series.group);
        assertNotNull(series.item);
        assertEquals("p-9", series.item.id);
        assertTrue(series.item.uri.isEmpty());
        assertEquals("s1", series.sourceId);
        assertEquals("Provider", series.providerName);
        assertEquals("", series.youtubeId);
        assertEquals(UniversalSearch.Group.SERIES + "|p-9", series.key());
    }

    @Test
    public void a_youtube_hit_carries_the_video_id_and_never_a_stream() {
        UniversalSearch.Hit youtube = UniversalSearch.Hit.youtube("dQw4w9WgXcQ", "Clip");
        assertEquals(UniversalSearch.Group.YOUTUBE, youtube.group);
        assertNull(youtube.item);
        assertEquals("dQw4w9WgXcQ", youtube.youtubeId);
        assertEquals(UniversalSearch.Group.YOUTUBE + "|dQw4w9WgXcQ", youtube.key());
        assertNull(UniversalSearch.Hit.youtube("", "Clip"));
        assertNull(UniversalSearch.Hit.media(UniversalSearch.Group.LIVE, null));

        UniversalSearch.Index index = new UniversalSearch.Index();
        index.add(youtube);
        List<UniversalSearch.Hit> found = index.find("clip", null, 5);
        assertEquals(1, found.size());
        assertEquals("dQw4w9WgXcQ", found.get(0).youtubeId);
    }

    @Test
    public void channels_keep_their_alternates_and_identity_when_indexed() {
        ArrayList<String> alternates = new ArrayList<>();
        alternates.add("https://example.invalid/backup");
        DeckItem channel = new DeckItem("c7", "Saudi TV", "IPTV · General",
                "https://example.invalid/stream", DeckItem.Kind.IPTV, alternates);
        UniversalSearch.Index index = new UniversalSearch.Index();
        index.add(UniversalSearch.Hit.media(UniversalSearch.Group.LIVE, channel));
        List<UniversalSearch.Hit> found = index.find("saudi", null, 5);
        assertEquals(1, found.size());
        assertEquals("c7", found.get(0).item.id);
        assertEquals(1, found.get(0).item.alternates.size());
        assertEquals(DeckItem.Kind.IPTV, found.get(0).item.kind);
    }
}
