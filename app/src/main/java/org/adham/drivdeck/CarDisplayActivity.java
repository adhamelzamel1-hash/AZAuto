package org.adham.drivdeck;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The phone screen for the way the car looks. Its preview is not a drawing of the dashboard: the
 * cards are built by the same builders the head unit uses, on a context dressed in the head unit's
 * own pixel size, density and interface scale, so what a person sees here is what the car draws
 * there.
 *
 * Nothing is written while this screen is open. Every control moves a draft, and the draft only
 * reaches storage — and so only reaches the car — when Apply is pressed. Leaving any other way,
 * including the back button, changes nothing.
 */
public final class CarDisplayActivity extends LocaleActivity {
    /** The panels a head unit commonly has, for the times the car has not reported one yet. */
    private static final int[][] SIZES = {{800, 480}, {1280, 720}, {1920, 1080}};
    /** What a screen of that size is dressed as when the real one has never been seen. */
    private static final float GUESSED_DENSITY = 1.5f;

    private CarDisplayDraft stored;
    private CarDisplayDraft draft;
    private List<MediaHistory.Entry> history = new ArrayList<>();
    private NewsWeatherRepository.Weather reading;

    private FrameLayout previewBox;
    private TextView previewSize;
    private TextView status;
    private Button apply;
    private final List<Chips> groups = new ArrayList<>();
    private final List<Runnable> toggles = new ArrayList<>();

