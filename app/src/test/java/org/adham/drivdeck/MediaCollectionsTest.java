package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Shelves a viewer names themselves, holding any mix of sources without owning the media. */
public final class MediaCollectionsTest {

    private static List<MediaCollections.Group> oneShelf() {
        return MediaCollections.create(null, "c1", "Football");
    }

    @Test
    public void a_new_shelf_starts_empty_and_keeps_the_name_it_was_given() {
        List<MediaCollections.Group> groups = MediaCollections.create(null, "c1", "  Kids  ");
        assertEquals(1, groups.size());
        assertEquals("Kids", groups.get(0).name);
        assertTrue(groups.get(0).keys.isEmpty());
        assertEquals(0, MediaCollections.indexOf(groups, "c1"));
        assertEquals(-1, MediaCollections.indexOf(groups, "nope"));
    }

    @Test
    public void a_shelf_needs_a_name_and_a_second_shelf_cannot_take_an_used_one() {
        assertTrue(MediaCollections.create(null, "c1", "   ").isEmpty());
        assertTrue(MediaCollections.create(null, "", "Kids").isEmpty());

        List<MediaCollections.Group> two = MediaCollections.create(oneShelf(), "c2", "Kids");
        assertEquals(2, two.size());
        assertEquals("a name differing only in capitals is still the same shelf",
                two.size(), MediaCollections.create(two, "c3", "KIDS").size());
        assertEquals("the same identity never appears twice",
                2, MediaCollections.create(two, "c2", "Other").size());
    }

    @Test
    public void an_item_added_twice_is_still_listed_once() {
        List<MediaCollections.Group> groups = MediaCollections.addKey(oneShelf(), "c1", "MOVIE:p:a");
        groups = MediaCollections.addKey(groups, "c1", "MOVIE:p:a");
        assertEquals(1, MediaCollections.keysOf(groups, "c1").size());
        assertTrue(MediaCollections.holds(groups, "c1", "MOVIE:p:a"));
    }

    @Test
    public void a_shelf_holds_a_live_channel_and_an_episode_and_a_download_together() {
        List<MediaCollections.Group> groups = oneShelf();
        groups = MediaCollections.addKey(groups, "c1", MediaRef.keyFor(MediaRef.Source.LIVE, "p", "ch1"));
        groups = MediaCollections.addKey(groups, "c1", MediaRef.keyFor(MediaRef.Source.EPISODE, "p", "s2e4"));
        groups = MediaCollections.addKey(groups, "c1", MediaRef.keyFor(MediaRef.Source.DOWNLOAD, "", "d1"));
        assertEquals(3, MediaCollections.keysOf(groups, "c1").size());
        assertEquals("LIVE:p:ch1", MediaCollections.keysOf(groups, "c1").get(0));
        assertEquals("DOWNLOAD::d1", MediaCollections.keysOf(groups, "c1").get(2));
    }

    @Test
    public void the_same_item_can_sit_in_two_shelves_at_once() {
        List<MediaCollections.Group> groups = MediaCollections.create(oneShelf(), "c2", "Watch later");
        groups = MediaCollections.addKey(groups, "c1", "MOVIE:p:a");
        groups = MediaCollections.addKey(groups, "c2", "MOVIE:p:a");
        assertEquals(2, MediaCollections.containing(groups, "MOVIE:p:a").size());
        assertTrue(MediaCollections.holds(groups, "c1", "MOVIE:p:a"));
        assertTrue(MediaCollections.holds(groups, "c2", "MOVIE:p:a"));
    }

    @Test
    public void taking_an_item_out_of_a_shelf_leaves_the_other_shelf_and_the_item_alone() {
        List<MediaCollections.Group> groups = MediaCollections.create(oneShelf(), "c2", "Watch later");
        groups = MediaCollections.addKey(groups, "c1", "MOVIE:p:a");
        groups = MediaCollections.addKey(groups, "c2", "MOVIE:p:a");

        groups = MediaCollections.removeKey(groups, "c1", "MOVIE:p:a");
        assertTrue(MediaCollections.keysOf(groups, "c1").isEmpty());
        assertEquals("the other shelf still holds it", 1,
                MediaCollections.keysOf(groups, "c2").size());
        assertFalse(MediaCollections.holds(groups, "c1", "MOVIE:p:a"));
    }

    @Test
    public void deleting_a_shelf_deletes_the_list_and_nothing_the_list_points_at() {
        List<MediaCollections.Group> groups = MediaCollections.create(oneShelf(), "c2", "Watch later");
        groups = MediaCollections.addKey(groups, "c1", "MOVIE:p:a");
        groups = MediaCollections.addKey(groups, "c2", "MOVIE:p:a");

        groups = MediaCollections.delete(groups, "c1");
        assertEquals(1, groups.size());
        assertEquals("c2", groups.get(0).id);
        assertEquals("the other shelf kept its copy of the identity",
                1, MediaCollections.keysOf(groups, "c2").size());
        assertNull(MediaCollections.find(groups, "c1"));
    }

