package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/**
 * What a display draft owes before anything is written: an untouched copy changes nothing, one switch
 * is one key, and cancelling is simply never calling commit.
 */
public final class CarDisplayDraftTest {

    private static NewsSettings.Ticker ticker(int speedPercent) {
        return NewsSettings.ticker(speedPercent, 100, NewsSettings.COLOR_THEME, 100, 0,
                NewsSettings.SEPARATOR_BULLET, false, false, NewsSettings.TICKER_SCROLL, true,
                false);
    }

    /** The same styling with the strip itself taken away, which is a wish of its own. */
    private static NewsSettings.Ticker bareTicker(boolean bare) {
        return NewsSettings.ticker(100, 100, NewsSettings.COLOR_THEME, 100, 0,
                NewsSettings.SEPARATOR_BULLET, false, false, NewsSettings.TICKER_SCROLL, true,
                bare);
    }

    private static WeatherSettings.Look look(int speedPercent) {
        return new WeatherSettings.Look(false, WeatherSettings.BACKGROUND_DEFAULT,
                speedPercent, 100, 100, 100, WeatherSettings.SCENE_AUTO);
    }

    @Test
    public void a_copy_of_the_stored_settings_changes_nothing() {
        CarDisplayDraft stored = new CarDisplayDraft();
        stored.ticker = ticker(100);
        stored.weather = look(100);
        CarDisplayDraft same = new CarDisplayDraft();
        same.ticker = ticker(100);
        same.weather = look(100);
        assertTrue(same.changedKeys(stored).isEmpty());
    }

    @Test
    public void one_card_switch_is_the_only_key_that_moves() {
        CarDisplayDraft stored = new CarDisplayDraft();
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.showTicker = false;
        assertEquals(List.of(CarDisplayDraft.TICKER), draft.changedKeys(stored));
    }

    @Test
    public void the_ticker_numbers_move_as_one_key() {
        CarDisplayDraft stored = new CarDisplayDraft();
        stored.ticker = ticker(100);
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.ticker = ticker(160);
        assertEquals(List.of(CarDisplayDraft.TICKER_STYLE), draft.changedKeys(stored));
    }

    @Test
    public void taking_the_strip_off_the_headlines_moves_the_ticker_key() {
        CarDisplayDraft stored = new CarDisplayDraft();
        stored.ticker = bareTicker(false);
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.ticker = bareTicker(true);
        assertEquals(List.of(CarDisplayDraft.TICKER_STYLE), draft.changedKeys(stored));
    }

    @Test
    public void hiding_the_ticker_card_is_not_the_same_as_restyling_it() {
        CarDisplayDraft stored = new CarDisplayDraft();
        stored.ticker = ticker(100);
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.ticker = ticker(100);
        draft.showTicker = false;
        List<String> keys = draft.changedKeys(stored);
        assertEquals(1, keys.size());
        assertEquals(CarDisplayDraft.TICKER, keys.get(0));
    }

    @Test
    public void the_weather_sliders_move_as_one_key() {
        CarDisplayDraft stored = new CarDisplayDraft();
        stored.weather = look(100);
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.weather = look(70);
        assertEquals(List.of(CarDisplayDraft.SCENE), draft.changedKeys(stored));
    }

    @Test
    public void a_missing_reading_is_no_change_at_all() {
        CarDisplayDraft stored = new CarDisplayDraft();
        CarDisplayDraft draft = new CarDisplayDraft();
        assertTrue(draft.changedKeys(stored).isEmpty());
    }

    @Test
    public void with_nothing_stored_every_key_has_to_be_written() {
        assertEquals(12, new CarDisplayDraft().changedKeys(null).size());
    }

    @Test
    public void the_clock_format_is_its_own_key() {
        CarDisplayDraft stored = new CarDisplayDraft();
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.clockFormat = CarDisplayPrefs.CLOCK_24;
        assertEquals(List.of(CarDisplayDraft.CLOCK_FORMAT), draft.changedKeys(stored));
        draft.clockFormat = CarDisplayPrefs.CLOCK_12;
        assertEquals(List.of(CarDisplayDraft.CLOCK_FORMAT), draft.changedKeys(stored));
        draft.clockFormat = CarDisplayPrefs.CLOCK_SYSTEM;
        assertTrue(draft.changedKeys(stored).isEmpty());
    }

    @Test
    public void the_startup_choice_and_the_restoring_switch_are_separate_keys() {
        CarDisplayDraft stored = new CarDisplayDraft();
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.startupDestination = CarDisplayPrefs.NEWS;
        draft.restorePrevious = true;
        List<String> keys = draft.changedKeys(stored);
        assertEquals(2, keys.size());
        assertTrue(keys.contains(CarDisplayDraft.STARTUP));
        assertTrue(keys.contains(CarDisplayDraft.RESTORE));
    }

    @Test
    public void a_switch_lands_on_the_card_it_names_and_no_other() {
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.showHero = false;
        assertCards(draft.cards(), false, true, true, true, true);
        draft = new CarDisplayDraft();
        draft.showContinue = false;
        assertCards(draft.cards(), true, false, true, true, true);
        draft = new CarDisplayDraft();
        draft.showRecent = false;
        assertCards(draft.cards(), true, true, false, true, true);
        draft = new CarDisplayDraft();
        draft.showTicker = false;
        assertCards(draft.cards(), true, true, true, false, true);
        draft = new CarDisplayDraft();
        draft.showWeather = false;
        assertCards(draft.cards(), true, true, true, true, false);
    }

    /** The preview is the dashboard, so a draft left alone has to show every card the car shows. */
    @Test
    public void an_untouched_draft_shows_the_whole_home_screen() {
        assertCards(new CarDisplayDraft().cards(), true, true, true, true, true);
    }

    private static void assertCards(CarHomeBlocks.Cards cards, boolean hero, boolean continuing,
                                    boolean recent, boolean news, boolean weather) {
        assertEquals(hero, cards.hero);
        assertEquals(continuing, cards.continuing);
        assertEquals(recent, cards.recent);
        assertEquals(news, cards.news);
        assertEquals(weather, cards.weather);
    }
}
