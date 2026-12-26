package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.adham.drivdeck.NewsSettings.Feed;
import org.adham.drivdeck.NewsSettings.Ticker;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class NewsSettingsTest {

    @Test
    public void shippedNumbersReproduceTheTickerThatAlreadyShipped() {
        Ticker shipped = NewsSettings.ticker(100, 100, NewsSettings.COLOR_THEME, 100,
                0, NewsSettings.SEPARATOR_BULLET, false, false,
                NewsSettings.TICKER_SCROLL, true, false);
        assertEquals(1f, shipped.speed, 0f);
        assertEquals(1f, shipped.textScale, 0f);
        assertEquals(1f, shipped.background, 0f);
        assertEquals(0, shipped.spacingDp);
        assertEquals(NewsSettings.COLOR_THEME, shipped.color);
        assertFalse(shipped.showSource);
        assertFalse(shipped.showTime);
        assertFalse(shipped.rotate);
        assertTrue(shipped.enabled);
        assertFalse("the strip ships standing", shipped.bare);
    }

    /** A slider at nothing thins the glass; only the switch removes the strip it is drawn in. */
    @Test
    public void a_see_through_strip_is_still_a_strip() {
        Ticker thin = NewsSettings.ticker(100, 100, NewsSettings.COLOR_THEME, 0,
                0, NewsSettings.SEPARATOR_BULLET, false, false,
                NewsSettings.TICKER_SCROLL, true, false);
        Ticker gone = NewsSettings.ticker(100, 100, NewsSettings.COLOR_THEME, 0,
                0, NewsSettings.SEPARATOR_BULLET, false, false,
                NewsSettings.TICKER_SCROLL, true, true);
        assertEquals(0f, thin.background, 0f);
        assertFalse(thin.bare);
        assertTrue(gone.bare);
    }

    @Test
    public void aNumberOutsideTheSlidersTravelIsTreatedAsUnset() {
        Ticker broken = NewsSettings.ticker(4, 900, 40, -9, 99, 40, false, false,
                NewsSettings.TICKER_SCROLL, true, false);
        assertEquals(1f, broken.speed, 0f);
        assertEquals(1f, broken.textScale, 0f);
        assertEquals(1f, broken.background, 0f);
        assertEquals(0, broken.spacingDp);
        assertEquals(NewsSettings.COLOR_THEME, broken.color);
        assertEquals(NewsSettings.SEPARATOR_BULLET, broken.separator);
    }

    @Test
    public void aLegitimateZeroIsKeptRatherThanReplaced() {
        Ticker bare = NewsSettings.ticker(100, 100, NewsSettings.COLOR_THEME, 0,
                0, NewsSettings.SEPARATOR_NONE, false, false,
                NewsSettings.TICKER_ROTATE, false, false);
        assertEquals(0f, bare.background, 0f);
        assertEquals(NewsSettings.SEPARATOR_NONE, bare.separator);
        assertTrue(bare.rotate);
        assertFalse(bare.enabled);
    }

    @Test
    public void theShippedHeadlineIsTheTitleAndTheDotItAlreadyCarried() {
        Ticker shipped = NewsSettings.ticker(100, 100, NewsSettings.COLOR_THEME, 100,
                0, NewsSettings.SEPARATOR_BULLET, false, false,
                NewsSettings.TICKER_SCROLL, true, false);
        assertEquals("Cairo wins \u2022 ", NewsSettings.headline(
                "  Cairo wins ", "Reuters", "2 h ago", shipped));
    }

    @Test
    public void thePaperAndTheHourOnlyJoinInWhenTheyWereAskedFor() {
        Ticker withSource = NewsSettings.ticker(100, 100, NewsSettings.COLOR_THEME, 100,
                0, NewsSettings.SEPARATOR_DASH, true, false,
                NewsSettings.TICKER_SCROLL, true, false);
        assertEquals("Cairo wins \u00B7 Reuters \u2014 ",
                NewsSettings.headline("Cairo wins", "Reuters", "2 h ago", withSource));
        assertEquals("Cairo wins \u2014 ",
                NewsSettings.headline("Cairo wins", "   ", "2 h ago", withSource));

        Ticker withTime = NewsSettings.ticker(100, 100, NewsSettings.COLOR_THEME, 100,
                0, NewsSettings.SEPARATOR_ARROW, false, true,
                NewsSettings.TICKER_SCROLL, true, false);
        assertEquals("Cairo wins \u00B7 2 h ago \u2192 ",
                NewsSettings.headline("Cairo wins", "Reuters", "2 h ago", withTime));
        assertEquals("Cairo wins \u2192 ",
                NewsSettings.headline("Cairo wins", "Reuters", "", withTime));
    }

    @Test
    public void everySeparatorHasSomethingToSayAndOneOfThemSaysNothing() {
        assertEquals(" \u2022 ", NewsSettings.separatorText(NewsSettings.SEPARATOR_BULLET));
        assertEquals(" \u2014 ", NewsSettings.separatorText(NewsSettings.SEPARATOR_DASH));
        assertEquals(" \u2605 ", NewsSettings.separatorText(NewsSettings.SEPARATOR_STAR));
        assertEquals(" \u2192 ", NewsSettings.separatorText(NewsSettings.SEPARATOR_ARROW));
        assertEquals("   ", NewsSettings.separatorText(NewsSettings.SEPARATOR_NONE));
    }

    @Test
    public void wordsAreSplitTheWayAnybodyWouldTypeThem() {
        List<String> words = NewsSettings.keywords(
                " Football, transfer ; rumor\nRUMOR ,  , gossip ");
        assertEquals(Arrays.asList("football", "transfer", "rumor", "gossip"), words);
        assertTrue(NewsSettings.keywords(null).isEmpty());
        assertTrue(NewsSettings.keywords("   ").isEmpty());
    }

    @Test
    public void onlyAnAddressSomebodyCouldActuallyAskIsAFeed() {
        assertTrue(NewsSettings.isFeedUrl("https://example.com/news.atom"));
        assertTrue(NewsSettings.isFeedUrl(" http://example.com/feed "));
        assertFalse(NewsSettings.isFeedUrl(null));
        assertFalse(NewsSettings.isFeedUrl(""));
        assertFalse(NewsSettings.isFeedUrl("ftp://example.com/feed"));
        assertFalse(NewsSettings.isFeedUrl("example.com/feed"));
        assertFalse(NewsSettings.isFeedUrl("https://user:secret@example.com/feed"));
        assertFalse(NewsSettings.isFeedUrl("https://"));
    }

    @Test
    public void aSavedFeedComesBackWithItsNameAndItsAddress() {
        List<Feed> feeds = Arrays.asList(
                new Feed("Verge", "https://www.theverge.com/rss/index.xml"),
                new Feed("BBC", "https://feeds.bbci.co.uk/news/rss.xml"));
        List<Feed> again = NewsSettings.decodeFeeds(NewsSettings.encodeFeeds(feeds));
        assertEquals(2, again.size());
        assertEquals("Verge", again.get(0).name);
        assertEquals("https://www.theverge.com/rss/index.xml", again.get(0).url);
        assertEquals("BBC", again.get(1).name);
    }

    @Test
    public void separatorsCannotBreakTheStoredFeedList() {
        List<Feed> again = NewsSettings.decodeFeeds(NewsSettings.encodeFeeds(
                Collections.singletonList(
                        new Feed("A;B|C", "https://example.com/feed.xml"))));
        assertEquals(1, again.size());
        assertEquals("A,B/C", again.get(0).name);
        assertEquals("https://example.com/feed.xml", again.get(0).url);
    }

    @Test
    public void anUnreadableStoredFeedCostsOneRowAndNotTheList() {
        assertEquals(0, NewsSettings.decodeFeeds(null).size());
        assertEquals(0, NewsSettings.decodeFeeds("").size());
        assertEquals(0, NewsSettings.decodeFeeds("no address here").size());
        assertEquals(0, NewsSettings.decodeFeeds("|https://example.com/feed").size());
        assertEquals(0, NewsSettings.decodeFeeds("Name|ftp://example.com/feed").size());
        List<Feed> mixed = NewsSettings.decodeFeeds(
                "Good|https://example.com/a;Broken|;Also|not a url");
        assertEquals(1, mixed.size());
        assertEquals("Good", mixed.get(0).name);
    }

    @Test
    public void aFeedNobodyNamedIsCalledByThePlaceItComesFrom() {
        Feed named = NewsSettings.cleanFeed("  Verge  ", " https://www.theverge.com/rss/index.xml ");
        assertEquals("Verge", named.name);
        assertEquals("https://www.theverge.com/rss/index.xml", named.url);
        Feed unnamed = NewsSettings.cleanFeed("", "https://feeds.bbci.co.uk/news/rss.xml");
        assertEquals("feeds.bbci.co.uk", unnamed.name);
        assertNull(NewsSettings.cleanFeed("Broken", "example.com/feed"));
        assertEquals("example.com", NewsSettings.hostOf("example.com/feed"));
    }

    @Test
    public void theRunningOrderKeepsWhatTheUserLeftAndDropsWhatWentAway() {
        List<String> available = Arrays.asList("base", "sports", "technology", "feed:x");
        List<String> order = NewsSettings.arrange(
                Arrays.asList("technology", "gone", "base", "sports"), available);
        assertEquals(Arrays.asList("technology", "base", "sports", "feed:x"), order);
        assertEquals(available, NewsSettings.arrange(Collections.<String>emptyList(), available));
    }

    @Test
    public void movingASourceOneStepUpChangesOnlyThoseTwoPlaces() {
        List<String> order = Arrays.asList("base", "sports", "technology");
        assertEquals(Arrays.asList("sports", "base", "technology"),
                NewsSettings.move(order, 1, true));
        assertEquals(Arrays.asList("base", "technology", "sports"),
                NewsSettings.move(order, 1, false));
        assertEquals(order, NewsSettings.move(order, 0, true));
        assertEquals(order, NewsSettings.move(order, 2, false));
        assertEquals(order, NewsSettings.move(order, 9, true));
    }

    @Test
    public void aSubjectWithASectionAsksForThatSectionAndTheRestAreSearches() {
        NewsSettings.Category sports = category("sports");
        NewsSettings.Category football = category("football");
        assertEquals("https://news.google.com/rss/headlines/section/topic/SPORTS"
                        + "?hl=en&gl=US&ceid=US:en",
                NewsSettings.feedUrl(sports, "US", "en", ""));
        assertTrue(NewsSettings.feedUrl(football, "US", "en", "football")
                .startsWith("https://news.google.com/rss/search?q=football"));
        assertTrue(NewsSettings.feedUrl(football, "US", "en", "football")
                .contains("ceid=US%3Aen"));
    }

    @Test
    public void everySubjectHasANameAndASearchThatIsNotBothOrNeither() {
        for (NewsSettings.Category category : NewsSettings.CATEGORIES) {
            assertFalse(category.id.isEmpty());
            assertTrue(category.labelRes != 0);
            assertTrue("section or phrase, not both",
                    category.segment.isEmpty() != (category.queryRes == 0));
        }
        assertEquals(11, NewsSettings.CATEGORIES.size());
    }

    @Test
    public void bothLanguagesMeansArabicAndEnglishAndNeverArabicTwice() {
        assertEquals(Collections.singletonList("de"),
                NewsSettings.languagesOf(NewsSettings.LANGUAGE_APP, "de"));
        assertEquals(Collections.singletonList("ar"),
                NewsSettings.languagesOf(NewsSettings.LANGUAGE_ARABIC, "en"));
        assertEquals(Collections.singletonList("en"),
                NewsSettings.languagesOf(NewsSettings.LANGUAGE_ENGLISH, "ar"));
        assertEquals(Arrays.asList("ar", "en"),
                NewsSettings.languagesOf(NewsSettings.LANGUAGE_BOTH, "en"));
        assertEquals(Collections.singletonList("ar"),
                NewsSettings.languagesOf(NewsSettings.LANGUAGE_BOTH, "ar"));
    }

    @Test
    public void anArticleKeptForLaterComesBackWithTheWordsThatSavedIt() {
        String stored = NewsSettings.encodeSaved(Arrays.asList(
                new NewsSettings.Saved("Cairo wins", "https://example.com/a", "Reuters", 1234L),
                new NewsSettings.Saved("Held", "https://example.com/b", "", 5678L)));
        List<NewsSettings.Saved> again = NewsSettings.decodeSaved(stored);
        assertEquals(2, again.size());
        assertEquals("Cairo wins", again.get(0).title);
        assertEquals("https://example.com/a", again.get(0).link);
        assertEquals("Reuters", again.get(0).source);
        assertEquals(1234L, again.get(0).savedAtMillis);
        assertEquals(5678L, again.get(1).savedAtMillis);
    }

    @Test
    public void aStoredArticleWithoutItsWordsIsDropped() {
        assertEquals(0, NewsSettings.decodeSaved(null).size());
        assertEquals(0, NewsSettings.decodeSaved("").size());
        assertEquals(0, NewsSettings.decodeSaved("|https://example.com/a|src|1").size());
        assertEquals(0, NewsSettings.decodeSaved("Title||src|1").size());
        assertEquals(1, NewsSettings.decodeSaved("Title|https://example.com/a").size());
        assertEquals(0, NewsSettings.decodeSaved("Title|https://example.com/a|src|abc").get(0)
                .savedAtMillis);
    }

    @Test
    public void theVoiceSaysTheHeadlinesAndNoneOfTheBookkeeping() {
        List<NewsWeatherRepository.NewsItem> items = Arrays.asList(
                new NewsWeatherRepository.NewsItem("Rates held", "https://a/1", "Sky News", "14:00"),
                new NewsWeatherRepository.NewsItem("   ", "https://a/2", "B", "15:00"),
                new NewsWeatherRepository.NewsItem("Derby ends in a draw", "https://a/3", "C", ""));
        assertEquals("Rates held. Derby ends in a draw", NewsSettings.spoken(items));
        assertEquals("", NewsSettings.spoken(
                Collections.<NewsWeatherRepository.NewsItem>emptyList()));
    }

    @Test
    public void readingStopsBeforeItBecomesABulletin() {
        List<NewsWeatherRepository.NewsItem> items = new java.util.ArrayList<>();
        for (int index = 0; index < 60; index++) {
            items.add(new NewsWeatherRepository.NewsItem("Headline number " + index,
                    "https://a/" + index, "A", "14:00"));
        }
        String spoken = NewsSettings.spoken(items);
        assertTrue(spoken.startsWith("Headline number 0. Headline number 1."));
        assertTrue(spoken.length() < NewsSettings.MAX_SPOKEN_CHARS + 40);
        assertFalse(spoken.contains("Headline number 59"));
    }

    @Test
    public void onlyStyleKeysRestartTheTickerWhileItRuns() {
        for (String key : Arrays.asList("speed_percent", "text_percent", "text_color",
                "background_percent", "spacing_dp", "separator", "show_source", "show_time",
                "ticker_mode")) {
            assertTrue(key, NewsSettings.isTickerStyleKey(key));
        }
        assertTrue(NewsSettings.isTickerStyleKey(null));
        for (String key : Arrays.asList("last_shown", "read_links", "saved_articles",
                "custom_feeds", "categories", "feed_order", "blocked_keywords",
                "priority_keywords", "language_mode")) {
            assertFalse(key, NewsSettings.isTickerStyleKey(key));
        }
    }

    private static NewsSettings.Category category(String id) {
        for (NewsSettings.Category category : NewsSettings.CATEGORIES) {
            if (category.id.equals(id)) {
                return category;
            }
        }
        throw new AssertionError("no subject called " + id);
    }
}
