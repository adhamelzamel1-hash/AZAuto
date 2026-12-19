package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ChannelOrganizerTest {
    private static IptvParser.Channel ch(String id, String name, String category, String uri) {
        return new IptvParser.Channel(id, name, category, "", uri, category);
    }

    private static List<String> names(List<IptvParser.Channel> list) {
        List<String> out = new ArrayList<>();
        for (IptvParser.Channel c : list) {
            out.add(c.name);
        }
        return out;
    }

    private static List<IptvParser.Channel> sample() {
        return new ArrayList<>(Arrays.asList(
                ch("a", "beIN 1 HD", "sports", "u://a"),
                ch("b", "beIN 1 SD", "sports", "u://b"),
                ch("c", "beIN 1 4K HEVC", "sports", "u://c"),
                ch("d", "beIN 2 HD", "sports", "u://d"),
                ch("e", "News", "news", "u://e")));
    }

    @Test
    public void defaultsChangeNothing() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals(Arrays.asList("beIN 1 HD", "beIN 1 SD", "beIN 1 4K HEVC", "beIN 2 HD", "News"),
                names(out));
        for (IptvParser.Channel c : out) {
            assertTrue(c.alternates.isEmpty());
        }
    }

    @Test
    public void hidesRenamesPinsAndOrders() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.hiddenIds.add("e");
        options.renames.put("d", "My Sports");
        options.pinnedIds.addAll(Arrays.asList("d", "c"));
        options.customOrder.addAll(Arrays.asList("a", "c"));
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals(Arrays.asList("My Sports", "beIN 1 4K HEVC", "beIN 1 HD", "beIN 1 SD"), names(out));
        assertEquals("d", out.get(0).id);

        options.showHidden = true;
        List<IptvParser.Channel> shown = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals(5, shown.size());
    }

    @Test
    public void groupsDuplicatesProviderDefaultKeepsFirst() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.groupDuplicates = true;
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals(Arrays.asList("beIN 1 HD", "beIN 2 HD", "News"), names(out));
        IptvParser.Channel primary = out.get(0);
        assertEquals("u://a", primary.uri);
        assertEquals(2, primary.alternates.size());
        assertEquals("u://c", primary.alternates.get(0));
        assertEquals("u://b", primary.alternates.get(1));
        assertTrue(out.get(1).alternates.isEmpty());
    }

    @Test
    public void groupingDisabledPreservesOriginalPlaylist() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.preferredQuality = ChannelOrganizer.PREF_AUTO;
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals(5, out.size());
        assertEquals("u://a", out.get(0).uri);
    }

    @Test
    public void automaticQualityPicksBestVariant() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.groupDuplicates = true;
        options.preferredQuality = ChannelOrganizer.PREF_AUTO;
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals("beIN 1 4K HEVC", out.get(0).name);
        assertEquals("u://c", out.get(0).uri);
        assertEquals(Arrays.asList("u://a", "u://b"), out.get(0).alternates);
    }

    @Test
    public void explicitTierAndFallbackWhenTierMissing() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.groupDuplicates = true;
        options.preferredQuality = "sd";
        assertEquals("beIN 1 SD", ChannelOrganizer.organizeChannels(sample(), options).get(0).name);

        options.preferredQuality = "fhd";
        // No FHD version exists: falls back to the best available variant.
        assertEquals("beIN 1 4K HEVC", ChannelOrganizer.organizeChannels(sample(), options).get(0).name);

        options.preferredQuality = "hd";
        assertEquals("beIN 1 HD", ChannelOrganizer.organizeChannels(sample(), options).get(0).name);
        assertEquals(2, ChannelOrganizer.organizeChannels(sample(), options).get(0).alternates.size());
    }

    @Test
    public void perChannelOverrideWinsOverProviderPreference() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.groupDuplicates = true;
        options.preferredQuality = ChannelOrganizer.PREF_AUTO;
        options.channelQuality.put("bein 1", "sd");
        assertEquals("beIN 1 SD", ChannelOrganizer.organizeChannels(sample(), options).get(0).name);
        assertEquals(Arrays.asList("u://c", "u://a"),
                ChannelOrganizer.organizeChannels(sample(), options).get(0).alternates);
    }

    @Test
    public void manualRenameSeparatesChannelFromGroup() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.groupDuplicates = true;
        options.renames.put("c", "beIN 1 4K (My copy)");
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals(4, out.size());
        assertEquals("beIN 1 HD", out.get(0).name);
        assertEquals(Collections.singletonList("u://b"), out.get(0).alternates);
        assertEquals("beIN 1 4K (My copy)", out.get(1).name);
        assertEquals("beIN 2 HD", out.get(2).name);
    }

    @Test
    public void showHiddenSkipsGroupingSoHiddenVersionsReturn() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.groupDuplicates = true;
        options.hiddenIds.add("c");
        assertEquals("beIN 1 HD", ChannelOrganizer.organizeChannels(sample(), options).get(0).name);
        assertEquals(1, ChannelOrganizer.organizeChannels(sample(), options).get(0).alternates.size());

        options.showHidden = true;
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals(5, out.size());
        assertTrue(out.get(2).alternates.isEmpty());
    }

    @Test
    public void duplicatesInDifferentCategoriesAreNotMerged() {
        List<IptvParser.Channel> list = new ArrayList<>(Arrays.asList(
                ch("a", "beIN 1 HD", "sports", "u://a"),
                ch("b", "beIN 1 SD", "backup", "u://b")));
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.groupDuplicates = true;
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(list, options);
        assertEquals(2, out.size());
        assertTrue(out.get(0).alternates.isEmpty());
        assertTrue(out.get(1).alternates.isEmpty());
    }

    @Test
    public void hiddenCategoryIsListedWhenShowingHidden() {
        List<IptvParser.Category> categories = new ArrayList<>(Arrays.asList(
                new IptvParser.Category("1", "Sports"),
                new IptvParser.Category("2", "News")));
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.hiddenCategories.add("2");
        assertEquals(1, ChannelOrganizer.organizeCategories(categories, options).size());
        options.showHidden = true;
        assertEquals(2, ChannelOrganizer.organizeCategories(categories, options).size());
    }

    @Test
    public void hiddenCategoryHidesItsChannelsUnlessShowingHidden() {
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.hiddenCategories.add("news");
        List<IptvParser.Channel> out = ChannelOrganizer.organizeChannels(sample(), options);
        assertEquals(Arrays.asList("beIN 1 HD", "beIN 1 SD", "beIN 1 4K HEVC", "beIN 2 HD"),
                names(out));
        options.showHidden = true;
        assertEquals(5, ChannelOrganizer.organizeChannels(sample(), options).size());
    }

    @Test
    public void categoriesHideRenameAndReorder() {
        List<IptvParser.Category> categories = new ArrayList<>(Arrays.asList(
                new IptvParser.Category("1", "Sports"),
                new IptvParser.Category("2", "News"),
                new IptvParser.Category("3", "Kids")));
        ChannelOrganizer.Options options = new ChannelOrganizer.Options();
        options.hiddenCategories.add("3");
        options.categoryRenames.put("2", "World News");
        options.categoryOrder.add("2");
        List<IptvParser.Category> out = ChannelOrganizer.organizeCategories(categories, options);
        assertEquals(2, out.size());
        assertEquals("2", out.get(0).id);
        assertEquals("World News", out.get(0).name);
        assertEquals("Sports", out.get(1).name);
    }
}
