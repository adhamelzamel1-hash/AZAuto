package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.content.SharedPreferences;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CarMediaBrowser {
    public interface Callback {
        void playQueue(java.util.List<DeckItem> items, int startIndex, boolean loop);

        void skipNext();

        void skipPrevious();

        void playDemo();

        void playYouTube(String videoId, String title);

        void requestVideoPermission();

        void openPhoneSetup(Class<?> activityClass);

        void openPhoneFolderPicker();

        void openArticle(String link);

        void openPlayerScreen();

        void togglePlayback();
    }

    public static final class NowPlaying {
        public final boolean hasMedia;
        public final boolean playing;
        public final String title;
        public final String subtitle;
        public final String state;
        public final String time;
        public final float fraction;
        public final boolean hasNext;
        public final boolean hasPrevious;

        public NowPlaying(boolean hasMedia, boolean playing, String title, String subtitle,
                          String state, String time, float fraction) {
            this(hasMedia, playing, title, subtitle, state, time, fraction, false, false);
        }

        public NowPlaying(boolean hasMedia, boolean playing, String title, String subtitle,
                          String state, String time, float fraction, boolean hasNext,
                          boolean hasPrevious) {
            this.hasMedia = hasMedia;
            this.playing = playing;
            this.title = title == null ? "" : title;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.state = state == null ? "" : state;
            this.time = time == null ? "" : time;
            this.fraction = fraction;
            this.hasNext = hasNext;
            this.hasPrevious = hasPrevious;
        }
    }

    private enum IptvStage {
        SOURCES,
        CATEGORIES,
        LIBRARY
    }

    private enum IptvMode {
        LIVE,
        MOVIES,
        SERIES,
        EPISODES,
        FAVOURITES,
        DOWNLOADS
    }

    private final Context activity;
    private final Callback callback;
    private final SharedPreferences clockPrefs;
    private final SharedPreferences cardPrefs;
    private final SharedPreferences layoutPrefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SharedPreferences.OnSharedPreferenceChangeListener clockStyle =
            (source, key) -> handler.post(this::applyClockStyle);
    private final SharedPreferences.OnSharedPreferenceChangeListener cardsChanged =
            (source, key) -> handler.post(this::applyHomeCards);
    private final SharedPreferences.OnSharedPreferenceChangeListener layoutChanged =
            (source, key) -> handler.post(this::applyHomeLayout);
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final IptvRepository repository;
    private final NewsWeatherRepository newsRepository;
    private final IptvNetwork network;
    private final YouTubeHistory youtubeHistory;
    private final MediaHistory mediaHistory;
    private final List<LocalVideo> localVideos = new ArrayList<>();
    private final List<Object> iptvRows = new ArrayList<>();
    private final List<YouTubeHistory.Item> youtubeItems = new ArrayList<>();
    private final List<NewsWeatherRepository.NewsItem> newsItems = new ArrayList<>();

    private FrameLayout root;
    private FrameLayout content;
    private LinearLayout rail;
    private final List<View> railItems = new ArrayList<>();
    private final List<TextView> railIcons = new ArrayList<>();
    private final List<TextView> railLabels = new ArrayList<>();
    /** Which screen each rail row answers for, in the order the rows were built. */
    private final List<int[]> railTabs = new ArrayList<>();
    private boolean railCompact;
    private int railActive = -1;
    private boolean buildComplete;
    private static final int TAB_HOME = 0;
    private static final int TAB_LIVE = 1;
    private static final int TAB_VOD = 2;
    private static final int TAB_YOUTUBE = 3;
    private static final int TAB_OFFLINE = 4;
    private static final int TAB_NEWS = 5;
    /** Not a destination: it lifts the limit panel over the home scene the shelf does. */
    private static final int TAB_LIMIT = 6;
    private static final int[] NO_TAB = new int[0];
    private int iptvTab = TAB_LIVE;
    private IptvMode pendingIptvMode;
    private CarLimitPanel limitPanel;
    private View limitOverlay;
    private int limitReturnTab = TAB_HOME;
    private int railLimitRow = -1;

    private View homeView;
    private View localView;
    private View iptvView;
    private View youtubeView;
    private View newsView;

    private TextView homeWeatherPill;
    private TextView homeTicker;
    private FrameLayout homeTickerClip;
    private LinearLayout homeTopStrip;
    private LinearLayout homeTickerCard;
    private CarHomeBlocks.Parts homeParts;
    private CarHomeStage homeStage;
    private View homeEditItem;
    private TextView homeEditIcon;
    private TextView homeEditLabel;
    private CarHomeEditor homeEditor;
    private boolean homeEditing;
    private LinearLayout heroTopRow;
    private int newsTickerIndex;
    private boolean tickerRunning;
    private float tickerFrom;
    private float tickerTo;
    private long tickerDurationMs;
    private long tickerStartedAt;

    private TextView heroBadge;
    private TextView heroCategory;
    private LinearLayout heroCategoryRow;
    private TextView heroTitle;
    private TextView heroSubtitle;
    private TextView heroTime;
    private ProgressBar heroProgress;
    private LinearLayout heroHistory;
    private CarSceneView homeScene;
    private CarMotion carMotion;
    private MapSpeedLimit mapLimit;
    private android.media.ToneGenerator speedTone;
    /** How often the driving monitor asks the phone what the car is doing. */
    private static final long DRIVING_TICK_MS = 1_000L;
    private final SpeedAlert drivingAlert = new SpeedAlert();
    /** The limit the sign carries right now, which the map may be rewriting under the manual one. */
    private int drivingLimit;
    private boolean drivingBeep;
    /**
     * Watches the speed on its own clock. The alert used to be judged while the scene painted, so a
     * frame that never arrived — a head unit that stopped drawing this view, or a scene asked to
     * hold still — took the warning along with the animation.
     */
    private final Runnable drivingTick = new Runnable() {
        @Override
        public void run() {
            readDriving();
            handler.postDelayed(this, DRIVING_TICK_MS);
        }
    };
    /** The street limit the map last answered with, or zero to keep the manual one on the sign. */
    private int mapLimitKmh;
    private SharedPreferences speedPrefs;
    private SharedPreferences libraryPrefs;
    private SharedPreferences newsPrefs;
    private SharedPreferences weatherPrefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener drivingChanged =
            (source, key) -> {
                applyDriving();
                // The phone screen edits the same numbers; an open panel follows them.
                if (limitPanel != null) {
                    limitPanel.refresh();
                }
            };
    private final SharedPreferences.OnSharedPreferenceChangeListener tickerStyleChanged =
            (source, key) -> {
                if (NewsSettings.isTickerStyleKey(key)) {
                    handler.post(this::applyTickerStyle);
                }
            };
    private final SharedPreferences.OnSharedPreferenceChangeListener weatherLookChanged =
            (source, key) -> handler.post(this::applyWeatherLook);
    private CarClockView clockView;
    private View clockCard;
    private boolean nowHasMedia;
    private boolean nowPlaying;
    private float nowFraction;
    private String nowTitle = "";
    private String nowSubtitle = "";
    private String nowState = "";
    private String nowTime = "";
    private boolean nowHasNext;
    private boolean nowHasPrevious;
    private long homeFeedLoadedAt;

    private TextView localStatus;
    private TextView localFolderLabel;
    private ListView localList;
    private ArrayAdapter<LocalVideo> localAdapter;
    private TextView iptvTitle;
    private TextView iptvSubtitle;
    private TextView iptvStatus;
    private LinearLayout iptvModes;
    private Button iptvAddSource;
    private ListView iptvList;
    private ArrayAdapter<Object> iptvAdapter;
    private TextView youtubeStatus;
    private ListView youtubeList;
    private ArrayAdapter<YouTubeHistory.Item> youtubeAdapter;
    private FrameLayout youtubeSitePane;
    private LinearLayout youtubeListPane;
    private WebView youtubeSiteWeb;
    private Button youtubeModeButton;
    private Button youtubeHomeButton;
    private Button youtubeReloadButton;
    private View youtubeFullscreenView;
    private FrameLayout youtubeFullscreenOverlay;
    private View historyActionsOverlay;
    private View shelfOverlay;
    private WebChromeClient.CustomViewCallback youtubeFullscreenCallback;
    private boolean youtubeSiteMode = true;
    private EditText youtubeTextBuffer;
    private int youtubeFullscreenTries;
    private int youtubeWatchTicks;
    private String youtubeFullscreenUrl;
    private final Runnable youtubeFullscreenTry = this::tryYouTubeFullscreen;
    private final Runnable youtubePlayWatch = this::checkYouTubePlaying;
    private TextView newsWeatherStatus;
    private TextView newsWeatherDetails;
    private TextView newsStatus;
    private ListView newsList;
    private ArrayAdapter<NewsWeatherRepository.NewsItem> newsAdapter;
    private IptvStage iptvStage = IptvStage.SOURCES;
    private IptvMode iptvMode = IptvMode.LIVE;
    private IptvSource currentSource;
    private IptvParser.Category iptvCategory;
    private final List<IptvParser.Category> iptvCategories = new ArrayList<>();
    private final java.util.Map<String, String> iptvTitleOverrides = new java.util.HashMap<>();
    private String iptvCategoriesKey = "";
    private final List<Object> iptvItemsAll = new ArrayList<>();
    /** channelId -> compact "now / next" guide line, prepared while the list loads. */
    private final Map<String, String> iptvEpgLines = new HashMap<>();
    private final List<String> iptvItemsLower = new ArrayList<>();
    private LinearLayout iptvSearchRow;
    private EditText iptvSearch;
    private TextView iptvSearchClear;
    private Button iptvSearchToggle;
    private boolean iptvSearchOpen;
    private CarKeyboardView carKeyboard;
    private LinearLayout miniBar;
    private TextView miniTitle;
    private TextView miniSubtitle;
    private TextView miniPlay;
    private TextView miniPrev;
    private TextView miniNext;
    private final List<Object> iptvGlobalItems = new ArrayList<>();
    private final List<String> iptvGlobalLower = new ArrayList<>();
    private String iptvGlobalKey = "";
    private boolean iptvGlobalLoading;
    private int iptvGlobalGeneration;
    private int localLoadGeneration;
    private String lastLocalFolder;
    private int sourceLoadGeneration;
    private int iptvLoadGeneration;
    private int youtubeLoadGeneration;
    private int newsWeatherLoadGeneration;
    private final Runnable refreshNewsWeather = () -> {
        if (newsView != null && newsView.getVisibility() == View.VISIBLE) {
            loadNewsWeather();
        }
    };

    public CarMediaBrowser(Context activity, Callback callback) {
        this.activity = activity;
        this.callback = callback;
        repository = new IptvRepository(activity);
        newsRepository = new NewsWeatherRepository(activity);
        network = new IptvNetwork(activity);
        youtubeHistory = new YouTubeHistory(activity);
        mediaHistory = new MediaHistory(activity);
        clockPrefs = activity.getSharedPreferences("car_clock", Context.MODE_PRIVATE);
        clockPrefs.registerOnSharedPreferenceChangeListener(clockStyle);
        cardPrefs = activity.getSharedPreferences(CarHomeCards.PREFS, Context.MODE_PRIVATE);
        cardPrefs.registerOnSharedPreferenceChangeListener(cardsChanged);
        layoutPrefs = activity.getSharedPreferences(CarHomeLayout.PREFS, Context.MODE_PRIVATE);
        layoutPrefs.registerOnSharedPreferenceChangeListener(layoutChanged);
        speedPrefs = activity.getSharedPreferences(CarSpeedPrefs.PREFS, Context.MODE_PRIVATE);
        speedPrefs.registerOnSharedPreferenceChangeListener(drivingChanged);
        libraryPrefs = activity.getSharedPreferences(LibraryPrefs.PREFS, Context.MODE_PRIVATE);
        libraryPrefs.registerOnSharedPreferenceChangeListener(collectionsChanged);
        newsPrefs = activity.getSharedPreferences(NewsSettings.PREFS, Context.MODE_PRIVATE);
        newsPrefs.registerOnSharedPreferenceChangeListener(tickerStyleChanged);
        weatherPrefs = activity.getSharedPreferences(WeatherSettings.PREFS, Context.MODE_PRIVATE);
        weatherPrefs.registerOnSharedPreferenceChangeListener(weatherLookChanged);
    }

    /** A shelf edited on the phone shows on the idle car home without reopening the screen. */
    private final SharedPreferences.OnSharedPreferenceChangeListener collectionsChanged =
            (source, key) -> {
                if (key == null || LibraryPrefs.KEY_COLLECTIONS.equals(key)) {
                    renderHeroHistory();
                }
            };

    /** The clock is styled from the phone menu. Hiding it leaves its column standing so the
     *  cards keep the width they have with the clock shown, and the scene fills the space. */
    private void applyClockStyle() {
        if (clockCard != null) {
            clockCard.setVisibility(CarClockView.style(activity) == CarClockView.STYLE_HIDDEN
                    ? View.INVISIBLE : View.VISIBLE);
        }
    }

    /**
     * Restyles the ticker on the home screen the moment the phone menu applies a new look.
     * Restarting the crawl only moves the running ticker; playback lives in the service.
     */
    private void applyTickerStyle() {
        if (homeParts == null || homeView == null) {
            return;
        }
        CarHomeBlocks.applyTickerStyle(activity, homeParts, NewsSettings.ticker(activity));
        if (homeTickerCard != null && homeTickerCard.getVisibility() == View.VISIBLE) {
            startNewsTicker();
        }
    }

    /** Weather look applies repaint the running scene without disturbing anything else. */
    private void applyWeatherLook() {
        if (homeScene != null) {
            homeScene.apply(WeatherSettings.presentation(activity));
        }
    }

    /** Switches a home card off the screen the moment the phone menu changes it. */
    private void applyHomeCards() {
        if (homeWeatherPill != null) {
            homeWeatherPill.setVisibility(
                    CarHomeCards.shown(activity, CarHomeCards.WEATHER)
                            ? View.VISIBLE : View.GONE);
        }
        if (homeTickerCard != null) {
            homeTickerCard.setVisibility(
                    CarHomeCards.shown(activity, CarHomeCards.NEWS)
                            ? View.VISIBLE : View.GONE);
        }
        if (homeTopStrip != null) {
            homeTopStrip.setVisibility(
                    CarHomeCards.shown(activity, CarHomeCards.WEATHER)
                            || CarHomeCards.shown(activity, CarHomeCards.NEWS)
                            ? View.VISIBLE : View.GONE);
        }
        if (homeStage != null && homeParts != null) {
            // The arranged home reads the film switch the way the phone's own preview draws it: off
            // takes the block away, it does not only empty it, or the shelf would stand in its place.
            homeParts.hero.setVisibility(CarHomeCards.shown(activity, CarHomeCards.HERO)
                    ? View.VISIBLE : View.GONE);
        }
        if (CarHomeCards.shown(activity, CarHomeCards.NEWS)) {
            startNewsTicker();
        } else {
            stopNewsTicker();
        }
        renderHero();
    }

    /**
     * Puts the driving settings on the scene: whether it follows the real car, what the limit is,
     * and whether the phone is listening to the GPS at all. Off, the scene cruises as it always did.
     * With the map option on, a street limit from OpenStreetMap stands in for the manual one until
     * the map has nothing for the road under the car.
     */
    private void applyDriving() {
        boolean live = CarSpeedPrefs.live(activity);
        boolean mapped = live && CarSpeedPrefs.mapLimit(activity);
        if (mapped) {
            ensureMapLimit();
        } else {
            stopMapLimit();
        }
        if (homeScene != null) {
            homeScene.setLive(live);
            int limit = mapped && mapLimitKmh > 0 ? mapLimitKmh : CarSpeedPrefs.limit(activity);
            drivingBeep = CarSpeedPrefs.beep(activity);
            if (limit != drivingLimit) {
                drivingLimit = limit;
                drivingAlert.reset();
                homeScene.setOverLimit(false);
            }
            homeScene.setSpeed(limit, live);
        }
        if (!live) {
            stopMotion();
        } else if (homeView != null && homeView.getVisibility() == View.VISIBLE) {
            ensureMotion().start();
            startDrivingWatch();
        }
    }

    /** One look at the car, judged for the sign and the tone on the monitor's own clock. */
    private void readDriving() {
        CarSceneView.SpeedSource motion = carMotion;
        if (motion == null || homeScene == null || !CarSpeedPrefs.live(activity)) {
            stopDrivingWatch();
            return;
        }
        boolean fresh = motion.hasFix();
        double kmh = fresh ? motion.kmh() : 0;
        homeScene.setSpeedReading(kmh, fresh);
        // A reading that went quiet clears the warning rather than shouting about a speed it no
        // longer has; a car that is truly stopped still reports, and still reads as zero.
        boolean beep = drivingAlert.update(kmh, drivingLimit, SystemClock.uptimeMillis());
        homeScene.setOverLimit(drivingAlert.isOver());
        if (beep && drivingBeep) {
            warnOverLimit();
        }
    }

    private void startDrivingWatch() {
        handler.removeCallbacks(drivingTick);
        readDriving();
        handler.postDelayed(drivingTick, DRIVING_TICK_MS);
    }

    private void stopDrivingWatch() {
        handler.removeCallbacks(drivingTick);
    }

    private void ensureMapLimit() {
        if (mapLimit == null) {
            mapLimit = new MapSpeedLimit(activity);
            mapLimit.setListener(this::onMapLimitChanged);
            mapLimit.start();
        }
        if (carMotion != null && !Double.isNaN(carMotion.latitude())) {
            mapLimit.observe(carMotion.latitude(), carMotion.longitude(),
                    SystemClock.uptimeMillis());
        }
    }

    /** A fresh street limit moves the sign: the map's number when there is one, else the manual. */
    private void onMapLimitChanged() {
        int next = mapLimit == null ? 0 : mapLimit.limit();
        if (next == mapLimitKmh) {
            return;
        }
        mapLimitKmh = next;
        applyDriving();
    }

    private void stopMapLimit() {
        if (mapLimit != null) {
            mapLimit.stop();
            mapLimit = null;
        }
        mapLimitKmh = 0;
    }

    private CarMotion ensureMotion() {
        if (carMotion == null) {
            carMotion = new CarMotion(activity);
        }
        carMotion.setFixListener((latitude, longitude) -> {
            if (mapLimit != null) {
                mapLimit.observe(latitude, longitude, SystemClock.uptimeMillis());
            }
        });
        return carMotion;
    }

    private void stopMotion() {
        stopMapLimit();
        stopDrivingWatch();
        drivingAlert.reset();
        releaseSpeedTone();
        if (carMotion != null) {
            carMotion.stop();
            carMotion = null;
        }
    }

    /** A tone on the stream the programme uses, so it is heard in the car and not on the phone. */
    private void warnOverLimit() {
        speedTone = SpeedTone.play(speedTone);
    }

    private void releaseSpeedTone() {
        SpeedTone.release(speedTone);
        speedTone = null;
    }

    public View createView() {
        root = new FrameLayout(activity);
        LinearLayout shell = new LinearLayout(activity);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setBackgroundColor(Theme.color(activity, R.color.deck_background));

        rail = buildRail();
        rail.setBackground(UiKit.shape(Theme.isDark(activity)
                        ? 0xFF0B0F1A : 0xFFE9EFF7, 0,
                Theme.color(activity, R.color.deck_border), dp(1)));
        shell.addView(rail, new LinearLayout.LayoutParams(dp(62),
                ViewGroup.LayoutParams.MATCH_PARENT));

        content = new FrameLayout(activity);
        shell.addView(content, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        root.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        homeView = createHomeView();
        localView = createLocalView();
        iptvView = createIptvView();
        youtubeView = createYouTubeView();
        newsView = createNewsView();
        content.addView(homeView, frameParams());
        content.addView(localView, frameParams());
        content.addView(iptvView, frameParams());
        content.addView(youtubeView, frameParams());
        content.addView(newsView, frameParams());

        miniBar = buildMiniBar();
        FrameLayout.LayoutParams miniParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46), Gravity.BOTTOM);
        miniParams.setMargins(dp(10), 0, dp(10), dp(6));
        content.addView(miniBar, miniParams);

        carKeyboard = new CarKeyboardView(activity);
        carKeyboard.setListener(this::submitYouTubeText);
        FrameLayout.LayoutParams keyboardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        keyboardParams.setMargins(dp(10), 0, dp(10), dp(8));
        content.addView(carKeyboard, keyboardParams);

        root.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                                         oldRight, oldBottom) -> {
            boolean compact = right - left < dp(520);
            applyRailCompact(compact);
        });
        // Building the screen shows the home view first; that must not count as a visit.
        showHome();
        buildComplete = true;
        return root;
    }

    private FrameLayout.LayoutParams frameParams() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    public void showHome() {
        pendingIptvMode = null;
        showView(homeView);
        renderHero();
        long age = System.currentTimeMillis() - homeFeedLoadedAt;
        if (age > 5 * 60_000L || newsItems.isEmpty()) {
            homeFeedLoadedAt = System.currentTimeMillis();
            loadNewsWeather();
        }
    }

    /**
     * Opens one of the rail screens by the name the phone saved for it. Anything unknown, including
     * nothing at all, is the home screen, which is what every car has always opened on.
     */
    public void openDestination(String key) {
        if (CarDisplayPrefs.LIVE.equals(key)) {
            showIptv();
            setRailActive(TAB_LIVE);
        } else if (CarDisplayPrefs.VOD.equals(key)) {
            showIptvVod();
            setRailActive(TAB_VOD);
        } else if (CarDisplayPrefs.YOUTUBE.equals(key)) {
            showYouTube();
            setRailActive(TAB_YOUTUBE);
        } else if (CarDisplayPrefs.OFFLINE.equals(key)) {
            showLocalVideos();
            setRailActive(TAB_OFFLINE);
        } else if (CarDisplayPrefs.NEWS.equals(key)) {
            showNews();
            setRailActive(TAB_NEWS);
        } else {
            showHome();
            setRailActive(TAB_HOME);
        }
    }

    public void updateNowPlaying(NowPlaying status) {
        boolean changed = status.hasMedia != nowHasMedia
                || status.playing != nowPlaying
                || Math.abs(status.fraction - nowFraction) > 0.004f
                || !status.title.equals(nowTitle)
                || !status.subtitle.equals(nowSubtitle)
                || !status.state.equals(nowState)
                || !status.time.equals(nowTime)
                || status.hasNext != nowHasNext
                || status.hasPrevious != nowHasPrevious;
        if (!changed) {
            return;
        }
        nowHasMedia = status.hasMedia;
        nowPlaying = status.playing;
        nowFraction = status.fraction;
        nowTitle = status.title;
        nowSubtitle = status.subtitle;
        nowState = status.state;
        nowTime = status.time;
        nowHasNext = status.hasNext;
        nowHasPrevious = status.hasPrevious;
        renderHero();
        renderMiniBar();
    }

    /**
     * The strip that follows the driver home. It sits over the cards, so it stays thin and lets the
     * screen through: what is underneath is the point of looking at it.
     */
    private LinearLayout buildMiniBar() {
        LinearLayout bar = UiKit.row(activity);
        bar.setBackground(UiKit.shape(UiKit.withAlpha(Theme.color(activity, R.color.deck_surface), 0xB3),
                dp(12), UiKit.withAlpha(Theme.color(activity, R.color.deck_border), 0x80), dp(1)));
        bar.setPadding(dp(10), 0, dp(4), 0);
        LinearLayout info = new LinearLayout(activity);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        miniTitle = UiKit.text(activity, "", 12, Theme.color(activity, R.color.deck_text), true);
        miniTitle.setSingleLine(true);
        miniTitle.setEllipsize(TextUtils.TruncateAt.END);
        miniSubtitle = UiKit.text(activity, "", 9, Theme.color(activity, R.color.deck_muted), false);
        miniSubtitle.setSingleLine(true);
        miniSubtitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(miniTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        info.addView(miniSubtitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        info.setOnClickListener(v -> callback.openPlayerScreen());
        bar.addView(info, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        miniPrev = miniBarKey("\u23EE", v -> callback.skipPrevious());
        miniPlay = miniBarKey("\u25B6", v -> callback.togglePlayback());
        miniNext = miniBarKey("\u23ED", v -> callback.skipNext());
        bar.addView(miniPrev);
        bar.addView(miniPlay);
        bar.addView(miniNext);
        bar.setOnClickListener(v -> callback.openPlayerScreen());
        bar.setVisibility(View.GONE);
        return bar;
    }

    private TextView miniBarKey(String glyph, View.OnClickListener onClick) {
        TextView key = UiKit.text(activity, glyph, 14,
                Theme.color(activity, R.color.deck_text), true);
        key.setGravity(Gravity.CENTER);
        key.setBackground(UiKit.ripple(0x00000000, UiKit.withAlpha(0xFFFFFF, 30), dp(9), 0, 0));
        key.setClickable(true);
        key.setOnClickListener(onClick);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(40));
        params.setMargins(dp(1), 0, dp(1), 0);
        key.setLayoutParams(params);
        return key;
    }

    private void renderMiniBar() {
        if (miniBar == null) {
            return;
        }
        miniBar.setVisibility(nowHasMedia ? View.VISIBLE : View.GONE);
        if (!nowHasMedia) {
            return;
        }
        miniTitle.setText(nowTitle);
        miniSubtitle.setText(nowSubtitle);
        miniPlay.setText(nowPlaying ? "\u23F8" : "\u25B6");
        setBarKeyEnabled(miniPrev, nowHasPrevious);
        setBarKeyEnabled(miniNext, nowHasNext);
    }

    private void setBarKeyEnabled(TextView key, boolean enabled) {
        key.setEnabled(enabled);
        key.setAlpha(enabled ? 1f : 0.3f);
    }

    private DeckItem deckItemFor(Object item) {
        if (item instanceof IptvParser.Channel) {
            IptvParser.Channel channel = (IptvParser.Channel) item;
            return new DeckItem(channel.id, channel.name, iptvRowSubtitle(channel),
                    channel.uri, DeckItem.Kind.IPTV, new ArrayList<>(channel.alternates));
        }
        if (item instanceof IptvParser.Video) {
            IptvParser.Video video = (IptvParser.Video) item;
            return new DeckItem(video.id, iptvRowTitle(video), iptvRowSubtitle(video),
                    video.uri, DeckItem.Kind.IPTV);
        }
        if (item instanceof IptvParser.Episode) {
            IptvParser.Episode episode = (IptvParser.Episode) item;
            return new DeckItem(episode.id, episode.title, iptvRowSubtitle(episode),
                    episode.uri, DeckItem.Kind.IPTV);
        }
        if (item instanceof IptvRepository.Favourite) {
            IptvRepository.Favourite favourite = (IptvRepository.Favourite) item;
            return new DeckItem(favourite.mediaId, favourite.title, favourite.subtitle,
                    repairLegacyStreamUrl(favourite.uri), DeckItem.Kind.IPTV);
        }
        if (item instanceof IptvRepository.DownloadItem) {
            IptvRepository.DownloadItem download = (IptvRepository.DownloadItem) item;
            File file = new File(download.filePath);
            if (!file.isFile()) {
                return null;
            }
            return new DeckItem("download-" + download.mediaId, download.title,
                    download.subtitle, Uri.fromFile(file).toString(), DeckItem.Kind.IPTV);
        }
        return null;
    }

    private void renderHero() {
        if (heroTitle == null) {
            return;
        }
        boolean showHero = CarHomeCards.shown(activity, CarHomeCards.HERO);
        if (heroTopRow != null) {
            heroTopRow.setVisibility(showHero ? View.VISIBLE : View.GONE);
        }
        if (!nowHasMedia || !showHero) {
            heroBadge.setVisibility(View.GONE);
            // The home shows only the history rows over the scene; the "ready" copy used to
            // live inside the hero card and has no frame to sit in now.
            setHeroMediaVisible(false);
            heroTime.setText("");
            renderHeroHistory();
        } else {
            if (heroHistory != null) {
                heroHistory.removeAllViews();
                heroHistory.setVisibility(View.GONE);
            }
            heroBadge.setVisibility(View.VISIBLE);
            setHeroMediaVisible(true);
            heroBadge.setText(nowState);
            heroCategory.setText(getStringSafe(R.string.car_now_playing).toUpperCase(
                    Locale.getDefault()));
            heroTitle.setText(nowTitle);
            heroSubtitle.setText(nowSubtitle);
            heroTime.setText(nowTime);
            heroProgress.setProgress(Math.round(nowFraction * 1000));
        }
    }

    private void setHeroMediaVisible(boolean visible) {
        CarHomeBlocks.setMediaVisible(homeParts, visible);
    }

    private void renderHeroHistory() {
        if (heroHistory == null) {
            return;
        }
        CarHomeBlocks.renderHistory(activity, homeParts, homeBlocksHost,
                CarHomeBlocks.Cards.stored(activity), mediaHistory.load(),
                LibraryPrefs.loadCollections(activity));
    }

    /**
     * Offers the two things a tap on a row cannot: saying it is finished, and taking it out of the
     * list. Neither touches the download, the favourite or the provider entry. A system dialog is
     * not an option on this screen, so the sheet is drawn inside the browser like the player.
     */
    private void showHistoryActions(MediaHistory.Entry entry) {
        if (root == null || historyActionsOverlay != null) {
            return;
        }
        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0x99000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> hideHistoryActions());

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.shape(glassSurface(), dp(16), dp(1), withAlpha(0xFFFFFF, 26)));
        int inset = dp(16);
        card.setPadding(inset, inset, inset, inset);

        TextView title = UiKit.text(activity, entry.title, 16,
                Theme.color(activity, R.color.deck_text), true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title, UiKit.fullWidth(activity));

        Button finished = UiKit.button(activity, getStringSafe(entry.watched
                ? R.string.history_mark_unwatched : R.string.history_mark_watched),
                UiKit.ButtonStyle.PRIMARY);
        finished.setOnClickListener(v -> {
            if (entry.watched) {
                mediaHistory.markUnwatched(entry.id);
            } else {
                mediaHistory.markWatched(entry.id);
            }
            hideHistoryActions();
            renderHeroHistory();
        });
        LinearLayout.LayoutParams finishedParams = UiKit.fullWidth(activity);
        finishedParams.topMargin = dp(14);
        card.addView(finished, finishedParams);

        Button remove = UiKit.button(activity, getStringSafe(R.string.history_remove),
                UiKit.ButtonStyle.DANGER);
        remove.setOnClickListener(v -> {
            mediaHistory.remove(entry.id);
            hideHistoryActions();
            renderHeroHistory();
        });
        LinearLayout.LayoutParams removeParams = UiKit.fullWidth(activity);
        removeParams.topMargin = dp(8);
        card.addView(remove, removeParams);

        Button cancel = UiKit.button(activity, getStringSafe(R.string.history_dismiss),
                UiKit.ButtonStyle.SECONDARY);
        cancel.setOnClickListener(v -> hideHistoryActions());
        LinearLayout.LayoutParams cancelParams = UiKit.fullWidth(activity);
        cancelParams.topMargin = dp(8);
        card.addView(cancel, cancelParams);

        int side = dp(34);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        cardParams.setMargins(side, 0, side, 0);
        scrim.addView(card, cardParams);
        root.addView(scrim, frameParams());
        scrim.bringToFront();
        historyActionsOverlay = scrim;
    }

    private void hideHistoryActions() {
        if (historyActionsOverlay == null) {
            return;
        }
        root.removeView(historyActionsOverlay);
        historyActionsOverlay = null;
    }

    /**
     * A shelf the viewer built on the phone, opened on the car as the list it holds. Only identities
     * the history still knows can be played here, so a row the phone would mark as gone is simply
     * not offered; the shelf itself on the phone keeps it until the viewer removes it there.
     */
    private void showShelf(String groupId) {
        if (root == null || shelfOverlay != null) {
            return;
        }
        MediaCollections.Group group = MediaCollections.find(
                LibraryPrefs.loadCollections(activity), groupId);
        if (group == null) {
            return;
        }
        Map<String, MediaHistory.Entry> known = new HashMap<>();
        for (MediaHistory.Entry entry : mediaHistory.load()) {
            if (!known.containsKey(entry.id)) {
                known.put(entry.id, entry);
            }
        }
        List<MediaHistory.Entry> items = new ArrayList<>();
        for (String key : group.keys) {
            MediaHistory.Entry entry = known.get(key);
            if (entry != null) {
                items.add(entry);
            }
        }

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0x99000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> hideShelf());

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.shape(glassSurface(), dp(16), dp(1), withAlpha(0xFFFFFF, 26)));
        int inset = dp(16);
        card.setPadding(inset, inset, inset, inset);

        TextView title = UiKit.text(activity, group.name, 16,
                Theme.color(activity, R.color.deck_text), true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title, UiKit.fullWidth(activity));

        if (items.isEmpty()) {
            TextView empty = UiKit.text(activity, getStringSafe(group.keys.isEmpty()
                    ? R.string.collections_items_empty : R.string.collections_missing), 12,
                    Theme.color(activity, R.color.deck_muted), false);
            empty.setPadding(0, dp(10), 0, dp(4));
            card.addView(empty, UiKit.fullWidth(activity));
        } else {
            LinearLayout rows = new LinearLayout(activity);
            rows.setOrientation(LinearLayout.VERTICAL);
            for (int index = 0; index < items.size(); index++) {
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                rowParams.bottomMargin = dp(4);
                rows.addView(shelfRow(items, index), rowParams);
            }
            ScrollView scroll = new ScrollView(activity);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(rows, new ScrollView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.min(dp(240), items.size() * dp(44)));
            scrollParams.topMargin = dp(10);
            card.addView(scroll, scrollParams);
        }

        Button close = UiKit.button(activity, getStringSafe(R.string.history_dismiss),
                UiKit.ButtonStyle.SECONDARY);
        close.setOnClickListener(v -> hideShelf());
        LinearLayout.LayoutParams closeParams = UiKit.fullWidth(activity);
        closeParams.topMargin = dp(10);
        card.addView(close, closeParams);

        int side = dp(34);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        cardParams.setMargins(side, 0, side, 0);
        scrim.addView(card, cardParams);
        root.addView(scrim, frameParams());
        scrim.bringToFront();
        shelfOverlay = scrim;
    }

    /** One playable row of a shelf, drawn the way the history rows are. */
    private View shelfRow(List<MediaHistory.Entry> items, int position) {
        MediaHistory.Entry entry = items.get(position);
        LinearLayout row = UiKit.row(activity);
        row.setPadding(dp(6), dp(4), dp(6), dp(4));
        row.setBackground(UiKit.ripple(glassSurface(),
                Theme.color(activity, R.color.deck_surface_elevated), dp(10),
                withAlpha(0xFFFFFF, 26), dp(1)));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> playShelf(items, position));

        int tint = Theme.color(activity, R.color.deck_accent);
        TextView glyph = UiKit.text(activity, "\u25B6", 12, tint, true);
        glyph.setGravity(Gravity.CENTER);
        glyph.setBackground(UiKit.shape(UiKit.withAlpha(tint, 40), dp(7), 0, 0));
        LinearLayout.LayoutParams glyphParams = new LinearLayout.LayoutParams(dp(26), dp(26));
        glyphParams.setMarginEnd(dp(8));
        row.addView(glyph, glyphParams);

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = UiKit.text(activity, entry.title, 12.5f,
                Theme.color(activity, R.color.deck_text), true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        String subtitle = entry.subtitle == null ? "" : entry.subtitle;
        if (!subtitle.isEmpty()) {
            TextView caption = UiKit.text(activity, subtitle, 9.5f,
                    Theme.color(activity, R.color.deck_muted), false);
            caption.setSingleLine(true);
            caption.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(caption, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /** The shelf plays as one queue from the row that was tapped, exactly as the phone plays it. */
    private void playShelf(List<MediaHistory.Entry> items, int position) {
        List<DeckItem> queue = new ArrayList<>(items.size());
        for (MediaHistory.Entry entry : items) {
            queue.add(entry.toDeckItem());
        }
        int start = Math.max(0, Math.min(position, queue.size() - 1));
        hideShelf();
        callback.playQueue(queue, start, false);
    }

    private void hideShelf() {
        if (shelfOverlay == null) {
            return;
        }
        root.removeView(shelfOverlay);
        shelfOverlay = null;
    }

    /**
     * The limit panel, lifted over whatever the car is showing. The driver reaches it by tapping the
     * plate on the scene, or by the rail when no plate is on screen. Nothing behind it is hidden and
     * the GPS is still read, so the road keeps moving and the tone keeps listening while the number
     * is being changed.
     */
    private void openLimitPanel() {
        if (root == null || limitOverlay != null) {
            return;
        }
        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0x99000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> closeLimitPanel());

        limitPanel = new CarLimitPanel(activity, this::closeLimitPanel);
        ScrollView wrap = new ScrollView(activity);
        wrap.setVerticalScrollBarEnabled(false);
        wrap.addView(limitPanel, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int side = dp(26);
        FrameLayout.LayoutParams wrapParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        wrapParams.setMargins(side, dp(14), side, dp(14));
        scrim.addView(wrap, wrapParams);
        root.addView(scrim, frameParams());
        scrim.bringToFront();
        limitOverlay = scrim;
        limitReturnTab = railActive;
        paintRail(TAB_LIMIT);
    }

    private void closeLimitPanel() {
        if (limitOverlay == null) {
            return;
        }
        root.removeView(limitOverlay);
        limitOverlay = null;
        limitPanel = null;
        paintRail(limitReturnTab);
    }

    private String getStringSafe(int resource) {
        return activity.getString(resource);
    }

    public boolean handleBack() {
        if (homeEditing) {
            closeHomeEditor();
            return true;
        }
        if (limitOverlay != null) {
            closeLimitPanel();
            return true;
        }
        if (shelfOverlay != null) {
            hideShelf();
            return true;
        }
        if (historyActionsOverlay != null) {
            hideHistoryActions();
            return true;
        }
        if (youtubeFullscreenView != null) {
            hideYouTubeFullscreen();
            return true;
        }
        if (localView != null && localView.getVisibility() == View.VISIBLE) {
            showHome();
            return true;
        }
        if (youtubeView != null && youtubeView.getVisibility() == View.VISIBLE) {
            if (!youtubeSiteBack()) {
                showHome();
            }
            return true;
        }
        if (newsView != null && newsView.getVisibility() == View.VISIBLE) {
            showHome();
            return true;
        }
        if (iptvView != null && iptvView.getVisibility() == View.VISIBLE) {
            backIptv();
            return true;
        }
        return false;
    }

    public void onStart() {
        boolean folderChanged = refreshLocalFolderIfChanged();
        if (!folderChanged && localView != null && localView.getVisibility() == View.VISIBLE) {
            loadLocalVideos();
        }
        if (youtubeView != null && youtubeView.getVisibility() == View.VISIBLE
                && !youtubeSiteMode) {
            loadYouTubeHistory();
        }
        if (newsView != null && newsView.getVisibility() == View.VISIBLE) {
            loadNewsWeather();
        }
        applyDriving();
    }

    /**
     * Re-arms the live driving reading whenever the car screen comes back to the front. onStop
     * stops the location request, and a screen that was only hidden can come back without a stop,
     * so the resume is the one place both returns pass through.
     */
    public void onResume() {
        if (homeView != null) {
            applyDriving();
        }
        if (carMotion != null) {
            carMotion.wake();
        }
    }

    public boolean refreshLocalFolderIfChanged() {
        Uri folder = LocalMediaLibrary.getSelectedFolder(activity);
        String value = folder == null ? "" : folder.toString();
        if (value.equals(lastLocalFolder)) {
            return false;
        }
        lastLocalFolder = value;
        if (localFolderLabel != null) {
            localFolderLabel.setText(LocalMediaLibrary.getFolderLabel(activity));
        }
        if (localView != null && localView.getVisibility() == View.VISIBLE) {
            loadLocalVideos();
            return true;
        }
        return false;
    }

    public void onStop() {
        handler.removeCallbacks(refreshNewsWeather);
        stopMotion();
    }

    public void onVideoPermissionResult(boolean granted) {
        if (granted && localView != null && localView.getVisibility() == View.VISIBLE) {
            loadLocalVideos();
        }
    }

    public void onDestroy() {
        clockPrefs.unregisterOnSharedPreferenceChangeListener(clockStyle);
        cardPrefs.unregisterOnSharedPreferenceChangeListener(cardsChanged);
        layoutPrefs.unregisterOnSharedPreferenceChangeListener(layoutChanged);
        speedPrefs.unregisterOnSharedPreferenceChangeListener(drivingChanged);
        libraryPrefs.unregisterOnSharedPreferenceChangeListener(collectionsChanged);
        if (newsPrefs != null) {
            newsPrefs.unregisterOnSharedPreferenceChangeListener(tickerStyleChanged);
        }
        if (weatherPrefs != null) {
            weatherPrefs.unregisterOnSharedPreferenceChangeListener(weatherLookChanged);
        }
        stopMotion();
        handler.removeCallbacksAndMessages(null);
        stopNewsTicker();
        executor.shutdownNow();
        hideYouTubeFullscreen();
        if (youtubeSiteWeb != null) {
            youtubeSiteWeb.stopLoading();
            youtubeSiteWeb.loadUrl("about:blank");
            youtubeSiteWeb.destroy();
            youtubeSiteWeb = null;
        }
    }

    private View createHomeView() {
        FrameLayout backdrop = new FrameLayout(activity);
        homeScene = new CarSceneView(activity);
        homeScene.setOnSignTap(this::openLimitPanel);
        backdrop.addView(homeScene, frameParams());
        backdrop.addView(CarHomeBlocks.scrim(activity), frameParams());
        double[] savedPlace = NewsWeatherStore.getLastLocation(activity);
        homeScene.apply(WeatherSettings.presentation(activity));
        homeScene.setWeather(0, !Theme.isDark(activity), 0,
                savedPlace == null ? Double.NaN : savedPlace[0],
                savedPlace == null ? Double.NaN : savedPlace[1]);
        applyDriving();

        if (CarHomeLayout.enabled(activity)) {
            backdrop.addView(buildHomeStage(), frameParams());
        } else {
            addStackedHome(backdrop);
        }
        addHomeEditor(backdrop);
        return backdrop;
    }

    /** The home every existing user left behind: one strip, then the two big cards side by side. */
    private void addStackedHome(FrameLayout backdrop) {
        LinearLayout home = new LinearLayout(activity);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setPadding(dp(6), dp(6), dp(6), dp(6));

        buildHomeBlocks();
        homeTopStrip = CarHomeBlocks.buildStrip(activity, homeParts);
        home.addView(homeTopStrip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        LinearLayout mainRow = new LinearLayout(activity);
        mainRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1.05f);
        heroParams.setMargins(0, dp(3), 0, 0);
        mainRow.addView(homeParts.hero, heroParams);
        LinearLayout.LayoutParams clockParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        clockParams.setMargins(dp(3), dp(3), 0, 0);
        mainRow.addView(clockCard, clockParams);
        applyClockStyle();
        applyHomeCards();
        home.addView(mainRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        backdrop.addView(home, frameParams());
    }

    /** The arrangement the user drew in the phone editor, built from the same cards. */
    private View buildHomeStage() {
        CarHomeStage stage = new CarHomeStage(activity);
        homeStage = stage;
        stage.setPadding(dp(6), dp(6), dp(6), dp(6));
        stage.setGap(dp(3));
        buildHomeBlocks();
        stage.addBlock(CarHomeLayout.WEATHER, homeParts.weatherPill);
        stage.addBlock(CarHomeLayout.TICKER, homeParts.tickerCard);
        stage.addBlock(CarHomeLayout.HERO, homeParts.hero);
        stage.addBlock(CarHomeLayout.CLOCK, homeParts.clockCard);
        applyHomeLayout();
        applyClockStyle();
        applyHomeCards();
        return stage;
    }

    /** Follows the phone editor: rectangles live, switching the arrangement rebuilds the screen. */
    private void applyHomeLayout() {
        syncRailLimitRow();
        boolean arranged = homeStage != null;
        if (CarHomeLayout.enabled(activity) != arranged) {
            rebuildHomeView();
            return;
        }
        if (!arranged) {
            return;
        }
        Map<String, int[]> rects = new HashMap<>();
        for (String key : CarHomeLayout.CARDS) {
            rects.put(key, CarHomeLayout.rect(activity, key));
        }
        homeStage.setRects(rects);
        homeScene.setSignSlot(CarHomeLayout.rect(activity, CarHomeLayout.SIGN), dp(6));
        homeScene.setSignHidden(!CarHomeLayout.signShown(activity));
    }

    private void rebuildHomeView() {
        if (content == null || homeView == null) {
            return;
        }
        int index = content.indexOfChild(homeView);
        int visibility = homeView.getVisibility();
        stopNewsTicker();
        content.removeView(homeView);
        homeStage = null;
        homeTopStrip = null;
        homeParts = null;
        homeEditing = false;
        homeView = createHomeView();
        homeView.setVisibility(visibility);
        content.addView(homeView, Math.max(0, index), frameParams());
        if (visibility == View.VISIBLE && CarSpeedPrefs.live(activity)) {
            ensureMotion().start();
        }
    }

    /**
     * The overlay the arrangement is drawn on. It belongs to the home view, so no other screen ever
     * shows it, and the button that turns it on lives in the side rail instead of on the cards.
     */
    private void addHomeEditor(FrameLayout backdrop) {
        homeEditor = new CarHomeEditor(activity, homeEditHost);
        homeEditor.setVisibility(View.GONE);
        backdrop.addView(homeEditor, frameParams());
    }

    /**
     * The rail is the only place the editor's button can sit without covering something: the cards
     * tile the whole grid, so every corner of the screen belongs to one of them. From another screen
     * it first brings the driver back to the home the grid is drawn on.
     */
    private void editFromRail() {
        if (railActive != TAB_HOME) {
            showHome();
            setRailActive(TAB_HOME);
        }
        toggleHomeEditor();
    }

    /** The same rail button is the way out, so while the grid is open it says "done" instead. */
    private void paintRailEdit() {
        if (homeEditItem == null) {
            return;
        }
        int accent = Theme.color(activity, R.color.deck_accent);
        String text = getStringSafe(homeEditing ? R.string.car_edit_done : R.string.car_edit_open);
        homeEditIcon.setText(homeEditing ? "\u2713" : "\u270E");
        homeEditLabel.setText(text);
        homeEditItem.setContentDescription(text);
        homeEditItem.setBackground(UiKit.ripple(
                homeEditing ? accent : 0x00000000,
                homeEditing ? (Theme.isDark(activity) ? 0xFF7DE9FF : 0xFF9CD3EE)
                        : Theme.color(activity, R.color.deck_surface_elevated),
                dp(12), homeEditing ? accent : 0x00000000, dp(1)));
        int tint = homeEditing ? Theme.color(activity, R.color.deck_accent_dark)
                : Theme.color(activity, R.color.deck_muted);
        homeEditIcon.setTextColor(tint);
        homeEditLabel.setTextColor(tint);
    }

    private void toggleHomeEditor() {
        if (homeEditing) {
            closeHomeEditor();
        } else {
            openHomeEditor();
        }
    }

    /**
     * Editing means the grid, so a home still stacked the old way is switched over and rebuilt on
     * the spot. Its rectangles are the ones that describe that layout already, so nothing moves.
     */
    private void openHomeEditor() {
        if (!CarHomeLayout.enabled(activity)) {
            CarHomeLayout.setEnabled(activity, true);
            rebuildHomeView();
        }
        homeEditing = true;
        if (homeEditor != null) {
            homeEditor.setVisibility(View.VISIBLE);
            homeEditor.follow();
        }
        paintRailEdit();
    }

    private void closeHomeEditor() {
        homeEditing = false;
        if (homeEditor != null) {
            homeEditor.setVisibility(View.GONE);
        }
        paintRailEdit();
    }

    /** The home screen as the overlay sees it: the grid, the boxes it drew, and where to save. */
    private final CarHomeEditor.Host homeEditHost = new CarHomeEditor.Host() {
        @Override
        public int[][] board() {
            return homeEditBoard();
        }

        @Override
        public boolean boxOf(int index, float[] out) {
            if (CarHomeLayout.floating(index)) {
                return homeScene != null && homeScene.signEditBox(out);
            }
            View block = homeStage == null
                    ? null : homeStage.block(CarHomeLayout.BLOCKS[index]);
            if (block == null || block.getVisibility() == View.GONE || block.getWidth() <= 0) {
                return false;
            }
            out[0] = block.getLeft();
            out[1] = block.getTop();
            out[2] = block.getRight();
            out[3] = block.getBottom();
            return true;
        }

        @Override
        public void gridBox(float[] out) {
            if (homeStage != null && homeStage.getWidth() > 0) {
                out[0] = homeStage.getPaddingLeft();
                out[1] = homeStage.getPaddingTop();
                out[2] = homeStage.getWidth() - homeStage.getPaddingRight();
                out[3] = homeStage.getHeight() - homeStage.getPaddingBottom();
                return;
            }
            out[0] = 0f;
            out[1] = 0f;
            out[2] = homeEditor == null ? 0f : homeEditor.getWidth();
            out[3] = homeEditor == null ? 0f : homeEditor.getHeight();
        }

        @Override
        public void preview(int[][] next) {
            showHomeBoard(next, false);
        }

        @Override
        public void commit(int[][] next) {
            showHomeBoard(next, true);
        }

        @Override
        public void hide(int index) {
            setHomeBlockShown(index, false);
        }

        @Override
        public boolean hasHidden() {
            for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
                if (homeBlockRestorable(i)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void restoreHidden() {
            restoreHomeBlocks();
        }
    };

    /** The grid as the overlay needs it: a block that is not on the screen holds no cells. */
    private int[][] homeEditBoard() {
        int[][] all = CarHomeLayout.board(activity);
        int[][] out = new int[all.length][];
        for (int i = 0; i < all.length; i++) {
            out[i] = homeBlockShown(i) ? all[i] : null;
        }
        return out;
    }

    /** Whether a block is on the car home, judged exactly the way the phone editor judges it. */
    private boolean homeBlockShown(int index) {
        String key = CarHomeLayout.BLOCKS[index];
        if (CarHomeLayout.SIGN.equals(key)) {
            return CarSpeedPrefs.live(activity) && CarHomeLayout.signShown(activity);
        }
        if (CarHomeLayout.CLOCK.equals(key)) {
            return CarClockView.style(activity) != CarClockView.STYLE_HIDDEN;
        }
        return CarHomeCards.shown(activity, homeCardKey(key));
    }

    /**
     * What the button may give back: only what this screen's own cross took away. A card switched
     * off from the phone stays off, because bringing back what was hidden here is no licence to
     * overrule what was decided there.
     */
    private boolean homeBlockRestorable(int index) {
        String key = CarHomeLayout.BLOCKS[index];
        if (!CarHomeLayout.hiddenOnCar(activity, key)) {
            return false;
        }
        if (CarHomeLayout.SIGN.equals(key) && !CarSpeedPrefs.live(activity)) {
            return false;
        }
        return !homeBlockShown(index);
    }

    /** Which of the phone's card switches owns the space this block takes. */
    private static String homeCardKey(String block) {
        if (CarHomeLayout.TICKER.equals(block)) {
            return CarHomeCards.NEWS;
        }
        if (CarHomeLayout.WEATHER.equals(block)) {
            return CarHomeCards.WEATHER;
        }
        return CarHomeCards.HERO;
    }

    /**
     * Draws the board the finger is holding. The preference is only written when the drag ends, so a
     * drag that goes nowhere leaves nothing behind.
     */
    private void showHomeBoard(int[][] board, boolean save) {
        if (homeStage == null || homeScene == null) {
            return;
        }
        Map<String, int[]> rects = new HashMap<>();
        for (int i = 0; i < CarHomeLayout.CARDS.length; i++) {
            String key = CarHomeLayout.BLOCKS[i];
            rects.put(key, board[i] == null ? CarHomeLayout.rect(activity, key) : board[i]);
        }
        homeStage.setRects(rects);
        homeScene.setSignSlot(board[CarHomeLayout.indexFor(CarHomeLayout.SIGN)], dp(6));
        homeScene.setSignHidden(!CarHomeLayout.signShown(activity));
        if (save) {
            CarHomeLayout.setBoard(activity, board);
        }
    }

    /** The switch the phone editor throws too, so hiding a card means the same thing on both ends. */
    private void setHomeBlockShown(int index, boolean shown) {
        String key = CarHomeLayout.BLOCKS[index];
        CarHomeLayout.setHiddenOnCar(activity, key, !shown);
        if (CarHomeLayout.SIGN.equals(key)) {
            CarHomeLayout.setSignShown(activity, shown);
        } else if (CarHomeLayout.CLOCK.equals(key)) {
            CarClockView.setVisible(activity, shown);
        } else {
            CarHomeCards.setShown(activity, homeCardKey(key), shown);
        }
        applyClockStyle();
        applyHomeCards();
        applyHomeLayout();
        if (homeEditor != null) {
            homeEditor.follow();
        }
    }

    /** Puts every block the cross took away back where it was, or in the first space that fits. */
    private void restoreHomeBlocks() {
        int[][] board = homeEditBoard();
        for (int i = 0; i < CarHomeLayout.BLOCKS.length; i++) {
            if (!homeBlockRestorable(i)) {
                continue;
            }
            String key = CarHomeLayout.BLOCKS[i];
            int[] spot = CarHomeLayout.firstFit(i, board, CarHomeLayout.rect(activity, key));
            if (spot == null) {
                continue;                   // the board is full; the card stays hidden rather than crushing
            }
            board[i] = spot;
            CarHomeLayout.setRect(activity, key, spot);
            setHomeBlockShown(i, true);
        }
        applyHomeLayout();
        if (homeEditor != null) {
            homeEditor.follow();
        }
    }

    private LinearLayout buildRail() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(dp(4), dp(4), dp(4), dp(4));
        rail = bar;
        addRailItem("\u2302", getStringSafe(R.string.car_home), new int[]{TAB_HOME},
                v -> showHome());
        addRailEdit();
        addRailIptv();
        addRailItem("\u25B6", getStringSafe(R.string.youtube_title), new int[]{TAB_YOUTUBE},
                v -> showYouTube());
        addRailItem("\u2193", getStringSafe(R.string.car_rail_offline), new int[]{TAB_OFFLINE},
                v -> showLocalVideos());
        addRailItem("\u2261", getStringSafe(R.string.news_weather_title), new int[]{TAB_NEWS},
                v -> showNews());
        railLimitRow = railItems.size();
        addRailItem("\u25CE", getStringSafe(R.string.car_rail_limit), new int[]{TAB_LIMIT},
                v -> openLimitPanel());
        syncRailLimitRow();
        return bar;
    }

    private void addRailItem(String icon, String label, int[] tabs,
                             View.OnClickListener listener) {
        LinearLayout item = buildRailItem(icon, label);
        railTabs.add(tabs);
        item.setOnClickListener(v -> {
            listener.onClick(v);
            setRailActive(tabs[0]);
        });
    }

    /**
     * Live television and films, series and downloads were two rows for one screen whose own bar
     * already moves between them. One row opens the mode the viewer last watched there.
     */
    private void addRailIptv() {
        LinearLayout item = buildRailItem("\u25AD", getStringSafe(R.string.iptv_title));
        railTabs.add(new int[]{TAB_LIVE, TAB_VOD});
        item.setOnClickListener(v -> {
            showIptvWhereILeftOff();
            setRailActive(iptvTab);
        });
    }

    /** Opens the television screen the way the viewer left it: live, or on demand. */
    private void showIptvWhereILeftOff() {
        if (CarDisplayPrefs.VOD.equals(CarDisplayPrefs.lastDestination(activity))) {
            showIptvVod();
        } else {
            showIptv();
        }
    }

    /**
     * The sign plate carries the limit on its own, so the shelf only repeats the button while the
     * plate is away. Hiding the sign never leaves the limit out of reach on the head unit.
     */
    private void syncRailLimitRow() {
        if (railLimitRow < 0 || railLimitRow >= railItems.size()) {
            return;
        }
        View item = railItems.get(railLimitRow);
        int wanted = homeBlockShown(CarHomeLayout.indexFor(CarHomeLayout.SIGN))
                ? View.GONE : View.VISIBLE;
        if (item.getVisibility() == wanted) {
            return;
        }
        item.setVisibility(wanted);
        applyRailLabel(railLabels.get(railLimitRow), item);
    }

    /**
     * The rail button that opens and closes the arrangement. It looks like the tabs and sits among
     * them, but it never becomes the active screen: the home it edits stays highlighted behind it.
     */
    private void addRailEdit() {
        LinearLayout item = buildRailItem("\u270E", getStringSafe(R.string.car_edit_open));
        railTabs.add(NO_TAB);
        item.setOnClickListener(v -> editFromRail());
        homeEditItem = item;
        homeEditIcon = (TextView) item.getChildAt(0);
        homeEditLabel = (TextView) item.getChildAt(1);
        paintRailEdit();
    }

    private LinearLayout buildRailItem(String icon, String label) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(1), dp(2), dp(1), dp(2));
        item.setClickable(true);
        item.setFocusable(true);
        TextView iconView = UiKit.text(activity, icon, 16,
                Theme.color(activity, R.color.deck_muted), true);
        iconView.setGravity(Gravity.CENTER);
        TextView labelView = UiKit.text(activity, label, 9,
                Theme.color(activity, R.color.deck_muted), true);
        labelView.setGravity(Gravity.CENTER);
        labelView.setMaxLines(2);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        item.addView(iconView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        item.addView(labelView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        params.setMargins(0, 0, 0, dp(2));
        rail.addView(item, params);
        railItems.add(item);
        railIcons.add(iconView);
        railLabels.add(labelView);
        return item;
    }

    private void setRailActive(int tab) {
        paintRail(tab);
        // Where the viewer last went is what "open where I left off" reads next time.
        if (buildComplete) {
            CarDisplayPrefs.setLastDestination(activity, destinationForTab(tab));
        }
    }

    private void paintRail(int tab) {
        railActive = tab;
        syncRailLimitRow();
        int accent = Theme.color(activity, R.color.deck_accent);
        int accentDark = Theme.color(activity, R.color.deck_accent_dark);
        int muted = Theme.color(activity, R.color.deck_muted);
        for (int index = 0; index < railItems.size(); index++) {
            boolean active = answersFor(railTabs.get(index), tab);
            railItems.get(index).setBackground(UiKit.ripple(
                    active ? accent : 0x00000000,
                    active ? (Theme.isDark(activity) ? 0xFF7DE9FF : 0xFF9CD3EE)
                            : Theme.color(activity, R.color.deck_surface_elevated),
                    dp(12), active ? accent : 0x00000000, dp(1)));
            railIcons.get(index).setTextColor(active ? accentDark : muted);
            railLabels.get(index).setTextColor(active ? accentDark : muted);
        }
        paintRailEdit();
    }

    /** A row can stand for more than one screen: the television row covers live and on demand. */
    private static boolean answersFor(int[] tabs, int tab) {
        for (int value : tabs) {
            if (value == tab) {
                return true;
            }
        }
        return false;
    }

    private static String destinationForTab(int tab) {
        switch (tab) {
            case TAB_LIVE:
                return CarDisplayPrefs.LIVE;
            case TAB_VOD:
                return CarDisplayPrefs.VOD;
            case TAB_YOUTUBE:
                return CarDisplayPrefs.YOUTUBE;
            case TAB_OFFLINE:
                return CarDisplayPrefs.OFFLINE;
            case TAB_NEWS:
                return CarDisplayPrefs.NEWS;
            default:
                return CarDisplayPrefs.HOME;
        }
    }

    private void applyRailCompact(boolean compact) {
        if (rail == null || compact == railCompact) {
            return;
        }
        railCompact = compact;
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) rail.getLayoutParams();
        params.width = dp(compact ? 44 : 62);
        rail.setLayoutParams(params);
        for (int index = 0; index < railLabels.size(); index++) {
            applyRailLabel(railLabels.get(index), railItems.get(index));
        }
        for (TextView icon : railIcons) {
            UiKit.sp(icon, compact ? 19 : 16);
        }
    }

    /** Words only show on a row that is itself showing, and never in the narrow shelf. */
    private void applyRailLabel(TextView label, View item) {
        label.setVisibility(railCompact || item.getVisibility() == View.GONE
                ? View.GONE : View.VISIBLE);
    }

    /** What the shared cards mean on the head unit: taps open real screens, the crawl runs here. */
    private final CarHomeBlocks.Host homeBlocksHost = new CarHomeBlocks.Host() {
        @Override
        public void openNews() {
            showNews();
        }

        @Override
        public void openHero() {
            if (nowHasMedia) {
                callback.openPlayerScreen();
            } else {
                showIptv();
            }
        }

        @Override
        public void tickerAttached() {
            startNewsTicker();
        }

        @Override
        public void tickerDetached() {
            stopNewsTicker();
        }

        @Override
        public void playHistory(List<DeckItem> queue, int position, boolean loop) {
            callback.playQueue(queue, position, loop);
        }

        @Override
        public void showHistoryActions(MediaHistory.Entry entry) {
            CarMediaBrowser.this.showHistoryActions(entry);
        }

        @Override
        public void openShelf(String shelfId) {
            CarMediaBrowser.this.showShelf(shelfId);
        }
    };

    /**
     * The home cards come from the shared builders, which is what lets the phone screen show this
     * dashboard rather than a picture of it. Filling the existing fields keeps every render method
     * in this class working exactly as before.
     */
    private void buildHomeBlocks() {
        homeParts = CarHomeBlocks.build(activity, homeBlocksHost);
        homeWeatherPill = homeParts.weatherPill;
        homeTicker = homeParts.ticker;
        homeTickerClip = homeParts.tickerClip;
        homeTickerCard = homeParts.tickerCard;
        heroTopRow = homeParts.heroTopRow;
        heroBadge = homeParts.heroBadge;
        heroTime = homeParts.heroTime;
        heroHistory = homeParts.heroHistory;
        heroCategoryRow = homeParts.heroCategoryRow;
        heroCategory = homeParts.heroCategory;
        heroTitle = homeParts.heroTitle;
        heroSubtitle = homeParts.heroSubtitle;
        heroProgress = homeParts.heroProgress;
        clockView = homeParts.clock;
        clockCard = homeParts.clockCard;
        renderHero();
    }

    private int tickerSize(NewsSettings.Ticker style) {
        return CarHomeBlocks.tickerSize(style);
    }

    private int tickerTextColor(NewsSettings.Ticker style) {
        return CarHomeBlocks.tickerTextColor(activity, style);
    }

    private String tickerHeadline() {
        if (newsItems.isEmpty()) {
            return getStringSafe(R.string.news_loading);
        }
        int index = Math.floorMod(newsTickerIndex, newsItems.size());
        NewsWeatherRepository.NewsItem item = newsItems.get(index);
        String title = item.title;
        if (title == null || title.isEmpty()) {
            title = getStringSafe(R.string.news_loading);
        } else {
            NewsSettings.setLastShown(activity, item.link);
        }
        String when = item.publishedAt == null || item.publishedAt.isEmpty() ? ""
                : NewsWeatherRepository.ageOf(
                        NewsWeatherRepository.parsePubDate(item.publishedAt),
                        System.currentTimeMillis(), activity);
        return NewsSettings.headline(title, item.source, when, NewsSettings.ticker(activity));
    }

    /**
     * Crawls one headline across the clip. This follows the frame clock instead of an
     * ObjectAnimator because a head unit with the animator scale switched off collapses every
     * animator to zero length, which used to run the whole feed in a few milliseconds.
     */
    private void startNewsTicker() {
        stopNewsTicker();
        if (homeTicker == null || homeTickerClip == null || homeView == null
                || homeView.getVisibility() != View.VISIBLE
                || !homeTicker.isAttachedToWindow()) {
            return;
        }
        int clipWidth = homeTickerClip.getWidth();
        if (clipWidth <= 0) {
            homeTicker.post(this::startNewsTicker);
            return;
        }
        NewsSettings.Ticker style = NewsSettings.ticker(activity);
        homeTicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, tickerSize(style));
        homeTicker.setTextColor(tickerTextColor(style));
        homeTicker.setText(tickerHeadline());
        float textWidth = homeTicker.getPaint().measureText(homeTicker.getText().toString())
                + homeTicker.getPaddingLeft() + dp(6) + dp(style.spacingDp);
        FrameLayout.LayoutParams textParams =
                (FrameLayout.LayoutParams) homeTicker.getLayoutParams();
        if (style.rotate) {
            // Held still and swapped: the headline gets the whole strip and loses its tail.
            textParams.width = clipWidth;
            homeTicker.setLayoutParams(textParams);
            homeTicker.setEllipsize(TextUtils.TruncateAt.END);
            tickerFrom = 0f;
            tickerTo = 0f;
            tickerDurationMs = Math.max(1800L, (long) (5200L / Math.max(0.25f, style.speed)));
            homeTicker.setTranslationX(0f);
            homeTicker.setAlpha(0f);
            long fade = UiKit.animDuration(activity, 260L);
            if (fade > 0L) {
                homeTicker.animate().alpha(1f).setDuration(fade).start();
            } else {
                homeTicker.setAlpha(1f);
            }
            tickerStartedAt = SystemClock.uptimeMillis();
            tickerRunning = true;
            homeTicker.postOnAnimation(tickerStep);
            return;
        }
        homeTicker.setEllipsize(null);
        textParams.width = (int) Math.ceil(textWidth);
        homeTicker.setLayoutParams(textParams);
        homeTicker.setAlpha(1f);
        boolean arabic = "ar".equals(Locale.getDefault().getLanguage());
        // The clip anchors the headline at its reading start, which is the right edge under
        // RTL, so the off-screen ends have to be measured from there instead of from zero.
        float base = homeTicker.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                ? clipWidth - textWidth : 0f;
        float offLeft = -base - textWidth;
        float offRight = clipWidth - base;
        tickerFrom = arabic ? offLeft : offRight;
        tickerTo = arabic ? offRight : offLeft;
        tickerDurationMs = Math.max(3000L, (long) (Math.abs(tickerFrom - tickerTo)
                / Math.max(1f, (float) dp(70) * Math.max(0.25f, style.speed)) * 1000f));
        homeTicker.setTranslationX(tickerFrom);
        tickerStartedAt = SystemClock.uptimeMillis();
        tickerRunning = true;
        homeTicker.postOnAnimation(tickerStep);
    }

    private final Runnable tickerStep = new Runnable() {
        @Override
        public void run() {
            if (!tickerRunning || homeTicker == null) {
                return;
            }
            float progress = (SystemClock.uptimeMillis() - tickerStartedAt)
                    / (float) Math.max(1L, tickerDurationMs);
            if (progress >= 1f) {
                tickerRunning = false;
                newsTickerIndex++;
                startNewsTicker();
                return;
            }
            homeTicker.setTranslationX(tickerFrom + (tickerTo - tickerFrom) * progress);
            homeTicker.postOnAnimation(tickerStep);
        }
    };

    private void stopNewsTicker() {
        tickerRunning = false;
        if (homeTicker != null) {
            homeTicker.removeCallbacks(tickerStep);
            homeTicker.animate().cancel();
        }
    }

    private int glassSurface() {
        return CarHomeBlocks.glassSurface(activity);
    }

    private TextView newsBadge(String label, int tint, int size) {
        return CarHomeBlocks.newsBadge(activity, label, tint, size);
    }

    private int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private int newsTint(String source) {
        int[] palette = {
                Theme.color(activity, R.color.deck_accent),
                Theme.color(activity, R.color.deck_amber),
                Theme.color(activity, R.color.deck_success),
                Theme.color(activity, R.color.deck_danger)
        };
        int hash = source == null ? 0 : (source.hashCode() & 0x7FFFFFFF);
        return palette[hash % palette.length];
    }

    private void renderHomeNews() {
        if (homeTicker == null) {
            return;
        }
        newsTickerIndex = resumeAfterLastShown();
        if (homeView != null && homeView.getVisibility() == View.VISIBLE) {
            startNewsTicker();
        } else if (newsItems.isEmpty()) {
            homeTicker.setText(R.string.news_loading);
        }
    }

    /**
     * Where the strip picks up after a refresh: the story after the one it last finished crawling, so
     * a driver who looked away for two minutes comes back to news they have not seen rather than to
     * the top of the list. A headline that has since dropped out starts from the top again.
     */
    private int resumeAfterLastShown() {
        String last = NewsSettings.lastShown(activity);
        if (last.isEmpty() || newsItems.isEmpty()) {
            return 0;
        }
        for (int i = 0; i < newsItems.size(); i++) {
            if (last.equals(newsItems.get(i).link)) {
                return (i + 1) % newsItems.size();
            }
        }
        return 0;
    }

    private void renderHomeWeather(String head, int headColor, String city, String detail) {
        CarHomeBlocks.renderWeatherPill(activity, homeParts, head, headColor, city, detail);
    }

    private View createLocalView() {
        LinearLayout layout = baseScreen();
        LinearLayout bar = toolbar();
        TextView title = UiKit.text(activity, activity.getString(R.string.local_title), 17,
                Theme.color(activity, R.color.deck_text), true);
        localFolderLabel = UiKit.text(activity,
                LocalMediaLibrary.getFolderLabel(activity), 11,
                Theme.color(activity, R.color.deck_accent), true);
        bar.addView(toolbarTitleBlock(title, localFolderLabel),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        localStatus = toolbarStatus();
        bar.addView(localStatus, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        layout.addView(bar);

        LinearLayout actions = UiKit.row(activity);
        Button chooseFolder = UiKit.button(activity,
                activity.getString(R.string.local_choose_folder_phone),
                UiKit.ButtonStyle.PRIMARY);
        chooseFolder.setOnClickListener(v -> callback.openPhoneFolderPicker());
        Button allVideos = UiKit.button(activity,
                activity.getString(R.string.local_all_videos), UiKit.ButtonStyle.SECONDARY);
        allVideos.setOnClickListener(v -> {
            LocalMediaLibrary.useAllVideos(activity);
            if (!refreshLocalFolderIfChanged()) {
                loadLocalVideos();
            }
        });
        Button refresh = UiKit.button(activity, activity.getString(R.string.local_refresh),
                UiKit.ButtonStyle.SECONDARY);
        refresh.setOnClickListener(v -> loadLocalVideos(true));
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(0, dp(48), 1.4f);
        chooseParams.setMargins(0, 0, dp(3), dp(6));
        actions.addView(chooseFolder, chooseParams);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
        actionParams.setMargins(0, 0, dp(3), dp(6));
        actions.addView(allVideos, actionParams);
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
        refreshParams.setMargins(0, 0, 0, dp(6));
        actions.addView(refresh, refreshParams);
        layout.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        localList = new ListView(activity);
        styleList(localList);
        localAdapter = new ArrayAdapter<LocalVideo>(activity, 0, localVideos) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : compactListItem();
                LocalVideo video = getItem(position);
                if (video != null) {
                    UiKit.bindListItem(row, video.name, video.getDetail());
                }
                return row;
            }
        };
        localList.setAdapter(localAdapter);
        localList.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= localVideos.size()) {
                return;
            }
            java.util.List<DeckItem> queue = new ArrayList<>(localVideos.size());
            for (LocalVideo video : localVideos) {
                queue.add(new DeckItem("local-" + video.id, video.name, video.getDetail(),
                        video.uri.toString(), DeckItem.Kind.LOCAL, null,
                        LocalLibraryPrefs.subtitleConfigsFor(activity, video)));
            }
            callback.playQueue(queue, position, false);
        });
        layout.addView(localList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return layout;
    }

    private View createIptvView() {
        LinearLayout layout = baseScreen();
        LinearLayout bar = toolbar();
        iptvTitle = UiKit.text(activity, activity.getString(R.string.iptv_title), 17,
                Theme.color(activity, R.color.deck_text), true);
        iptvSubtitle = UiKit.text(activity, "", 11,
                Theme.color(activity, R.color.deck_muted), false);
        bar.addView(toolbarTitleBlock(iptvTitle, iptvSubtitle),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        iptvStatus = toolbarStatus();
        bar.addView(iptvStatus, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        iptvSearchToggle = UiKit.button(activity,
                activity.getString(R.string.car_search), UiKit.ButtonStyle.SECONDARY);
        UiKit.sp(iptvSearchToggle, 12);
        iptvSearchToggle.setPadding(dp(10), 0, dp(10), 0);
        iptvSearchToggle.setTextColor(Theme.color(activity, R.color.deck_accent));
        iptvSearchToggle.setBackground(UiKit.ripple(glassSurface(),
                Theme.color(activity, R.color.deck_surface_elevated), dp(12),
                withAlpha(0xFFFFFF, 26), dp(1)));
        iptvSearchToggle.setVisibility(View.GONE);
        iptvSearchToggle.setOnClickListener(v -> toggleIptvSearch());
        LinearLayout.LayoutParams searchToggleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        searchToggleParams.setMargins(dp(4), 0, 0, 0);
        bar.addView(iptvSearchToggle, searchToggleParams);
        layout.addView(bar);

        iptvAddSource = UiKit.button(activity, activity.getString(R.string.car_iptv_add_phone),
                UiKit.ButtonStyle.SECONDARY);
        iptvAddSource.setOnClickListener(v -> callback.openPhoneSetup(IptvActivity.class));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        addParams.bottomMargin = dp(6);
        layout.addView(iptvAddSource, addParams);

        iptvModes = UiKit.row(activity);
        String[] modeLabels = {
                activity.getString(R.string.iptv_live),
                activity.getString(R.string.iptv_load_movies),
                activity.getString(R.string.iptv_load_series),
                activity.getString(R.string.iptv_load_favourites),
                activity.getString(R.string.iptv_downloads)
        };
        IptvMode[] modes = {
                IptvMode.LIVE, IptvMode.MOVIES, IptvMode.SERIES,
                IptvMode.FAVOURITES, IptvMode.DOWNLOADS
        };
        for (int index = 0; index < modes.length; index++) {
            LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
            modeParams.setMargins(0, 0, index == modes.length - 1 ? 0 : dp(3), dp(6));
            iptvModes.addView(modeButton(modeLabels[index], modes[index]), modeParams);
        }
        layout.addView(iptvModes, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        iptvSearchRow = UiKit.row(activity);
        iptvSearchRow.setBackground(UiKit.shape(Theme.color(activity, R.color.deck_surface),
                dp(12), Theme.color(activity, R.color.deck_border), dp(1)));
        iptvSearchRow.setPadding(dp(10), 0, dp(4), 0);
        iptvSearch = new EditText(activity);
        iptvSearch.setSingleLine(true);
        UiKit.sp(iptvSearch, 14);
        iptvSearch.setTextColor(Theme.color(activity, R.color.deck_text));
        iptvSearch.setHintTextColor(Theme.color(activity, R.color.deck_muted));
        iptvSearch.setHint(R.string.car_search_hint);
        iptvSearch.setBackgroundColor(0x00000000);
        iptvSearch.setPadding(0, 0, 0, 0);
        iptvSearch.setShowSoftInputOnFocus(false);
        iptvSearch.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_UP && carKeyboard != null) {
                carKeyboard.showFor(iptvSearch);
            }
            return false;
        });
        iptvSearch.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && carKeyboard != null) {
                carKeyboard.showFor(iptvSearch);
            }
        });
        iptvSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (iptvSearchClear != null) {
                    iptvSearchClear.setVisibility(
                            s.length() == 0 ? View.INVISIBLE : View.VISIBLE);
                }
                applyIptvFilter();
            }
        });
        iptvSearchRow.addView(iptvSearch, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        iptvSearchClear = UiKit.text(activity, "\u2715", 15,
                Theme.color(activity, R.color.deck_muted), true);
        iptvSearchClear.setGravity(Gravity.CENTER);
        iptvSearchClear.setVisibility(View.INVISIBLE);
        iptvSearchClear.setOnClickListener(v -> iptvSearch.setText(""));
        iptvSearchRow.addView(iptvSearchClear,
                new LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        searchParams.bottomMargin = dp(6);
        iptvSearchRow.setVisibility(View.GONE);
        layout.addView(iptvSearchRow, searchParams);

        iptvList = new ListView(activity);
        styleList(iptvList);
        iptvAdapter = new ArrayAdapter<Object>(activity, 0, iptvRows) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : compactListItem();
                Object item = getItem(position);
                if (item != null) {
                    UiKit.bindListItem(row, iptvRowTitle(item), iptvRowSubtitle(item));
                }
                return row;
            }
        };
        iptvList.setAdapter(iptvAdapter);
        iptvList.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < iptvRows.size()) {
                onIptvItemSelected(iptvRows.get(position));
            }
        });
        layout.addView(iptvList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return layout;
    }

    private View createYouTubeView() {
        LinearLayout layout = baseScreen();
        LinearLayout bar = toolbar();
        TextView title = UiKit.text(activity, activity.getString(R.string.youtube_title), 17,
                Theme.color(activity, R.color.deck_text), true);
        youtubeStatus = UiKit.text(activity, "", 11,
                Theme.color(activity, R.color.deck_muted), false);
        youtubeStatus.setTextColor(Theme.color(activity, R.color.deck_accent));
        bar.addView(toolbarTitleBlock(title, youtubeStatus),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        youtubeModeButton = UiKit.button(activity,
                activity.getString(R.string.car_yt_show_list), UiKit.ButtonStyle.SECONDARY);
        UiKit.sp(youtubeModeButton, 12);
        youtubeModeButton.setPadding(dp(10), 0, dp(10), 0);
        youtubeModeButton.setOnClickListener(v -> setYouTubeSiteMode(!youtubeSiteMode));
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        modeParams.setMargins(dp(4), 0, 0, 0);
        bar.addView(youtubeModeButton, modeParams);

        youtubeHomeButton = toolbarKey("\u2302", R.string.car_yt_home, v -> {
            if (youtubeSiteWeb != null) {
                youtubeSiteWeb.loadUrl("https://m.youtube.com/");
            }
        });
        bar.addView(youtubeHomeButton, toolbarKeyParams());
        youtubeReloadButton = toolbarKey("\u21BB", R.string.car_yt_reload, v -> {
            if (youtubeSiteWeb != null) {
                youtubeSiteWeb.reload();
            }
        });
        bar.addView(youtubeReloadButton, toolbarKeyParams());
        layout.addView(bar);

        FrameLayout pane = new FrameLayout(activity);
        youtubeSitePane = new FrameLayout(activity);
        youtubeSiteWeb = new WebView(activity);
        youtubeSiteWeb.setBackgroundColor(Theme.color(activity, R.color.deck_background));
        setupYouTubeSite(youtubeSiteWeb);
        youtubeSiteWeb.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                if (carKeyboard != null && carKeyboard.isActive()) {
                    carKeyboard.hide();
                }
                watchYouTubePlay();
            }
            return false;
        });
        youtubeSitePane.addView(youtubeSiteWeb, frameParams());
        youtubeTextBuffer = new EditText(activity);
        youtubeTextBuffer.setShowSoftInputOnFocus(false);
        youtubeTextBuffer.setBackground(null);
        youtubeTextBuffer.setAlpha(0f);
        youtubeTextBuffer.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                mirrorYouTubeText(s.toString());
            }
        });
        youtubeSitePane.addView(youtubeTextBuffer, new FrameLayout.LayoutParams(1, 1));
        pane.addView(youtubeSitePane, frameParams());

        youtubeListPane = new LinearLayout(activity);
        youtubeListPane.setOrientation(LinearLayout.VERTICAL);
        Button add = UiKit.button(activity, activity.getString(R.string.car_youtube_add_phone),
                UiKit.ButtonStyle.SECONDARY);
        add.setOnClickListener(v -> callback.openPhoneSetup(YouTubeActivity.class));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        addParams.bottomMargin = dp(6);
        youtubeListPane.addView(add, addParams);

        youtubeList = new ListView(activity);
        styleList(youtubeList);
        youtubeAdapter = new ArrayAdapter<YouTubeHistory.Item>(activity, 0, youtubeItems) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : compactListItem();
                YouTubeHistory.Item item = getItem(position);
                if (item != null) {
                    UiKit.bindListItem(row, item.title,
                            activity.getString(R.string.youtube_official_player));
                }
                return row;
            }
        };
        youtubeList.setAdapter(youtubeAdapter);
        youtubeList.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < youtubeItems.size()) {
                YouTubeHistory.Item item = youtubeItems.get(position);
                callback.playYouTube(item.id, item.title);
            }
        });
        youtubeListPane.addView(youtubeList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        pane.addView(youtubeListPane, frameParams());
        layout.addView(pane, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        applyYouTubeMode();
        return layout;
    }

    private Button toolbarKey(String glyph, int description, View.OnClickListener listener) {
        Button view = UiKit.button(activity, glyph, UiKit.ButtonStyle.GHOST);
        UiKit.sp(view, 18);
        view.setPadding(0, 0, 0, 0);
        view.setContentDescription(activity.getString(description));
        view.setOnClickListener(listener);
        return view;
    }

    private LinearLayout.LayoutParams toolbarKeyParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(44), dp(44));
        params.setMargins(dp(4), 0, 0, 0);
        return params;
    }

    private void setupYouTubeSite(WebView web) {
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportMultipleWindows(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onFocus() {
                handler.post(CarMediaBrowser.this::onYouTubeTextFocus);
            }
        }, "AzCarText");
        web.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onPlay() {
                handler.post(CarMediaBrowser.this::onYouTubeVideoPlay);
            }
        }, "AzCarMedia");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return routeYouTubeLink(request.getUrl());
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (carKeyboard != null && carKeyboard.isActive()) {
                    carKeyboard.hide();
                }
                youtubeStatus.setText(R.string.car_loading);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (youtubeStatus.getText().toString()
                        .equals(activity.getString(R.string.car_loading))) {
                    youtubeStatus.setText("");
                }
                view.evaluateJavascript(YOUTUBE_TEXT_HOOK, null);
                view.evaluateJavascript(YOUTUBE_PLAY_HOOK, null);
                CookieManager.getInstance().flush();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request.isForMainFrame()) {
                    youtubeStatus.setText(R.string.news_no_internet);
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                showYouTubeFullscreen(view, callback);
            }

            @Override
            public void onHideCustomView() {
                hideYouTubeFullscreen();
            }
        });
    }

    private static final String YOUTUBE_TEXT_HOOK =
            "(function(){if(window.__azTextHook)return;window.__azTextHook=1;"
                    + "document.addEventListener('focusin',function(e){var t=e.target;"
                    + "if(!t||!t.tagName)return;var tag=t.tagName.toUpperCase();"
                    + "if(tag!=='INPUT'&&tag!=='TEXTAREA')return;"
                    + "var type=(t.type||'').toLowerCase();"
                    + "if(type==='checkbox'||type==='radio')return;"
                    + "window.__azFocusEl=t;"
                    + "try{AzCarText.onFocus();}catch(x){}},true);})();";

    /**
     * YouTube starts a video inside its own player, so the moment worth reacting to is the play
     * event rather than the tap. The event does not bubble, hence the capture-phase listener.
     */
    private static final String YOUTUBE_PLAY_HOOK =
            "(function(){if(window.__azPlayHook)return;window.__azPlayHook=1;"
                    + "document.addEventListener('play',function(e){"
                    + "var t=e.target;if(!t||t.tagName!=='VIDEO')return;"
                    + "try{AzCarMedia.onPlay();}catch(x){}},true);})();";

    /**
     * Asks the player container, not the bare video element, to go fullscreen so the site keeps
     * drawing its own controls inside the overlay. Reports what it found for the retry loop.
     */
    private static final String YOUTUBE_FULLSCREEN_JS =
            "(function(){var v=document.querySelector('video');"
                    + "if(!v)return 'novideo';"
                    + "if(document.fullscreenElement)return 'already';"
                    + "var host=null;"
                    + "try{host=v.closest('.html5-video-player,#movie_player,ytm-player');"
                    + "}catch(x){}"
                    + "var target=host||v.parentElement||v;"
                    + "if(target.requestFullscreen){"
                    + "var p=target.requestFullscreen();if(p&&p.catch){p.catch(function(){});}"
                    + "return 'sent '+(target.tagName||'')+(target.id?'#'+target.id:'');}"
                    + "if(v.webkitEnterFullscreen){v.webkitEnterFullscreen();return 'sent legacy';}"
                    + "return 'unsupported';})()";

    private static final String YOUTUBE_PLAYING_JS =
            "(function(){var v=document.querySelector('video');"
                    + "if(!v)return 'none';"
                    + "if(document.fullscreenElement)return 'full';"
                    + "return (!v.paused&&!v.ended&&v.readyState>1)?'playing':'idle';})()";

    /** A video was chosen on the car YouTube tab: fill the head unit with it when asked to. */
    private void onYouTubeVideoPlay() {
        if (youtubeSiteWeb == null || youtubeFullscreenView != null
                || !CarYouTubePrefs.autoFullscreen(activity)) {
            return;
        }
        String url = youtubeSiteWeb.getUrl();
        if (url != null && url.equals(youtubeFullscreenUrl)) {
            return;
        }
        youtubeFullscreenTries = 0;
        youtubeSiteWeb.removeCallbacks(youtubeFullscreenTry);
        tryYouTubeFullscreen();
    }

    /**
     * YouTube builds its player inside a shadow tree, and a play event does not escape one, so the
     * tap is used as the "a video was chosen" signal and playback is watched for a few seconds.
     */
    private void watchYouTubePlay() {
        if (youtubeSiteWeb == null || !CarYouTubePrefs.autoFullscreen(activity)
                || youtubeFullscreenView != null) {
            return;
        }
        youtubeWatchTicks = 0;
        youtubeSiteWeb.removeCallbacks(youtubePlayWatch);
        youtubeSiteWeb.postDelayed(youtubePlayWatch, 500L);
    }

    private void checkYouTubePlaying() {
        if (youtubeSiteWeb == null || !youtubeSiteMode
                || !CarYouTubePrefs.autoFullscreen(activity) || youtubeFullscreenView != null) {
            return;
        }
        youtubeSiteWeb.evaluateJavascript(YOUTUBE_PLAYING_JS, result -> {
            String state = result == null ? "" : result.replace("\"", "");
            if (!state.equals("full") && youtubeWatchTicks++ < 12 && youtubeSiteWeb != null) {
                youtubeSiteWeb.postDelayed(youtubePlayWatch, 500L);
            }
            if (state.equals("playing")) {
                onYouTubeVideoPlay();
            }
        });
    }

    private void tryYouTubeFullscreen() {
        if (youtubeSiteWeb == null || youtubeFullscreenView != null
                || !CarYouTubePrefs.autoFullscreen(activity)) {
            return;
        }
        youtubeSiteWeb.evaluateJavascript(YOUTUBE_FULLSCREEN_JS, this::onFullscreenAttempt);
    }

    /** The watch page builds its player a beat after playback starts, so a miss is retried. */
    private void onFullscreenAttempt(String result) {
        String outcome = result == null ? "" : result.replace("\"", "");
        CarDiagnostics.log(activity, "YT-FS " + outcome);
        if (youtubeSiteWeb == null || outcome.startsWith("sent")
                || outcome.startsWith("already") || outcome.equals("unsupported")) {
            return;
        }
        if (++youtubeFullscreenTries > 5) {
            return;
        }
        youtubeSiteWeb.postDelayed(youtubeFullscreenTry, 400L * youtubeFullscreenTries);
    }

    private void onYouTubeTextFocus() {
        if (youtubeTextBuffer == null) {
            return;
        }
        youtubeTextBuffer.setText("");
        if (carKeyboard != null) {
            carKeyboard.showFor(youtubeTextBuffer);
            carKeyboard.bringToFront();
        }
    }

    private void mirrorYouTubeText(String text) {
        if (youtubeSiteWeb == null) {
            return;
        }
        youtubeSiteWeb.evaluateJavascript(
                "(function(v){var el=window.__azFocusEl;if(!el)return;"
                        + "el.value=v;el.dispatchEvent(new Event('input',{bubbles:true}));})("
                        + org.json.JSONObject.quote(text) + ");", null);
    }

    private void submitYouTubeText() {
        if (youtubeSiteWeb == null) {
            return;
        }
        youtubeSiteWeb.evaluateJavascript(
                "(function(){var el=window.__azFocusEl;if(!el)return;"
                        + "var v=el.value||'';"
                        + "var name=((el.name||'')+' '+(el.id||'')+' '"
                        + "+(el.getAttribute('data-testid')||'')).toLowerCase();"
                        + "if(v&&/search/.test(name)){"
                        + "location.href='/results?search_query='+encodeURIComponent(v);return;}"
                        + "['keydown','keyup'].forEach(function(t){"
                        + "el.dispatchEvent(new KeyboardEvent(t,{key:'Enter',code:'Enter',"
                        + "keyCode:13,which:13,bubbles:true}));});})();", null);
    }

    private boolean routeYouTubeLink(Uri uri) {
        if (uri == null || !"https".equals(uri.getScheme())) {
            return true;
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("youtube.com") || host.endsWith(".youtube.com")) {
            return false;
        }
        if (host.equals("youtu.be")) {
            String id = uri.getLastPathSegment();
            if (!TextUtils.isEmpty(id) && youtubeSiteWeb != null) {
                youtubeSiteWeb.loadUrl("https://m.youtube.com/watch?v=" + Uri.encode(id));
            }
            return true;
        }
        youtubeStatus.setText(host.endsWith("google.com")
                ? R.string.car_yt_signin : R.string.car_yt_blocked);
        return true;
    }

    private void setYouTubeSiteMode(boolean site) {
        youtubeSiteMode = site;
        applyYouTubeMode();
        if (site) {
            ensureYouTubeSiteLoaded();
        } else {
            pauseYouTubeSite();
            loadYouTubeHistory();
        }
    }

    private void applyYouTubeMode() {
        if (youtubeSitePane == null) {
            return;
        }
        youtubeSitePane.setVisibility(youtubeSiteMode ? View.VISIBLE : View.GONE);
        youtubeListPane.setVisibility(youtubeSiteMode ? View.GONE : View.VISIBLE);
        youtubeModeButton.setText(youtubeSiteMode
                ? R.string.car_yt_show_list : R.string.car_yt_show_site);
        int keys = youtubeSiteMode ? View.VISIBLE : View.GONE;
        youtubeHomeButton.setVisibility(keys);
        youtubeReloadButton.setVisibility(keys);
        youtubeStatus.setText("");
    }

    private void ensureYouTubeSiteLoaded() {
        if (youtubeSiteWeb == null) {
            return;
        }
        String url = youtubeSiteWeb.getUrl();
        if (url == null || "about:blank".equals(url)) {
            youtubeSiteWeb.loadUrl("https://m.youtube.com/");
        }
    }

    private void pauseYouTubeSite() {
        if (youtubeSiteWeb == null) {
            return;
        }
        youtubeSiteWeb.evaluateJavascript(
                "(function(){var v=document.querySelectorAll('video');"
                        + "for(var i=0;i<v.length;i++){v[i].pause();}})();", null);
    }

    private void showYouTubeFullscreen(View view, WebChromeClient.CustomViewCallback callback) {
        if (root == null || youtubeFullscreenView != null) {
            callback.onCustomViewHidden();
            return;
        }
        youtubeFullscreenCallback = callback;
        youtubeFullscreenView = view;
        youtubeFullscreenUrl = youtubeSiteWeb == null ? null : youtubeSiteWeb.getUrl();
        youtubeFullscreenOverlay = new FrameLayout(activity);
        youtubeFullscreenOverlay.setBackgroundColor(0xFF000000);
        youtubeFullscreenOverlay.addView(view, frameParams());
        Button exit = UiKit.circleButton(activity, "\u2715", 40, 17, 0x8C000000, 0xFFFFFFFF);
        exit.setOnClickListener(v -> hideYouTubeFullscreen());
        FrameLayout.LayoutParams exitParams = new FrameLayout.LayoutParams(
                UiKit.dp(activity, 40), UiKit.dp(activity, 40),
                Gravity.TOP | Gravity.START);
        exitParams.setMargins(UiKit.dp(activity, 10), UiKit.dp(activity, 10), 0, 0);
        youtubeFullscreenOverlay.addView(exit, exitParams);
        root.addView(youtubeFullscreenOverlay, frameParams());
        youtubeFullscreenOverlay.bringToFront();
    }

    private void hideYouTubeFullscreen() {
        if (youtubeSiteWeb != null) {
            youtubeSiteWeb.removeCallbacks(youtubeFullscreenTry);
            youtubeSiteWeb.removeCallbacks(youtubePlayWatch);
        }
        youtubeFullscreenTries = 0;
        youtubeFullscreenUrl = null;
        if (youtubeFullscreenOverlay == null) {
            return;
        }
        root.removeView(youtubeFullscreenOverlay);
        youtubeFullscreenOverlay.removeAllViews();
        youtubeFullscreenOverlay = null;
        youtubeFullscreenView = null;
        if (youtubeFullscreenCallback != null) {
            youtubeFullscreenCallback.onCustomViewHidden();
            youtubeFullscreenCallback = null;
        }
    }

    private boolean youtubeSiteBack() {
        if (carKeyboard != null && carKeyboard.isActive()) {
            carKeyboard.hide();
            return true;
        }
        if (youtubeFullscreenView != null) {
            hideYouTubeFullscreen();
            return true;
        }
        if (youtubeSiteMode && youtubeSiteWeb != null && youtubeSiteWeb.canGoBack()) {
            youtubeSiteWeb.goBack();
            return true;
        }
        if (youtubeSiteMode && youtubeSiteWeb != null) {
            String url = youtubeSiteWeb.getUrl();
            String path = url == null ? null : Uri.parse(url).getPath();
            if (!TextUtils.isEmpty(path) && !"/".equals(path)) {
                youtubeSiteWeb.loadUrl("https://m.youtube.com/");
                return true;
            }
        }
        return false;
    }

    private View createNewsView() {
        LinearLayout layout = baseScreen();
        LinearLayout bar = toolbar();
        TextView title = UiKit.text(activity, activity.getString(R.string.news_weather_title), 17,
                Theme.color(activity, R.color.deck_text), true);
        newsWeatherDetails = UiKit.text(activity, "", 11,
                Theme.color(activity, R.color.deck_muted), false);
        bar.addView(toolbarTitleBlock(title, newsWeatherDetails),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        newsWeatherStatus = UiKit.text(activity, "—", 18,
                Theme.color(activity, R.color.deck_accent), true);
        newsWeatherStatus.setSingleLine(true);
        newsWeatherStatus.setEllipsize(TextUtils.TruncateAt.END);
        newsWeatherStatus.setGravity(Gravity.END);
        newsWeatherStatus.setPadding(0, 0, dp(6), 0);
        bar.addView(newsWeatherStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Button settings = UiKit.button(activity, "\u2699", UiKit.ButtonStyle.GHOST);
        UiKit.sp(settings, 20);
        settings.setPadding(0, 0, 0, 0);
        settings.setContentDescription(activity.getString(R.string.car_news_weather_settings));
        settings.setOnClickListener(v -> callback.openPhoneSetup(NewsWeatherActivity.class));
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(dp(48), dp(46));
        settingsParams.setMargins(dp(4), 0, 0, 0);
        bar.addView(settings, settingsParams);
        layout.addView(bar);

        newsStatus = UiKit.text(activity, activity.getString(R.string.news_loading), 11,
                Theme.color(activity, R.color.deck_accent), true);
        newsStatus.setSingleLine(true);
        newsStatus.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.setMargins(dp(4), 0, dp(4), dp(4));
        layout.addView(newsStatus, statusParams);

        newsList = new ListView(activity);
        styleList(newsList);
        newsAdapter = new ArrayAdapter<NewsWeatherRepository.NewsItem>(activity, 0, newsItems) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                return newsRow(getItem(position));
            }
        };
        newsList.setAdapter(newsAdapter);
        newsList.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < newsItems.size()) {
                callback.openArticle(newsItems.get(position).link);
            }
        });
        layout.addView(newsList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return layout;
    }

    private void showLocalVideos() {
        showView(localView);
        if (LocalMediaLibrary.getSelectedFolder(activity) != null
                || LocalMediaLibrary.hasVideoPermission(activity)) {
            loadLocalVideos();
        } else {
            localStatus.setText(R.string.local_permission_denied);
            callback.requestVideoPermission();
        }
    }

    private void loadLocalVideos() {
        loadLocalVideos(false);
    }

    private void loadLocalVideos(boolean forceScan) {
        boolean selectedFolder = LocalMediaLibrary.getSelectedFolder(activity) != null;
        if (!selectedFolder && !LocalMediaLibrary.hasVideoPermission(activity)) {
            localStatus.setText(R.string.local_permission_denied);
            return;
        }
        final int generation = ++localLoadGeneration;
        localStatus.setText(R.string.local_loading);
        executor.execute(() -> {
            List<LocalVideo> loaded;
            try {
                List<LocalVideo> cached = forceScan ? null : LocalMediaLibrary.loadCached(activity);
                loaded = cached != null ? cached : LocalMediaLibrary.load(activity);
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == localLoadGeneration) {
                        localStatus.setText(selectedFolder && error instanceof SecurityException
                                ? activity.getString(R.string.local_folder_access_failed)
                                : activity.getString(R.string.car_load_failed, ErrorText.of(error)));
                    }
                });
                return;
            }
            List<LocalVideo> visible = LocalLibrary.applyVisibility(
                    loaded, LocalLibraryPrefs.hiddenFolders(activity));
            handler.post(() -> {
                if (generation != localLoadGeneration) {
                    return;
                }
                localVideos.clear();
                localVideos.addAll(visible);
                localAdapter.notifyDataSetChanged();
                if (visible.isEmpty()) {
                    localStatus.setText(selectedFolder
                            ? R.string.local_folder_empty : R.string.local_empty);
                } else {
                    localStatus.setText(activity.getString(R.string.local_loaded, visible.size()));
                }
            });
        });
    }

    private void showIptv() {
        iptvTab = TAB_LIVE;
        pendingIptvMode = null;
        showView(iptvView);
        showIptvSources();
    }

    private void showIptvVod() {
        iptvTab = TAB_VOD;
        pendingIptvMode = IptvMode.MOVIES;
        showView(iptvView);
        showIptvSources();
    }

    private void showIptvSources() {
        iptvStage = IptvStage.SOURCES;
        iptvSearchOpen = false;
        currentSource = null;
        iptvCategory = null;
        iptvItemsAll.clear();
        iptvItemsLower.clear();
        resetGlobalSearch();
        updateIptvSearchVisibility();
        iptvModes.setVisibility(View.GONE);
        iptvAddSource.setVisibility(View.VISIBLE);
        iptvTitle.setText(R.string.car_choose_iptv_source);
        iptvSubtitle.setText(R.string.car_iptv_sources_note);
        loadSources();
    }

    private void loadSources() {
        final int generation = ++sourceLoadGeneration;
        iptvStatus.setText(R.string.iptv_loading_sources);
        executor.execute(() -> {
            List<IptvSource> loaded = repository.load();
            handler.post(() -> {
                if (generation != sourceLoadGeneration) {
                    return;
                }
                iptvRows.clear();
                iptvRows.addAll(loaded);
                iptvAdapter.notifyDataSetChanged();
                if (loaded.isEmpty()) {
                    iptvStatus.setText(R.string.iptv_no_sources);
                } else {
                    iptvStatus.setText(activity.getString(R.string.car_iptv_sources_loaded,
                            loaded.size()));
                }
                if (pendingIptvMode != null) {
                    IptvMode pending = pendingIptvMode;
                    pendingIptvMode = null;
                    if (loaded.size() == 1) {
                        openSource(loaded.get(0), pending);
                    }
                }
            });
        });
    }

    private void openSource(IptvSource source) {
        openSource(source, IptvMode.LIVE);
    }

    private void openSource(IptvSource source, IptvMode initialMode) {
        pendingIptvMode = null;
        currentSource = source;
        iptvStage = IptvStage.LIBRARY;
        iptvModes.setVisibility(View.VISIBLE);
        iptvAddSource.setVisibility(View.GONE);
        iptvTitle.setText(source.name);
        String[] types = activity.getResources().getStringArray(R.array.iptv_source_types);
        iptvSubtitle.setText(types[source.type.ordinal()]);
        loadIptvMode(initialMode);
    }

    private void loadIptvMode(IptvMode requested) {
        if (currentSource == null && requested != IptvMode.FAVOURITES
                && requested != IptvMode.DOWNLOADS) {
            return;
        }
        if (iptvMode != requested) {
            iptvSearchOpen = false;
        }
        iptvMode = requested;
        if (requested == IptvMode.MOVIES || requested == IptvMode.SERIES) {
            iptvTab = TAB_VOD;
        } else if (requested == IptvMode.LIVE) {
            iptvTab = TAB_LIVE;
        }
        if (iptvView != null && iptvView.getVisibility() == View.VISIBLE) {
            setRailActive(iptvTab);
        }
        if (currentSource != null && currentSource.type == IptvSource.Type.M3U
                && (requested == IptvMode.MOVIES || requested == IptvMode.SERIES
                || requested == IptvMode.EPISODES)) {
            iptvStage = IptvStage.CATEGORIES;
            iptvCategory = null;
            iptvItemsAll.clear();
            iptvItemsLower.clear();
            updateIptvSearchVisibility();
            iptvRows.clear();
            iptvAdapter.notifyDataSetChanged();
            iptvStatus.setText(R.string.iptv_xtream_only);
            return;
        }
        if (currentSource != null && currentSource.type != IptvSource.Type.M3U
                && (requested == IptvMode.LIVE || requested == IptvMode.MOVIES
                || requested == IptvMode.SERIES)) {
            showIptvCategories(requested);
            return;
        }
        if (requested == IptvMode.FAVOURITES
                && !LibraryPrefs.loadFavouriteGroups(activity).isEmpty()) {
            showFavouriteGroupCategories();
            return;
        }
        iptvCategory = null;
        loadIptvList(requested, null);
    }

    private void showFavouriteGroupCategories() {
        iptvStage = IptvStage.CATEGORIES;
        iptvMode = IptvMode.FAVOURITES;
        iptvCategory = null;
        iptvLoadGeneration++;
        iptvItemsAll.clear();
        iptvItemsLower.clear();
        updateIptvSearchVisibility();
        resetIptvTitle();
        iptvCategories.clear();
        for (FavouriteGroups.Group group : LibraryPrefs.loadFavouriteGroups(activity)) {
            iptvCategories.add(new IptvParser.Category(FavouriteGroups.PREFIX + group.id,
                    group.name));
        }
        iptvCategoriesKey = "favgroups";
        renderIptvCategories();
    }

    private void showIptvCategories(IptvMode mode) {
        if (currentSource == null) {
            return;
        }
        iptvStage = IptvStage.CATEGORIES;
        iptvMode = mode;
        iptvCategory = null;
        iptvItemsAll.clear();
        iptvItemsLower.clear();
        updateIptvSearchVisibility();
        resetIptvTitle();
        final String key = currentSource.id + "|" + mode.name();
        if (key.equals(iptvCategoriesKey)) {
            renderIptvCategories();
            return;
        }
        final int generation = ++iptvLoadGeneration;
        final IptvSource source = currentSource;
        iptvStatus.setText(R.string.car_loading);
        executor.execute(() -> {
            try {
                List<IptvParser.Category> loaded;
                switch (mode) {
                    case MOVIES:
                        loaded = network.loadVodCategories(source);
                        break;
                    case SERIES:
                        loaded = network.loadSeriesCategories(source);
                        break;
                    case LIVE:
                    default:
                        loaded = network.loadCategories(source);
                        break;
                }
                handler.post(() -> {
                    if (generation != iptvLoadGeneration) {
                        return;
                    }
                    iptvCategories.clear();
                    iptvCategories.addAll(loaded);
                    iptvCategoriesKey = key;
                    renderIptvCategories();
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == iptvLoadGeneration) {
                        iptvRows.clear();
                        iptvAdapter.notifyDataSetChanged();
                        iptvStatus.setText(activity.getString(R.string.car_load_failed,
                                ErrorText.of(error)));
                    }
                });
            }
        });
    }

    private List<IptvParser.Category> organizedIptvCategories() {
        if (currentSource == null || iptvCategories.isEmpty()) {
            return new ArrayList<>(iptvCategories);
        }
        ChannelOrganizer.Options options = LibraryPrefs.loadOptions(activity, currentSource.id);
        return ChannelOrganizer.organizeCategories(iptvCategories, options);
    }

    private void renderIptvCategories() {
        iptvStage = IptvStage.CATEGORIES;
        iptvCategory = null;
        updateIptvSearchVisibility();
        if (iptvSearch != null && iptvSearch.getText().length() > 0) {
            applyIptvFilter();
            return;
        }
        List<IptvParser.Category> organized = organizedIptvCategories();
        iptvRows.clear();
        iptvRows.addAll(organized);
        iptvRows.add(new IptvParser.Category("", getStringSafe(R.string.car_all_items)));
        iptvAdapter.notifyDataSetChanged();
        if (organized.isEmpty()) {
            iptvStatus.setText(R.string.car_no_items);
        } else {
            iptvStatus.setText(activity.getString(R.string.car_categories_loaded,
                    organized.size()));
        }
    }

    private static String carItemId(Object item) {
        if (item instanceof IptvParser.Channel) {
            return ((IptvParser.Channel) item).id;
        }
        if (item instanceof IptvParser.Video) {
            return ((IptvParser.Video) item).id;
        }
        if (item instanceof IptvParser.Series) {
            return ((IptvParser.Series) item).providerId;
        }
        if (item instanceof IptvRepository.Favourite) {
            return ((IptvRepository.Favourite) item).mediaId;
        }
        return null;
    }

    private static String carItemCategory(Object item) {
        if (item instanceof IptvParser.Channel) {
            return ((IptvParser.Channel) item).categoryId;
        }
        if (item instanceof IptvParser.Video) {
            return ((IptvParser.Video) item).categoryId;
        }
        if (item instanceof IptvParser.Series) {
            return ((IptvParser.Series) item).categoryId;
        }
        return null;
    }

    /** Applies the user's optional hide / rename / pin / grouping choices to a loaded list. */
    private List<Object> organizeCarItems(List<?> loaded, IptvMode requested, IptvSource source) {
        List<Object> out = new ArrayList<>();
        if (loaded == null || loaded.isEmpty()) {
            return out;
        }
        if (source == null || (requested != IptvMode.LIVE && requested != IptvMode.MOVIES
                && requested != IptvMode.SERIES)) {
            out.addAll(loaded);
            return out;
        }
        ChannelOrganizer.Options options = LibraryPrefs.loadOptions(activity, source.id);
        if (requested == IptvMode.LIVE) {
            boolean allChannels = true;
            List<IptvParser.Channel> channels = new ArrayList<>();
            for (Object item : loaded) {
                if (item instanceof IptvParser.Channel) {
                    channels.add((IptvParser.Channel) item);
                } else {
                    allChannels = false;
                    break;
                }
            }
            if (allChannels) {
                out.addAll(ChannelOrganizer.organizeChannels(channels, options));
                return out;
            }
        }
        iptvTitleOverrides.clear();
        iptvTitleOverrides.putAll(options.renames);
        for (Object item : loaded) {
            String id = carItemId(item);
            if (id != null && options.hiddenIds.contains(id)) {
                continue;
            }
            String category = carItemCategory(item);
            if (!options.showHidden && category != null && !category.isEmpty()
                    && options.hiddenCategories.contains(category)) {
                continue;
            }
            out.add(item);
        }
        if (options.pinnedIds.isEmpty() && options.customOrder.isEmpty()) {
            return out;
        }
        java.util.Map<String, Object> byId = new java.util.HashMap<>();
        for (Object item : out) {
            String id = carItemId(item);
            if (id != null && !byId.containsKey(id)) {
                byId.put(id, item);
            }
        }
        List<Object> ordered = new ArrayList<>();
        java.util.Set<String> placed = new java.util.HashSet<>();
        for (String id : options.pinnedIds) {
            Object item = byId.get(id);
            if (item != null && placed.add(id)) {
                ordered.add(item);
            }
        }
        for (String id : options.customOrder) {
            if (options.pinnedIds.contains(id)) {
                continue;
            }
            Object item = byId.get(id);
            if (item != null && placed.add(id)) {
                ordered.add(item);
            }
        }
        for (Object item : out) {
            String id = carItemId(item);
            if (id == null || placed.add(id)) {
                ordered.add(item);
            }
        }
        return ordered;
    }

    private void resetIptvTitle() {
        if (currentSource == null) {
            return;
        }
        iptvTitle.setText(currentSource.name);
        String[] types = activity.getResources().getStringArray(R.array.iptv_source_types);
        iptvSubtitle.setText(types[currentSource.type.ordinal()]);
    }

    private void loadIptvList(IptvMode requested, String categoryId) {
        final int generation = ++iptvLoadGeneration;
        final IptvSource source = currentSource;
        String globalKey = source == null ? "" : source.id + "|" + requested.name();
        if (categoryId == null && source != null && source.type != IptvSource.Type.M3U
                && (requested == IptvMode.LIVE || requested == IptvMode.MOVIES
                || requested == IptvMode.SERIES)
                && globalKey.equals(iptvGlobalKey) && !iptvGlobalLoading
                && !iptvGlobalItems.isEmpty()) {
            iptvStage = IptvStage.LIBRARY;
            if (iptvSearch != null && iptvSearch.getText().length() > 0) {
                iptvSearch.setText("");
            }
            iptvItemsAll.clear();
            iptvItemsAll.addAll(iptvGlobalItems);
            iptvItemsLower.clear();
            iptvItemsLower.addAll(iptvGlobalLower);
            iptvRows.clear();
            iptvRows.addAll(iptvItemsAll);
            updateIptvSearchVisibility();
            iptvAdapter.notifyDataSetChanged();
            iptvStatus.setText(activity.getString(R.string.car_items_loaded,
                    iptvItemsAll.size()));
            return;
        }
        iptvStage = IptvStage.LIBRARY;
        iptvItemsAll.clear();
        iptvItemsLower.clear();
        iptvRows.clear();
        iptvAdapter.notifyDataSetChanged();
        if (iptvSearch != null && iptvSearch.getText().length() > 0) {
            iptvSearch.setText("");
        }
        updateIptvSearchVisibility();
        iptvStatus.setText(R.string.car_loading);
        executor.execute(() -> {
            try {
                List<Object> loaded = new ArrayList<>();
                IptvParser.ItemCounter counter = makeIptvCounter(generation);
                switch (requested) {
                    case LIVE:
                        if (source.type == IptvSource.Type.M3U) {
                            String content = network.fetch(source.url, source);
                            loaded.addAll(IptvParser.parseM3u(content, source.url, source.id,
                                    source.allowHttp));
                        } else {
                            loaded.addAll(network.loadChannels(source, categoryId, counter));
                        }
                        break;
                    case MOVIES:
                        loaded.addAll(network.loadVod(source, categoryId, counter));
                        break;
                    case SERIES:
                        loaded.addAll(network.loadSeries(source, categoryId, counter));
                        break;
                    case FAVOURITES: {
                        List<IptvRepository.Favourite> favourites = repository.loadFavourites();
                        if (categoryId != null && categoryId.startsWith(FavouriteGroups.PREFIX)) {
                            List<String> keys = FavouriteGroups.keysOf(
                                    LibraryPrefs.loadFavouriteGroups(activity),
                                    categoryId.substring(FavouriteGroups.PREFIX.length()));
                            favourites = FavouriteGroups.members(favourites, keys);
                        }
                        loaded.addAll(favourites);
                        break;
                    }
                    case DOWNLOADS:
                        for (IptvRepository.DownloadItem download : repository.loadDownloads()) {
                            if (download.downloadId >= 0L) {
                                loaded.add(download);
                            }
                        }
                        break;
                    default:
                        break;
                }
                final Map<String, String> guideLines = requested == IptvMode.LIVE
                        ? buildGuideLines(loaded, source) : new HashMap<>();
                handler.post(() -> {
                    if (generation != iptvLoadGeneration) {
                        return;
                    }
                    iptvEpgLines.clear();
                    iptvEpgLines.putAll(guideLines);
                    List<Object> display = organizeCarItems(loaded, requested, source);
                    iptvItemsAll.clear();
                    iptvItemsAll.addAll(display);
                    iptvItemsLower.clear();
                    String query = iptvSearch.getText().toString().trim()
                            .toLowerCase(Locale.getDefault());
                    for (Object item : iptvItemsAll) {
                        iptvItemsLower.add(iptvRowTitle(item).toLowerCase(Locale.getDefault()));
                    }
                    iptvRows.clear();
                    iptvRows.addAll(display);
                    iptvAdapter.notifyDataSetChanged();
                    if (display.isEmpty()) {
                        iptvStatus.setText(R.string.car_no_items);
                    } else if (!query.isEmpty()) {
                        applyIptvFilter();
                    } else {
                        iptvStatus.setText(activity.getString(R.string.car_items_loaded,
                                display.size()));
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == iptvLoadGeneration) {
                        iptvItemsAll.clear();
                        iptvItemsLower.clear();
                        iptvRows.clear();
                        iptvAdapter.notifyDataSetChanged();
                        iptvStatus.setText(activity.getString(R.string.car_load_failed,
                                ErrorText.of(error)));
                    }
                });
            }
        });
    }

    private void loadCategoryItems(IptvMode mode, IptvParser.Category category) {
        if (currentSource == null && mode != IptvMode.FAVOURITES) {
            return;
        }
        iptvMode = mode;
        iptvCategory = category;
        iptvTitle.setText(category.name);
        iptvSubtitle.setText(currentSource != null ? currentSource.name
                : activity.getString(R.string.iptv_load_favourites));
        loadIptvList(mode, category.id.isEmpty() ? null : category.id);
    }

    private IptvParser.ItemCounter makeIptvCounter(int generation) {
        final long[] last = {0L};
        return count -> {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - last[0] < 600L) {
                return;
            }
            last[0] = now;
            handler.post(() -> {
                if (generation == iptvLoadGeneration) {
                    iptvStatus.setText(activity.getString(R.string.car_loading_items, count));
                }
            });
        };
    }

    private void applyIptvFilter() {
        if (iptvSearchRow == null || iptvSearchRow.getVisibility() != View.VISIBLE) {
            return;
        }
        String query = iptvSearch.getText().toString().trim().toLowerCase(Locale.getDefault());
        if (iptvStage == IptvStage.CATEGORIES) {
            applyCategorySearch(query);
            return;
        }
        iptvRows.clear();
        if (query.isEmpty()) {
            iptvRows.addAll(iptvItemsAll);
        } else {
            for (int index = 0; index < iptvItemsAll.size(); index++) {
                if (index < iptvItemsLower.size() && iptvItemsLower.get(index).contains(query)) {
                    iptvRows.add(iptvItemsAll.get(index));
                }
            }
        }
        iptvAdapter.notifyDataSetChanged();
        if (!iptvItemsAll.isEmpty()) {
            iptvStatus.setText(activity.getString(R.string.car_items_loaded, iptvRows.size()));
        }
    }

    private void applyCategorySearch(String query) {
        List<IptvParser.Category> organized = organizedIptvCategories();
        iptvRows.clear();
        if (query.isEmpty()) {
            iptvRows.addAll(organized);
            iptvRows.add(new IptvParser.Category("", getStringSafe(R.string.car_all_items)));
            iptvAdapter.notifyDataSetChanged();
            iptvStatus.setText(organized.isEmpty()
                    ? getStringSafe(R.string.car_no_items)
                    : activity.getString(R.string.car_categories_loaded, organized.size()));
            return;
        }
        for (IptvParser.Category category : organized) {
            if (category.name.toLowerCase(Locale.getDefault()).contains(query)) {
                iptvRows.add(category);
            }
        }
        ensureGlobalSearch();
        String key = currentSource == null ? "" : currentSource.id + "|" + iptvMode.name();
        boolean cached = key.equals(iptvGlobalKey);
        if (cached) {
            for (int index = 0; index < iptvGlobalItems.size(); index++) {
                if (index < iptvGlobalLower.size() && iptvGlobalLower.get(index).contains(query)) {
                    iptvRows.add(iptvGlobalItems.get(index));
                }
            }
        }
        iptvAdapter.notifyDataSetChanged();
        if (cached && iptvGlobalLoading) {
            iptvStatus.setText(activity.getString(R.string.car_loading_items,
                    iptvGlobalItems.size()));
        } else {
            iptvStatus.setText(activity.getString(R.string.car_items_loaded, iptvRows.size()));
        }
    }

    private void ensureGlobalSearch() {
        if (currentSource == null || currentSource.type == IptvSource.Type.M3U) {
            return;
        }
        final String key = currentSource.id + "|" + iptvMode.name();
        if (key.equals(iptvGlobalKey)) {
            return;
        }
        final int generation = ++iptvGlobalGeneration;
        final IptvSource source = currentSource;
        final IptvMode mode = iptvMode;
        iptvGlobalKey = key;
        iptvGlobalLoading = true;
        iptvGlobalItems.clear();
        iptvGlobalLower.clear();
        executor.execute(() -> {
            try {
                List<Object> loaded = new ArrayList<>();
                IptvParser.ItemCounter counter = makeGlobalCounter(generation);
                switch (mode) {
                    case LIVE:
                        loaded.addAll(network.loadChannels(source, null, counter));
                        break;
                    case MOVIES:
                        loaded.addAll(network.loadVod(source, null, counter));
                        break;
                    case SERIES:
                    default:
                        loaded.addAll(network.loadSeries(source, null, counter));
                        break;
                }
                handler.post(() -> {
                    if (generation != iptvGlobalGeneration) {
                        return;
                    }
                    iptvGlobalLoading = false;
                    fillGlobalItems(loaded);
                    if (iptvStage == IptvStage.CATEGORIES) {
                        applyIptvFilter();
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation != iptvGlobalGeneration) {
                        return;
                    }
                    iptvGlobalLoading = false;
                    if (iptvStage == IptvStage.CATEGORIES) {
                        applyIptvFilter();
                    }
                });
            }
        });
    }

    private IptvParser.ItemCounter makeGlobalCounter(int generation) {
        final long[] last = {0L};
        return new IptvParser.ItemCounter() {
            @Override
            public void onItem(int count) {
            }

            @Override
            public void onSnapshot(List<?> items) {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - last[0] < 600L) {
                    return;
                }
                last[0] = now;
                final List<?> snapshot = new ArrayList<>(items);
                handler.post(() -> {
                    if (generation != iptvGlobalGeneration) {
                        return;
                    }
                    fillGlobalItems(snapshot);
                    if (iptvStage == IptvStage.CATEGORIES) {
                        applyIptvFilter();
                    }
                });
            }
        };
    }

    private void fillGlobalItems(List<?> items) {
        List<Object> organized = organizeCarItems(items, iptvMode, currentSource);
        iptvGlobalItems.clear();
        iptvGlobalItems.addAll(organized);
        iptvGlobalLower.clear();
        for (Object item : iptvGlobalItems) {
            iptvGlobalLower.add(iptvRowTitle(item).toLowerCase(Locale.getDefault()));
        }
    }

    private void resetGlobalSearch() {
        iptvGlobalGeneration++;
        iptvGlobalKey = "";
        iptvGlobalLoading = false;
        iptvGlobalItems.clear();
        iptvGlobalLower.clear();
    }

    private void updateIptvSearchVisibility() {
        if (iptvSearchRow == null) {
            return;
        }
        boolean xtream = currentSource != null && currentSource.type != IptvSource.Type.M3U;
        boolean searchableMode = iptvMode != IptvMode.EPISODES
                && iptvMode != IptvMode.FAVOURITES
                && iptvMode != IptvMode.DOWNLOADS;
        boolean searchable = searchableMode
                && (iptvStage == IptvStage.LIBRARY
                || (iptvStage == IptvStage.CATEGORIES && xtream));
        boolean show = searchable && iptvSearchOpen;
        if (!show && iptvSearchRow.getVisibility() == View.VISIBLE
                && iptvSearch != null && iptvSearch.getText().length() > 0) {
            // Clear while the row is still visible so the list drops the stale filter.
            iptvSearch.setText("");
        }
        iptvSearchRow.setVisibility(show ? View.VISIBLE : View.GONE);
        if (iptvSearchToggle != null) {
            iptvSearchToggle.setVisibility(searchable ? View.VISIBLE : View.GONE);
            if (show) {
                iptvSearchToggle.setBackground(UiKit.ripple(
                        Theme.color(activity, R.color.deck_accent), withAlpha(0xFFFFFF, 40),
                        dp(12), Theme.color(activity, R.color.deck_accent), dp(1)));
                iptvSearchToggle.setTextColor(
                        Theme.color(activity, R.color.deck_accent_dark));
            } else {
                iptvSearchToggle.setBackground(UiKit.ripple(glassSurface(),
                        Theme.color(activity, R.color.deck_surface_elevated), dp(12),
                        withAlpha(0xFFFFFF, 26), dp(1)));
                iptvSearchToggle.setTextColor(Theme.color(activity, R.color.deck_accent));
            }
        }
        if (!show && carKeyboard != null) {
            carKeyboard.hide();
        }
        if (!show && iptvSearch != null && iptvSearch.getText().length() > 0) {
            iptvSearch.setText("");
        }
    }

    /** The car list needs the vertical space, so the filter field opens from the toolbar. */
    private void toggleIptvSearch() {
        iptvSearchOpen = !iptvSearchOpen;
        updateIptvSearchVisibility();
        if (iptvSearchOpen) {
            if (iptvSearch != null) {
                iptvSearch.requestFocus();
                if (carKeyboard != null) {
                    carKeyboard.showFor(iptvSearch);
                }
            }
        } else if (carKeyboard != null) {
            carKeyboard.hide();
        }
    }

    private void loadEpisodes(IptvParser.Series series) {
        if (currentSource == null) {
            return;
        }
        iptvMode = IptvMode.EPISODES;
        iptvStage = IptvStage.LIBRARY;
        iptvSearchOpen = false;
        iptvItemsAll.clear();
        iptvItemsLower.clear();
        updateIptvSearchVisibility();
        iptvTitle.setText(series.name);
        iptvSubtitle.setText(R.string.car_episodes);
        final int generation = ++iptvLoadGeneration;
        final IptvSource source = currentSource;
        iptvStatus.setText(R.string.car_loading);
        executor.execute(() -> {
            try {
                List<IptvParser.Episode> loaded = network.loadEpisodes(source, series.providerId);
                handler.post(() -> {
                    if (generation != iptvLoadGeneration) {
                        return;
                    }
                    iptvRows.clear();
                    iptvRows.addAll(loaded);
                    iptvAdapter.notifyDataSetChanged();
                    if (loaded.isEmpty()) {
                        iptvStatus.setText(R.string.car_no_items);
                    } else {
                        iptvStatus.setText(activity.getString(R.string.car_items_loaded,
                                loaded.size()));
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == iptvLoadGeneration) {
                        iptvStatus.setText(activity.getString(R.string.car_load_failed,
                                ErrorText.of(error)));
                    }
                });
            }
        });
    }

    private void onIptvItemSelected(Object item) {
        if (carKeyboard != null) {
            carKeyboard.hide();
        }
        if (item instanceof IptvParser.Category) {
            loadCategoryItems(iptvMode, (IptvParser.Category) item);
        } else if (item instanceof IptvSource) {
            openSource((IptvSource) item);
        } else if (item instanceof IptvParser.Channel) {
            IptvParser.Channel channel = (IptvParser.Channel) item;
            playIptv(channel.id, channel.name, iptvRowSubtitle(channel), channel.uri);
        } else if (item instanceof IptvParser.Video) {
            IptvParser.Video video = (IptvParser.Video) item;
            playIptv(video.id, iptvRowTitle(video), iptvRowSubtitle(video), video.uri);
        } else if (item instanceof IptvParser.Series) {
            loadEpisodes((IptvParser.Series) item);
        } else if (item instanceof IptvParser.Episode) {
            IptvParser.Episode episode = (IptvParser.Episode) item;
            playIptv(episode.id, episode.title, iptvRowSubtitle(episode), episode.uri);
        } else if (item instanceof IptvRepository.Favourite) {
            IptvRepository.Favourite favourite = (IptvRepository.Favourite) item;
            playIptv(favourite.mediaId, favourite.title, favourite.subtitle,
                    repairLegacyStreamUrl(favourite.uri));
        } else if (item instanceof IptvRepository.DownloadItem) {
            IptvRepository.DownloadItem download = (IptvRepository.DownloadItem) item;
            File file = new File(download.filePath);
            if (!file.isFile()) {
                iptvStatus.setText(R.string.iptv_download_missing);
                return;
            }
            playIptv("download-" + download.mediaId, download.title, download.subtitle,
                    Uri.fromFile(file).toString());
        }
    }

    private void playIptv(String id, String title, String subtitle, String uri) {
        java.util.List<DeckItem> queue = new ArrayList<>();
        int start = -1;
        for (Object row : iptvRows) {
            DeckItem deck = deckItemFor(row);
            if (deck == null) {
                continue;
            }
            if (start < 0 && deck.id.equals(id)) {
                start = queue.size();
            }
            queue.add(deck);
        }
        if (start < 0) {
            queue.clear();
            start = 0;
            queue.add(new DeckItem(id, title, subtitle, uri, DeckItem.Kind.IPTV));
        }
        // Live channel lists wrap around so the next/previous buttons always zap to a channel.
        boolean liveChannels = iptvMode == IptvMode.LIVE && !iptvRows.isEmpty();
        for (Object row : iptvRows) {
            if (!(row instanceof IptvParser.Channel)) {
                liveChannels = false;
                break;
            }
        }
        if (iptvMode == IptvMode.EPISODES && !HistoryPrefs.continuesToNextEpisode(activity)) {
            // The viewer turned the roll-on off, so this episode stands alone in the player.
            DeckItem chosen = queue.get(start);
            queue.clear();
            queue.add(chosen);
            start = 0;
        }
        callback.playQueue(queue, start, liveChannels && queue.size() > 1);
    }

    static String repairLegacyStreamUrl(String uri) {
        if (uri == null) {
            return null;
        }
        try {
            java.net.URI parsed = java.net.URI.create(uri);
            String scheme = parsed.getScheme();
            if (scheme == null || !scheme.toLowerCase(Locale.US).startsWith("http")) {
                return uri;
            }
            String path = parsed.getPath();
            if (path == null) {
                return uri;
            }
            String[] parts = path.split("/");
            if (parts.length != 4 || !parts[0].isEmpty()) {
                return uri;
            }
            String file = parts[3].toLowerCase(Locale.US);
            String segment = file.endsWith(".m3u8") ? "live" : "movie";
            return new java.net.URI(parsed.getScheme(), parsed.getAuthority(),
                    "/" + segment + path, parsed.getQuery(), parsed.getFragment()).toString();
        } catch (Exception ignored) {
            return uri;
        }
    }

    private String iptvRowTitle(Object item) {
        if (item instanceof IptvSource) {
            return ((IptvSource) item).name;
        }
        if (item instanceof IptvParser.Category) {
            return ((IptvParser.Category) item).name;
        }
        if (item instanceof IptvParser.Channel) {
            return ((IptvParser.Channel) item).name;
        }
        if (item instanceof IptvParser.Video) {
            String override = iptvTitleOverrides.get(((IptvParser.Video) item).id);
            return override != null && !override.isEmpty() ? override
                    : ((IptvParser.Video) item).name;
        }
        if (item instanceof IptvParser.Series) {
            String override = iptvTitleOverrides.get(((IptvParser.Series) item).providerId);
            return override != null && !override.isEmpty() ? override
                    : ((IptvParser.Series) item).name;
        }
        if (item instanceof IptvParser.Episode) {
            return ((IptvParser.Episode) item).title;
        }
        if (item instanceof IptvRepository.Favourite) {
            return ((IptvRepository.Favourite) item).title;
        }
        if (item instanceof IptvRepository.DownloadItem) {
            return ((IptvRepository.DownloadItem) item).title;
        }
        return "";
    }

    /** Compact now/next text per live channel, prepared while the list loads. */
    private Map<String, String> buildGuideLines(List<Object> items, IptvSource source) {
        Map<String, String> lines = new HashMap<>();
        if (source == null || items == null) {
            return lines;
        }
        EpgCache.Data data = EpgManager.cached(activity, source.id);
        List<IptvParser.Channel> channels = new ArrayList<>();
        for (Object item : items) {
            if (item instanceof IptvParser.Channel) {
                channels.add((IptvParser.Channel) item);
            }
        }
        if (data.totalProgrammes() <= 0 || channels.isEmpty()) {
            return lines;
        }
        Map<String, String> keys = EpgMatcher.resolveIndex(channels, data,
                LibraryPrefs.loadEpgMappings(activity, source.id));
        if (keys.isEmpty()) {
            return lines;
        }
        long offset = EpgManager.offsetMillis(activity, source.id);
        long now = System.currentTimeMillis();
        Map<String, String> linesPerKey = new HashMap<>();
        for (IptvParser.Channel channel : channels) {
            String key = keys.get(channel.id);
            if (key == null) {
                continue;
            }
            String line = linesPerKey.get(key);
            if (line == null) {
                line = EpgManager.compactLine(activity, data.programmesFor(key), now, offset);
                linesPerKey.put(key, line);
            }
            if (!line.isEmpty()) {
                lines.put(channel.id, line);
            }
        }
        return lines;
    }

    private String iptvRowSubtitle(Object item) {
        if (item instanceof IptvSource) {
            IptvSource source = (IptvSource) item;
            String[] types = activity.getResources().getStringArray(R.array.iptv_source_types);
            return types[source.type.ordinal()];
        }
        if (item instanceof IptvParser.Channel) {
            IptvParser.Channel channel = (IptvParser.Channel) item;
            String group = channel.group;
            String base = group == null || group.isEmpty()
                    ? activity.getString(R.string.iptv_live) : group;
            String guide = iptvMode == IptvMode.LIVE ? iptvEpgLines.get(channel.id) : null;
            return guide == null || guide.isEmpty() ? base : base + " · " + guide;
        }
        if (item instanceof IptvParser.Video) {
            return mediaDetail(((IptvParser.Video) item).genre,
                    ((IptvParser.Video) item).rating);
        }
        if (item instanceof IptvParser.Series) {
            return mediaDetail(((IptvParser.Series) item).genre,
                    ((IptvParser.Series) item).rating);
        }
        if (item instanceof IptvParser.Episode) {
            IptvParser.Episode episode = (IptvParser.Episode) item;
            return activity.getString(R.string.car_episode_label, episode.season, episode.number);
        }
        if (item instanceof IptvRepository.Favourite) {
            IptvRepository.Favourite favourite = (IptvRepository.Favourite) item;
            return favourite.sourceName;
        }
        if (item instanceof IptvRepository.DownloadItem) {
            return ((IptvRepository.DownloadItem) item).subtitle;
        }
        return "";
    }

    private void showYouTube() {
        showView(youtubeView);
        if (youtubeSiteMode) {
            ensureYouTubeSiteLoaded();
        } else {
            loadYouTubeHistory();
        }
    }

    private void loadYouTubeHistory() {
        final int generation = ++youtubeLoadGeneration;
        youtubeStatus.setText(R.string.car_loading);
        executor.execute(() -> {
            List<YouTubeHistory.Item> loaded = youtubeHistory.load();
            handler.post(() -> {
                if (generation != youtubeLoadGeneration) {
                    return;
                }
                youtubeItems.clear();
                youtubeItems.addAll(loaded);
                youtubeAdapter.notifyDataSetChanged();
                if (loaded.isEmpty()) {
                    youtubeStatus.setText(R.string.car_youtube_empty);
                } else {
                    youtubeStatus.setText(activity.getString(R.string.car_youtube_loaded,
                            loaded.size()));
                }
            });
        });
    }

    private void showNews() {
        showView(newsView);
        loadNewsWeather();
    }

    private void loadNewsWeather() {
        final int generation = ++newsWeatherLoadGeneration;
        if (DataSaver.mayFetch(activity)) {
            loadNews(generation);
            loadWeather(generation);
        }
        handler.removeCallbacks(refreshNewsWeather);
        long delayMinutes = NewsWeatherStore.getRefreshMinutes(activity);
        handler.postDelayed(refreshNewsWeather, delayMinutes * 60_000L);
    }

    private void loadNews(final int generation) {
        final String countryIso = NewsWeatherStore.getCountryIso(activity);
        final String countryName = NewsWeatherStore.getCountryName(activity, countryIso);
        final String language = NewsWeatherStore.getNewsLanguage(activity);
        newsStatus.setText(R.string.news_loading);
        newsStatus.setTextColor(Theme.color(activity, R.color.deck_accent));
        executor.execute(() -> {
            if (!newsRepository.hasInternet(activity)) {
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        newsStatus.setText(R.string.news_no_internet);
                        newsStatus.setTextColor(Theme.color(activity, R.color.deck_danger));
                    }
                });
                return;
            }
            try {
                List<NewsWeatherRepository.NewsItem> loaded = NewsWeatherRepository.select(
                        newsRepository.loadNews(NewsSettings.feedUrls(activity,
                                countryIso, countryName)),
                        NewsSettings.blocked(activity), NewsSettings.priority(activity),
                        NewsSettings.MAX_HEADLINES);
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        renderNews(loaded);
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        newsStatus.setText(activity.getString(R.string.news_load_failed,
                                ErrorText.of(error)));
                        newsStatus.setTextColor(Theme.color(activity, R.color.deck_danger));
                    }
                });
            }
        });
    }

    private void loadWeather(final int generation) {
        String countryName = NewsWeatherStore.getCountryName(activity,
                NewsWeatherStore.getCountryIso(activity));
        WeatherSettings.City city = WeatherSettings.activeCity(activity);
        double[] place = city != null ? new double[]{city.latitude, city.longitude}
                : !WeatherSettings.automaticLocation(activity)
                        ? NewsWeatherStore.getLastLocation(activity) : null;
        if (place != null) {
            // A place the phone already knows costs the car neither a permission nor a fix.
            fetchWeather(generation, place[0], place[1]);
            return;
        }
        if (!PhoneLocation.hasPermission(activity)) {
            newsWeatherStatus.setText(R.string.weather_location_permission);
            newsWeatherStatus.setTextColor(Theme.color(activity, R.color.deck_danger));
            newsWeatherDetails.setText("");
            renderHomeWeather("\u2014", Theme.color(activity, R.color.deck_danger),
                    countryName, activity.getString(R.string.weather_location_permission));
            return;
        }
        newsWeatherStatus.setText(R.string.weather_location_getting);
        newsWeatherStatus.setTextColor(Theme.color(activity, R.color.deck_accent));
        renderHomeWeather("\u2026", Theme.color(activity, R.color.deck_accent),
                countryName, activity.getString(R.string.weather_location_getting));
        PhoneLocation.getCurrent(activity, executor, handler, new PhoneLocation.Callback() {
            @Override
            public void onLocation(double latitude, double longitude) {
                if (generation != newsWeatherLoadGeneration) {
                    return;
                }
                NewsWeatherStore.saveLocation(activity, latitude, longitude);
                fetchWeather(generation, latitude, longitude);
            }

            @Override
            public void onError(int messageResource) {
                if (generation == newsWeatherLoadGeneration) {
                    newsWeatherStatus.setText(messageResource);
                    newsWeatherStatus.setTextColor(Theme.color(activity, R.color.deck_danger));
                    newsWeatherDetails.setText("");
                    renderHomeWeather("\u2014", Theme.color(activity, R.color.deck_danger),
                            countryName, activity.getString(messageResource));
                }
            }
        });
    }

    private void fetchWeather(final int generation, double latitude, double longitude) {
        String countryName = NewsWeatherStore.getCountryName(activity,
                NewsWeatherStore.getCountryIso(activity));
        newsWeatherStatus.setText(R.string.weather_loading);
        newsWeatherStatus.setTextColor(Theme.color(activity, R.color.deck_accent));
        newsWeatherDetails.setText("");
        executor.execute(() -> {
            String place = PhoneLocation.placeName(activity, latitude, longitude);
            final String locationLabel = place == null ? countryName : place;
            // Asking again before the reading has aged is the one thing this screen should not do.
            NewsWeatherRepository.Weather cached =
                    WeatherCache.load(activity, latitude, longitude);
            if (cached != null && !cached.isStale(System.currentTimeMillis(),
                    WeatherSettings.cacheMinutes(activity))) {
                final NewsWeatherRepository.Weather kept = cached;
                handler.post(() -> renderWeather(generation, kept, null, locationLabel,
                        latitude, longitude));
                return;
            }
            NewsWeatherRepository.Weather weather = null;
            String unavailable = null;
            if (!newsRepository.hasInternet(activity)) {
                unavailable = activity.getString(R.string.weather_no_internet);
            } else {
                try {
                    weather = newsRepository.loadWeather(activity, latitude, longitude, false);
                } catch (Exception error) {
                    unavailable = activity.getString(R.string.weather_load_failed,
                            ErrorText.of(error));
                }
            }
            if (weather == null) {
                // A reading from the last time the car had a signal is worth more than an error line.
                weather = cached;
            }
            final NewsWeatherRepository.Weather reading = weather;
            final String failure = unavailable;
            handler.post(() -> renderWeather(generation, reading, failure, locationLabel,
                    latitude, longitude));
        });
    }

    /** The dashboard's weather, from a live reading or the last one the phone kept. */
    private void renderWeather(int generation, NewsWeatherRepository.Weather reading,
            String failure, String locationLabel, double latitude, double longitude) {
        if (generation != newsWeatherLoadGeneration) {
            return;
        }
        if (reading == null) {
            newsWeatherStatus.setText(failure);
            newsWeatherStatus.setTextColor(Theme.color(activity, R.color.deck_danger));
            renderHomeWeather("\u2014", Theme.color(activity, R.color.deck_danger),
                    locationLabel, failure);
            return;
        }
        String temperature = WeatherFormat.headline(activity, reading);
        String details = WeatherFormat.details(activity, reading);
        if (reading.savedAtMillis > 0) {
            details = details + activity.getString(R.string.weather_detail_separator)
                    + WeatherFormat.ageNote(activity, reading);
        }
        newsWeatherStatus.setText(
                temperature + " \u00b7 " + WeatherFormat.condition(activity, reading));
        newsWeatherStatus.setTextColor(Theme.color(activity, R.color.deck_accent));
        newsWeatherDetails.setText(details);
        renderHomeWeather(temperature, Theme.color(activity, R.color.deck_accent),
                locationLabel, details);
        if (homeScene != null) {
            homeScene.apply(WeatherSettings.presentation(activity));
            homeScene.setWeather(reading.code, reading.isDay, reading.dust, latitude, longitude);
        }
    }

    private void renderNews(List<NewsWeatherRepository.NewsItem> loaded) {
        newsItems.clear();
        newsItems.addAll(loaded);
        newsAdapter.notifyDataSetChanged();
        if (loaded.isEmpty()) {
            newsStatus.setText(R.string.news_empty);
            newsStatus.setTextColor(Theme.color(activity, R.color.deck_muted));
        } else {
            newsStatus.setText(activity.getString(R.string.news_loaded, loaded.size()));
            newsStatus.setTextColor(Theme.color(activity, R.color.deck_accent));
        }
        renderHomeNews();
    }

    private void backIptv() {
        if (carKeyboard != null && carKeyboard.isActive()) {
            carKeyboard.hide();
            return;
        }
        if (iptvStage == IptvStage.LIBRARY) {
            boolean xtreamCatalog = currentSource != null
                    && currentSource.type != IptvSource.Type.M3U
                    && (iptvMode == IptvMode.LIVE || iptvMode == IptvMode.MOVIES
                    || iptvMode == IptvMode.SERIES || iptvMode == IptvMode.EPISODES);
            if (xtreamCatalog) {
                showIptvCategories(iptvMode == IptvMode.EPISODES ? IptvMode.SERIES : iptvMode);
            } else {
                showIptvSources();
            }
        } else if (iptvStage == IptvStage.CATEGORIES) {
            if (iptvSearch != null && iptvSearch.getText().length() > 0) {
                iptvSearch.setText("");
                return;
            }
            showIptvSources();
        } else {
            showHome();
        }
    }

    private void showView(View view) {
        if (root == null || view == null) {
            return;
        }
        if (limitOverlay != null && view != homeView) {
            closeLimitPanel();
        }
        if (homeEditing && view != homeView) {
            closeHomeEditor();
        }
        if (carKeyboard != null) {
            carKeyboard.hide();
        }
        if (view != newsView) {
            handler.removeCallbacks(refreshNewsWeather);
        }
        if (view != youtubeView) {
            hideYouTubeFullscreen();
            if (youtubeSiteMode) {
                pauseYouTubeSite();
            }
        }
        homeView.setVisibility(view == homeView ? View.VISIBLE : View.GONE);
        if (view == homeView) {
            // stopMotion on the way out dropped the source the scene was reading, so the fresh
            // one has to be handed to the scene as well as started.
            applyDriving();
        } else {
            stopMotion();
        }
        localView.setVisibility(view == localView ? View.VISIBLE : View.GONE);
        iptvView.setVisibility(view == iptvView ? View.VISIBLE : View.GONE);
        youtubeView.setVisibility(view == youtubeView ? View.VISIBLE : View.GONE);
        newsView.setVisibility(view == newsView ? View.VISIBLE : View.GONE);
        if (view == homeView) {
            startNewsTicker();
        } else {
            stopNewsTicker();
        }
        view.bringToFront();
        if (miniBar != null) {
            miniBar.bringToFront();
        }
        if (carKeyboard != null) {
            carKeyboard.bringToFront();
        }
        setRailActive(view == homeView ? TAB_HOME
                : view == localView ? TAB_OFFLINE
                : view == youtubeView ? TAB_YOUTUBE
                : view == newsView ? TAB_NEWS
                : iptvTab);
    }

    private LinearLayout baseScreen() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(Theme.color(activity, R.color.deck_background));
        int padding = dp(10);
        layout.setPadding(padding, padding, padding, padding);
        return layout;
    }

    private LinearLayout toolbar() {
        LinearLayout bar = UiKit.row(activity);
        bar.setBackground(UiKit.shape(Theme.color(activity, R.color.deck_surface), dp(12),
                Theme.color(activity, R.color.deck_border), dp(1)));
        bar.setPadding(dp(4), dp(4), dp(8), dp(4));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        params.bottomMargin = dp(6);
        bar.setLayoutParams(params);
        bar.addView(backButton(v -> backIptvOrHome()), new LinearLayout.LayoutParams(dp(44), dp(44)));
        return bar;
    }

    private void backIptvOrHome() {
        if (iptvView != null && iptvView.getVisibility() == View.VISIBLE) {
            backIptv();
            return;
        }
        if (youtubeView != null && youtubeView.getVisibility() == View.VISIBLE
                && youtubeSiteBack()) {
            return;
        }
        showHome();
    }

    private LinearLayout toolbarTitleBlock(TextView main, TextView subtitle) {
        UiKit.sp(main, 17);
        main.setSingleLine(true);
        main.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout block = new LinearLayout(activity);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(dp(4), 0, dp(6), 0);
        block.addView(main, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (subtitle != null) {
            UiKit.sp(subtitle, 11);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            block.addView(subtitle, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return block;
    }

    private TextView toolbarStatus() {
        TextView view = UiKit.text(activity, "", 11,
                Theme.color(activity, R.color.deck_accent), true);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.END);
        return view;
    }

    private CheckedTextView compactListItem() {
        CheckedTextView row = UiKit.listItem(activity, "", "");
        row.setPadding(dp(12), dp(5), dp(12), dp(5));
        row.setMinimumHeight(dp(52));
        row.setMaxLines(2);
        row.setEllipsize(TextUtils.TruncateAt.END);
        return row;
    }

    private View newsRow(NewsWeatherRepository.NewsItem item) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setMinimumHeight(dp(62));
        row.setBackground(UiKit.ripple(Theme.color(activity, R.color.deck_surface),
                Theme.color(activity, R.color.deck_surface_elevated), dp(12),
                Theme.color(activity, R.color.deck_border), dp(1)));
        if (item == null) {
            return row;
        }
        LinearLayout meta = UiKit.row(activity);
        String source = item.source == null || item.source.isEmpty()
                ? getStringSafe(R.string.car_news_latest) : item.source;
        int tint = newsTint(item.source);
        TextView badge = newsBadge(source.toUpperCase(Locale.getDefault()), tint, 10);
        meta.addView(badge, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView time = UiKit.text(activity,
                NewsWeatherRepository.formatPubDate(item.publishedAt), 10,
                Theme.color(activity, R.color.deck_muted), false);
        time.setSingleLine(true);
        time.setGravity(Gravity.END);
        meta.addView(time, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(meta, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView title = UiKit.text(activity, item.title, 13,
                Theme.color(activity, R.color.deck_text), true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(0, dp(2), 0, 0);
        row.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private Button modeButton(String label, IptvMode mode) {
        Button button = UiKit.button(activity, label, UiKit.ButtonStyle.SECONDARY);
        UiKit.sp(button, 12);
        button.setMinHeight(dp(48));
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setOnClickListener(v -> loadIptvMode(mode));
        return button;
    }

    private Button backButton(View.OnClickListener listener) {
        Button button = UiKit.button(activity, "\u2039", UiKit.ButtonStyle.GHOST);
        UiKit.sp(button, 24);
        button.setPadding(0, 0, 0, dp(2));
        button.setContentDescription(activity.getString(R.string.car_back));
        button.setOnClickListener(listener);
        return button;
    }

    private void styleList(ListView list) {
        list.setBackgroundColor(Theme.color(activity, R.color.deck_background));
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(72));
        list.setDivider(new android.graphics.drawable.ColorDrawable(
                Theme.color(activity, R.color.deck_border)));
        list.setDividerHeight(dp(4));
    }

    private String mediaDetail(String genre, String rating) {
        String value = genre == null ? "" : genre.trim();
        if (rating != null && !rating.trim().isEmpty()) {
            value = value.isEmpty() ? rating.trim() : value + " · " + rating.trim();
        }
        return value;
    }

    private int dp(int value) {
        return UiKit.dp(activity, value);
    }
}
