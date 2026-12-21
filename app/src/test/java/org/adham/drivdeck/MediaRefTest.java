package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The maths and the round-trip of the shared reference model, checked without a screen. */
public final class MediaRefTest {

    private static MediaRef ref(MediaRef.Source source, String provider, String media,
                                long duration, long position, long watchedAt, boolean done) {
        return new MediaRef(source, provider, media, "Title", "Subtitle", "",
                duration, position, watchedAt, done);
    }

    @Test
    public void theKeyIsStableAcrossRenamesAndCarriesTheProviderApart() {
        assertEquals("MOVIE:p1:m7", MediaRef.keyFor(MediaRef.Source.MOVIE, "p1", "m7"));
        assertEquals("MOVIE:p1:m7", ref(MediaRef.Source.MOVIE, "p1", "m7",
                0, 0, 0, false).key());
        assertFalse("the same media id under two providers is two items",
                MediaRef.keyFor(MediaRef.Source.MOVIE, "p1", "m7")
                        .equals(MediaRef.keyFor(MediaRef.Source.MOVIE, "p2", "m7")));
        assertFalse("an episode and a movie are never the same row",
                MediaRef.keyFor(MediaRef.Source.EPISODE, "p1", "m7")
                        .equals(MediaRef.keyFor(MediaRef.Source.MOVIE, "p1", "m7")));
    }

    @Test
    public void aMissingProviderOrTitleNeverProducesANullField() {
        MediaRef bare = new MediaRef(MediaRef.Source.YOUTUBE, null, null, null, null, null,
                -5, -10, -1, false);
        assertEquals("", bare.providerId);
        assertEquals("", bare.mediaId);
        assertEquals("", bare.title);
        assertEquals(0L, bare.durationMs);
        assertEquals(0L, bare.positionMs);
        assertEquals(0L, bare.lastWatchedAt);
    }

    @Test
    public void progressIsOnlyMeaningfulWhenTheRuntimeIsKnown() {
        assertEquals(0.25f, MediaRef.fractionOf(25_000L, 100_000L), 0.0001f);
        assertEquals("an unknown length cannot be measured", 0f,
                MediaRef.fractionOf(30_000L, 0L), 0.0001f);
        assertEquals("a negative length cannot be measured", 0f,
                MediaRef.fractionOf(30_000L, -1L), 0.0001f);
        assertEquals("nothing watched yet", 0f, MediaRef.fractionOf(0L, 100L), 0.0001f);
        assertEquals("clamped to the end", 1f, MediaRef.fractionOf(900L, 100L), 0.0001f);
    }

    @Test
    public void anItemCountsAsFinishedOnceItPassesTheThresholdTheUserChose() {
        assertTrue(MediaRef.completedAt(0.95f, 0.9f));
        assertFalse(MediaRef.completedAt(0.85f, 0.9f));
        assertEquals("a nonsense threshold falls back to the default",
                MediaRef.completedAt(0.93f, 0f), MediaRef.completedAt(0.93f,
                        MediaRef.DEFAULT_COMPLETION));
        assertTrue(MediaRef.completedAt(0.99f, -3f));
    }

    @Test
    public void onlyAMiddleOfTheItemIsWorthResuming() {
        assertTrue(MediaRef.resumableAt(0.4f, false));
        assertFalse("barely opened", MediaRef.resumableAt(0.005f, false));
        assertFalse("only the tail is left", MediaRef.resumableAt(0.99f, false));
        assertFalse("finished is finished", MediaRef.resumableAt(0.5f, true));
    }

    @Test
    public void aTwoSecondAccidentalTapIsNotRemembered() {
        assertFalse(MediaRef.worthRecording(2_000L, 0.001f, false));
        assertTrue("the same tap on a long item is still nothing",
                MediaRef.worthRecording(2_000L, 0.02f, false));
        assertTrue(MediaRef.worthRecording(MediaRef.MIN_WATCHED_MILLIS, 0f, false));
        assertTrue(MediaRef.worthRecording(0L, 0f, true));
    }

    @Test
    public void aLiveChannelNeverOffersAResumePoint() {
        assertFalse(ref(MediaRef.Source.LIVE, "p", "c", 100L, 60L, 1L, false).isResumable());
        assertTrue(ref(MediaRef.Source.LIVE, "p", "c", 100L, 60L, 1L, false).isLive());
        assertFalse(ref(MediaRef.Source.EPISODE, "p", "c", 100L, 60L, 1L, false).isLive());
    }

    @Test
    public void aFinishedSessionKeepsTheNameItAlreadyHadWhenTheNewOneKnowsLess() {
        MediaRef before = ref(MediaRef.Source.EPISODE, "p", "e1", 1000L, 400L, 10L, false);
        MediaRef after = MediaRef.after(before, MediaRef.Source.EPISODE, "p", "e1",
                "  ", "", "art.jpg", 950L, 1000L, 20L, 0.9f);
        assertEquals("Title", after.title);
        assertEquals("Subtitle", after.subtitle);
        assertEquals("art.jpg", after.thumbnail);
        assertEquals(950L, after.positionMs);
        assertEquals("the later session wins", 20L, after.lastWatchedAt);
        assertTrue(after.completed);
    }

