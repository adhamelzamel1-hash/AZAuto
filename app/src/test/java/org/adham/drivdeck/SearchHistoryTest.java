package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The last few names typed into the universal search box; only what the viewer typed is kept. */
public final class SearchHistoryTest {

    @Test
    public void a_new_query_goes_on_top_trimmed_and_blank_ones_are_ignored() {
        List<String> first = SearchHistory.add(null, "  dark  ");
        assertEquals(List.of("dark"), first);
        List<String> second = SearchHistory.add(first, "   ");
        assertEquals(List.of("dark"), second);
        assertEquals(List.of("dark"), SearchHistory.add(first, null));
        assertEquals(List.of("news", "dark"), SearchHistory.add(second, "news"));
    }

    @Test
    public void a_second_spelling_of_the_same_name_replaces_the_old_one() {
        List<String> history = new ArrayList<>(Arrays.asList("احمد", "Film", "DARK"));
        List<String> next = SearchHistory.add(history, "أحمد");
        assertEquals(3, next.size());
        assertEquals("أحمد", next.get(0));
        assertEquals("Film", next.get(1));
        assertEquals("DARK", next.get(2));
        assertEquals("احمد", SearchHistory.add(history, "  ").get(0));
    }

    @Test
    public void history_keeps_at_most_twenty_names_newest_first() {
        List<String> history = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            history = SearchHistory.add(history, "q" + i);
        }
        assertEquals(SearchHistory.MAX, history.size());
        assertEquals("q29", history.get(0));
        assertEquals("q10", history.get(19));
    }

    @Test
    public void decode_and_encode_round_trip_what_was_saved() {
        List<String> items = Arrays.asList("الحلقة", "News 24", "c#");
        String encoded = SearchHistory.encode(items);
        assertEquals(items, SearchHistory.decode(encoded));
        assertEquals(List.of("a", "b"), SearchHistory.decode(SearchHistory.encode(
                Arrays.asList(" a ", "b", "", null))));
        assertTrue(SearchHistory.decode(null).isEmpty());
        assertTrue(SearchHistory.decode("").isEmpty());
        assertTrue(SearchHistory.decode("not json").isEmpty());
    }

    @Test
    public void decode_drops_duplicates_and_names_beyond_the_cap() {
        List<String> items = new ArrayList<>();
        items.add("أحمد");
        items.add("احمد");
        for (int i = 0; i < 25; i++) {
            items.add("item " + i);
        }
        List<String> decoded = SearchHistory.decode(SearchHistory.encode(items));
        assertEquals(SearchHistory.MAX, decoded.size());
        assertEquals("أحمد", decoded.get(0));
        assertFalse(decoded.contains("احمد"));
    }
}
