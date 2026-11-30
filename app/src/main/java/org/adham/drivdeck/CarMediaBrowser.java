package org.adham.drivdeck;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CarMediaBrowser {
    public interface Callback {
        void play(DeckItem item);

        void playDemo();

        void playYouTube(String videoId, String title);

        void requestVideoPermission();

        void openPhoneSetup(Class<?> activityClass);

        void openArticle(String link);
    }

    private enum IptvStage {
        SOURCES,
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
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final IptvRepository repository;
    private final NewsWeatherRepository newsRepository;
    private final IptvNetwork network = new IptvNetwork();
    private final YouTubeHistory youtubeHistory;
    private final List<LocalVideo> localVideos = new ArrayList<>();
    private final List<Object> iptvRows = new ArrayList<>();
    private final List<YouTubeHistory.Item> youtubeItems = new ArrayList<>();
    private final List<NewsWeatherRepository.NewsItem> newsItems = new ArrayList<>();

    private FrameLayout root;
    private View homeView;
    private View localView;
    private View iptvView;
    private View youtubeView;
    private View newsView;
    private TextView localStatus;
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
    private TextView newsWeatherStatus;
    private TextView newsWeatherDetails;
    private TextView newsStatus;
    private ListView newsList;
    private ArrayAdapter<NewsWeatherRepository.NewsItem> newsAdapter;
    private IptvStage iptvStage = IptvStage.SOURCES;
    private IptvMode iptvMode = IptvMode.LIVE;
    private IptvSource currentSource;
    private int localLoadGeneration;
    private int sourceLoadGeneration;
    private int iptvLoadGeneration;
    private int youtubeLoadGeneration;
    private int newsWeatherLoadGeneration;

    public CarMediaBrowser(Context activity, Callback callback) {
        this.activity = activity;
        this.callback = callback;
        repository = new IptvRepository(activity);
        newsRepository = new NewsWeatherRepository();
        youtubeHistory = new YouTubeHistory(activity);
    }

    public View createView() {
        root = new FrameLayout(activity);
        homeView = createHomeView();
        localView = createLocalView();
        iptvView = createIptvView();
        youtubeView = createYouTubeView();
        newsView = createNewsView();
        root.addView(homeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(localView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(iptvView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(youtubeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(newsView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        showHome();
        return root;
    }

    public void showHome() {
        showView(homeView);
    }

    public boolean handleBack() {
        if (localView != null && localView.getVisibility() == View.VISIBLE) {
            showHome();
            return true;
        }
        if (youtubeView != null && youtubeView.getVisibility() == View.VISIBLE) {
            showHome();
            return true;
        }
        if (newsView != null && newsView.getVisibility() == View.VISIBLE) {
            showHome();
            return true;
        }
        if (iptvView != null && iptvView.getVisibility() == View.VISIBLE) {
            if (iptvStage == IptvStage.LIBRARY) {
                showIptvSources();
            } else {
                showHome();
            }
            return true;
        }
        return false;
    }

    public void onStart() {
        if (localView != null && localView.getVisibility() == View.VISIBLE) {
            loadLocalVideos();
        }
        if (youtubeView != null && youtubeView.getVisibility() == View.VISIBLE) {
            loadYouTubeHistory();
        }
        if (newsView != null && newsView.getVisibility() == View.VISIBLE) {
            loadNewsWeather();
        }
    }

    public void onVideoPermissionResult(boolean granted) {
        if (granted && localView != null && localView.getVisibility() == View.VISIBLE) {
            loadLocalVideos();
        }
    }

    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
    }

    private View createHomeView() {
        FrameLayout container = new FrameLayout(activity);
        container.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B0F14, 0xFF111C2B, 0xFF080B10}));

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        int padding = dp(36);
        scroll.setPadding(padding, padding, padding, padding);
        container.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(UiKit.eyebrow(activity,
                activity.getString(R.string.car_home_title).toUpperCase(Locale.getDefault())));
        content.addView(UiKit.title(activity, activity.getString(R.string.car_choose_media)));
        TextView note = UiKit.muted(activity, activity.getString(R.string.car_source_note));
        note.setPadding(0, 0, 0, dp(20));
        note.setMaxLines(3);
        content.addView(note, UiKit.fullWidth(activity));

        LinearLayout sourcesCard = UiKit.card(activity);
        int cardPadding = dp(20);
        sourcesCard.setPadding(cardPadding, cardPadding, cardPadding, cardPadding);

        LinearLayout rowOne = UiKit.row(activity);
        Button iptv = sourceButton(activity.getString(R.string.iptv_title),
                UiKit.ButtonStyle.PRIMARY, v -> showIptv());
        Button local = sourceButton(activity.getString(R.string.local_title),
                UiKit.ButtonStyle.SECONDARY, v -> showLocalVideos());
        rowOne.addView(iptv, UiKit.weighted(activity));
        rowOne.addView(local, UiKit.weighted(activity));
        sourcesCard.addView(rowOne, UiKit.fullWidth(activity));

        LinearLayout rowTwo = UiKit.row(activity);
        Button youtube = sourceButton(activity.getString(R.string.youtube_title),
                UiKit.ButtonStyle.SECONDARY, v -> showYouTube());
        Button demo = sourceButton(activity.getString(R.string.play_demo),
                UiKit.ButtonStyle.SECONDARY, v -> callback.playDemo());
        rowTwo.addView(youtube, UiKit.weighted(activity));
        rowTwo.addView(demo, UiKit.weighted(activity));
        sourcesCard.addView(rowTwo, UiKit.fullWidth(activity));

        Button news = sourceButton(activity.getString(R.string.news_weather_title),
                UiKit.ButtonStyle.PRIMARY, v -> showNews());
        sourcesCard.addView(news, UiKit.fullWidth(activity));
        content.addView(sourcesCard);
        return container;
    }

    private View createLocalView() {
        LinearLayout layout = baseScreen();
        LinearLayout header = UiKit.card(activity);
        LinearLayout titleRow = UiKit.row(activity);
        titleRow.addView(backButton(v -> showHome()));
        TextView title = UiKit.title(activity, activity.getString(R.string.local_title));
        titleRow.addView(title, UiKit.weighted(activity));
        header.addView(titleRow, UiKit.fullWidth(activity));
        TextView note = UiKit.muted(activity, activity.getString(R.string.car_local_note));
        note.setPadding(0, dp(6), 0, dp(10));
        header.addView(note, UiKit.fullWidth(activity));
        Button refresh = UiKit.button(activity, activity.getString(R.string.local_refresh),
                UiKit.ButtonStyle.SECONDARY);
        refresh.setOnClickListener(v -> loadLocalVideos());
        header.addView(refresh, UiKit.fullWidth(activity));
        layout.addView(header);

        localStatus = UiKit.status(activity, "");
        layout.addView(localStatus, UiKit.fullWidth(activity));
        localList = new ListView(activity);
        styleList(localList);
        localAdapter = new ArrayAdapter<LocalVideo>(activity, 0, localVideos) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : UiKit.listItem(activity, "", "");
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
            LocalVideo video = localVideos.get(position);
            callback.play(new DeckItem("local-" + video.id, video.name, video.getDetail(),
                    video.uri.toString(), DeckItem.Kind.LOCAL));
        });
        layout.addView(localList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return layout;
    }

    private View createIptvView() {
        LinearLayout layout = baseScreen();
        LinearLayout header = UiKit.card(activity);
        LinearLayout titleRow = UiKit.row(activity);
        titleRow.addView(backButton(v -> backIptv()));
        iptvTitle = UiKit.title(activity, activity.getString(R.string.iptv_title));
        titleRow.addView(iptvTitle, UiKit.weighted(activity));
        header.addView(titleRow, UiKit.fullWidth(activity));
        iptvSubtitle = UiKit.muted(activity, "");
        iptvSubtitle.setMaxLines(2);
        header.addView(iptvSubtitle, UiKit.fullWidth(activity));

        iptvAddSource = UiKit.button(activity, activity.getString(R.string.car_iptv_add_phone),
                UiKit.ButtonStyle.SECONDARY);
        iptvAddSource.setOnClickListener(v -> callback.openPhoneSetup(IptvActivity.class));
        header.addView(iptvAddSource, UiKit.fullWidth(activity));

        iptvModes = new LinearLayout(activity);
        iptvModes.setOrientation(LinearLayout.VERTICAL);
        LinearLayout modeRowOne = UiKit.row(activity);
        modeRowOne.addView(modeButton(activity.getString(R.string.iptv_live), IptvMode.LIVE),
                UiKit.weighted(activity));
        modeRowOne.addView(modeButton(activity.getString(R.string.iptv_load_movies),
                IptvMode.MOVIES), UiKit.weighted(activity));
        iptvModes.addView(modeRowOne, UiKit.fullWidth(activity));
        LinearLayout modeRowTwo = UiKit.row(activity);
        modeRowTwo.addView(modeButton(activity.getString(R.string.iptv_load_series),
                IptvMode.SERIES), UiKit.weighted(activity));
        modeRowTwo.addView(modeButton(activity.getString(R.string.iptv_load_favourites),
                IptvMode.FAVOURITES), UiKit.weighted(activity));
        modeRowTwo.addView(modeButton(activity.getString(R.string.iptv_downloads),
                IptvMode.DOWNLOADS), UiKit.weighted(activity));
        iptvModes.addView(modeRowTwo, UiKit.fullWidth(activity));
        header.addView(iptvModes, UiKit.fullWidth(activity));
        layout.addView(header);

        iptvStatus = UiKit.status(activity, "");
        layout.addView(iptvStatus, UiKit.fullWidth(activity));
        iptvList = new ListView(activity);
        styleList(iptvList);
        iptvAdapter = new ArrayAdapter<Object>(activity, 0, iptvRows) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : UiKit.listItem(activity, "", "");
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
        LinearLayout header = UiKit.card(activity);
        LinearLayout titleRow = UiKit.row(activity);
        titleRow.addView(backButton(v -> showHome()));
        TextView title = UiKit.title(activity, activity.getString(R.string.youtube_title));
        titleRow.addView(title, UiKit.weighted(activity));
        header.addView(titleRow, UiKit.fullWidth(activity));
        TextView note = UiKit.muted(activity, activity.getString(R.string.car_youtube_note));
        note.setPadding(0, dp(6), 0, dp(10));
        header.addView(note, UiKit.fullWidth(activity));
        Button add = UiKit.button(activity, activity.getString(R.string.car_youtube_add_phone),
                UiKit.ButtonStyle.SECONDARY);
        add.setOnClickListener(v -> callback.openPhoneSetup(YouTubeActivity.class));
        header.addView(add, UiKit.fullWidth(activity));
        layout.addView(header);

        youtubeStatus = UiKit.status(activity, "");
        layout.addView(youtubeStatus, UiKit.fullWidth(activity));
        youtubeList = new ListView(activity);
        styleList(youtubeList);
        youtubeAdapter = new ArrayAdapter<YouTubeHistory.Item>(activity, 0, youtubeItems) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : UiKit.listItem(activity, "", "");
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
        layout.addView(youtubeList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return layout;
    }

    private View createNewsView() {
        LinearLayout layout = baseScreen();
        LinearLayout header = UiKit.card(activity);
        LinearLayout titleRow = UiKit.row(activity);
        titleRow.addView(backButton(v -> showHome()));
        TextView title = UiKit.title(activity, activity.getString(R.string.news_weather_title));
        titleRow.addView(title, UiKit.weighted(activity));
        header.addView(titleRow, UiKit.fullWidth(activity));
        TextView note = UiKit.muted(activity, activity.getString(R.string.car_news_weather_note));
        note.setPadding(0, dp(6), 0, dp(10));
        header.addView(note, UiKit.fullWidth(activity));
        Button settings = UiKit.button(activity,
                activity.getString(R.string.car_news_weather_settings),
                UiKit.ButtonStyle.SECONDARY);
        settings.setOnClickListener(v -> callback.openPhoneSetup(NewsWeatherActivity.class));
        header.addView(settings, UiKit.fullWidth(activity));
        layout.addView(header);

        LinearLayout weatherCard = UiKit.card(activity);
        weatherCard.addView(UiKit.section(activity,
                activity.getString(R.string.weather_current_location)));
        newsWeatherStatus = UiKit.text(activity, "—", 28,
                activity.getColor(R.color.deck_accent), true);
        newsWeatherStatus.setMaxLines(2);
        weatherCard.addView(newsWeatherStatus, UiKit.fullWidth(activity));
        newsWeatherDetails = UiKit.muted(activity, "");
        newsWeatherDetails.setMaxLines(3);
        newsWeatherDetails.setPadding(0, dp(4), 0, 0);
        weatherCard.addView(newsWeatherDetails, UiKit.fullWidth(activity));
        layout.addView(weatherCard);

        newsStatus = UiKit.status(activity, activity.getString(R.string.news_loading));
        layout.addView(newsStatus, UiKit.fullWidth(activity));
        newsList = new ListView(activity);
        styleList(newsList);
        newsAdapter = new ArrayAdapter<NewsWeatherRepository.NewsItem>(activity, 0, newsItems) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : UiKit.listItem(activity, "", "");
                NewsWeatherRepository.NewsItem item = getItem(position);
                if (item != null) {
                    UiKit.bindListItem(row, item.title, newsSubtitle(item));
                }
                return row;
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
        if (hasVideoPermission()) {
            loadLocalVideos();
        } else {
            localStatus.setText(R.string.local_permission_denied);
            callback.requestVideoPermission();
        }
    }

    private void loadLocalVideos() {
        if (!hasVideoPermission()) {
            localStatus.setText(R.string.local_permission_denied);
            return;
        }
        final int generation = ++localLoadGeneration;
        localStatus.setText(R.string.local_loading);
        executor.execute(() -> {
            List<LocalVideo> loaded = new ArrayList<>();
            String[] projection = {
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE
            };
            try (Cursor cursor = activity.getContentResolver().query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    MediaStore.Video.Media.DATE_MODIFIED + " DESC")) {
                if (cursor != null) {
                    int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
                    int nameColumn = cursor.getColumnIndexOrThrow(
                            MediaStore.Video.Media.DISPLAY_NAME);
                    int durationColumn = cursor.getColumnIndexOrThrow(
                            MediaStore.Video.Media.DURATION);
                    int sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
                    while (cursor.moveToNext()) {
                        long id = cursor.getLong(idColumn);
                        String name = cursor.getString(nameColumn);
                        long duration = cursor.getLong(durationColumn);
                        long size = cursor.getLong(sizeColumn);
                        Uri uri = ContentUris.withAppendedId(
                                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
                        loaded.add(new LocalVideo(Long.toString(id), name, uri, duration, size));
                    }
                }
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == localLoadGeneration) {
                        localStatus.setText(activity.getString(R.string.car_load_failed,
                                safeError(error)));
                    }
                });
                return;
            }
            handler.post(() -> {
                if (generation != localLoadGeneration) {
                    return;
                }
                localVideos.clear();
                localVideos.addAll(loaded);
                localAdapter.notifyDataSetChanged();
                if (loaded.isEmpty()) {
                    localStatus.setText(R.string.local_empty);
                } else {
                    localStatus.setText(activity.getString(R.string.local_loaded, loaded.size()));
                }
            });
        });
    }

    private void showIptv() {
        showView(iptvView);
        showIptvSources();
    }

    private void showIptvSources() {
        iptvStage = IptvStage.SOURCES;
        currentSource = null;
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
            });
        });
    }

    private void openSource(IptvSource source) {
        currentSource = source;
        iptvStage = IptvStage.LIBRARY;
        iptvModes.setVisibility(View.VISIBLE);
        iptvAddSource.setVisibility(View.GONE);
        iptvTitle.setText(source.name);
        String[] types = activity.getResources().getStringArray(R.array.iptv_source_types);
        iptvSubtitle.setText(types[source.type.ordinal()]);
        loadIptvMode(IptvMode.LIVE);
    }

    private void loadIptvMode(IptvMode requested) {
        if (currentSource == null) {
            return;
        }
        iptvMode = requested;
        if (currentSource.type == IptvSource.Type.M3U
                && (requested == IptvMode.MOVIES || requested == IptvMode.SERIES
                || requested == IptvMode.EPISODES)) {
            iptvRows.clear();
            iptvAdapter.notifyDataSetChanged();
            iptvStatus.setText(R.string.iptv_xtream_only);
            return;
        }
        final int generation = ++iptvLoadGeneration;
        final IptvSource source = currentSource;
        iptvStatus.setText(R.string.car_loading);
        executor.execute(() -> {
            try {
                List<Object> loaded = new ArrayList<>();
                switch (requested) {
                    case LIVE:
                        if (source.type == IptvSource.Type.M3U) {
                            String content = network.fetch(source.url, source);
                            loaded.addAll(IptvParser.parseM3u(content, source.url, source.id,
                                    source.allowHttp));
                        } else {
                            loaded.addAll(network.loadChannels(source, null));
                        }
                        break;
                    case MOVIES:
                        loaded.addAll(network.loadVod(source, null));
                        break;
                    case SERIES:
                        loaded.addAll(network.loadSeries(source, null));
                        break;
                    case FAVOURITES:
                        loaded.addAll(repository.loadFavourites());
                        break;
                    case DOWNLOADS:
                        loaded.addAll(repository.loadDownloads());
                        break;
                    case EPISODES:
                    default:
                        break;
                }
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
                        iptvRows.clear();
                        iptvAdapter.notifyDataSetChanged();
                        iptvStatus.setText(activity.getString(R.string.car_load_failed,
                                safeError(error)));
                    }
                });
            }
        });
    }

    private void loadEpisodes(IptvParser.Series series) {
        if (currentSource == null) {
            return;
        }
        iptvMode = IptvMode.EPISODES;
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
                                safeError(error)));
                    }
                });
            }
        });
    }

    private void onIptvItemSelected(Object item) {
        if (item instanceof IptvSource) {
            openSource((IptvSource) item);
        } else if (item instanceof IptvParser.Channel) {
            IptvParser.Channel channel = (IptvParser.Channel) item;
            playIptv(channel.id, channel.name, iptvRowSubtitle(channel), channel.uri);
        } else if (item instanceof IptvParser.Video) {
            IptvParser.Video video = (IptvParser.Video) item;
            playIptv(video.id, video.name, iptvRowSubtitle(video), video.uri);
        } else if (item instanceof IptvParser.Series) {
            loadEpisodes((IptvParser.Series) item);
        } else if (item instanceof IptvParser.Episode) {
            IptvParser.Episode episode = (IptvParser.Episode) item;
            playIptv(episode.id, episode.title, iptvRowSubtitle(episode), episode.uri);
        } else if (item instanceof IptvRepository.Favourite) {
            IptvRepository.Favourite favourite = (IptvRepository.Favourite) item;
            playIptv(favourite.mediaId, favourite.title, favourite.subtitle, favourite.uri);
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
        callback.play(new DeckItem(id, title, subtitle, uri, DeckItem.Kind.IPTV));
    }

    private String iptvRowTitle(Object item) {
        if (item instanceof IptvSource) {
            return ((IptvSource) item).name;
        }
        if (item instanceof IptvParser.Channel) {
            return ((IptvParser.Channel) item).name;
        }
        if (item instanceof IptvParser.Video) {
            return ((IptvParser.Video) item).name;
        }
        if (item instanceof IptvParser.Series) {
            return ((IptvParser.Series) item).name;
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

    private String iptvRowSubtitle(Object item) {
        if (item instanceof IptvSource) {
            IptvSource source = (IptvSource) item;
            String[] types = activity.getResources().getStringArray(R.array.iptv_source_types);
            return types[source.type.ordinal()];
        }
        if (item instanceof IptvParser.Channel) {
            String group = ((IptvParser.Channel) item).group;
            return group == null || group.isEmpty()
                    ? activity.getString(R.string.iptv_live) : group;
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
        loadYouTubeHistory();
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
        loadNews(generation);
        loadWeather(generation);
    }

    private void loadNews(final int generation) {
        final String countryIso = NewsWeatherStore.getCountryIso(activity);
        final String countryName = NewsWeatherStore.getCountryName(activity, countryIso);
        final String language = NewsWeatherStore.getNewsLanguage(activity);
        newsStatus.setText(R.string.news_loading);
        newsStatus.setTextColor(activity.getColor(R.color.deck_accent));
        executor.execute(() -> {
            if (!newsRepository.hasInternet(activity)) {
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        newsStatus.setText(R.string.news_no_internet);
                        newsStatus.setTextColor(activity.getColor(R.color.deck_danger));
                    }
                });
                return;
            }
            try {
                List<NewsWeatherRepository.NewsItem> loaded =
                        newsRepository.loadNews(countryIso, countryName, language);
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        renderNews(loaded);
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        newsStatus.setText(activity.getString(R.string.news_load_failed,
                                safeError(error)));
                        newsStatus.setTextColor(activity.getColor(R.color.deck_danger));
                    }
                });
            }
        });
    }

    private void loadWeather(final int generation) {
        if (!PhoneLocation.hasPermission(activity)) {
            newsWeatherStatus.setText(R.string.weather_location_permission);
            newsWeatherStatus.setTextColor(activity.getColor(R.color.deck_danger));
            newsWeatherDetails.setText("");
            return;
        }
        newsWeatherStatus.setText(R.string.weather_location_getting);
        newsWeatherStatus.setTextColor(activity.getColor(R.color.deck_accent));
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
                    newsWeatherStatus.setTextColor(activity.getColor(R.color.deck_danger));
                    newsWeatherDetails.setText("");
                }
            }
        });
    }

    private void fetchWeather(final int generation, double latitude, double longitude) {
        newsWeatherStatus.setText(R.string.weather_loading);
        newsWeatherStatus.setTextColor(activity.getColor(R.color.deck_accent));
        newsWeatherDetails.setText("");
        executor.execute(() -> {
            if (!newsRepository.hasInternet(activity)) {
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        newsWeatherStatus.setText(R.string.weather_no_internet);
                        newsWeatherStatus.setTextColor(activity.getColor(R.color.deck_danger));
                    }
                });
                return;
            }
            try {
                NewsWeatherRepository.Weather weather =
                        newsRepository.loadWeather(latitude, longitude);
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        newsWeatherStatus.setText(WeatherFormat.temperature(activity,
                                weather.temperature) + " · "
                                + WeatherFormat.condition(activity, weather));
                        newsWeatherStatus.setTextColor(activity.getColor(R.color.deck_accent));
                        newsWeatherDetails.setText(WeatherFormat.details(activity, weather));
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (generation == newsWeatherLoadGeneration) {
                        newsWeatherStatus.setText(activity.getString(R.string.weather_load_failed,
                                safeError(error)));
                        newsWeatherStatus.setTextColor(activity.getColor(R.color.deck_danger));
                    }
                });
            }
        });
    }

    private void renderNews(List<NewsWeatherRepository.NewsItem> loaded) {
        newsItems.clear();
        newsItems.addAll(loaded);
        newsAdapter.notifyDataSetChanged();
        if (loaded.isEmpty()) {
            newsStatus.setText(R.string.news_empty);
            newsStatus.setTextColor(activity.getColor(R.color.deck_muted));
        } else {
            newsStatus.setText(activity.getString(R.string.news_loaded, loaded.size()));
            newsStatus.setTextColor(activity.getColor(R.color.deck_accent));
        }
    }

    private String newsSubtitle(NewsWeatherRepository.NewsItem item) {
        String date = NewsWeatherRepository.formatPubDate(item.publishedAt);
        if (item.source.isEmpty()) {
            return date;
        }
        return date.isEmpty() ? item.source : item.source + " · " + date;
    }

    private void backIptv() {
        if (iptvStage == IptvStage.LIBRARY) {
            showIptvSources();
        } else {
            showHome();
        }
    }

    private void showView(View view) {
        if (root == null || view == null) {
            return;
        }
        homeView.setVisibility(view == homeView ? View.VISIBLE : View.GONE);
        localView.setVisibility(view == localView ? View.VISIBLE : View.GONE);
        iptvView.setVisibility(view == iptvView ? View.VISIBLE : View.GONE);
        youtubeView.setVisibility(view == youtubeView ? View.VISIBLE : View.GONE);
        newsView.setVisibility(view == newsView ? View.VISIBLE : View.GONE);
        view.bringToFront();
    }

    private LinearLayout baseScreen() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(activity.getColor(R.color.deck_background));
        int padding = dp(24);
        layout.setPadding(padding, padding, padding, padding);
        return layout;
    }

    private Button sourceButton(String label, UiKit.ButtonStyle style,
                                View.OnClickListener listener) {
        Button button = UiKit.button(activity, label, style);
        button.setTextSize(18);
        button.setMinHeight(dp(88));
        button.setOnClickListener(listener);
        return button;
    }

    private Button modeButton(String label, IptvMode mode) {
        Button button = UiKit.button(activity, label, UiKit.ButtonStyle.SECONDARY);
        button.setTextSize(13);
        button.setMinHeight(dp(48));
        button.setOnClickListener(v -> loadIptvMode(mode));
        return button;
    }

    private Button backButton(View.OnClickListener listener) {
        Button button = UiKit.button(activity, activity.getString(R.string.car_back),
                UiKit.ButtonStyle.SECONDARY);
        button.setOnClickListener(listener);
        return button;
    }

    private void styleList(ListView list) {
        list.setBackgroundColor(activity.getColor(R.color.deck_background));
        list.setClipToPadding(false);
        int padding = dp(4);
        list.setPadding(padding, padding, padding, padding);
        list.setDivider(new android.graphics.drawable.ColorDrawable(
                activity.getColor(R.color.deck_border)));
        list.setDividerHeight(dp(8));
    }

    private boolean hasVideoPermission() {
        String permission = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private String mediaDetail(String genre, String rating) {
        String value = genre == null ? "" : genre.trim();
        if (rating != null && !rating.trim().isEmpty()) {
            value = value.isEmpty() ? rating.trim() : value + " · " + rating.trim();
        }
        return value;
    }

    private String safeError(Exception error) {
        String message = error.getMessage();
        return message == null || message.isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private int dp(int value) {
        return UiKit.dp(activity, value);
    }

    private static final class LocalVideo {
        final String id;
        final String name;
        final Uri uri;
        final long duration;
        final long size;

        LocalVideo(String id, String name, Uri uri, long duration, long size) {
            this.id = id;
            this.name = name;
            this.uri = uri;
            this.duration = duration;
            this.size = size;
        }

        String getDetail() {
            String durationText = duration > 0 ? formatTime(duration) : "—";
            String sizeText = size > 0
                    ? String.format(Locale.US, "%.1f MB", size / (1024f * 1024f))
                    : "—";
            return durationText + " · " + sizeText;
        }

        private static String formatTime(long milliseconds) {
            long seconds = Math.max(0, milliseconds / 1000);
            long minutes = seconds / 60;
            long hours = minutes / 60;
            minutes %= 60;
            seconds %= 60;
            return hours > 0
                    ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                    : String.format(Locale.US, "%d:%02d", minutes, seconds);
        }
    }
}
