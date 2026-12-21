package org.adham.drivdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * What the user has said about the weather: which place to read, which units to say it in, how the
 * card should paint itself, and how often it is worth asking the provider. Every default here is the
 * behaviour that shipped before these options existed, so a phone that never opens this screen keeps
 * drawing exactly what it used to.
 *
 * <p>The arithmetic is kept apart from the preferences on purpose: {@link #of}, {@link #phaseOf} and
 * the city encoding are plain functions a test can call without a device.
 */
public final class WeatherSettings {
    /** The scene follows the weather rather than a hand-picked one. */
    public static final int SCENE_AUTO = -1;
    /** The phone's own position is used instead of a saved city. */
    public static final int CITY_AUTO = -1;
    /** The shipped card: the condition's photo with the weather moving over it. */
    public static final int BACKGROUND_DEFAULT = 0;
    /** The same photo, held still. */
    public static final int BACKGROUND_STATIC = 1;
    /** No photo at all: the sky and its weather drawn on their own. */
    public static final int BACKGROUND_ANIMATED = 2;
    /** How many hours the phone can show, whatever the provider sent. */
    public static final int MAX_FORECAST_HOURS = 12;

    /** Where each slider's travel starts and ends, in percent of the shipped value. */
    static final int SPEED_MIN = 25, SPEED_MAX = 200;
    static final int DENSITY_MIN = 25, DENSITY_MAX = 150;
    static final int BRIGHT_MIN = 40, BRIGHT_MAX = 140;
    static final int OVERLAY_MIN = 0, OVERLAY_MAX = 120;
    private static final int FULL = 100;
    private static final int[] REFRESH_MINUTES = {15, 30, 60, 180, 360};
    private static final int DEFAULT_REFRESH = 30;

    private static final String PREFS = "azauto_weather_v1";
    private static final String KEY_AUTO_LOCATION = "automatic_location";
    private static final String KEY_CITIES = "cities";
    private static final String KEY_SELECTED_CITY = "selected_city";
    private static final String KEY_FAHRENHEIT = "fahrenheit";
    private static final String KEY_FEELS_LIKE = "feels_like";
    private static final String KEY_REFRESH = "refresh_minutes";
    private static final String KEY_AUTO_DAYNIGHT = "auto_day_night";
    private static final String KEY_SUN_TRANSITIONS = "sun_transitions";
    private static final String KEY_SCENE = "manual_scene";
    private static final String KEY_BACKGROUND = "background_mode";
    private static final String KEY_SPEED = "speed_percent";
    private static final String KEY_DENSITY = "density_percent";
    private static final String KEY_BRIGHTNESS = "brightness_percent";
    private static final String KEY_OVERLAY = "overlay_percent";
    private static final String KEY_BATTERY = "battery_saver";
    private static final String KEY_FORECAST = "show_forecast";

    private WeatherSettings() {
    }

    /**
     * Everything a card needs to draw one weather, with the user's numbers already inside their
     * range. {@code scene} is null when the weather itself decides what falls.
     */
    public static final class Presentation {
        public final float speed;
        public final float density;
        public final float brightness;
        public final float overlay;
        public final boolean photo;
        public final boolean particles;
        public final boolean animate;
        public final WeatherCodes.Scene scene;

        Presentation(float speed, float density, float brightness, float overlay,
                boolean photo, boolean particles, boolean animate, WeatherCodes.Scene scene) {
            this.speed = speed;
            this.density = density;
            this.brightness = brightness;
            this.overlay = overlay;
            this.photo = photo;
            this.particles = particles;
            this.animate = animate;
            this.scene = scene;
        }
    }

    /** A place the user chose once and kept, so a phone with no signal still has a home weather. */
    public static final class City {
        public final String name;
        public final double latitude;
        public final double longitude;

        public City(String name, double latitude, double longitude) {
            this.name = name == null ? "" : name;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    /**
     * The pure half of the appearance settings: percentages in, drawing flags out. A hundred percent
     * on every slider reproduces the shipped card, and {@link #SCENE_AUTO} leaves the weather in
     * charge of what falls.
     */
    public static Presentation of(int speedPercent, int densityPercent, int brightnessPercent,
            int overlayPercent, int backgroundMode, int sceneOrdinal) {
        WeatherCodes.Scene[] values = WeatherCodes.Scene.values();
        WeatherCodes.Scene scene = sceneOrdinal >= 0 && sceneOrdinal < values.length
                ? values[sceneOrdinal] : null;
        return new Presentation(
                clamp(speedPercent, SPEED_MIN, SPEED_MAX, FULL) / 100f,
                clamp(densityPercent, DENSITY_MIN, DENSITY_MAX, FULL) / 100f,
                clamp(brightnessPercent, BRIGHT_MIN, BRIGHT_MAX, FULL) / 100f,
                clamp(overlayPercent, OVERLAY_MIN, OVERLAY_MAX, FULL) / 100f,
                backgroundMode != BACKGROUND_ANIMATED,
                backgroundMode != BACKGROUND_STATIC,
                backgroundMode != BACKGROUND_STATIC,
                scene);
    }

    /** A stored number that fell outside the slider's travel, pulled back or replaced by its default. */
    static int clamp(int value, int min, int max, int fallback) {
        if (value < min || value > max) {
            return fallback;
        }
        return value;
    }

    /**
     * The moment of day the card should paint. Following the sun is the shipped behaviour; without
     * it the clock alone decides, and the golden hour can be switched off on its own.
     */
    public static WeatherCodes.Phase phaseOf(int minutesOfDay, int sunriseMinutes,
            int sunsetMinutes, boolean isDay, boolean followSun, boolean sunTransitions) {
        WeatherCodes.Phase phase = followSun
                ? WeatherCodes.phaseFor(minutesOfDay, sunriseMinutes, sunsetMinutes, isDay)
                : WeatherCodes.phaseFor(minutesOfDay, -1, -1);
        if (sunTransitions) {
            return phase;
        }
        if (phase == WeatherCodes.Phase.SUNRISE) {
            return WeatherCodes.Phase.MORNING;
        }
        return phase == WeatherCodes.Phase.SUNSET ? WeatherCodes.Phase.DAY : phase;
    }

    /** The temperature in the unit the user reads, from the Celsius the provider answers in. */
    public static double convert(double celsius, boolean fahrenheit) {
        return fahrenheit ? celsius * 9 / 5 + 32 : celsius;
    }

    // ---------------------------------------------------------------- the place

    public static boolean automaticLocation(Context context) {
        return preferences(context).getBoolean(KEY_AUTO_LOCATION, true);
    }

    /** Saved cities, in the order they were added. */
    public static List<City> cities(Context context) {
        return decode(preferences(context).getString(KEY_CITIES, ""));
    }

    /** Adds a city and puts it in charge, or just selects it when the list already knows the place. */
    public static int saveCity(Context context, City city) {
        List<City> cities = cities(context);
        int index = indexOf(cities, city);
        if (index < 0) {
            cities.add(city);
            index = cities.size() - 1;
        }
        preferences(context).edit()
                .putString(KEY_CITIES, encode(cities))
                .putInt(KEY_SELECTED_CITY, index)
                .putBoolean(KEY_AUTO_LOCATION, false)
                .apply();
        return index;
    }

    public static void removeCity(Context context, int index) {
        List<City> cities = cities(context);
        if (index < 0 || index >= cities.size()) {
            return;
        }
        cities.remove(index);
        preferences(context).edit()
                .putString(KEY_CITIES, encode(cities))
                .putInt(KEY_SELECTED_CITY, selectedCity(context) == index
                        ? CITY_AUTO : shift(selectedCity(context), index))
                .apply();
    }

    /** The city whose weather is on screen, or null while the phone is still being asked. */
    public static City activeCity(Context context) {
        int index = selectedCity(context);
        List<City> cities = cities(context);
        return index < 0 || index >= cities.size() ? null : cities.get(index);
    }

    /** Which saved city is in charge, or {@link #CITY_AUTO} for the phone's own position. */
    public static int selectedCity(Context context) {
        int index = preferences(context).getInt(KEY_SELECTED_CITY, CITY_AUTO);
        return index >= 0 && index < cities(context).size() ? index : CITY_AUTO;
    }

    public static void setSelectedCity(Context context, int index) {
        preferences(context).edit()
                .putInt(KEY_SELECTED_CITY, index)
                .putBoolean(KEY_AUTO_LOCATION, index < 0)
                .apply();
    }

    /** Losing a city moves the choice down one when it pointed past the hole. */
    static int shift(int selected, int removed) {
        return selected > removed ? selected - 1 : selected;
    }

    /** Cities and coordinates, written the way the preference is stored. */
    static String encode(List<City> cities) {
        StringBuilder text = new StringBuilder();
        for (City city : cities) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(city.name.replace(';', ',').replace('|', '/'))
                    .append('|')
                    .append(String.format(Locale.US, "%.4f", city.latitude))
                    .append(',')
                    .append(String.format(Locale.US, "%.4f", city.longitude));
        }
        return text.toString();
    }

    static List<City> decode(String stored) {
        List<City> cities = new ArrayList<>();
        if (stored == null || stored.isEmpty()) {
            return cities;
        }
        for (String entry : stored.split(";")) {
            int bar = entry.lastIndexOf('|');
            if (bar <= 0 || bar == entry.length() - 1) {
                continue;
            }
            String[] parts = entry.substring(bar + 1).split(",");
            if (parts.length != 2) {
                continue;
            }
            try {
                double latitude = Double.parseDouble(parts[0]);
                double longitude = Double.parseDouble(parts[1]);
                if (Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
                    continue;
                }
                cities.add(new City(entry.substring(0, bar).trim(), latitude, longitude));
            } catch (NumberFormatException ignored) {
            }
        }
        return cities;
    }

    /** Two cities are the same place when they sit closer than about a kilometre apart. */
    static int indexOf(List<City> cities, City city) {
        for (int i = 0; i < cities.size(); i++) {
            City other = cities.get(i);
            if (Math.abs(other.latitude - city.latitude) < 0.01
                    && Math.abs(other.longitude - city.longitude) < 0.01) {
                return i;
            }
        }
        return -1;
    }

    // ---------------------------------------------------------------- the reading

    public static boolean fahrenheit(Context context) {
        return preferences(context).getBoolean(KEY_FAHRENHEIT, false);
    }

    /** Whether the big number is the air temperature or what it feels like on skin. */
    public static boolean feelsLike(Context context) {
        return preferences(context).getBoolean(KEY_FEELS_LIKE, false);
    }

    /**
     * How long a reading stays good enough to reuse. Shorter than the screen's own refresh it means no
     * new request and no new fix, which is what keeps the API and the GPS quiet.
     */
    public static int refreshMinutes(Context context) {
        return clamp(preferences(context).getInt(KEY_REFRESH, DEFAULT_REFRESH),
                REFRESH_MINUTES[0], REFRESH_MINUTES[REFRESH_MINUTES.length - 1], DEFAULT_REFRESH);
    }

    public static boolean batterySaving(Context context) {
        return preferences(context).getBoolean(KEY_BATTERY, false);
    }

    /**
     * How old a reading the car may still show. Battery saving stretches the wait, because a dust
     * request and a location fix are the two things it is there to avoid.
     */
    public static int cacheMinutes(Context context) {
        return batterySaving(context) ? Math.max(refreshMinutes(context), 180)
                : refreshMinutes(context);
    }

    // ---------------------------------------------------------------- the painting

    public static boolean followSun(Context context) {
        return preferences(context).getBoolean(KEY_AUTO_DAYNIGHT, true);
    }

    public static boolean sunTransitions(Context context) {
        return preferences(context).getBoolean(KEY_SUN_TRANSITIONS, true);
    }

    public static int manualScene(Context context) {
        return preferences(context).getInt(KEY_SCENE, SCENE_AUTO);
    }

    public static int backgroundMode(Context context) {
        int mode = preferences(context).getInt(KEY_BACKGROUND, BACKGROUND_DEFAULT);
        return mode == BACKGROUND_STATIC || mode == BACKGROUND_ANIMATED ? mode : BACKGROUND_DEFAULT;
    }

    /**
     * Whether the phone shows the hours and the week under the reading. Off until it is asked for,
     * because a card that was not on the screen before is a change to the screen.
     */
    public static boolean showForecast(Context context) {
        return preferences(context).getBoolean(KEY_FORECAST, false);
    }

    public static int speedPercent(Context context) {
        return preferences(context).getInt(KEY_SPEED, FULL);
    }

    public static int densityPercent(Context context) {
        return preferences(context).getInt(KEY_DENSITY, FULL);
    }

    public static int brightnessPercent(Context context) {
        return preferences(context).getInt(KEY_BRIGHTNESS, FULL);
    }

    public static int overlayPercent(Context context) {
        return preferences(context).getInt(KEY_OVERLAY, FULL);
    }

    /** The card's own appearance, read once so drawing it does not open the file five times. */
    public static Presentation presentation(Context context) {
        return look(context).presentation();
    }

    /**
     * Every stored weather choice as one value. The display screen holds a candidate of these while
     * the preview is being judged, so nothing reaches the file until the viewer says apply.
     */
    public static final class Look {
        public final boolean fahrenheit;
        public final int backgroundMode;
        public final int speedPercent;
        public final int densityPercent;
        public final int brightnessPercent;
        public final int overlayPercent;
        public final int sceneOrdinal;

        Look(boolean fahrenheit, int backgroundMode, int speedPercent, int densityPercent,
                int brightnessPercent, int overlayPercent, int sceneOrdinal) {
            this.fahrenheit = fahrenheit;
            this.backgroundMode = backgroundMode;
            this.speedPercent = speedPercent;
            this.densityPercent = densityPercent;
            this.brightnessPercent = brightnessPercent;
            this.overlayPercent = overlayPercent;
            this.sceneOrdinal = sceneOrdinal;
        }

        /** The drawing flags these percentages produce, with the same clamping the card uses. */
        public Presentation presentation() {
            return of(speedPercent, densityPercent, brightnessPercent, overlayPercent,
                    backgroundMode, sceneOrdinal);
        }
    }

    public static Look look(Context context) {
        SharedPreferences preferences = preferences(context);
        return new Look(preferences.getBoolean(KEY_FAHRENHEIT, false),
                backgroundMode(context),
                preferences.getInt(KEY_SPEED, FULL),
                preferences.getInt(KEY_DENSITY, FULL),
                preferences.getInt(KEY_BRIGHTNESS, FULL),
                preferences.getInt(KEY_OVERLAY, FULL),
                manualScene(context));
    }

    public static void setLook(Context context, Look value) {
        preferences(context).edit()
                .putBoolean(KEY_FAHRENHEIT, value.fahrenheit)
                .putInt(KEY_BACKGROUND, value.backgroundMode)
                .putInt(KEY_SPEED, value.speedPercent)
                .putInt(KEY_DENSITY, value.densityPercent)
                .putInt(KEY_BRIGHTNESS, value.brightnessPercent)
                .putInt(KEY_OVERLAY, value.overlayPercent)
                .putInt(KEY_SCENE, value.sceneOrdinal)
                .apply();
    }

    // ---------------------------------------------------------------- the screen

    /**
     * The weather options as one dialog, shaped like the other settings sheets: a label, the control
     * under it, and a save that only writes when it is pressed.
     */
    public static void show(Activity activity, Runnable onSaved) {
        Handler main = new Handler(Looper.getMainLooper());
        ExecutorService worker = Executors.newSingleThreadExecutor();

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 16), dp(activity, 2), dp(activity, 16), 0);

        body.addView(section(activity, activity.getString(R.string.weather_temperature)));
        body.addView(caption(activity, activity.getString(R.string.weather_units)));
        final Spinner units = UiKit.spinner(activity);
        units.setAdapter(simpleAdapter(activity, R.array.weather_units_entries));
        units.setSelection(fahrenheit(activity) ? 1 : 0);
        body.addView(units, UiKit.fullWidth(activity, 48));
        final CheckBox feelsLikeBox = UiKit.checkBox(activity,
                activity.getString(R.string.weather_feels_like));
        feelsLikeBox.setChecked(feelsLike(activity));
        body.addView(feelsLikeBox, UiKit.fullWidth(activity));

        body.addView(section(activity, activity.getString(R.string.weather_place)));
        final CheckBox autoLocation = UiKit.checkBox(activity,
                activity.getString(R.string.weather_auto_location));
        autoLocation.setChecked(automaticLocation(activity));
        body.addView(autoLocation, UiKit.fullWidth(activity));
        final EditText cityInput = UiKit.input(activity,
                activity.getString(R.string.weather_city_hint), false);
        body.addView(cityInput, UiKit.fullWidth(activity));
        final TextView cityNote = note(activity, "");
        body.addView(cityNote, UiKit.fullWidth(activity));
        Button search = UiKit.button(activity, activity.getString(R.string.weather_city_search),
                UiKit.ButtonStyle.SECONDARY);
        body.addView(search, UiKit.fullWidth(activity, 46));
        final LinearLayout favourites = new LinearLayout(activity);
        favourites.setOrientation(LinearLayout.VERTICAL);
        body.addView(favourites, UiKit.fullWidth(activity));
        final Runnable redrawCities = () -> renderCities(activity, favourites, autoLocation);
        redrawCities.run();

        body.addView(section(activity, activity.getString(R.string.news_refresh_interval)));
        final Spinner refresh = UiKit.spinner(activity);
        refresh.setAdapter(simpleAdapter(activity, R.array.weather_refresh_intervals));
        refresh.setSelection(refreshIndex(refreshMinutes(activity)));
        body.addView(refresh, UiKit.fullWidth(activity, 48));
        body.addView(note(activity, activity.getString(R.string.weather_refresh_note)),
                UiKit.fullWidth(activity));
        final CheckBox battery = UiKit.checkBox(activity,
                activity.getString(R.string.weather_battery_saver));
        battery.setChecked(batterySaving(activity));
        body.addView(battery, UiKit.fullWidth(activity));
        body.addView(note(activity, activity.getString(R.string.weather_battery_note)),
                UiKit.fullWidth(activity));

        body.addView(section(activity, activity.getString(R.string.weather_sky)));
        final CheckBox dayNight = UiKit.checkBox(activity,
                activity.getString(R.string.weather_auto_day_night));
        dayNight.setChecked(followSun(activity));
        body.addView(dayNight, UiKit.fullWidth(activity));
        final CheckBox transitions = UiKit.checkBox(activity,
                activity.getString(R.string.weather_sun_transitions));
        transitions.setChecked(sunTransitions(activity));
        body.addView(transitions, UiKit.fullWidth(activity));
        body.addView(caption(activity, activity.getString(R.string.weather_scene)));
        final Spinner scene = UiKit.spinner(activity);
        scene.setAdapter(simpleAdapter(activity, R.array.weather_scenes));
        scene.setSelection(clamp(manualScene(activity) + 1, 0,
                WeatherCodes.Scene.values().length, 0));
        body.addView(scene, UiKit.fullWidth(activity, 48));
        body.addView(caption(activity, activity.getString(R.string.weather_background)));
        final Spinner background = UiKit.spinner(activity);
        background.setAdapter(simpleAdapter(activity, R.array.weather_backgrounds));
        background.setSelection(backgroundMode(activity));
        body.addView(background, UiKit.fullWidth(activity, 48));

        body.addView(section(activity, activity.getString(R.string.weather_look)));
        final SeekBar speed = slider(activity, SPEED_MIN, SPEED_MAX, speedPercent(activity));
        body.addView(adjustable(activity, activity.getString(R.string.weather_animation_speed),
                speed, SPEED_MIN), UiKit.fullWidth(activity));
        final SeekBar density = slider(activity, DENSITY_MIN, DENSITY_MAX, densityPercent(activity));
        body.addView(adjustable(activity, activity.getString(R.string.weather_animation_density),
                density, DENSITY_MIN), UiKit.fullWidth(activity));
        final SeekBar brightness = slider(activity, BRIGHT_MIN, BRIGHT_MAX,
                brightnessPercent(activity));
        body.addView(adjustable(activity, activity.getString(R.string.weather_background_brightness),
                brightness, BRIGHT_MIN), UiKit.fullWidth(activity));
        final SeekBar overlay = slider(activity, OVERLAY_MIN, OVERLAY_MAX, overlayPercent(activity));
        body.addView(adjustable(activity, activity.getString(R.string.weather_overlay_opacity),
                overlay, OVERLAY_MIN), UiKit.fullWidth(activity));
        final CheckBox forecast = UiKit.checkBox(activity,
                activity.getString(R.string.weather_show_forecast));
        forecast.setChecked(showForecast(activity));
        body.addView(forecast, UiKit.fullWidth(activity));

        search.setOnClickListener(v -> {
            String query = cityInput.getText().toString().trim();
            if (query.isEmpty()) {
                cityNote.setText(R.string.weather_city_hint);
                return;
            }
            cityNote.setText(R.string.weather_city_searching);
            search.setEnabled(false);
            try {
                worker.execute(() -> {
                    List<City> found;
                    try {
                        found = new NewsWeatherRepository().searchCities(query);
                    } catch (Exception error) {
                        found = Collections.emptyList();
                    }
                    final List<City> results = found;
                    main.post(() -> {
                        search.setEnabled(true);
                        if (results.isEmpty()) {
                            cityNote.setText(R.string.weather_city_none);
                            return;
                        }
                        cityNote.setText("");
                        chooseCity(activity, results, city -> {
                            saveCity(activity, city);
                            autoLocation.setChecked(false);
                            redrawCities.run();
                        });
                    });
                });
            } catch (RuntimeException ignored) {
                search.setEnabled(true);
                cityNote.setText(R.string.weather_city_none);
            }
        });

        AlertDialog dialog = UiKit.dialog(activity)
                .setTitle(R.string.weather_settings_title)
                .setView(scrolled(activity, body))
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    preferences(activity).edit()
                            .putBoolean(KEY_AUTO_LOCATION, autoLocation.isChecked())
                            .putBoolean(KEY_FEELS_LIKE, feelsLikeBox.isChecked())
                            .putBoolean(KEY_FAHRENHEIT,
                                    units.getSelectedItemPosition() == 1)
                            .putInt(KEY_REFRESH,
                                    REFRESH_MINUTES[clamp(refresh.getSelectedItemPosition(), 0,
                                            REFRESH_MINUTES.length - 1,
                                            refreshIndex(DEFAULT_REFRESH))])
                            .putBoolean(KEY_BATTERY, battery.isChecked())
                            .putBoolean(KEY_AUTO_DAYNIGHT, dayNight.isChecked())
                            .putBoolean(KEY_SUN_TRANSITIONS, transitions.isChecked())
                            .putInt(KEY_SCENE, scene.getSelectedItemPosition() - 1)
                            .putInt(KEY_BACKGROUND, background.getSelectedItemPosition())
                            .putInt(KEY_SPEED, speed.getProgress() + SPEED_MIN)
                            .putInt(KEY_DENSITY, density.getProgress() + DENSITY_MIN)
                            .putInt(KEY_BRIGHTNESS, brightness.getProgress() + BRIGHT_MIN)
                            .putInt(KEY_OVERLAY, overlay.getProgress() + OVERLAY_MIN)
                            .putBoolean(KEY_FORECAST, forecast.isChecked())
                            .apply();
                    if (onSaved != null) {
                        onSaved.run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener(ignored -> worker.shutdownNow())
                .create();
        dialog.setButton(AlertDialog.BUTTON_NEUTRAL,
                activity.getString(R.string.weather_settings_reset), (d, w) -> {
                    clear(activity);
                    if (onSaved != null) {
                        onSaved.run();
                    }
                });
        dialog.show();
    }

    /** The saved cities as rows: a tap makes one the weather place, a long press forgets it. */
    private static void renderCities(Activity activity, LinearLayout holder,
            CheckBox autoLocation) {
        holder.removeAllViews();
        List<City> cities = cities(activity);
        int selected = selectedCity(activity);
        for (int index = 0; index < cities.size(); index++) {
            City city = cities.get(index);
            boolean chosen = index == selected;
            CheckedTextView row = UiKit.listItem(activity, city.name, activity.getString(
                    chosen ? R.string.weather_city_using : R.string.weather_city_use));
            row.setTextColor(Theme.color(activity,
                    chosen ? R.color.deck_accent : R.color.deck_text));
            final int position = index;
            row.setOnClickListener(v -> {
                setSelectedCity(activity, position);
                autoLocation.setChecked(false);
                renderCities(activity, holder, autoLocation);
                android.widget.Toast.makeText(activity, R.string.weather_city_using,
                        android.widget.Toast.LENGTH_SHORT).show();
            });
            row.setOnLongClickListener(v -> {
                UiKit.dialog(activity)
                        .setTitle(city.name)
                        .setMessage(R.string.weather_city_remove)
                        .setPositiveButton(android.R.string.ok, (d, w) -> {
                            removeCity(activity, position);
                            renderCities(activity, holder, autoLocation);
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                return true;
            });
            holder.addView(row, UiKit.fullWidth(activity, 52));
        }
    }

    private static void chooseCity(Activity activity, List<City> cities,
            Consumer<City> onPick) {
        String[] names = new String[cities.size()];
        for (int i = 0; i < cities.size(); i++) {
            names[i] = cities.get(i).name;
        }
        UiKit.dialog(activity)
                .setTitle(R.string.weather_city_search)
                .setItems(names, (d, which) -> onPick.accept(cities.get(which)))
                .show();
    }

    static int refreshIndex(int minutes) {
        for (int i = 0; i < REFRESH_MINUTES.length; i++) {
            if (REFRESH_MINUTES[i] == minutes) {
                return i;
            }
        }
        return 1;
    }

    private static ArrayAdapter<String> simpleAdapter(Activity activity, int arrayResource) {
        List<String> labels = new ArrayList<>();
        Collections.addAll(labels, activity.getResources().getStringArray(arrayResource));
        return new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, labels);
    }

    private static TextView section(Activity activity, String value) {
        TextView view = UiKit.section(activity, value);
        view.setPadding(0, dp(activity, 14), 0, dp(activity, 4));
        return view;
    }

    private static TextView caption(Activity activity, String value) {
        TextView view = UiKit.body(activity, value);
        view.setPadding(0, dp(activity, 10), 0, dp(activity, 2));
        return view;
    }

    private static TextView note(Activity activity, String value) {
        TextView view = UiKit.muted(activity, value);
        view.setPadding(0, dp(activity, 4), 0, dp(activity, 8));
        return view;
    }

    /** A slider with its caption and a readout that moves with it. */
    private static LinearLayout adjustable(Activity activity, String caption, SeekBar bar,
            int offset) {
        LinearLayout block = new LinearLayout(activity);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, dp(activity, 8), 0, 0);
        LinearLayout head = UiKit.row(activity);
        head.addView(UiKit.body(activity, caption), UiKit.weighted(activity));
        final TextView readout = UiKit.muted(activity,
                activity.getString(R.string.weather_percent, bar.getProgress() + offset));
        head.addView(readout, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        block.addView(head, UiKit.fullWidth(activity));
        block.addView(bar, UiKit.fullWidth(activity, 34));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar source, int progress, boolean fromUser) {
                readout.setText(activity.getString(R.string.weather_percent, progress + offset));
            }

            @Override
            public void onStartTrackingTouch(SeekBar source) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar source) {
            }
        });
        return block;
    }

    private static SeekBar slider(Activity activity, int min, int max, int value) {
        SeekBar bar = UiKit.seekBar(activity);
        bar.setMax(max - min);
        bar.setProgress(clamp(value - min, 0, max - min, max - min));
        return bar;
    }

    private static ScrollView scrolled(Activity activity, View body) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setClipToPadding(false);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    // ---------------------------------------------------------------- storage

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Back to the card every phone shipped with, with the saved cities kept. */
    public static void clear(Context context) {
        preferences(context).edit()
                .remove(KEY_AUTO_LOCATION)
                .remove(KEY_SELECTED_CITY)
                .remove(KEY_FAHRENHEIT)
                .remove(KEY_FEELS_LIKE)
                .remove(KEY_REFRESH)
                .remove(KEY_AUTO_DAYNIGHT)
                .remove(KEY_SUN_TRANSITIONS)
                .remove(KEY_SCENE)
                .remove(KEY_BACKGROUND)
                .remove(KEY_SPEED)
                .remove(KEY_DENSITY)
                .remove(KEY_BRIGHTNESS)
                .remove(KEY_OVERLAY)
                .remove(KEY_BATTERY)
                .remove(KEY_FORECAST)
                .apply();
    }

    private static int dp(Context context, int value) {
        return UiKit.dp(context, value);
    }
}
