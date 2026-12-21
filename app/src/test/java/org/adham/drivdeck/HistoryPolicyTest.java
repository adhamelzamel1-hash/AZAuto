package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What the viewer can change about remembering, and what stays the same when they change nothing. */
public final class HistoryPolicyTest {

    private static MediaRef ref(MediaRef.Source source, String id, long position, long duration) {
        return new MediaRef(source, "p", id, "Title " + id, "", "", duration, position,
                1_000L, false);
    }

    @Test
    public void changing_nothing_keeps_the_rules_the_app_already_had() {
        HistoryPolicy base = HistoryPolicy.standard();
        assertEquals(30, base.maxEntries);
        assertEquals("no session was ever thrown away for being short",
                0L, base.minWatchedMs);
        assertEquals(0.92f, base.completion, 0.001f);
        assertFalse("a finished film stays in the list", base.dropCompleted);
        assertTrue("the car rolls on to the next episode the way its queue always has",
                base.autoAdvance);
        assertTrue(base.isStandard());
    }

    @Test
    public void a_setting_the_picker_cannot_produce_is_pulled_back_to_a_rule_that_works() {
        HistoryPolicy tiny = HistoryPolicy.of(0, -5_000L, 0f, true, true);
        assertEquals(HistoryPolicy.SMALLEST_HISTORY, tiny.maxEntries);
        assertEquals(0L, tiny.minWatchedMs);
        assertEquals(MediaRef.DEFAULT_COMPLETION, tiny.completion, 0.001f);
        assertTrue(tiny.dropCompleted);
        assertTrue(tiny.autoAdvance);

        assertEquals("a history longer than the app will hold is cut down",
                HistoryPolicy.LARGEST_HISTORY, HistoryPolicy.of(9_999, 1L, 0.5f,
                        false, false).maxEntries);
        assertEquals("a threshold past the end of the item still means the end",
                MediaRef.DEFAULT_COMPLETION, HistoryPolicy.of(10, 1L, 3f, false, false).completion,
                0.001f);
    }

    @Test
    public void a_short_tap_is_kept_until_the_viewer_asks_for_it_to_be_ignored() {
        HistoryPolicy base = HistoryPolicy.standard();
        assertTrue("nothing was ever dropped for being brief",
                base.worthRecording(2_000L, 0.001f, false));

        HistoryPolicy tidy = HistoryPolicy.of(30, HistoryPolicy.SUGGESTED_MIN_WATCHED_MS,
                0.9f, false, false);
        assertFalse("a two second tap is a mistake, not a session",
                tidy.worthRecording(2_000L, 0.001f, false));
        assertTrue("a jump to the middle counts even when the player was open a moment",
                tidy.worthRecording(2_000L, 0.5f, false));
        assertTrue(tidy.worthRecording(HistoryPolicy.SUGGESTED_MIN_WATCHED_MS, 0f, false));
        assertTrue("finishing counts however briefly", tidy.worthRecording(0L, 0f, true));

        HistoryPolicy patient = HistoryPolicy.of(30, 60_000L, 0.9f, false, false);
        assertFalse("the viewer asked to ignore anything under a minute",
                patient.worthRecording(30_000L, 0f, false));
        assertTrue(patient.worthRecording(60_000L, 0f, false));
    }

    @Test
    public void the_line_where_a_film_counts_as_finished_is_the_viewers_to_draw() {
        assertTrue(HistoryPolicy.of(30, 0L, 0.5f, false, false).isCompleted(0.6f));
        assertFalse("the usual line is higher than that", HistoryPolicy.standard().isCompleted(0.6f));
        assertTrue(HistoryPolicy.standard().isCompleted(0.95f));
    }

    @Test
    public void watching_something_again_lifts_it_instead_of_writing_it_twice() {
        List<MediaRef> rows = new ArrayList<>(Arrays.asList(
                ref(MediaRef.Source.MOVIE, "a", 400L, 1_000L),
                ref(MediaRef.Source.EPISODE, "b", 100L, 1_000L)));
        MediaRef again = ref(MediaRef.Source.MOVIE, "a", 700L, 1_000L);

        List<MediaRef> out = HistoryPolicy.standard().touched(rows, again);
        assertEquals(2, out.size());
        assertEquals("a", out.get(0).mediaId);
        assertEquals("the newer position is the one kept", 700L, out.get(0).positionMs);
        assertEquals("b", out.get(1).mediaId);
    }

    @Test
    public void a_row_only_counts_as_finished_once_it_crosses_the_drawn_line() {
        MediaRef nearly = ref(MediaRef.Source.EPISODE, "a", 950L, 1_000L);
        List<MediaRef> kept = HistoryPolicy.of(30, 0L, 0.9f, false, false)
                .touched(new ArrayList<>(), nearly);
        assertTrue(kept.get(0).completed);

        MediaRef halfway = ref(MediaRef.Source.EPISODE, "b", 500L, 1_000L);
        List<MediaRef> loose = HistoryPolicy.of(30, 0L, 0.4f, false, false)
                .touched(new ArrayList<>(), halfway);
        assertTrue("a low line means it is already over", loose.get(0).completed);
    }

    @Test
    public void finished_rows_can_be_cleared_away_without_touching_anything_else() {
        MediaRef done = ref(MediaRef.Source.MOVIE, "done", 1_000L, 1_000L).withCompleted(true);
        MediaRef open = ref(MediaRef.Source.MOVIE, "open", 300L, 1_000L);
        List<MediaRef> rows = Arrays.asList(done, open);

        assertEquals(2, HistoryPolicy.standard().kept(rows).size());
        List<MediaRef> tidy = HistoryPolicy.of(30, 0L, 0.9f, true, false).kept(rows);
        assertEquals(1, tidy.size());
        assertEquals("open", tidy.get(0).mediaId);
    }

    @Test
    public void a_short_history_only_forgets_the_oldest_rows() {
        List<MediaRef> rows = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            rows.add(ref(MediaRef.Source.EPISODE, "e" + i, 300L, 1_000L));
        }
        List<MediaRef> kept = HistoryPolicy.of(5, 0L, 0.9f, false, false).kept(rows);
        assertEquals(5, kept.size());
        assertEquals("the newest stay", "e0", kept.get(0).mediaId);
        assertEquals("e4", kept.get(4).mediaId);
    }

    @Test
    public void nothing_is_lost_when_there_is_nothing_to_record() {
        List<MediaRef> out = HistoryPolicy.standard().touched(null, null);
        assertTrue(out.isEmpty());
        assertTrue(HistoryPolicy.standard().kept(null).isEmpty());
    }
}
