package org.adham.drivdeck;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class NewsWeatherActivity extends LocaleActivity {
    private static final int[] REFRESH_MINUTES = {15, 30, 60};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final NewsWeatherRepository repository = new NewsWeatherRepository();
    private final List<NewsWeatherRepository.NewsItem> newsItems = new ArrayList<>();
    private final List<String> countryCodes = new ArrayList<>();
    private final List<String> countryNames = new ArrayList<>();
    private final Runnable refreshNewsWeather = this::loadAll;

    private Spinner countrySpinner;
    private ArrayAdapter<String> countryAdapter;
    private Spinner refreshSpinner;
    private int selectedRefreshMinutes;
    private TextView locationStatus;
    private Button allowLocationButton;
    private TextView weatherTemperature;
    private TextView weatherCondition;
    private TextView weatherDetails;
    private TextView newsStatus;
    private LinearLayout newsContainer;
    private Button newsReadAll;
    private Button newsSpeak;
    private TextToSpeech speech;
    private boolean speaking;
    private WeatherSceneView weatherScene;
    private View weatherScrim;
    private LinearLayout forecastCard;
    private LinearLayout forecastContainer;
    private boolean weatherSceneShown;
    private boolean countriesReady;
    private int loadGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView screen = new ScrollView(this);
        screen.setFillViewport(true);
        screen.setClipToPadding(false);
        screen.setBackground(UiKit.appBackground(this));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(28));
        screen.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(UiKit.header(this, getString(R.string.news_weather_title)));

        LinearLayout countryCard = UiKit.card(this);
        countryCard.addView(UiKit.section(this, getString(R.string.news_country)));
        countrySpinner = UiKit.spinner(this);
        populateCountries();
        countryAdapter = createLabelAdapter(countryNames);
        countrySpinner.setAdapter(countryAdapter);
        String savedCountry = NewsWeatherStore.getCountryIso(this);
        int selected = countryCodes.indexOf(savedCountry);
        countrySpinner.setSelection(Math.max(0, selected));
        TextView countryNote = UiKit.muted(this, getString(R.string.news_country_note));
        countryNote.setPadding(0, dp(8), 0, 0);
        countryCard.addView(countrySpinner, UiKit.fullWidth(this));
        countryCard.addView(countryNote, UiKit.fullWidth(this));

        TextView refreshLabel = UiKit.section(this,
                getString(R.string.news_refresh_interval));
        refreshLabel.setPadding(0, dp(14), 0, 0);
        countryCard.addView(refreshLabel, UiKit.fullWidth(this));
        refreshSpinner = UiKit.spinner(this);
        List<String> refreshLabels = new ArrayList<>();
        Collections.addAll(refreshLabels,
                getResources().getStringArray(R.array.news_refresh_intervals));
        refreshSpinner.setAdapter(createLabelAdapter(refreshLabels));
        selectedRefreshMinutes = NewsWeatherStore.getRefreshMinutes(this);
        int refreshSelection = 0;
        for (int index = 0; index < REFRESH_MINUTES.length; index++) {
            if (REFRESH_MINUTES[index] == selectedRefreshMinutes) {
                refreshSelection = index;
                break;
            }
        }
        refreshSpinner.setSelection(refreshSelection);
        refreshSpinner.setOnItemSelectedListener(new android.widget.AdapterView
                .OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                       int position, long id) {
                if (position < 0 || position >= REFRESH_MINUTES.length) {
                    return;
                }
                int minutes = REFRESH_MINUTES[position];
                if (minutes == selectedRefreshMinutes) {
                    return;
                }
                selectedRefreshMinutes = minutes;
                NewsWeatherStore.setRefreshMinutes(NewsWeatherActivity.this, minutes);
                loadAll();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        TextView refreshNote = UiKit.muted(this,
                getString(R.string.news_refresh_interval_note));
        refreshNote.setPadding(0, dp(8), 0, 0);
        countryCard.addView(refreshSpinner, UiKit.fullWidth(this));
        countryCard.addView(refreshNote, UiKit.fullWidth(this));
        content.addView(countryCard);

        LinearLayout locationCard = UiKit.card(this);
        locationCard.addView(UiKit.section(this, getString(R.string.weather_location)));
        locationStatus = UiKit.status(this, getString(R.string.weather_location_getting));
        locationCard.addView(locationStatus, UiKit.fullWidth(this));
        LinearLayout locationButtons = UiKit.row(this);
        allowLocationButton = UiKit.button(this, getString(R.string.weather_allow_location),
                UiKit.ButtonStyle.PRIMARY);
        allowLocationButton.setOnClickListener(v -> requestLocationPermission());
        locationButtons.addView(allowLocationButton, UiKit.weighted(this));
        Button refresh = UiKit.button(this, getString(R.string.refresh),
                UiKit.ButtonStyle.SECONDARY);
        refresh.setOnClickListener(v -> loadAll());
        locationButtons.addView(refresh, UiKit.weighted(this));
        locationCard.addView(locationButtons, UiKit.fullWidth(this));
        Button weatherSettings = UiKit.button(this, getString(R.string.weather_settings),
                UiKit.ButtonStyle.SECONDARY);
        LinearLayout.LayoutParams settingsParams = UiKit.fullWidth(this, 46);
        settingsParams.topMargin = dp(8);
        weatherSettings.setOnClickListener(v ->
                WeatherSettings.show(this, this::loadAll));
        locationCard.addView(weatherSettings, settingsParams);
        content.addView(locationCard);

        FrameLayout weatherCard = new FrameLayout(this);
        weatherCard.setBackground(UiKit.heroBackground(this, 20));
        weatherCard.setClipToOutline(true);
        LinearLayout.LayoutParams weatherCardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        weatherCardParams.bottomMargin = dp(12);
        weatherCard.setLayoutParams(weatherCardParams);

        weatherScene = new WeatherSceneView(this);
        weatherCard.addView(weatherScene, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        weatherScrim = new View(this);
        weatherScrim.setBackground(UiKit.gradient(new int[]{0x73040A14, 0xB3040A14}));
        weatherScrim.setAlpha(0f);
        weatherCard.addView(weatherScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout weatherContent = new LinearLayout(this);
        weatherContent.setOrientation(LinearLayout.VERTICAL);
        weatherContent.setPadding(dp(16), dp(16), dp(16), dp(16));
        weatherContent.addView(UiKit.badge(this,
                getString(R.string.weather_current_location), getColor(R.color.deck_accent)),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        weatherTemperature = UiKit.text(this, "—", 44, getColor(R.color.deck_accent), true);
        weatherTemperature.setIncludeFontPadding(false);
        weatherTemperature.setPadding(0, dp(10), 0, 0);
        weatherContent.addView(weatherTemperature, UiKit.fullWidth(this));
        weatherCondition = UiKit.body(this, "");
        weatherCondition.setPadding(0, dp(2), 0, 0);
        weatherContent.addView(weatherCondition, UiKit.fullWidth(this));
        weatherDetails = UiKit.muted(this, "");
        weatherDetails.setPadding(0, dp(6), 0, 0);
        weatherContent.addView(weatherDetails, UiKit.fullWidth(this));
        weatherCard.addView(weatherContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View weatherBorder = new View(this);
        weatherBorder.setBackground(UiKit.shape(0x00000000, dp(20),
                getColor(R.color.deck_border), dp(1)));
        weatherCard.addView(weatherBorder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(weatherCard);

        forecastCard = UiKit.card(this);
        forecastCard.setVisibility(View.GONE);
        forecastContainer = new LinearLayout(this);
        forecastContainer.setOrientation(LinearLayout.VERTICAL);
        forecastCard.addView(forecastContainer, UiKit.fullWidth(this));
        content.addView(forecastCard);

        LinearLayout newsCard = UiKit.card(this);
        newsCard.addView(UiKit.section(this, getString(R.string.news_weather_title)));
        newsStatus = UiKit.status(this, getString(R.string.news_loading));
        newsCard.addView(newsStatus, UiKit.fullWidth(this));
        newsContainer = new LinearLayout(this);
        newsContainer.setOrientation(LinearLayout.VERTICAL);
        newsContainer.setPadding(0, dp(10), 0, 0);
        newsCard.addView(newsContainer, UiKit.fullWidth(this));
        Button newsSettings = UiKit.button(this, getString(R.string.news_settings),
                UiKit.ButtonStyle.SECONDARY);
        newsReadAll = UiKit.button(this, getString(R.string.news_mark_all_read),
                UiKit.ButtonStyle.SECONDARY);
        newsReadAll.setVisibility(View.GONE);
        newsReadAll.setOnClickListener(v -> {
            NewsSettings.markAllRead(this, newsItems);
            Toast.makeText(this, R.string.news_read_done, Toast.LENGTH_SHORT).show();
            renderNews(newsItems);
        });
        newsSpeak = UiKit.button(this, getString(R.string.news_speak),
                UiKit.ButtonStyle.SECONDARY);
        newsSpeak.setVisibility(View.GONE);
        newsSpeak.setOnClickListener(v -> toggleSpeech());
        LinearLayout newsActions = UiKit.row(this);
        newsActions.addView(newsReadAll, UiKit.weighted(this));
        newsActions.addView(newsSpeak, UiKit.weighted(this));
        newsActions.addView(newsSettings, UiKit.weighted(this));
        newsSettings.setOnClickListener(v -> NewsSettingsDialog.show(this, this::loadAll));
        LinearLayout.LayoutParams newsActionsParams = UiKit.fullWidth(this, 46);
        newsActionsParams.topMargin = dp(10);
        newsCard.addView(newsActions, newsActionsParams);
        content.addView(newsCard);

        setContentView(screen);
        UiKit.applySystemBarInsets(screen);
        countriesReady = true;
        countrySpinner.setOnItemSelectedListener(new android.widget.AdapterView
                .OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                       int position, long id) {
                if (countriesReady && position >= 0 && position < countryCodes.size()) {
                    String countryIso = countryCodes.get(position);
                    NewsWeatherStore.setCountryIso(NewsWeatherActivity.this, countryIso);
                    loadAll();
                }
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        if (!PhoneLocation.hasPermission(this)) {
            allowLocationButton.setVisibility(View.VISIBLE);
            locationStatus.setText(R.string.weather_location_permission);
            locationStatus.setTextColor(Theme.color(this, R.color.deck_danger));
        } else {
            allowLocationButton.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadAll();
    }

    @Override
    protected void onPause() {
        stopSpeech();
        handler.removeCallbacks(refreshNewsWeather);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (speech != null) {
            speech.shutdown();
            speech = null;
        }
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        super.onDestroy();
    }

    /**
     * Reads the headlines, or stops. The engine is built the first time somebody asks because most
     * journeys never will, and it goes away with the screen so nothing keeps talking in a pocket.
     */
    private void toggleSpeech() {
        if (speaking) {
            stopSpeech();
            return;
        }
        final String headlines = NewsSettings.spoken(newsItems);
        if (headlines.isEmpty()) {
            Toast.makeText(this, R.string.news_speak_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        if (speech != null) {
            speakNow(headlines);
            return;
        }
        newsSpeak.setEnabled(false);
        speech = new TextToSpeech(this, status -> newsSpeak.post(() -> {
            newsSpeak.setEnabled(true);
            if (status != TextToSpeech.SUCCESS) {
                speech = null;
                Toast.makeText(this, R.string.news_speak_unavailable, Toast.LENGTH_SHORT).show();
                return;
            }
            speakNow(headlines);
        }));
    }

    private void speakNow(String headlines) {
        if (speech == null || headlines == null || headlines.isEmpty()) {
            return;
        }
        int state = speech.setLanguage(speechLocale(headlines));
        if (state == TextToSpeech.LANG_MISSING_DATA || state == TextToSpeech.LANG_NOT_SUPPORTED) {
            speech.setLanguage(Locale.getDefault());
        }
        speaking = true;
        newsSpeak.setText(R.string.news_speak_stop);
        speech.speak(headlines, TextToSpeech.QUEUE_FLUSH, null, "azauto-news");
        handler.removeCallbacks(speechWatch);
        handler.postDelayed(speechWatch, 500L);
    }

    /** Only alive while the voice is talking, so it gives up the moment it is done. */
    private final Runnable speechWatch = new Runnable() {
        @Override
        public void run() {
            if (!speaking) {
                return;
            }
            if (speech == null || !speech.isSpeaking()) {
                speaking = false;
                newsSpeak.setText(R.string.news_speak);
                return;
            }
            handler.postDelayed(this, 500L);
        }
    };

    private void stopSpeech() {
        speaking = false;
        handler.removeCallbacks(speechWatch);
        if (speech != null) {
            speech.stop();
        }
        if (newsSpeak != null) {
            newsSpeak.setText(R.string.news_speak);
        }
    }

    /** Arabic when the page is mostly Arabic, so the voice does not read it as English. */
    private static Locale speechLocale(String text) {
        int arabic = 0;
        int other = 0;
        for (int index = 0; index < text.length(); index++) {
            char c = text.charAt(index);
            if (c >= '؀' && c <= 'ۿ') {
                arabic++;
            } else if (Character.isLetter(c)) {
                other++;
            }
        }
        return arabic > other ? new Locale("ar") : Locale.getDefault();
    }

    private ArrayAdapter<String> createLabelAdapter(List<String> labels) {
        return new ArrayAdapter<String>(this, 0, labels) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                return labelView(position, convertView, parent, false);
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                return labelView(position, convertView, parent, true);
            }

            private View labelView(int position, View convertView, ViewGroup parent,
                                   boolean dropDown) {
                TextView view = convertView instanceof TextView
                        ? (TextView) convertView
                        : UiKit.text(NewsWeatherActivity.this, "", 15,
                        Theme.color(NewsWeatherActivity.this, R.color.deck_text), false);
                view.setText(labels.get(position));
                view.setPadding(dp(14), dp(12), dp(14), dp(12));
                if (dropDown) {
                    view.setBackground(UiKit.shape(Theme.color(NewsWeatherActivity.this, R.color.deck_surface_elevated),
                            dp(8), 0, 0));
                }
                return view;
            }
        };
    }

    private void populateCountries() {
        Locale displayLocale = Locale.getDefault();
        List<Country> countries = new ArrayList<>();
        for (String code : Locale.getISOCountries()) {
            String name = new Locale(displayLocale.getLanguage(), code)
                    .getDisplayCountry(displayLocale);
            countries.add(new Country(code, name));
        }
        Collections.sort(countries, (left, right) -> Collator.getInstance(displayLocale)
                .compare(left.name, right.name));
        for (Country country : countries) {
            countryCodes.add(country.code);
            countryNames.add(country.name);
        }
    }

    private void requestLocationPermission() {
        requestPermissions(new String[]{
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION
        }, 31);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != 31) {
            return;
        }
        if (PhoneLocation.hasPermission(this)) {
            allowLocationButton.setVisibility(View.GONE);
            loadAll();
        } else {
            allowLocationButton.setVisibility(View.VISIBLE);
            locationStatus.setText(R.string.weather_location_permission);
            locationStatus.setTextColor(Theme.color(this, R.color.deck_danger));
        }
    }

    private void loadAll() {
        if (!countriesReady || countrySpinner == null) {
            return;
        }
        final int generation = ++loadGeneration;
        int position = countrySpinner.getSelectedItemPosition();
        if (position < 0 || position >= countryCodes.size()) {
            return;
        }
        String countryIso = countryCodes.get(position);
        NewsWeatherStore.setCountryIso(this, countryIso);
        loadNews(generation);
        loadWeather(generation);
        scheduleNextRefresh();
    }

    private void scheduleNextRefresh() {
        handler.removeCallbacks(refreshNewsWeather);
        long delayMinutes = NewsWeatherStore.getRefreshMinutes(this);
        handler.postDelayed(refreshNewsWeather, delayMinutes * 60_000L);
    }

    private void loadNews(final int generation) {
        if (countrySpinner == null || !countriesReady) {
            return;
        }
        int position = countrySpinner.getSelectedItemPosition();
        if (position < 0 || position >= countryCodes.size()) {
            return;
        }
        final String countryIso = countryCodes.get(position);
        final String countryName = countryNames.get(position);
        newsStatus.setText(R.string.news_loading);
        executor.execute(() -> {
            if (!repository.hasInternet(NewsWeatherActivity.this)) {
                handler.post(() -> {
                    if (generation == loadGeneration) {
                        newsStatus.setText(R.string.news_no_internet);
                        newsStatus.setTextColor(Theme.color(this, R.color.deck_danger));
                    }
                });
                return;
            }
            try {
                List<NewsWeatherRepository.NewsItem> loaded = NewsWeatherRepository.select(
                        repository.loadNews(NewsSettings.feedUrls(NewsWeatherActivity.this,
                                countryIso, countryName)),
                        NewsSettings.blocked(NewsWeatherActivity.this),
                        NewsSettings.priority(NewsWeatherActivity.this),
                        NewsSettings.MAX_HEADLINES);
                handler.post(() -> {
                    if (generation == loadGeneration) {
                        renderNews(loaded);
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == loadGeneration) {
                        newsStatus.setText(getString(R.string.news_load_failed,
                                safeError(error)));
                        newsStatus.setTextColor(Theme.color(this, R.color.deck_danger));
                    }
                });
            }
        });
    }

    private void loadWeather(final int generation) {
        WeatherSettings.City city = WeatherSettings.activeCity(this);
        double[] place = chosenPlace(city);
        if (place != null) {
            // A city the user picked needs neither a permission nor a satellite.
            allowLocationButton.setVisibility(View.GONE);
            locationStatus.setText(city != null
                    ? getString(R.string.weather_place_city, city.name)
                    : getString(R.string.weather_location_saved));
            locationStatus.setTextColor(Theme.color(this, R.color.deck_accent));
            fetchWeather(generation, place[0], place[1]);
            return;
        }
        if (!PhoneLocation.hasPermission(this)) {
            allowLocationButton.setVisibility(View.VISIBLE);
            locationStatus.setText(R.string.weather_location_permission);
            locationStatus.setTextColor(Theme.color(this, R.color.deck_danger));
            weatherTemperature.setText("—");
            weatherCondition.setText("");
            weatherDetails.setText("");
            return;
        }
        allowLocationButton.setVisibility(View.GONE);
        locationStatus.setText(R.string.weather_location_getting);
        locationStatus.setTextColor(Theme.color(this, R.color.deck_accent));
        PhoneLocation.getCurrent(this, executor, handler, new PhoneLocation.Callback() {
            @Override
            public void onLocation(double latitude, double longitude) {
                if (generation != loadGeneration) {
                    return;
                }
                NewsWeatherStore.saveLocation(NewsWeatherActivity.this, latitude, longitude);
                locationStatus.setText(R.string.weather_location_ready);
                locationStatus.setTextColor(Theme.color(NewsWeatherActivity.this, R.color.deck_accent));
                fetchWeather(generation, latitude, longitude);
            }

            @Override
            public void onError(int messageResource) {
                if (generation != loadGeneration) {
                    return;
                }
                locationStatus.setText(messageResource);
                locationStatus.setTextColor(Theme.color(NewsWeatherActivity.this, R.color.deck_danger));
                weatherCondition.setText(messageResource);
                weatherCondition.setTextColor(getColor(R.color.deck_danger));
            }
        });
    }

    /**
     * Where the weather should be read from: a saved city, or the last place the phone knew once the
     * user stopped asking for the live one. Null means the phone still has to be asked.
     */
    private double[] chosenPlace(WeatherSettings.City city) {
        if (city != null) {
            return new double[]{city.latitude, city.longitude};
        }
        return WeatherSettings.automaticLocation(this)
                ? null : NewsWeatherStore.getLastLocation(this);
    }

    private void fetchWeather(final int generation, double latitude, double longitude) {
        weatherTemperature.setText("—");
        weatherCondition.setText(R.string.weather_loading);
        weatherCondition.setTextColor(getColor(R.color.deck_text));
        weatherDetails.setText("");
        renderForecast(null);
        executor.execute(() -> {
            // A reading the user has not yet asked to renew costs no request and no location fix.
            NewsWeatherRepository.Weather cached =
                    WeatherCache.load(NewsWeatherActivity.this, latitude, longitude);
            if (cached != null && !cached.isStale(System.currentTimeMillis(),
                    WeatherSettings.cacheMinutes(NewsWeatherActivity.this))) {
                final NewsWeatherRepository.Weather kept = cached;
                handler.post(() -> renderWeather(generation, kept, null));
                return;
            }
            NewsWeatherRepository.Weather weather = null;
            String unavailable = null;
            if (!repository.hasInternet(NewsWeatherActivity.this)) {
                unavailable = getString(R.string.weather_no_internet);
            } else {
                try {
                    weather = repository.loadWeather(NewsWeatherActivity.this,
                            latitude, longitude);
                } catch (Exception error) {
                    unavailable = getString(R.string.weather_load_failed, safeError(error));
                }
            }
            if (weather == null) {
                // The last reading the phone managed to get is better than a screenful of failure.
                weather = cached;
            }
            final NewsWeatherRepository.Weather reading = weather;
            final String failure = unavailable;
            handler.post(() -> renderWeather(generation, reading, failure));
        });
    }

    private void renderWeather(int generation, NewsWeatherRepository.Weather reading,
            String failure) {
        if (generation != loadGeneration) {
            return;
        }
        if (reading == null) {
            weatherCondition.setText(failure);
            weatherCondition.setTextColor(getColor(R.color.deck_danger));
            return;
        }
        weatherTemperature.setText(WeatherFormat.headline(NewsWeatherActivity.this, reading));
        weatherCondition.setText(WeatherFormat.condition(NewsWeatherActivity.this, reading));
        weatherCondition.setTextColor(getColor(R.color.deck_text));
        weatherDetails.setText(WeatherFormat.summary(NewsWeatherActivity.this, reading));
        showWeatherScene(reading);
        renderForecast(reading.report);
    }

    /**
     * The card's sky: the weather decides what falls unless the user picked a scene, and the photo
     * follows whichever of the two is in charge. The scrim above it carries the same opacity the
     * overlay slider was left on.
     */
    private void showWeatherScene(NewsWeatherRepository.Weather weather) {
        WeatherReport report = weather.report == null ? WeatherReport.NONE : weather.report;
        int minutes = report.minutesOfDay >= 0 ? report.minutesOfDay : localMinutesOfDay();
        WeatherCodes.Phase phase = WeatherSettings.phaseOf(minutes,
                report.sunriseMinutes, report.sunsetMinutes, weather.isDay,
                WeatherSettings.followSun(this), WeatherSettings.sunTransitions(this));
        WeatherSettings.Presentation presentation = WeatherSettings.presentation(this);
        WeatherCodes.Scene scene = presentation.scene != null ? presentation.scene
                : WeatherCodes.sceneFor(weather.code, phase, weather.dust);
        int photo = presentation.scene != null
                ? WeatherCodes.photoFor(presentation.scene, phase != WeatherCodes.Phase.NIGHT)
                : WeatherCodes.backgroundRes(weather.code, phase, weather.dust);
        weatherScene.apply(presentation);
        weatherScene.setScene(photo, scene, phase, weather.dust);
        weatherScrim.setAlpha(Math.min(1f, presentation.overlay));
        if (!weatherSceneShown) {
            weatherSceneShown = true;
            long fade = UiKit.animDuration(this, 650L);
            if (fade > 0L) {
                weatherScrim.animate().alpha(weatherScrim.getAlpha()).setDuration(fade).start();
            } else {
                weatherScrim.setAlpha(weatherScrim.getAlpha());
            }
        }
    }

    /**
     * The rest of today as a row of hours, then the week as a line each. Only the phone shows this;
     * a dashboard in a car is no place for a table.
     */
    private void renderForecast(WeatherReport report) {
        if (forecastCard == null) {
            return;
        }
        forecastContainer.removeAllViews();
        boolean show = report != null && report.hasDetail()
                && WeatherSettings.showForecast(this);
        forecastCard.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) {
            return;
        }
        forecastContainer.addView(sectionTitle(getString(R.string.weather_hourly)));
        LinearLayout hours = UiKit.row(this);
        int hourCount = Math.min(report.hours.size(), WeatherSettings.MAX_FORECAST_HOURS);
        for (int i = 0; i < hourCount; i++) {
            hours.addView(forecastCell(report.hours.get(i)), new LinearLayout.LayoutParams(
                    dp(66), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        android.widget.HorizontalScrollView scroll =
                new android.widget.HorizontalScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(hours, new android.widget.HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        forecastContainer.addView(scroll, UiKit.fullWidth(this));
        if (!report.days.isEmpty()) {
            forecastContainer.addView(sectionTitle(getString(R.string.weather_daily)));
            for (WeatherReport.Day day : report.days) {
                forecastContainer.addView(dayLine(day), UiKit.fullWidth(this));
            }
        }
    }

    private View forecastCell(WeatherReport.Hour hour) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, dp(6), 0, dp(6));
        cell.addView(UiKit.muted(this, WeatherFormat.clock(hour.minutesOfDay)),
                UiKit.fullWidth(this));
        TextView value = UiKit.text(this,
                WeatherFormat.temperature(this, hour.temperature), 15,
                Theme.color(this, R.color.deck_text), true);
        value.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        cell.addView(value, UiKit.fullWidth(this));
        cell.addView(UiKit.muted(this, hour.rainChance > 0
                        ? getString(R.string.weather_rain_chance, hour.rainChance)
                        : getString(WeatherCodes.descriptionRes(hour.code, 0))),
                UiKit.fullWidth(this));
        return cell;
    }

    /** One day: the name, its two temperatures, and what the weather is expected to do. */
    private View dayLine(WeatherReport.Day day) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(7), 0, dp(7));
        String name = day.today ? getString(R.string.weather_today)
                : day.dayName(Locale.getDefault());
        TextView label = UiKit.body(this, name);
        line.addView(label, UiKit.weighted(this));
        TextView code = UiKit.muted(this, getString(WeatherCodes.descriptionRes(day.code, 0)));
        line.addView(code, UiKit.weighted(this));
        TextView span = UiKit.text(this,
                WeatherFormat.temperature(this, day.minTemperature) + " / "
                        + WeatherFormat.temperature(this, day.maxTemperature),
                14, Theme.color(this, R.color.deck_text), false);
        line.addView(span, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return line;
    }

    private TextView sectionTitle(String value) {
        TextView view = UiKit.section(this, value);
        view.setPadding(0, dp(12), 0, dp(2));
        return view;
    }

    private int localMinutesOfDay() {
        Calendar now = Calendar.getInstance();
        return now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
    }

    private void renderNews(List<NewsWeatherRepository.NewsItem> loaded) {
        List<NewsWeatherRepository.NewsItem> shown = new ArrayList<>(loaded);
        newsItems.clear();
        newsItems.addAll(shown);
        List<String> readLinks = NewsSettings.readLinks(this);
        newsContainer.removeAllViews();
        if (shown.isEmpty()) {
            newsStatus.setText(R.string.news_empty);
            newsStatus.setTextColor(Theme.color(this, R.color.deck_muted));
            newsReadAll.setVisibility(View.GONE);
            newsSpeak.setVisibility(View.GONE);
            return;
        }
        newsReadAll.setVisibility(View.VISIBLE);
        newsSpeak.setVisibility(View.VISIBLE);
        newsStatus.setText(getString(R.string.news_loaded, shown.size()));
        newsStatus.setTextColor(Theme.color(this, R.color.deck_accent));
        for (NewsWeatherRepository.NewsItem item : shown) {
            LinearLayout row = UiKit.row(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(14));
            row.setBackground(UiKit.ripple(Theme.color(this, R.color.deck_surface), 0xFF22304A,
                    dp(14), Theme.color(this, R.color.deck_border), dp(1)));
            LinearLayout meta = UiKit.row(this);
            if (!item.source.isEmpty()) {
                meta.addView(UiKit.badge(this, item.source, Theme.color(this, R.color.deck_accent)));
            }
            String date = NewsWeatherRepository.formatPubDate(item.publishedAt);
            if (!date.isEmpty()) {
                TextView dateView = UiKit.text(this, date, 11,
                        Theme.color(this, R.color.deck_muted), false);
                dateView.setGravity(android.view.Gravity.END);
                LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                dateParams.setMarginStart(dp(8));
                meta.addView(dateView, dateParams);
            }
            if (meta.getChildCount() > 0) {
                row.addView(meta, UiKit.fullWidth(this));
            }
            TextView titleView = UiKit.text(this, item.title, 15,
                    Theme.color(this, R.color.deck_text), true);
            titleView.setMaxLines(3);
            titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            titleView.setPadding(0, dp(8), 0, 0);
            row.addView(titleView, UiKit.fullWidth(this));
            boolean kept = NewsSettings.isSaved(this, item.link);
            boolean read = readLinks.contains(item.link);
            if (kept || read) {
                TextView flag = UiKit.text(this,
                        kept ? getString(R.string.news_saved_add)
                                : getString(R.string.news_read_done),
                        11, Theme.color(this, R.color.deck_accent), true);
                flag.setPadding(0, dp(6), 0, 0);
                row.addView(flag, UiKit.fullWidth(this));
            }
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                NewsSettings.markRead(this, item.link);
                openArticle(item.link);
            });
            row.setOnLongClickListener(v -> {
                Toast.makeText(this, NewsSettings.toggleSaved(this, item.title, item.link,
                                item.source)
                        ? R.string.news_saved_add : R.string.news_saved_remove,
                        Toast.LENGTH_SHORT).show();
                renderNews(shown);
                return true;
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = dp(8);
            row.setLayoutParams(params);
            newsContainer.addView(row, params);
        }
    }

    private void openArticle(String link) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (Exception error) {
            Toast.makeText(this, R.string.news_no_browser, Toast.LENGTH_LONG).show();
        }
    }

    private String safeError(Exception error) {
        String message = error.getMessage();
        return message == null || message.isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class Country {
        final String code;
        final String name;

        Country(String code, String name) {
            this.code = code;
            this.name = name;
        }
    }
}
