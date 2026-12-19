package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class FavouriteGroupsTest {
    private static List<FavouriteGroups.Group> twoGroups() {
        List<FavouriteGroups.Group> groups = new ArrayList<>();
        groups = FavouriteGroups.create(groups, "g1", "Sports");
        groups = FavouriteGroups.create(groups, "g2", "News");
        return groups;
    }

    private static List<String> names(List<FavouriteGroups.Group> groups) {
        List<String> out = new ArrayList<>();
        for (FavouriteGroups.Group group : groups) {
            out.add(group.name);
        }
        return out;
    }

    private static IptvRepository.Favourite fav(String sourceId, String mediaId, String title) {
        return new IptvRepository.Favourite(sourceId, "S", mediaId, title, "Live", "u://" + mediaId);
    }

    @Test
    public void createRejectsBlankAndDuplicateIds() {
        List<FavouriteGroups.Group> groups = FavouriteGroups.create(new ArrayList<>(), "g1", "  ");
        assertTrue(groups.isEmpty());
        groups = FavouriteGroups.create(groups, "g1", "Sports");
        assertEquals(1, groups.size());
        assertEquals("Sports", groups.get(0).name);
        groups = FavouriteGroups.create(groups, "g1", "Other");
        assertEquals(1, groups.size());
        assertEquals("Sports", groups.get(0).name);
    }

    @Test
    public void renameKeepsIdAndMembers() {
        List<FavouriteGroups.Group> groups = FavouriteGroups.addKey(twoGroups(), "g1", "s|1");
        groups = FavouriteGroups.rename(groups, "g1", "  Movies ");
        assertEquals("Movies", groups.get(0).name);
        assertEquals("g1", groups.get(0).id);
        assertEquals(Arrays.asList("s|1"), groups.get(0).keys);
        assertEquals("News", groups.get(1).name);
        groups = FavouriteGroups.rename(groups, "g1", "   ");
        assertEquals("Movies", groups.get(0).name);
    }

    @Test
    public void deleteRemovesOnlyTheGroup() {
        List<FavouriteGroups.Group> groups = FavouriteGroups.addKey(twoGroups(), "g1", "s|1");
        groups = FavouriteGroups.addKey(groups, "g2", "s|1");
        List<FavouriteGroups.Group> after = FavouriteGroups.delete(groups, "g1");
        assertEquals(Arrays.asList("News"), names(after));
        assertEquals(Arrays.asList("s|1"), after.get(0).keys);
        assertEquals(2, groups.size());
        assertNull(FavouriteGroups.find(FavouriteGroups.delete(groups, "missing"), "missing"));
    }

    @Test
    public void moveReordersWithinBounds() {
        List<FavouriteGroups.Group> groups = twoGroups();
        groups = FavouriteGroups.create(groups, "g3", "Kids");
        assertEquals(Arrays.asList("News", "Sports", "Kids"),
                names(FavouriteGroups.move(groups, "g1", 1)));
        assertEquals(Arrays.asList("Kids", "Sports", "News"),
                names(FavouriteGroups.move(groups, "g3", -2)));
        assertEquals(Arrays.asList("Sports", "News", "Kids"),
                names(FavouriteGroups.move(groups, "g1", -1)));
        assertEquals(Arrays.asList("Sports", "News", "Kids"),
                names(FavouriteGroups.move(groups, "g3", 1)));
    }

    @Test
    public void channelCanBelongToMultipleGroups() {
        List<FavouriteGroups.Group> groups = twoGroups();
        groups = FavouriteGroups.addKey(groups, "g1", "s|1");
        groups = FavouriteGroups.addKey(groups, "g2", "s|1");
        groups = FavouriteGroups.addKey(groups, "g2", "s|1");
        assertEquals(Arrays.asList("s|1"), groups.get(0).keys);
        assertEquals(Arrays.asList("s|1"), groups.get(1).keys);
        assertEquals(2, FavouriteGroups.groupsContaining(groups, "s|1").size());
    }

    @Test
    public void removeAndMoveChannelBetweenGroups() {
        List<FavouriteGroups.Group> groups = FavouriteGroups.addKey(twoGroups(), "g1", "s|1");
        groups = FavouriteGroups.addKey(groups, "g1", "s|2");
        groups = FavouriteGroups.moveKey(groups, "g1", "g2", "s|1");
        assertEquals(Arrays.asList("s|2"), groups.get(0).keys);
        assertEquals(Arrays.asList("s|1"), groups.get(1).keys);
        groups = FavouriteGroups.removeKey(groups, "g1", "s|2");
        assertTrue(groups.get(0).keys.isEmpty());
        assertEquals(Arrays.asList("s|1"), groups.get(1).keys);
        groups = FavouriteGroups.moveKey(groups, "g1", "g1", "s|1");
        assertEquals(Arrays.asList("s|1"), groups.get(1).keys);
    }

    @Test
    public void newIdIsStableAndUnique() {
        String first = FavouriteGroups.newId();
        String second = FavouriteGroups.newId();
        assertNotNull(first);
        assertTrue(first.startsWith("g"));
        assertTrue(!first.equals(second));
    }

    @Test
    public void encodeDecodeRoundTripAndBadInput() {
        List<FavouriteGroups.Group> groups = FavouriteGroups.addKey(twoGroups(), "g2", "s|9");
        List<FavouriteGroups.Group> restored =
                FavouriteGroups.decode(FavouriteGroups.encode(groups));
        assertEquals(Arrays.asList("Sports", "News"), names(restored));
        assertEquals("g2", restored.get(1).id);
        assertEquals(Arrays.asList("s|9"), restored.get(1).keys);
        assertTrue(FavouriteGroups.decode(null).isEmpty());
        assertTrue(FavouriteGroups.decode("not json").isEmpty());
        assertTrue(FavouriteGroups.decode("[{\"id\":\"\",\"name\":\"x\"},{\"id\":\"a\",\"name\":\"\"}]")
                .isEmpty());
    }

    @Test
    public void membersKeepFavouriteOrderAndHandleUnknownGroup() {
        List<IptvRepository.Favourite> favourites = Arrays.asList(
                fav("s", "1", "One"), fav("s", "2", "Two"), fav("t", "3", "Three"));
        List<FavouriteGroups.Group> groups = FavouriteGroups.addKey(twoGroups(), "g1", "t|3");
        groups = FavouriteGroups.addKey(groups, "g1", "s|1");
        List<IptvRepository.Favourite> members = FavouriteGroups.members(favourites,
                FavouriteGroups.keysOf(groups, "g1"));
        assertEquals(2, members.size());
        assertEquals("One", members.get(0).title);
        assertEquals("Three", members.get(1).title);
        assertTrue(FavouriteGroups.keysOf(groups, "missing").isEmpty());
        assertTrue(FavouriteGroups.members(favourites, new ArrayList<>()).isEmpty());
    }

    @Test
    public void removeKeyEverywherePrunesAllGroups() {
        List<FavouriteGroups.Group> groups = twoGroups();
        groups = FavouriteGroups.addKey(groups, "g1", "s|1");
        groups = FavouriteGroups.addKey(groups, "g2", "s|1");
        groups = FavouriteGroups.addKey(groups, "g2", "s|2");
        groups = FavouriteGroups.removeKeyEverywhere(groups, "s|1");
        assertTrue(groups.get(0).keys.isEmpty());
        assertEquals(Arrays.asList("s|2"), groups.get(1).keys);
    }
}