    private int viewportChoice;
    private boolean previewArabic;
    private Context carContext;
    private CarHomeBlocks.Parts parts;
    private CarSceneView scene;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        stored = CarDisplayDraft.capture(this);
        draft = CarDisplayDraft.capture(this);
        previewArabic = "ar".equals(Locale.getDefault().getLanguage());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.car_display_title)));
        TextView note = UiKit.muted(this, getString(R.string.car_display_note));
        LinearLayout.LayoutParams noteParams = UiKit.fullWidth(this);
        noteParams.bottomMargin = dp(14);
        root.addView(note, noteParams);

        LinearLayout[] cards = {previewCard(), cardsCard(), arrangementCard(), clockCard(),
                weatherCard(), tickerCard(), startupCard()};
        for (LinearLayout card : cards) {
            LinearLayout.LayoutParams params = UiKit.fullWidth(this);
            params.bottomMargin = dp(16);
            root.addView(card, params);
        }
        root.addView(actions(), UiKit.fullWidth(this));

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        previewBox.post(this::rebuildPreview);
        refreshState();
    }

    /**
     * The screens this one links to apply their own changes as they go, so coming back from one
     * means taking the draft again: the preview has to show what is really saved, not what the
     * draft guessed before the person went and changed it there.
     */
    @Override
    protected void onResume() {
        super.onResume();
        if (stored == null || parts == null) {
            return;
        }
        CarDisplayDraft now = CarDisplayDraft.capture(this);
        if (now.changedKeys(stored).isEmpty()) {
            // Nothing on the car moved, but a sub-screen can still have changed its own face or
            // theme, and the preview has to show the ones the person just picked.
            rebuildPreview();
            return;
        }
        boolean structural = now.arranged != draft.arranged;
        stored = now;
        // A separate copy: sharing one object would make every later edit look already applied.
        draft = CarDisplayDraft.capture(this);
        if (structural) {
            rebuildPreview();
        } else {
            fillContent();
        }
        refreshState();
    }

    @Override
    public void onBackPressed() {
        if (draft == null || stored == null || draft.changedKeys(stored).isEmpty()) {
            super.onBackPressed();
            return;
        }
        UiKit.dialog(this)
                .setTitle(R.string.car_display_unsaved_title)
                .setMessage(R.string.car_display_unsaved_message)
                .setNegativeButton(R.string.car_display_keep_editing, null)
                .setPositiveButton(R.string.car_display_cancel, (dialog, which) -> finish())
                .show();
    }

    // ── the preview ────────────────────────────────────────────────────────────────────────────

    private LinearLayout previewCard() {
        LinearLayout card = UiKit.card(this);
        add(card, UiKit.section(this, getString(R.string.car_display_preview_title)), 0);
        add(card, UiKit.muted(this, getString(R.string.car_display_preview_note)), 2);

        add(card, caption(getString(R.string.car_display_viewport_title)), 12);
        final Spinner sizes = UiKit.spinner(this);
        List<String> labels = new ArrayList<>();
        CarDisplayPrefs.Viewport seen = CarDisplayPrefs.detectedViewport(this);
        labels.add(seen == null ? getString(R.string.car_display_viewport_none)
                : getString(R.string.car_display_viewport_detected,
                        dim(seen.widthPx, seen.heightPx)));
        for (int[] size : SIZES) {
            labels.add(dim(size[0], size[1]));
        }
        sizes.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                labels));
        viewportChoice = seen == null ? 1 : 0;
        sizes.setSelection(viewportChoice);
        sizes.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                       int position, long id) {
                if (position == viewportChoice) {
                    return;
                }
                viewportChoice = position;
                rebuildPreview();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        add(card, sizes, 4);

        add(card, caption(getString(R.string.car_display_language_title)), 12);
        add(card, chips(new String[]{getString(R.string.car_display_language_arabic),
                getString(R.string.car_display_language_english)},
                previewArabic ? 0 : 1, picked -> {
                    previewArabic = picked == 0;
                    rebuildPreview();
                }).row, 4);

        previewBox = new FrameLayout(this);
        previewBox.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        previewBox.setBackground(UiKit.shape(
                UiKit.withAlpha(Theme.color(this, R.color.deck_muted), 0x18), dp(12), dp(1),
                Theme.color(this, R.color.deck_border)));
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(120));
        boxParams.topMargin = dp(12);
        card.addView(previewBox, boxParams);

        previewSize = UiKit.muted(this, "");
        previewSize.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        previewSize.setGravity(Gravity.CENTER);
        add(card, previewSize, 6);
        return card;
    }

    /**
     * The viewport being previewed: the one the head unit last reported, or a screen of the chosen
     * size dressed the way the car screen dresses itself.
     */
    private CarDisplayPrefs.Viewport viewportFor() {
        CarDisplayPrefs.Viewport seen = CarDisplayPrefs.detectedViewport(this);
        if (viewportChoice == 0 && seen != null) {
            return seen;
        }
        int[] size = SIZES[Math.max(0, Math.min(SIZES.length - 1, viewportChoice - 1))];
        return CarDisplayPrefs.preset(size[0], size[1],
                seen == null ? GUESSED_DENSITY : seen.density);
    }

    /**
     * Width by height, always the same way round: the marks hold the run in reading order so an
     * Arabic paragraph cannot turn 800 by 480 into 480 by 800.
     */
    private static String dim(int widthPx, int heightPx) {
        return String.format(Locale.US, "\u200E%d \u00D7 %d\u200E", widthPx, heightPx);
    }

    /**
     * Builds the dashboard again at the size the box has. The head unit's own pixel size is laid out
     * whole and then shrunk, so the cards keep the proportions the car gives them rather than being
     * redrawn smaller.
     */
    private void rebuildPreview() {
        if (previewBox == null) {
            return;
        }
        int width = previewBox.getWidth();
        if (width <= 0) {
            previewBox.post(this::rebuildPreview);
            return;
        }
        CarDisplayPrefs.Viewport viewport = viewportFor();
        carContext = new CarDressed(this, viewport,
                previewArabic ? new Locale("ar") : Locale.ENGLISH);
        UiKit.markCarContext(carContext);
        UiKit.setUiScale(carContext, viewport.uiScale);
        parts = CarHomeBlocks.build(carContext, previewHost);
        View layout = draft.arranged
                ? arrangedHome(carContext, parts)
                : stackedHome(carContext, parts);
        View home = backdrop(carContext, layout);
        history = new MediaHistory(this).load();
        fillContent();
        still(home);

        float fit = width / (float) viewport.widthPx;
        home.setLayoutDirection(previewArabic
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        home.setPivotX(0f);
        home.setPivotY(0f);
        home.setScaleX(fit);
        home.setScaleY(fit);
        previewBox.removeAllViews();
        previewBox.addView(home, new FrameLayout.LayoutParams(
                viewport.widthPx, viewport.heightPx));
        ViewGroup.LayoutParams boxParams = previewBox.getLayoutParams();
        boxParams.height = Math.max(dp(72), Math.round(viewport.heightPx * fit));
        previewBox.setLayoutParams(boxParams);
        previewSize.setText(String.format(Locale.US,
                getString(R.string.car_display_preview_size),
                dim(viewport.widthPx, viewport.heightPx), viewport.density,
                viewport.uiScale));
    }

    /** The arrangement the person drew, with the draft's cards switched on and off. */
    private View arrangedHome(Context car, CarHomeBlocks.Parts parts) {
        CarHomeStage stage = new CarHomeStage(car);
        stage.setPadding(dp(car, 6), dp(car, 6), dp(car, 6), dp(car, 6));
        stage.setGap(dp(car, 3));
        stage.addBlock(CarHomeLayout.WEATHER, parts.weatherPill);
        stage.addBlock(CarHomeLayout.TICKER, parts.tickerCard);
        stage.addBlock(CarHomeLayout.HERO, parts.hero);
        stage.addBlock(CarHomeLayout.CLOCK, parts.clockCard);
        Map<String, int[]> rects = new HashMap<>();
        for (String key : CarHomeLayout.CARDS) {
            rects.put(key, CarHomeLayout.rect(car, key));
        }
        stage.setRects(rects);
        return stage;
    }

    /** The home the car falls back to: the strip above, then the hero and the clock side by side. */
    private View stackedHome(Context car, CarHomeBlocks.Parts parts) {
        LinearLayout home = new LinearLayout(car);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setPadding(dp(car, 6), dp(car, 6), dp(car, 6), dp(car, 6));
        parts.topStrip = CarHomeBlocks.buildStrip(car, parts);
        home.addView(parts.topStrip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(car, 44)));
        LinearLayout mainRow = new LinearLayout(car);
        mainRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1.05f);
        heroParams.setMargins(0, dp(car, 3), 0, 0);
        mainRow.addView(parts.hero, heroParams);
        LinearLayout.LayoutParams clockParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        clockParams.setMargins(dp(car, 3), dp(car, 3), 0, 0);
        mainRow.addView(parts.clockCard, clockParams);
        home.addView(mainRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return home;
    }

    /** The scene, the scrim over it, and the cards on top: the whole home screen in one frame. */
    private FrameLayout backdrop(Context car, View content) {
        FrameLayout backdrop = new FrameLayout(car);
        scene = new CarSceneView(car);
        backdrop.addView(scene, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.addView(CarHomeBlocks.scrim(car), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scene.setSignSlot(CarHomeLayout.rect(car, CarHomeLayout.SIGN), dp(car, 6));
        return backdrop;
    }

    /** A preview is looked at, not used: nothing in it answers a touch. */
    private static void still(View view) {
        view.setClickable(false);
        view.setLongClickable(false);
        view.setFocusable(false);
        if (!(view instanceof ViewGroup)) {
            return;
        }
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            still(group.getChildAt(i));
        }
    }

    // ── what the preview shows ─────────────────────────────────────────────────────────────────

    /** The cards as the draft has them, by the same rules the head unit applies to itself. */
    private void fillContent() {
        if (parts == null || carContext == null) {
            return;
        }
        CarHomeBlocks.Cards cards = draft.cards();
        parts.weatherPill.setVisibility(cards.weather ? View.VISIBLE : View.GONE);
        parts.tickerCard.setVisibility(cards.news ? View.VISIBLE : View.GONE);
        if (parts.topStrip != null) {
            parts.topStrip.setVisibility(
                    cards.weather || cards.news ? View.VISIBLE : View.GONE);
        }
        parts.heroTopRow.setVisibility(cards.hero ? View.VISIBLE : View.GONE);
        parts.heroBadge.setVisibility(View.GONE);
        // Nothing plays in a preview, so the hero shows the same thing the car shows when idle.
        CarHomeBlocks.setMediaVisible(parts, false);
        parts.heroTime.setText("");
        CarHomeBlocks.renderHistory(carContext, parts, previewHost, cards, history,
                LibraryPrefs.loadCollections(this));
        parts.clockCard.setVisibility(
                draft.clockStyle == CarClockView.STYLE_HIDDEN ? View.INVISIBLE : View.VISIBLE);
        parts.clock.previewStyle(draft.clockStyle);
        parts.clock.previewClockFormat(draft.clockFormat);
        parts.clock.setLiveSensors(false);
        fillWeather();
        fillTicker();
        applyScene();
    }

    /** The last reading the phone kept; with no reading, a number that still shows the pill's fit. */
    private void fillWeather() {
        double[] place = NewsWeatherStore.getLastLocation(this);
        reading = place == null ? null : WeatherCache.load(this, place[0], place[1]);
        String city = cityName();
        String head = reading == null
                ? WeatherFormat.temperature(draft.weather.fahrenheit, 22)
                : WeatherFormat.headline(this, reading, draft.weather.fahrenheit);
        CarHomeBlocks.renderWeatherPill(carContext, parts, head,
                Theme.color(carContext, R.color.deck_accent), city,
                reading == null ? "" : WeatherFormat.details(this, reading));
    }

    private String cityName() {
        WeatherSettings.City chosen = WeatherSettings.activeCity(this);
        if (chosen != null && chosen.name != null && !chosen.name.isEmpty()) {
            return chosen.name;
        }
        return NewsWeatherStore.getCountryName(this, NewsWeatherStore.getCountryIso(this));
    }

    /**
     * One headline, styled by the draft. The crawl itself belongs to the car, so the strip here
     * stands still and shows the words, the colours and the spacing.
     */
    private void fillTicker() {
        CarHomeBlocks.applyTickerStyle(carContext, parts, draft.ticker);
        List<NewsSettings.Saved> saved = NewsSettings.saved(this);
        String title;
        String source;
        String when;
        if (saved.isEmpty()) {
            title = getString(R.string.car_display_sample_headline);
            source = getString(R.string.car_display_sample_source);
            when = "";
        } else {
            NewsSettings.Saved item = saved.get(0);
            title = item.title;
            source = item.source;
            when = item.savedAtMillis > 0 ? NewsWeatherRepository.ageOf(
                    new Date(item.savedAtMillis), System.currentTimeMillis(), this) : "";
        }
        parts.ticker.setTextSize(TypedValue.COMPLEX_UNIT_SP,
                CarHomeBlocks.tickerSize(draft.ticker));
        parts.ticker.setText(NewsSettings.headline(title, source, when, draft.ticker));
        parts.ticker.setEllipsize(android.text.TextUtils.TruncateAt.END);
        parts.ticker.setTranslationX(0f);
    }

    /** The moving scene, following the draft's numbers without anybody having saved them. */
    private void applyScene() {
        if (scene == null) {
            return;
        }
        double[] place = NewsWeatherStore.getLastLocation(this);
        scene.apply(draft.weather.presentation());
        scene.setWeather(reading == null ? 0 : reading.code,
                reading == null ? !Theme.isDark(carContext) : reading.isDay,
                reading == null ? 0 : reading.dust,
                place == null ? Double.NaN : place[0],
                place == null ? Double.NaN : place[1]);
    }

    /** The preview answers nothing: the dashboard with its wires disconnected. */
    private final CarHomeBlocks.Host previewHost = new CarHomeBlocks.Host() {
        @Override
        public void openNews() {
        }

        @Override
        public void openHero() {
        }

        @Override
        public void tickerAttached() {
        }

        @Override
        public void tickerDetached() {
        }

        @Override
        public void playHistory(List<DeckItem> queue, int position, boolean loop) {
        }

        @Override
        public void showHistoryActions(MediaHistory.Entry entry) {
        }

        @Override
        public void openShelf(String shelfId) {
        }
    };

    // ── the controls ───────────────────────────────────────────────────────────────────────────

    private LinearLayout cardsCard() {
        LinearLayout card = UiKit.card(this);
        add(card, UiKit.section(this, getString(R.string.car_home_shown_title)), 0);
        add(card, UiKit.muted(this, getString(R.string.home_cards_note)), 2);
        add(card, toggleRow(getString(R.string.home_card_hero), () -> draft.showHero, on -> {
            draft.showHero = on;
            changed(false);
        }), 8);
        add(card, UiKit.divider(this), 0);
        add(card, toggleRow(getString(R.string.car_continue_watching), () -> draft.showContinue, on -> {
            draft.showContinue = on;
            changed(false);
        }), 0);
        add(card, UiKit.divider(this), 0);
        add(card, toggleRow(getString(R.string.car_recently_watched), () -> draft.showRecent, on -> {
            draft.showRecent = on;
            changed(false);
        }), 0);
        add(card, UiKit.divider(this), 0);
        add(card, toggleRow(getString(R.string.home_card_weather), () -> draft.showWeather, on -> {
            draft.showWeather = on;
            changed(false);
        }), 0);
        add(card, UiKit.divider(this), 0);
        add(card, toggleRow(getString(R.string.home_card_news), () -> draft.showTicker, on -> {
            draft.showTicker = on;
            changed(false);
        }), 0);
        add(card, UiKit.muted(this, getString(R.string.car_display_artwork_note)), 10);
        return card;
    }

    private LinearLayout arrangementCard() {
        LinearLayout card = UiKit.card(this);
        add(card, UiKit.section(this, getString(R.string.car_display_arrangement_title)), 0);
        add(card, toggleRow(getString(R.string.car_home_layout_apply), () -> draft.arranged, on -> {
            draft.arranged = on;
            changed(true);
        }), 8);
        add(card, UiKit.muted(this, getString(R.string.car_display_arrangement_note)), 4);
        Button open = UiKit.button(this, getString(R.string.car_display_open_arrangement),
                UiKit.ButtonStyle.SECONDARY);
        open.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, CarHomeLayoutActivity.class)));
        add(card, open, 10);
        add(card, UiKit.muted(this, getString(R.string.car_display_subscreen_note)), 4);
        return card;
    }

    private LinearLayout clockCard() {
        LinearLayout card = UiKit.card(this);
        add(card, UiKit.section(this, getString(R.string.clock_title)), 0);
        add(card, UiKit.muted(this, getString(R.string.car_display_clock_note)), 2);
        add(card, chips(new String[]{getString(R.string.car_display_clock_hidden),
                getString(R.string.car_clock_analog), getString(R.string.car_clock_digital)},
                draft.clockStyle, picked -> {
                    draft.clockStyle = picked;
                    changed(false);
                }).row, 8);
        add(card, caption(getString(R.string.car_display_clock_format)), 12);
        add(card, chips(new String[]{getString(R.string.car_display_clock_format_system),
                getString(R.string.car_display_clock_format_12),
                getString(R.string.car_display_clock_format_24)},
                clockFormatIndex(draft.clockFormat), picked -> {
                    draft.clockFormat = picked == 1 ? CarDisplayPrefs.CLOCK_12
                            : picked == 2 ? CarDisplayPrefs.CLOCK_24 : CarDisplayPrefs.CLOCK_SYSTEM;
                    changed(false);
                }).row, 4);
        Button faces = UiKit.button(this, getString(R.string.car_display_open_clock),
                UiKit.ButtonStyle.SECONDARY);
        faces.setOnClickListener(v -> startActivity(
                new android.content.Intent(this, CarClockActivity.class)));
        add(card, faces, 10);
        add(card, UiKit.muted(this, getString(R.string.car_display_subscreen_note)), 4);
        return card;
    }

    private LinearLayout weatherCard() {
        LinearLayout card = UiKit.card(this);
        add(card, UiKit.section(this, getString(R.string.car_display_weather_title)), 0);
        add(card, caption(getString(R.string.weather_units)), 12);
        add(card, chips(new String[]{getString(R.string.weather_units_celsius),
                getString(R.string.weather_units_fahrenheit)},
                draft.weather.fahrenheit ? 1 : 0, picked -> {
                    draft.weather = look(picked == 1 ? Boolean.TRUE : Boolean.FALSE,
                            null, null, null, null, null);
                    changed(false);
                }).row, 4);
        add(card, caption(getString(R.string.weather_background)), 12);
        Spinner background = UiKit.spinner(this);
        background.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item,
                getResources().getStringArray(R.array.weather_backgrounds)));
        background.setSelection(Math.max(0, Math.min(2, draft.weather.backgroundMode)));
        background.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                       int position, long id) {
                if (position == draft.weather.backgroundMode) {
                    return;
                }
                draft.weather = look(null, position, null, null, null, null);
                changed(false);
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        add(card, background, 4);
        add(card, slider(getString(R.string.weather_animation_speed), WeatherSettings.SPEED_MIN,
                WeatherSettings.SPEED_MAX, draft.weather.speedPercent, value -> {
                    draft.weather = look(null, null, value, null, null, null);
                    changed(false);
                }), 12);
        add(card, slider(getString(R.string.weather_animation_density), WeatherSettings.DENSITY_MIN,
                WeatherSettings.DENSITY_MAX, draft.weather.densityPercent, value -> {
                    draft.weather = look(null, null, null, value, null, null);
                    changed(false);
                }), 6);
        add(card, slider(getString(R.string.weather_background_brightness),
                WeatherSettings.BRIGHT_MIN, 140, draft.weather.brightnessPercent, value -> {
                    draft.weather = look(null, null, null, null, value, null);
                    changed(false);
                }), 6);
        add(card, slider(getString(R.string.weather_overlay_opacity), WeatherSettings.OVERLAY_MIN,
                WeatherSettings.OVERLAY_MAX, draft.weather.overlayPercent, value -> {
                    draft.weather = look(null, null, null, null, null, value);
                    changed(false);
                }), 6);
        return card;
    }

    private LinearLayout tickerCard() {
        LinearLayout card = UiKit.card(this);
        add(card, UiKit.section(this, getString(R.string.news_ticker_section)), 0);
        add(card, slider(getString(R.string.news_ticker_speed), NewsSettings.SPEED_MIN,
                NewsSettings.SPEED_MAX, percent(draft.ticker.speed), value -> {
                    draft.ticker = ticker(value, -1, -1, -1, -1, -1, -1, null, null, null);
                    changed(false);
                }), 8);
        add(card, slider(getString(R.string.news_ticker_text), NewsSettings.TEXT_MIN,
                NewsSettings.TEXT_MAX, percent(draft.ticker.textScale), value -> {
                    draft.ticker = ticker(-1, value, -1, -1, -1, -1, -1, null, null, null);
                    changed(false);
                }), 6);
        add(card, slider(getString(R.string.news_ticker_background), NewsSettings.BACKGROUND_MIN,
                NewsSettings.BACKGROUND_MAX, percent(draft.ticker.background), value -> {
                    draft.ticker = ticker(-1, -1, value, -1, -1, -1, -1, null, null, null);
                    changed(false);
                }), 6);
        add(card, slider(getString(R.string.news_ticker_spacing), NewsSettings.SPACING_MIN,
                NewsSettings.SPACING_MAX, draft.ticker.spacingDp, value -> {
                    draft.ticker = ticker(-1, -1, -1, -1, value, -1, -1, null, null, null);
                    changed(false);
                }), 6);

        add(card, caption(getString(R.string.news_ticker_color)), 12);
        add(card, wrappedChips(new String[]{getString(R.string.news_ticker_color_theme),
                getString(R.string.news_ticker_color_accent),
                getString(R.string.news_ticker_color_amber),
                getString(R.string.news_ticker_color_light)}, draft.ticker.color, picked -> {
                    draft.ticker = ticker(-1, -1, -1, picked, -1, -1, -1, null, null, null);
                    changed(false);
                }), 4);

        add(card, caption(getString(R.string.news_ticker_separator)), 12);
        add(card, wrappedChips(new String[]{getString(R.string.news_ticker_separator_bullet),
                getString(R.string.news_ticker_separator_dash),
                getString(R.string.news_ticker_separator_star),
                getString(R.string.news_ticker_separator_arrow),
                getString(R.string.news_ticker_separator_none)}, draft.ticker.separator,
                picked -> {
                    draft.ticker = ticker(-1, -1, -1, -1, -1, picked, -1, null, null, null);
                    changed(false);
                }), 4);

        add(card, caption(getString(R.string.news_ticker_mode)), 12);
        add(card, chips(new String[]{getString(R.string.news_ticker_scroll),
                getString(R.string.news_ticker_rotate)},
                draft.ticker.rotate ? NewsSettings.TICKER_ROTATE : NewsSettings.TICKER_SCROLL,
                picked -> {
                    draft.ticker = ticker(-1, -1, -1, -1, -1, -1, picked, null, null, null);
                    changed(false);
                }).row, 4);

        add(card, toggleRow(getString(R.string.news_ticker_show_source),
                () -> draft.ticker.showSource, on -> {
                    draft.ticker = ticker(-1, -1, -1, -1, -1, -1, -1, on, null, null);
                    changed(false);
                }), 10);
        add(card, UiKit.divider(this), 0);
        add(card, toggleRow(getString(R.string.news_ticker_show_time),
                () -> draft.ticker.showTime, on -> {
                    draft.ticker = ticker(-1, -1, -1, -1, -1, -1, -1, null, on, null);
                    changed(false);
                }), 0);
        add(card, UiKit.divider(this), 0);
        add(card, toggleRow(getString(R.string.news_ticker_bare), () -> draft.ticker.bare, on -> {
            draft.ticker = ticker(-1, -1, -1, -1, -1, -1, -1, null, null, on);
            changed(false);
        }), 0);
        add(card, UiKit.muted(this, getString(R.string.news_ticker_bare_note)), 2);
        add(card, UiKit.muted(this, getString(R.string.car_display_ticker_note)), 8);
        return card;
    }

    private LinearLayout startupCard() {
        LinearLayout card = UiKit.card(this);
        add(card, UiKit.section(this, getString(R.string.car_display_startup_title)), 0);
        add(card, UiKit.muted(this, getString(R.string.car_display_startup_note)), 2);
        String[] labels = new String[CarDisplayPrefs.DESTINATIONS.length];
        int start = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = getString(destinationLabel(CarDisplayPrefs.DESTINATIONS[i]));
            if (CarDisplayPrefs.DESTINATIONS[i].equals(draft.startupDestination)) {
                start = i;
            }
        }
        add(card, wrappedChips(labels, start, picked -> {
            draft.startupDestination = CarDisplayPrefs.DESTINATIONS[picked];
            changed(false);
        }), 8);
        add(card, toggleRow(getString(R.string.car_display_restore), () -> draft.restorePrevious,
                on -> {
                    draft.restorePrevious = on;
                    changed(false);
                }), 8);
        add(card, UiKit.muted(this, getString(R.string.car_display_restore_note)), 4);
        return card;
    }

    private LinearLayout actions() {
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        status = UiKit.muted(this, "");
        status.setGravity(Gravity.CENTER);
        holder.addView(status, UiKit.fullWidth(this));
        LinearLayout row = UiKit.row(this);
        Button cancel = UiKit.button(this, getString(R.string.car_display_cancel),
                UiKit.ButtonStyle.SECONDARY);
        cancel.setOnClickListener(v -> finish());
        row.addView(cancel, UiKit.weighted(this));
        LinearLayout.LayoutParams applyParams = UiKit.weighted(this);
        applyParams.setMarginStart(dp(8));
        apply = UiKit.button(this, getString(R.string.car_display_apply),
                UiKit.ButtonStyle.PRIMARY);
        apply.setOnClickListener(v -> {
            draft.commit(this, stored);
            stored = CarDisplayDraft.capture(this);
            draft = CarDisplayDraft.capture(this);
            rebuildPreview();
            refreshState();
            Toast.makeText(this, R.string.car_display_applied, Toast.LENGTH_SHORT).show();
        });
        row.addView(apply, applyParams);
        holder.addView(row, UiKit.fullWidth(this));
        return holder;
    }

    // ── plumbing ───────────────────────────────────────────────────────────────────────────────

    /** A control moved. Structure needs the cards rebuilt; styling only needs them restyled. */
    private void changed(boolean structural) {
        if (structural) {
            rebuildPreview();
        } else {
            fillContent();
        }
        refreshState();
    }

    private void refreshState() {
        int pending = draft.changedKeys(stored).size();
        UiKit.setEnabled(apply, pending > 0);
        status.setText(pending == 0
                ? getString(R.string.car_display_ready)
                : getString(R.string.car_display_pending, pending));
        for (Chips group : groups) {
            group.style();
        }
        for (Runnable style : toggles) {
            style.run();
        }
    }

    private void add(LinearLayout parent, View child, int topMargin) {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.topMargin = dp(topMargin);
        parent.addView(child, params);
    }

    private TextView caption(String value) {
        TextView view = UiKit.muted(this, value);
        view.setPadding(0, dp(8), 0, 0);
        return view;
    }

    /**
     * A switch that reads the draft every time it is pressed or restyled. The screen stays open
     * across toggles, so the chip has to move with the draft and a second press has to undo the
     * first rather than repeat it.
     */
    private View toggleRow(String label, java.util.function.BooleanSupplier get,
                           java.util.function.Consumer<Boolean> set) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(10), 0, dp(10));
        TextView name = UiKit.text(this, label, 15, Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(name, UiKit.weighted(this));
        TextView chip = UiKit.text(this, "", 13, Theme.color(this, R.color.deck_text), false);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(dp(40));
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.setMarginStart(dp(10));
        line.addView(chip, chipParams);
        Runnable style = () -> {
            boolean on = get.getAsBoolean();
            int tint = Theme.color(this, on ? R.color.deck_accent : R.color.deck_muted);
            chip.setText(getString(on ? R.string.home_card_showing : R.string.home_card_hidden));
            chip.setTextColor(tint);
            chip.getPaint().setFakeBoldText(on);
            chip.setBackground(UiKit.ripple(UiKit.withAlpha(tint, on ? 46 : 26),
                    Theme.color(this, R.color.deck_border), dp(12), tint, dp(1)));
        };
        chip.setOnClickListener(v -> set.accept(!get.getAsBoolean()));
        toggles.add(style);
        style.run();
        return line;
    }

    /** A caption that keeps saying the number its slider is on, and moves the draft as it slides. */
    private LinearLayout slider(String label, int min, int max, int value,
                                java.util.function.IntConsumer moved) {
        SeekBar bar = UiKit.seekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, value - min)));
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(UiKit.muted(this, label), UiKit.weighted(this));
        TextView shown = UiKit.text(this, (bar.getProgress() + min) + "%", 13,
                Theme.color(this, R.color.deck_accent), true);
        line.addView(shown, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                shown.setText((progress + min) + "%");
                if (fromUser) {
                    moved.accept(progress + min);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.addView(line, UiKit.fullWidth(this));
        holder.addView(bar, UiKit.fullWidth(this));
        return holder;
    }

    private Chips chips(String[] labels, int start, java.util.function.IntConsumer picked) {
        return new Chips(labels, start, picked);
    }

    /** The same chips in rows of three, for a choice whose names are longer than the row. */
    private View wrappedChips(String[] labels, int start, java.util.function.IntConsumer picked) {
        Chips group = chips(labels, start, picked);
        group.row.removeAllViews();
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout line = null;
        for (int i = 0; i < group.chips.size(); i++) {
            if (i % 3 == 0) {
                line = UiKit.row(this);
                wrap.addView(line, UiKit.fullWidth(this));
            }
            LinearLayout.LayoutParams params = UiKit.weighted(this);
            if (i % 3 != 0) {
                params.setMarginStart(dp(6));
            }
            params.bottomMargin = dp(6);
            line.addView(group.chips.get(i), params);
        }
        return wrap;
    }

    /** One set of choices, styled the way the arrangement editor styles its chips. */
    private final class Chips {
        final LinearLayout row = UiKit.row(CarDisplayActivity.this);
        final List<TextView> chips = new ArrayList<>();
        final java.util.function.IntConsumer picked;
        int index;

        Chips(String[] labels, int start, java.util.function.IntConsumer picked) {
            this.picked = picked;
            this.index = Math.max(0, Math.min(labels.length - 1, start));
            for (int i = 0; i < labels.length; i++) {
                final int which = i;
                TextView chip = UiKit.text(CarDisplayActivity.this, labels[i], 12,
                        Theme.color(CarDisplayActivity.this, R.color.deck_text), false);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                chip.setMinHeight(dp(44));
                chip.setPadding(dp(4), dp(6), dp(4), dp(6));
                chip.setOnClickListener(v -> {
                    if (index == which) {
                        return;
                    }
                    index = which;
                    style();
                    picked.accept(which);
                });
                chips.add(chip);
                if (row.getChildCount() > 0) {
                    LinearLayout.LayoutParams params =
                            UiKit.weighted(CarDisplayActivity.this);
                    params.setMarginStart(dp(6));
                    row.addView(chip, params);
                } else {
                    row.addView(chip, UiKit.weighted(CarDisplayActivity.this));
                }
            }
            groups.add(this);
            style();
        }

        void style() {
            int accent = Theme.color(CarDisplayActivity.this, R.color.deck_accent);
            for (int i = 0; i < chips.size(); i++) {
                boolean on = i == index;
                TextView chip = chips.get(i);
                chip.setBackground(UiKit.ripple(UiKit.withAlpha(accent, on ? 46 : 0),
                        Theme.color(CarDisplayActivity.this, R.color.deck_surface_elevated),
                        dp(12), Theme.color(CarDisplayActivity.this, R.color.deck_border), dp(1)));
                chip.setTextColor(on ? accent
                        : Theme.color(CarDisplayActivity.this, R.color.deck_text));
                chip.getPaint().setFakeBoldText(on);
            }
        }
    }

    private static int percent(float scale) {
        return Math.round(scale * 100f);
    }

    private static int clockFormatIndex(String format) {
        if (CarDisplayPrefs.CLOCK_12.equals(format)) {
            return 1;
        }
        if (CarDisplayPrefs.CLOCK_24.equals(format)) {
            return 2;
        }
        return 0;
    }

    /** A number the person did not touch, put back the way the draft already has it. */
    private static int keep(int value, int fallback) {
        return value >= 0 ? value : fallback;
    }

    /** The strip's styling, with only the numbers that moved replaced. */
    private NewsSettings.Ticker ticker(int speedPercent, int textPercent, int backgroundPercent,
                                       int color, int spacingDp, int separator, int mode,
                                       Boolean showSource, Boolean showTime, Boolean bare) {
        NewsSettings.Ticker now = draft.ticker;
        return NewsSettings.ticker(keep(speedPercent, percent(now.speed)),
                keep(textPercent, percent(now.textScale)),
                keep(color, now.color),
                keep(backgroundPercent, percent(now.background)),
                keep(spacingDp, now.spacingDp),
                keep(separator, now.separator),
                showSource == null ? now.showSource : showSource,
                showTime == null ? now.showTime : showTime,
                keep(mode, now.rotate ? NewsSettings.TICKER_ROTATE : NewsSettings.TICKER_SCROLL),
                // The strip's switch is the card's switch, so the draft's card carries it.
                draft.showTicker,
                bare == null ? now.bare : bare);
    }

    /** The scene's numbers, with only the one that moved replaced. */
    private WeatherSettings.Look look(Boolean fahrenheit, Integer backgroundMode, Integer speed,
                                      Integer density, Integer brightness, Integer overlay) {
        WeatherSettings.Look now = draft.weather;
        return new WeatherSettings.Look(fahrenheit == null ? now.fahrenheit : fahrenheit,
                backgroundMode == null ? now.backgroundMode : backgroundMode,
                speed == null ? now.speedPercent : speed,
                density == null ? now.densityPercent : density,
                brightness == null ? now.brightnessPercent : brightness,
                overlay == null ? now.overlayPercent : overlay,
                now.sceneOrdinal);
    }

    private static int destinationLabel(String key) {
        if (CarDisplayPrefs.LIVE.equals(key)) {
            return R.string.iptv_live;
        }
        if (CarDisplayPrefs.VOD.equals(key)) {
            return R.string.car_rail_vod;
        }
        if (CarDisplayPrefs.YOUTUBE.equals(key)) {
            return R.string.youtube_title;
        }
        if (CarDisplayPrefs.OFFLINE.equals(key)) {
            return R.string.car_rail_offline;
        }
        if (CarDisplayPrefs.NEWS.equals(key)) {
            return R.string.news_weather_title;
        }
        return R.string.car_home;
    }

    private int dp(int value) {
        return UiKit.dp(this, value);
    }

    private static int dp(Context context, int value) {
        return UiKit.dp(context, value);
    }

    /**
     * The phone, wearing the head unit: its pixel size, its density and its interface scale, so
     * every dp the dashboard asks for costs here what it costs on the screen in the car. The locale
     * is the one being previewed, which is also what decides which way the cards read.
     */
    private static final class CarDressed extends ContextThemeWrapper {
        private final Resources resources;

        CarDressed(Context base, CarDisplayPrefs.Viewport viewport, Locale language) {
            super(base, base.getTheme());
            Configuration config = new Configuration(base.getResources().getConfiguration());
            config.setLocale(language);
            config.densityDpi = viewport.densityDpi;
            config.screenWidthDp = Math.round(viewport.widthPx / viewport.density);
            config.screenHeightDp = Math.round(viewport.heightPx / viewport.density);
            // A configuration context, not a hand-built Resources: sharing the app's AssetManager
            // would leave the real screens dressed in the preview's language.
            resources = base.createConfigurationContext(config).getResources();
        }

        @Override
        public Resources getResources() {
            return resources;
        }
    }
}
