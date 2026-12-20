package org.adham.drivdeck;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
    private WeatherSceneView weatherScene;
    private View weatherScrim;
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

        LinearLayout newsCard = UiKit.card(this);
        newsCard.addView(UiKit.section(this, getString(R.string.news_weather_title)));
        newsStatus = UiKit.status(this, getString(R.string.news_loading));
        newsCard.addView(newsStatus, UiKit.fullWidth(this));
        newsContainer = new LinearLayout(this);
        newsContainer.setOrientation(LinearLayout.VERTICAL);
        newsContainer.setPadding(0, dp(10), 0, 0);
        newsCard.addView(newsContainer, UiKit.fullWidth(this));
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
        handler.removeCallbacks(refreshNewsWeather);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        super.onDestroy();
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
        final String language = NewsWeatherStore.getNewsLanguage(this);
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
                List<NewsWeatherRepository.NewsItem> loaded =
                        repository.loadNews(countryIso, countryName, language);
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

    private void fetchWeather(final int generation, double latitude, double longitude) {
        weatherTemperature.setText("—");
        weatherCondition.setText(R.string.weather_loading);
        weatherCondition.setTextColor(getColor(R.color.deck_text));
        weatherDetails.setText("");
        executor.execute(() -> {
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
                weather = WeatherCache.load(NewsWeatherActivity.this, latitude, longitude);
            }
            final NewsWeatherRepository.Weather reading = weather;
            final String failure = unavailable;
            handler.post(() -> {
                if (generation != loadGeneration) {
                    return;
                }
                if (reading == null) {
                    weatherCondition.setText(failure);
                    weatherCondition.setTextColor(getColor(R.color.deck_danger));
                    return;
                }
                weatherTemperature.setText(WeatherFormat.temperature(
                        NewsWeatherActivity.this, reading.temperature));
                weatherCondition.setText(WeatherFormat.condition(
                        NewsWeatherActivity.this, reading));
                weatherCondition.setTextColor(getColor(R.color.deck_text));
                weatherDetails.setText(WeatherFormat.summary(
                        NewsWeatherActivity.this, reading));
                showWeatherScene(reading);
            });
        });
    }

    private void showWeatherScene(NewsWeatherRepository.Weather weather) {
        WeatherReport report = weather.report == null ? WeatherReport.NONE : weather.report;
        int minutes = report.minutesOfDay >= 0 ? report.minutesOfDay : localMinutesOfDay();
        WeatherCodes.Phase phase = WeatherCodes.phaseFor(minutes,
                report.sunriseMinutes, report.sunsetMinutes, weather.isDay);
        weatherScene.setScene(WeatherCodes.backgroundRes(weather.code, phase, weather.dust),
                WeatherCodes.sceneFor(weather.code, phase, weather.dust), phase, weather.dust);
        if (!weatherSceneShown) {
            weatherSceneShown = true;
            weatherScrim.animate().alpha(1f).setDuration(650).start();
        }
    }

    private int localMinutesOfDay() {
        Calendar now = Calendar.getInstance();
        return now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
    }

    private void renderNews(List<NewsWeatherRepository.NewsItem> loaded) {
        newsItems.clear();
        newsItems.addAll(loaded);
        newsContainer.removeAllViews();
        if (loaded.isEmpty()) {
            newsStatus.setText(R.string.news_empty);
            newsStatus.setTextColor(Theme.color(this, R.color.deck_muted));
            return;
        }
        newsStatus.setText(getString(R.string.news_loaded, loaded.size()));
        newsStatus.setTextColor(Theme.color(this, R.color.deck_accent));
        for (NewsWeatherRepository.NewsItem item : loaded) {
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
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> openArticle(item.link));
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
