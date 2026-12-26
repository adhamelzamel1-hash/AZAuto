package org.adham.drivdeck;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * A candidate set of car display choices, held in memory while the preview is being judged. It starts
 * as a copy of what is stored, and only the keys that were actually moved are written back, so
 * applying a draft cannot wake a screen that was never changed and cancelling can leave the stored
 * settings exactly as they were.
 */
final class CarDisplayDraft {
    static final String WEATHER = "weather_card";
    static final String TICKER = "ticker_card";
    static final String HERO = "hero_card";
    static final String CONTINUE = "continue_card";
    static final String RECENT = "recent_card";
    static final String ARRANGED = "arranged";
    static final String CLOCK = "clock";
    static final String SCENE = "scene";
    static final String TICKER_STYLE = "ticker_style";
    static final String STARTUP = "startup";
    static final String RESTORE = "restore";
    static final String CLOCK_FORMAT = "clock_format";

    boolean showWeather = true;
    boolean showTicker = true;
    boolean showHero = true;
    boolean showContinue = true;
    boolean showRecent = true;
    boolean arranged;
    int clockStyle = CarClockView.STYLE_ANALOG;
    WeatherSettings.Look weather;
    NewsSettings.Ticker ticker;
    String startupDestination = CarDisplayPrefs.HOME;
    boolean restorePrevious;
    String clockFormat = CarDisplayPrefs.CLOCK_SYSTEM;

    /** Exactly what the head unit is following right now. */
    static CarDisplayDraft capture(Context context) {
        CarDisplayDraft draft = new CarDisplayDraft();
        draft.showWeather = CarHomeCards.shown(context, CarHomeCards.WEATHER);
        draft.showTicker = CarHomeCards.shown(context, CarHomeCards.NEWS);
        draft.showHero = CarHomeCards.shown(context, CarHomeCards.HERO);
        draft.showContinue = CarHomeCards.shown(context, CarHomeCards.CONTINUE);
        draft.showRecent = CarHomeCards.shown(context, CarHomeCards.RECENT);
        draft.arranged = CarHomeLayout.enabled(context);
        draft.clockStyle = CarClockView.style(context);
        draft.weather = WeatherSettings.look(context);
        draft.ticker = NewsSettings.ticker(context);
        draft.startupDestination = CarDisplayPrefs.startupDestination(context);
        draft.restorePrevious = CarDisplayPrefs.restorePrevious(context);
        draft.clockFormat = CarDisplayPrefs.clockFormat(context);
        return draft;
    }

    /**
     * The keys whose value moved. This is the whole apply decision: a key that is not here is never
     * written, so an untouched setting keeps its file entry and its listeners stay asleep.
     */
    List<String> changedKeys(CarDisplayDraft before) {
        List<String> changed = new ArrayList<>();
        if (before == null) {
            changed.add(WEATHER);
            changed.add(TICKER);
            changed.add(HERO);
            changed.add(CONTINUE);
            changed.add(RECENT);
            changed.add(ARRANGED);
            changed.add(CLOCK);
            changed.add(SCENE);
            changed.add(TICKER_STYLE);
            changed.add(STARTUP);
            changed.add(RESTORE);
            changed.add(CLOCK_FORMAT);
            return changed;
        }
        if (showWeather != before.showWeather) {
            changed.add(WEATHER);
        }
        if (showTicker != before.showTicker) {
            changed.add(TICKER);
        }
        if (showHero != before.showHero) {
            changed.add(HERO);
        }
        if (showContinue != before.showContinue) {
            changed.add(CONTINUE);
        }
        if (showRecent != before.showRecent) {
            changed.add(RECENT);
        }
        if (arranged != before.arranged) {
            changed.add(ARRANGED);
        }
        if (clockStyle != before.clockStyle) {
            changed.add(CLOCK);
        }
        if (!sameWeather(weather, before.weather)) {
            changed.add(SCENE);
        }
        if (!sameTicker(ticker, before.ticker)) {
            changed.add(TICKER_STYLE);
        }
        if (!startupDestination.equals(before.startupDestination)) {
            changed.add(STARTUP);
        }
        if (restorePrevious != before.restorePrevious) {
            changed.add(RESTORE);
        }
        if (!clockFormat.equals(before.clockFormat)) {
            changed.add(CLOCK_FORMAT);
        }
        return changed;
    }

    /** Writes the moved keys and nothing else. */
    void commit(Context context, CarDisplayDraft before) {
        for (String key : changedKeys(before)) {
            if (WEATHER.equals(key)) {
                CarHomeCards.setShown(context, CarHomeCards.WEATHER, showWeather);
            } else if (TICKER.equals(key)) {
                CarHomeCards.setShown(context, CarHomeCards.NEWS, showTicker);
            } else if (HERO.equals(key)) {
                CarHomeCards.setShown(context, CarHomeCards.HERO, showHero);
            } else if (CONTINUE.equals(key)) {
                CarHomeCards.setShown(context, CarHomeCards.CONTINUE, showContinue);
            } else if (RECENT.equals(key)) {
                CarHomeCards.setShown(context, CarHomeCards.RECENT, showRecent);
            } else if (ARRANGED.equals(key)) {
                CarHomeLayout.setEnabled(context, arranged);
            } else if (CLOCK.equals(key)) {
                CarClockView.setStyle(context, clockStyle);
            } else if (SCENE.equals(key) && weather != null) {
                WeatherSettings.setLook(context, weather);
            } else if (TICKER_STYLE.equals(key) && ticker != null) {
                NewsSettings.setTicker(context, ticker);
            } else if (STARTUP.equals(key)) {
                CarDisplayPrefs.setStartupDestination(context, startupDestination);
            } else if (RESTORE.equals(key)) {
                CarDisplayPrefs.setRestorePrevious(context, restorePrevious);
            } else if (CLOCK_FORMAT.equals(key)) {
                CarDisplayPrefs.setClockFormat(context, clockFormat);
            }
        }
    }

    /** The ticker's numbers are compared field by field because the value object has no identity. */
    /** The same switches the head unit reads from storage, as the preview wants them. */
    CarHomeBlocks.Cards cards() {
        return new CarHomeBlocks.Cards(showHero, showContinue, showRecent, showTicker,
                showWeather);
    }

    static boolean sameTicker(NewsSettings.Ticker a, NewsSettings.Ticker b) {
        if (a == null || b == null) {
            return a == b;
        }
        // The strip's on-and-off is the card's switch, which has its own key, so it is not
        // compared here: restyling the strip never hides it, and hiding it never restyles it.
        return a.speed == b.speed && a.textScale == b.textScale
                && a.color == b.color && a.background == b.background
                && a.spacingDp == b.spacingDp && a.separator == b.separator
                && a.showSource == b.showSource && a.showTime == b.showTime
                && a.rotate == b.rotate && a.bare == b.bare;
    }

    static boolean sameWeather(WeatherSettings.Look a, WeatherSettings.Look b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.fahrenheit == b.fahrenheit && a.backgroundMode == b.backgroundMode
                && a.speedPercent == b.speedPercent && a.densityPercent == b.densityPercent
                && a.brightnessPercent == b.brightnessPercent
                && a.overlayPercent == b.overlayPercent && a.sceneOrdinal == b.sceneOrdinal;
    }
}