    @Test
    public void moving_an_item_between_shelves_leaves_it_in_exactly_one_place() {
        List<MediaCollections.Group> groups = MediaCollections.create(oneShelf(), "c2", "Kids");
        groups = MediaCollections.addKey(groups, "c1", "EPISODE:p:a");
        groups = MediaCollections.moveKey(groups, "c1", "c2", "EPISODE:p:a");
        assertTrue(MediaCollections.keysOf(groups, "c1").isEmpty());
        assertEquals(Arrays.asList("EPISODE:p:a"), MediaCollections.keysOf(groups, "c2"));

        assertEquals("a shelf that does not exist moves nothing",
                groups.size(), MediaCollections.moveKey(groups, "c1", "ghost", "EPISODE:p:a").size());
    }

    @Test
    public void a_shelf_survives_a_save_and_a_reload_with_its_order_intact() {
        List<MediaCollections.Group> groups = oneShelf();
        groups = MediaCollections.addKey(groups, "c1", "MOVIE:p:a");
        groups = MediaCollections.addKey(groups, "c1", "LIVE:p:b");
        groups = MediaCollections.create(groups, "c2", "Music");

        List<MediaCollections.Group> back = MediaCollections.decode(
                MediaCollections.encode(groups));
        assertEquals(2, back.size());
        assertEquals("Football", back.get(0).name);
        assertEquals(Arrays.asList("MOVIE:p:a", "LIVE:p:b"), back.get(0).keys);
        assertEquals("Music", back.get(1).name);
        assertTrue(back.get(1).keys.isEmpty());
    }

    @Test
    public void a_broken_file_costs_one_shelf_instead_of_all_of_them() {
        List<MediaCollections.Group> back = MediaCollections.decode(
                "[{\"id\":\"c1\",\"name\":\"Kids\",\"keys\":[\"MOVIE:p:a\"]},"
                        + "{\"id\":\"c2\"},{\"id\":\"c1\",\"name\":\"Twin\",\"keys\":[]},"
                        + "{\"id\":\"c3\",\"name\":\"  \"},\"junk\"]");
        assertEquals(1, back.size());
        assertEquals("c1", back.get(0).id);

        assertTrue(MediaCollections.decode(null).isEmpty());
        assertTrue(MediaCollections.decode("").isEmpty());
        assertTrue(MediaCollections.decode("not json").isEmpty());
        assertEquals("[]", MediaCollections.encode(null));
    }

    @Test
    public void renaming_a_shelf_never_hands_one_name_to_two_shelves() {
        List<MediaCollections.Group> groups = MediaCollections.create(oneShelf(), "c2", "Kids");
        groups = MediaCollections.rename(groups, "c2", "Family");
        assertEquals("Family", MediaCollections.find(groups, "c2").name);

        assertEquals("that name belongs to the other shelf already",
                "Family", MediaCollections.rename(groups, "c2", "FOOTBALL").get(1).name);
        assertEquals("an empty name is not a name",
                "Family", MediaCollections.rename(groups, "c2", "  ").get(1).name);
        assertEquals(groups.size(), MediaCollections.rename(groups, "ghost", "New").size());
    }

    @Test
    public void an_item_that_stopped_existing_leaves_the_shelves_but_not_the_shelves() {
        List<MediaCollections.Group> groups = MediaCollections.create(oneShelf(), "c2", "Kids");
        groups = MediaCollections.addKey(groups, "c1", "MOVIE:p:gone");
        groups = MediaCollections.addKey(groups, "c2", "MOVIE:p:gone");
        groups = MediaCollections.addKey(groups, "c2", "MOVIE:p:kept");

        groups = MediaCollections.forget(groups, "MOVIE:p:gone");
        assertEquals(2, groups.size());
        assertTrue(MediaCollections.keysOf(groups, "c1").isEmpty());
        assertEquals(Arrays.asList("MOVIE:p:kept"), MediaCollections.keysOf(groups, "c2"));
    }

    @Test
    public void a_shelf_stops_gathering_when_it_is_far_too_big() {
        List<MediaCollections.Group> groups = oneShelf();
        for (int i = 0; i < MediaCollections.MAX_KEYS + 20; i++) {
            groups = MediaCollections.addKey(groups, "c1", "MOVIE:p:" + i);
        }
        assertEquals(MediaCollections.MAX_KEYS, MediaCollections.keysOf(groups, "c1").size());
    }

    @Test
    public void an_unknown_shelf_answers_nothing_instead_of_failing() {
        List<MediaCollections.Group> groups = oneShelf();
        assertTrue(MediaCollections.keysOf(groups, "ghost").isEmpty());
        assertFalse(MediaCollections.holds(groups, "ghost", "MOVIE:p:a"));
        assertFalse(MediaCollections.holds(groups, "c1", null));
        assertTrue(MediaCollections.containing(groups, "").isEmpty());
        assertEquals(groups.size(), MediaCollections.addKey(groups, "ghost", "MOVIE:p:a").size());
        assertEquals(groups.size(), MediaCollections.removeKey(groups, "ghost", "MOVIE:p:a").size());
        assertNotNull(MediaCollections.newId());
        assertFalse(MediaCollections.newId().equals(MediaCollections.newId()));
    }
}