    @Test
    public void aFirstEverSessionBecomesTheRowRatherThanBeingMergedWithNothing() {
        MediaRef first = MediaRef.after(null, MediaRef.Source.DOWNLOAD, "", "d9",
                "Rooftop", "2026", "", 30_000L, 60_000L, 5L, 0.9f);
        assertEquals("DOWNLOAD::d9", first.key());
        assertEquals(0.5f, first.fraction(), 0.0001f);
        assertFalse(first.completed);
    }

    @Test
    public void aRowSurvivesBeingWrittenAndReadBack() throws Exception {
        MediaRef original = ref(MediaRef.Source.YOUTUBE, "", "dQw4w9WgXcQ", 212_000L, 90_000L,
                1_700_000_000_000L, false);
        MediaRef read = MediaRef.fromJson(original.toJson());
        assertEquals(original.key(), read.key());
        assertEquals(MediaRef.Source.YOUTUBE, read.source);
        assertEquals("dQw4w9WgXcQ", read.mediaId);
        assertEquals(212_000L, read.durationMs);
        assertEquals(90_000L, read.positionMs);
        assertEquals(1_700_000_000_000L, read.lastWatchedAt);
        assertFalse(read.completed);
    }

    @Test
    public void aRowFromAnOlderBuildStillReadsAndOnlyTheWholeListIsLostTogether() {
        List<MediaRef> refs = MediaRef.decode("[{\"source\":\"MOVIE\",\"provider\":\"p\","
                + "\"media\":\"a\",\"title\":\"A\",\"duration\":100,\"position\":50},"
                + "{\"not_even_close\":true},"
                + "{\"key\":\"EPISODE:p:e\",\"title\":\"from the old key\"}]");
        assertEquals("the bad row is skipped, the good ones stay", 2, refs.size());
        assertEquals(0.5f, refs.get(0).fraction(), 0.0001f);
        assertEquals("EPISODE", refs.get(1).source.name());
        assertEquals("p", refs.get(1).providerId);
        assertEquals("e", refs.get(1).mediaId);
        assertEquals(new ArrayList<MediaRef>(), MediaRef.decode("this is not json"));
        assertEquals(new ArrayList<MediaRef>(), MediaRef.decode(null));
        assertEquals(new ArrayList<MediaRef>(), MediaRef.decode("  "));
    }

    @Test
    public void anUnknownSourceFromAFutureBuildDegradesInsteadOfCrashing() {
        List<MediaRef> refs = MediaRef.decode("[{\"source\":\"HOLOGRAM\",\"media\":\"x\"}]");
        assertEquals(1, refs.size());
        assertEquals(MediaRef.Source.MOVIE, refs.get(0).source);
    }

    @Test
    public void theWholeLibraryRoundTripsThroughOneString() {
        List<MediaRef> before = Arrays.asList(
                ref(MediaRef.Source.LIVE, "p", "c1", 0L, 0L, 3L, false),
                ref(MediaRef.Source.EPISODE, "p", "e1", 100L, 100L, 2L, true));
        List<MediaRef> after = MediaRef.decode(MediaRef.encode(before));
        assertEquals(2, after.size());
        assertEquals(before.get(0).key(), after.get(0).key());
        assertTrue(after.get(1).completed);
    }

    @Test
    public void replayingSomethingLiftsItToTheTopInsteadOfAddingACopy() {
        List<MediaRef> rows = new ArrayList<>();
        rows.add(ref(MediaRef.Source.MOVIE, "p", "old", 100L, 10L, 1L, false));
        rows.add(ref(MediaRef.Source.MOVIE, "p", "new", 100L, 10L, 5L, false));
        rows.add(ref(MediaRef.Source.MOVIE, "p", "old", 100L, 80L, 9L, false));

        List<MediaRef> sorted = MediaRef.sorted(rows);
        assertEquals(2, sorted.size());
        assertEquals("p:old is the most recent", "MOVIE:p:old", sorted.get(0).key());
        assertEquals("and it carries the later position", 80L, sorted.get(0).positionMs);
        assertEquals("MOVIE:p:new", sorted.get(1).key());
    }

    @Test
    public void markingAnItemWatchedPushesThePositionToTheEnd() {
        MediaRef half = ref(MediaRef.Source.MOVIE, "p", "m", 200L, 100L, 1L, false);
        MediaRef done = half.withCompleted(true);
        assertTrue(done.completed);
        assertEquals(200L, done.positionMs);
        assertEquals(1f, done.fraction(), 0.0001f);
        assertFalse(done.isResumable());
    }

    @Test
    public void seekingToAPlaceRecomputesProgressAndTheMomentItWasSeen() {
        MediaRef row = ref(MediaRef.Source.EPISODE, "p", "e", 100L, 10L, 1L, false);
        MediaRef moved = row.withPosition(99L, 100L, 40L);
        assertEquals(40L, moved.lastWatchedAt);
        assertTrue("past the threshold it is finished", moved.completed);
        assertNotNull(moved.key());
        assertEquals("EPISODE:p:e", moved.key());
    }
}
