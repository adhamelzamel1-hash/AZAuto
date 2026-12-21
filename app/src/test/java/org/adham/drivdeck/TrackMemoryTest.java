package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What the car remembers about the audio and subtitle picks for each title. */
public final class TrackMemoryTest {

    @Test
    public void a_track_is_keyed_by_its_language_when_named_and_by_position_otherwise() {
        assertEquals("lang:ar", TrackMemory.keyFor("ar", 0));
        assertEquals("lang:eng", TrackMemory.keyFor(" ENG ", 3));
        assertEquals("idx:2", TrackMemory.keyFor(null, 2));
        assertEquals("idx:0", TrackMemory.keyFor("", 0));
        assertEquals("idx:1", TrackMemory.keyFor("english", 1));
    }

    @Test
    public void audio_and_subtitle_picks_live_side_by_side_per_title() {
        String json = "";
        json = TrackMemory.put(json, "https://example.invalid/a.m3u8", true, "lang:ar");
        json = TrackMemory.put(json, "https://example.invalid/a.m3u8", false, "lang:en");
        json = TrackMemory.put(json, "local:42", true, "idx:1");

        assertEquals("lang:ar", TrackMemory.get(json, "https://example.invalid/a.m3u8", true));
        assertEquals("lang:en", TrackMemory.get(json, "https://example.invalid/a.m3u8", false));
        assertEquals("idx:1", TrackMemory.get(json, "local:42", true));
        assertEquals("", TrackMemory.get(json, "local:42", false));
        assertEquals("", TrackMemory.get(json, "unknown", true));

        String replaced = TrackMemory.put(json, "local:42", true, TrackMemory.OFF);
        assertEquals(TrackMemory.OFF, TrackMemory.get(replaced, "local:42", true));
        assertEquals("lang:ar", TrackMemory.get(replaced, "https://example.invalid/a.m3u8", true));
    }

    @Test
    public void broken_or_missing_storage_reads_as_nothing_remembered() {
        assertEquals("", TrackMemory.get(null, "id", true));
        assertEquals("", TrackMemory.get("", "id", true));
        assertEquals("", TrackMemory.get("not json", "id", false));
        assertEquals("", TrackMemory.get("[]", "id", false));
        assertEquals("", TrackMemory.get("{}", null, true));
        assertEquals("", TrackMemory.put("", "", true, "lang:ar"));
        String recovered = TrackMemory.put("not json", "id", true, "lang:ar");
        assertEquals("lang:ar", TrackMemory.get(recovered, "id", true));
    }

    @Test
    public void the_memory_is_capped_and_keeps_the_title_just_picked() {
        String json = "";
        for (int i = 0; i < TrackMemory.MAX_ENTRIES + 40; i++) {
            json = TrackMemory.put(json, "title-" + i, true, "lang:ar");
        }
        String fresh = "title-fresh";
        json = TrackMemory.put(json, fresh, true, "lang:en");
        assertEquals("lang:en", TrackMemory.get(json, fresh, true));
        int retained = 0;
        for (int i = 0; i < TrackMemory.MAX_ENTRIES + 40; i++) {
            if (!TrackMemory.get(json, "title-" + i, true).isEmpty()) {
                retained++;
            }
        }
        assertTrue(retained <= TrackMemory.MAX_ENTRIES);
        assertTrue(retained >= TrackMemory.MAX_ENTRIES - 1);
    }
}
