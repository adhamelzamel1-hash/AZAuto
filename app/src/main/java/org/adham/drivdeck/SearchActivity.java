package org.adham.drivdeck;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One search box on the phone over everything the car can play: favourites, provider catalogues,
 * downloads, videos on this phone and YouTube references. It only reads what the other screens
 * already hold and opens the chosen row on the car the same way its own screen would; nothing is
 * added, reordered or removed here, and no result line ever shows a stream address.
 */
public final class SearchActivity extends LocaleActivity {
    private static final int LIMIT_PER_GROUP = 12;
    private static final long DEBOUNCE_MS = 300L;
    private static final long SNAPSHOT_MS = 600L;

    private final UniversalSearch.Index index = new UniversalSearch.Index();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService localExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService catalogueExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService findExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService actionExecutor = Executors.newSingleThreadExecutor();
    private final Map<UniversalSearch.Group, TextView> chips =
            new EnumMap<>(UniversalSearch.Group.class);
    private final Runnable debounced = this::scheduleSearch;

    private EditText queryInput;
    private LinearLayout results;
    private LinearLayout historyBox;
    private TextView status;
    private TextView allChip;
    private PlaybackClient client;
    private UniversalSearch.Group filter;
    private String typed = "";
    private int searchGeneration;
    private boolean destroyed;
    private boolean catalogueStarted;
    private volatile boolean catalogueLoading;
    private volatile int catalogueFailed;
    private volatile List<IptvSource> sources = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        client = new PlaybackClient(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = UiKit.dp(this, 16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.search_title)));
        TextView note = UiKit.muted(this, getString(R.string.search_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 12));
        root.addView(note, UiKit.fullWidth(this));

        queryInput = UiKit.input(this, getString(R.string.search_hint), false);
        queryInput.setInputType(InputType.TYPE_CLASS_TEXT);
        queryInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        queryInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                handler.removeCallbacks(debounced);
                handler.postDelayed(debounced, DEBOUNCE_MS);
            }
        });
        queryInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE) {
                commitTyped();
                hideKeyboard();
                handler.removeCallbacks(debounced);
                scheduleSearch();
                return true;
            }
            return false;
        });
        root.addView(queryInput, UiKit.fullWidth(this));

        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        allChip = chip(getString(R.string.search_filter_all), null);
        filterRow.addView(allChip);
        for (UniversalSearch.Group group : UniversalSearch.Group.values()) {
            TextView view = chip(getString(filterLabel(group)), group);
            chips.put(group, view);
            filterRow.addView(view);
        }
        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.addView(filterRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams filterParams = UiKit.fullWidth(this);
        filterParams.topMargin = UiKit.dp(this, 10);
        root.addView(filterScroll, filterParams);
        styleChips();

        status = UiKit.muted(this, "");
        status.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 4));
        status.setVisibility(View.GONE);
        root.addView(status, UiKit.fullWidth(this));

        historyBox = new LinearLayout(this);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(historyBox, UiKit.fullWidth(this));

        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        root.addView(results, UiKit.fullWidth(this));

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);

        localExecutor.execute(this::loadLocalHits);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (typed.isEmpty() && historyBox.getChildCount() == 0) {
            drawHistory();
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        localExecutor.shutdownNow();
        catalogueExecutor.shutdownNow();
        findExecutor.shutdownNow();
        actionExecutor.shutdownNow();
        if (client != null) {
            client.release();
        }
        super.onDestroy();
    }

    // ---- local index: what the phone already holds, no network ----

    private void loadLocalHits() {
        IptvRepository repository = new IptvRepository(this);
        try {
            for (IptvRepository.Favourite favourite : repository.loadFavourites()) {
                if (destroyed) {
                    return;
                }
                if (favourite == null || favourite.title == null
                        || favourite.title.trim().isEmpty()) {
                    continue;
                }
                DeckItem item = new DeckItem(favourite.mediaId, favourite.title,
                        favourite.subtitle, CarMediaBrowser.repairLegacyStreamUrl(favourite.uri),
                        DeckItem.Kind.IPTV);
                index.add(UniversalSearch.Hit.media(UniversalSearch.Group.FAVOURITE, item));
            }
        } catch (Exception ignored) {
        }
        try {
            for (IptvRepository.DownloadItem download : repository.loadDownloads()) {
                if (destroyed) {
                    return;
                }
                File file = new File(download.filePath);
                if (!file.isFile()) {
                    continue;
                }
                DeckItem item = new DeckItem("download-" + download.mediaId, download.title,
                        download.subtitle, android.net.Uri.fromFile(file).toString(),
                        DeckItem.Kind.IPTV);
                index.add(UniversalSearch.Hit.media(UniversalSearch.Group.DOWNLOAD, item));
            }
        } catch (Exception ignored) {
        }
        try {
            boolean folder = LocalMediaLibrary.getSelectedFolder(this) != null;
            if (folder || LocalMediaLibrary.hasVideoPermission(this)) {
                for (LocalVideo video : LocalMediaLibrary.load(this)) {
                    if (destroyed) {
                        return;
                    }
                    DeckItem item = new DeckItem("local-" + video.id, video.name,
                            video.getDetail(), video.uri.toString(), DeckItem.Kind.LOCAL);
                    index.add(UniversalSearch.Hit.media(UniversalSearch.Group.OFFLINE, item));
                }
            }
        } catch (Exception ignored) {
        }
        try {
            for (YouTubeHistory.Item item : new YouTubeHistory(this).load()) {
                if (destroyed) {
                    return;
                }
                index.add(UniversalSearch.Hit.youtube(item.id, item.title));
            }
        } catch (Exception ignored) {
        }
        rerunIfQuery();
    }

    // ---- provider catalogue: read once per visit, in the background ----

    private void ensureCatalogue() {
        if (catalogueStarted) {
            return;
        }
        catalogueStarted = true;
        catalogueLoading = true;
        catalogueExecutor.execute(this::runCatalogueLoad);
    }

    private void runCatalogueLoad() {
        try {
            sources = new IptvRepository(this).load();
        } catch (Exception error) {
            catalogueFailed++;
            sources = new ArrayList<>();
        }
        IptvNetwork network = new IptvNetwork(this);
        for (IptvSource source : sources) {
            if (destroyed) {
                return;
            }
            if (source.type == IptvSource.Type.M3U) {
                loadM3uCatalogue(network, source);
            } else {
                loadXtreamCatalogue(network, source);
            }
        }
        catalogueLoading = false;
        rerunIfQuery();
    }

    private void loadM3uCatalogue(IptvNetwork network, IptvSource source) {
        String content;
        try {
            content = network.fetch(source.url, source);
            if (!content.toUpperCase(Locale.US).contains("#EXTM3U")) {
                throw new IOException("Not a playlist");
            }
            PlaylistCache.write(this, source.id, content);
        } catch (Exception fetchError) {
            content = PlaylistCache.read(this, source.id);
            if (content == null) {
                catalogueFailed++;
                return;
            }
        }
        if (destroyed) {
            return;
        }
        List<IptvParser.Channel> channels =
                IptvParser.parseM3u(content, source.url, source.id, source.allowHttp);
        addChannels(source, channels);
        rerunIfQuery();
    }

    private void loadXtreamCatalogue(IptvNetwork network, IptvSource source) {
        try {
            List<IptvParser.Channel> channels = network.loadChannels(source, null,
                    counterFor(UniversalSearch.Group.LIVE, source));
            addChannels(source, channels);
        } catch (Exception error) {
            catalogueFailed++;
        }
        rerunIfQuery();
        if (destroyed) {
            return;
        }
        try {
            List<IptvParser.Video> movies = network.loadVod(source, null,
                    counterFor(UniversalSearch.Group.MOVIE, source));
            for (IptvParser.Video movie : movies) {
                addVideo(source, movie);
            }
        } catch (Exception error) {
            catalogueFailed++;
        }
        rerunIfQuery();
        if (destroyed) {
            return;
        }
        try {
            List<IptvParser.Series> series = network.loadSeries(source, null,
                    counterFor(UniversalSearch.Group.SERIES, source));
            for (IptvParser.Series one : series) {
                addSeries(source, one);
            }
        } catch (Exception error) {
            catalogueFailed++;
        }
    }

    private IptvParser.ItemCounter counterFor(UniversalSearch.Group group, IptvSource source) {
        final long[] last = {0L};
        return new IptvParser.ItemCounter() {
            @Override
            public void onItem(int count) {
            }

            @Override
            public void onSnapshot(List<?> items) {
                if (items == null) {
                    return;
                }
                if (group == UniversalSearch.Group.LIVE) {
                    List<IptvParser.Channel> batch = new ArrayList<>();
                    for (Object item : items) {
                        if (item instanceof IptvParser.Channel) {
                            batch.add((IptvParser.Channel) item);
                        }
                    }
                    addChannels(source, batch);
                } else if (group == UniversalSearch.Group.MOVIE) {
                    for (Object item : items) {
                        if (item instanceof IptvParser.Video) {
                            addVideo(source, (IptvParser.Video) item);
                        }
                    }
                } else if (group == UniversalSearch.Group.SERIES) {
                    for (Object item : items) {
                        if (item instanceof IptvParser.Series) {
                            addSeries(source, (IptvParser.Series) item);
                        }
                    }
                }
                long now = SystemClock.uptimeMillis();
                if (now - last[0] < SNAPSHOT_MS) {
                    return;
                }
                last[0] = now;
                rerunIfQuery();
            }
        };
    }

    private void addChannels(IptvSource source, List<IptvParser.Channel> channels) {
        if (channels == null) {
            return;
        }
        for (IptvParser.Channel channel : channels) {
            if (destroyed) {
                return;
            }
            if (channel == null || channel.name == null || channel.name.trim().isEmpty()
                    || channel.uri == null || channel.uri.isEmpty()) {
                continue;
            }
            String subtitle = source.name;
            if (channel.group != null && !channel.group.trim().isEmpty()
                    && !channel.group.equalsIgnoreCase(source.name)) {
                subtitle = source.name + " · " + channel.group.trim();
            }
            DeckItem item = new DeckItem(channel.id, channel.name, subtitle, channel.uri,
                    DeckItem.Kind.IPTV, new ArrayList<>(channel.alternates));
            index.add(UniversalSearch.Hit.media(UniversalSearch.Group.LIVE, item));
        }
    }

    private void addVideo(IptvSource source, IptvParser.Video video) {
        if (video == null || video.name == null || video.name.trim().isEmpty()
                || video.uri == null || video.uri.isEmpty()) {
            return;
        }
        DeckItem item = new DeckItem(video.id, video.name, source.name, video.uri,
                DeckItem.Kind.IPTV);
        index.add(UniversalSearch.Hit.media(UniversalSearch.Group.MOVIE, item));
    }

    private void addSeries(IptvSource source, IptvParser.Series series) {
        if (series == null || series.name == null || series.name.trim().isEmpty()) {
            return;
        }
        index.add(UniversalSearch.Hit.series(source.id, source.name, series.providerId,
                series.name));
    }

    // ---- search ----

    private void rerunIfQuery() {
        if (destroyed || queryInput == null) {
            return;
        }
        handler.post(() -> {
            if (destroyed) {
                return;
            }
            if (!queryInput.getText().toString().trim().isEmpty()) {
                scheduleSearch();
            }
        });
    }

    private void scheduleSearch() {
        if (destroyed) {
            return;
        }
        String query = queryInput.getText().toString();
        if (query.trim().isEmpty()) {
            typed = "";
            searchGeneration++;
            status.setVisibility(View.GONE);
            results.removeAllViews();
            drawHistory();
            return;
        }
        typed = query;
        historyBox.setVisibility(View.GONE);
        results.setVisibility(View.VISIBLE);
        ensureCatalogue();
        final int generation = ++searchGeneration;
        final UniversalSearch.Group selected = filter;
        if (results.getChildCount() == 0) {
            status.setText(R.string.search_searching);
        }
        status.setVisibility(View.VISIBLE);
        findExecutor.execute(() -> {
            List<UniversalSearch.Hit> found = index.find(query, selected, LIMIT_PER_GROUP);
            handler.post(() -> deliver(generation, query, found));
        });
    }

    private void deliver(int generation, String query, List<UniversalSearch.Hit> found) {
        if (destroyed || generation != searchGeneration) {
            return;
        }
        if (queryInput.getText().toString().trim().isEmpty()) {
            return;
        }
        drawResults(query, found);
    }

    private void drawResults(String query, List<UniversalSearch.Hit> found) {
        results.removeAllViews();
        status.setVisibility(View.VISIBLE);
        if (found.isEmpty()) {
            status.setText(catalogueLoading ? getString(R.string.search_providers)
                    : getString(R.string.search_no_results, query.trim()));
            return;
        }
        if (catalogueLoading) {
            status.setText(getString(R.string.search_progress, found.size()));
        } else if (catalogueFailed > 0) {
            status.setText(getString(R.string.search_results_partial, found.size()));
        } else {
            status.setText(getString(R.string.search_results, found.size()));
        }
        UniversalSearch.Group last = null;
        for (UniversalSearch.Hit hit : found) {
            if (hit.group != last) {
                last = hit.group;
                TextView header = UiKit.section(this, getString(groupLabel(hit.group))
                        .toUpperCase(Locale.getDefault()));
                header.setLetterSpacing(0.06f);
                LinearLayout.LayoutParams headerParams = UiKit.fullWidth(this);
                headerParams.topMargin = UiKit.dp(this, 10);
                headerParams.bottomMargin = UiKit.dp(this, 4);
                results.addView(header, headerParams);
            }
            LinearLayout.LayoutParams rowParams = UiKit.fullWidth(this);
            rowParams.bottomMargin = UiKit.dp(this, 6);
            results.addView(resultRow(hit), rowParams);
        }
    }

    private View resultRow(UniversalSearch.Hit hit) {
        LinearLayout line = UiKit.row(this);
        line.setClickable(true);
        line.setFocusable(true);
        int pad = UiKit.dp(this, 10);
        line.setPadding(pad, pad, pad, pad);
        int border = Theme.color(this, R.color.deck_border);
        line.setBackground(UiKit.ripple(Theme.color(this, R.color.deck_surface_elevated), border,
                UiKit.dp(this, 12), border, UiKit.dp(this, 1)));

        int tint = tintFor(hit.group);
        TextView glyph = UiKit.text(this, glyphFor(hit.group), 13, tint, true);
        glyph.setGravity(Gravity.CENTER);
        glyph.setBackground(UiKit.shape(UiKit.withAlpha(tint, 30), UiKit.dp(this, 17),
                UiKit.withAlpha(tint, 70), UiKit.dp(this, 1)));
        LinearLayout.LayoutParams glyphParams = new LinearLayout.LayoutParams(
                UiKit.dp(this, 34), UiKit.dp(this, 34));
        glyphParams.setMarginEnd(UiKit.dp(this, 10));
        line.addView(glyph, glyphParams);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = UiKit.text(this, hit.title, 14, Theme.color(this, R.color.deck_text),
                true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title, UiKit.fullWidth(this));
        if (!hit.subtitle.isEmpty()) {
            TextView subtitle = UiKit.text(this, hit.subtitle, 12,
                    Theme.color(this, R.color.deck_muted), false);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(subtitle, UiKit.fullWidth(this));
        }
        line.addView(texts, UiKit.weighted(this));
        line.setContentDescription(hit.subtitle.isEmpty() ? hit.title
                : hit.title + " · " + hit.subtitle);
        line.setOnClickListener(v -> choose(hit));
        return line;
    }

    private void choose(UniversalSearch.Hit hit) {
        commitTyped();
        hideKeyboard();
        if (hit.group == UniversalSearch.Group.YOUTUBE) {
            playYouTube(hit);
        } else if (hit.group == UniversalSearch.Group.SERIES) {
            openSeries(hit);
        } else if (hit.item != null) {
            playItem(hit.item);
        }
    }

    private void playItem(DeckItem item) {
        if (!CarConnectionState.isConnected(this)) {
            Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
            return;
        }
        client.connect(controller -> {
            if (destroyed) {
                return;
            }
            if (!CarConnectionState.isConnected(SearchActivity.this)) {
                Toast.makeText(SearchActivity.this, R.string.car_not_connected_message,
                        Toast.LENGTH_LONG).show();
                return;
            }
            controller.setMediaItem(item.toMediaItem(), true);
            controller.prepare();
            controller.play();
            CarSessionState.commandYouTube("if (window.player) player.pauseVideo();");
            CarSessionState.youtubeActive = false;
            CarSessionState.youtubeRequestGeneration++;
            CarSessionState.showPlayer = true;
            CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
            Toast.makeText(SearchActivity.this, R.string.search_started, Toast.LENGTH_SHORT)
                    .show();
            finish();
        });
    }

    private void playYouTube(UniversalSearch.Hit hit) {
        if (!CarConnectionState.isConnected(this)) {
            Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
            return;
        }
        String title = hit.title.trim();
        if (title.isEmpty() || "youtube".equalsIgnoreCase(title)) {
            title = getString(R.string.youtube_title);
        }
        CarSessionState.playYouTube(hit.youtubeId, title, "");
        new YouTubeHistory(this).record(hit.youtubeId, title);
        CarSessionState.lastCarMessage = getString(R.string.youtube_car_opened);
        Toast.makeText(this, R.string.youtube_started, Toast.LENGTH_SHORT).show();
        finish();
    }

    /** A series has no stream of its own; the provider is asked for its episode list first. */
    private void openSeries(UniversalSearch.Hit hit) {
        IptvSource source = null;
        for (IptvSource candidate : sources) {
            if (candidate.id.equals(hit.sourceId)) {
                source = candidate;
                break;
            }
        }
        if (source == null || hit.item == null) {
            Toast.makeText(this, R.string.search_series_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        final IptvSource chosen = source;
        final String providerId = hit.item.id;
        status.setVisibility(View.VISIBLE);
        status.setText(R.string.search_series_loading);
        actionExecutor.execute(() -> {
            try {
                List<IptvParser.Episode> episodes = new IptvNetwork(this).loadEpisodes(chosen, providerId);
                handler.post(() -> {
                    if (!destroyed) {
                        showEpisodes(hit, episodes);
                    }
                });
            } catch (Exception error) {
                handler.post(() -> {
                    if (!destroyed) {
                        status.setVisibility(View.GONE);
                        Toast.makeText(SearchActivity.this, R.string.search_series_failed,
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void showEpisodes(UniversalSearch.Hit hit, List<IptvParser.Episode> episodes) {
        status.setVisibility(View.GONE);
        if (episodes == null || episodes.isEmpty()) {
            Toast.makeText(this, R.string.search_series_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[episodes.size()];
        for (int i = 0; i < episodes.size(); i++) {
            IptvParser.Episode episode = episodes.get(i);
            labels[i] = String.format(Locale.US, "S%d · E%d · %s", episode.season,
                    episode.number, episodeName(episode));
        }
        final int[] picked = {-1};
        UiKit.dialog(this)
                .setTitle(hit.title)
                .setSingleChoiceItems(labels, -1, (dialog, which) -> picked[0] = which)
                .setNegativeButton(R.string.history_dismiss, null)
                .setPositiveButton(R.string.collections_play, (dialog, which) -> {
                    if (picked[0] < 0 || picked[0] >= episodes.size()) {
                        return;
                    }
                    IptvParser.Episode episode = episodes.get(picked[0]);
                    playItem(new DeckItem(episode.id, episodeName(episode), hit.title,
                            episode.uri, DeckItem.Kind.IPTV));
                })
                .show();
    }

    private static String episodeName(IptvParser.Episode episode) {
        if (episode.title != null && !episode.title.trim().isEmpty()) {
            return episode.title.trim();
        }
        return episode.id == null ? "" : episode.id;
    }

    // ---- recent searches shown while the box is empty ----

    private void drawHistory() {
        historyBox.removeAllViews();
        List<String> recent = SearchHistory.load(this);
        historyBox.setVisibility(recent.isEmpty() ? View.GONE : View.VISIBLE);
        if (recent.isEmpty()) {
            return;
        }
        TextView header = UiKit.section(this, getString(R.string.search_recent));
        LinearLayout.LayoutParams headerParams = UiKit.fullWidth(this);
        headerParams.topMargin = UiKit.dp(this, 8);
        headerParams.bottomMargin = UiKit.dp(this, 6);
        historyBox.addView(header, headerParams);
        int border = Theme.color(this, R.color.deck_border);
        for (String value : recent) {
            TextView row = UiKit.text(this, value, 14, Theme.color(this, R.color.deck_text),
                    false);
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = UiKit.dp(this, 12);
            row.setPadding(pad, pad, pad, pad);
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackground(UiKit.ripple(Theme.color(this, R.color.deck_surface_elevated),
                    border, UiKit.dp(this, 12), border, UiKit.dp(this, 1)));
            row.setOnClickListener(v -> fillQuery(value));
            LinearLayout.LayoutParams rowParams = UiKit.fullWidth(this);
            rowParams.bottomMargin = UiKit.dp(this, 6);
            historyBox.addView(row, rowParams);
        }
        Button clear = UiKit.button(this, getString(R.string.search_recent_clear),
                UiKit.ButtonStyle.GHOST);
        clear.setOnClickListener(v -> {
            SearchHistory.clear(this);
            drawHistory();
        });
        LinearLayout.LayoutParams clearParams = UiKit.fullWidth(this);
        clearParams.topMargin = UiKit.dp(this, 2);
        historyBox.addView(clear, clearParams);
    }

    private void fillQuery(String value) {
        queryInput.setText(value);
        queryInput.setSelection(queryInput.getText().length());
    }

    private void commitTyped() {
        String value = queryInput.getText().toString().trim();
        if (value.isEmpty()) {
            return;
        }
        SearchHistory.save(this, SearchHistory.add(SearchHistory.load(this), value));
    }

    private void hideKeyboard() {
        InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (input != null) {
            input.hideSoftInputFromWindow(queryInput.getWindowToken(), 0);
        }
    }

    // ---- chips, labels and tints ----

    private TextView chip(String label, UniversalSearch.Group group) {
        TextView chip = UiKit.text(this, label, 13, Theme.color(this, R.color.deck_accent), true);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(UiKit.dp(this, 40));
        chip.setClickable(true);
        chip.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(UiKit.dp(this, 6));
        chip.setLayoutParams(params);
        chip.setOnClickListener(v -> {
            filter = group;
            styleChips();
            scheduleSearch();
        });
        return chip;
    }

    private void styleChips() {
        int accent = Theme.color(this, R.color.deck_accent);
        styleChip(allChip, filter == null, accent);
        for (Map.Entry<UniversalSearch.Group, TextView> entry : chips.entrySet()) {
            styleChip(entry.getValue(), filter == entry.getKey(), accent);
        }
    }

    private void styleChip(TextView chip, boolean selected, int accent) {
        int padH = UiKit.dp(this, 12);
        int padV = UiKit.dp(this, 6);
        chip.setPadding(padH, padV, padH, padV);
        if (selected) {
            chip.setTextColor(Theme.color(this, R.color.deck_accent_dark));
            chip.setBackground(UiKit.ripple(accent, UiKit.withAlpha(accent, 220),
                    UiKit.dp(this, 12), accent, UiKit.dp(this, 1)));
        } else {
            chip.setTextColor(accent);
            chip.setBackground(UiKit.ripple(UiKit.withAlpha(accent, 26),
                    Theme.color(this, R.color.deck_border), UiKit.dp(this, 12), accent,
                    UiKit.dp(this, 1)));
        }
    }

    private static int groupLabel(UniversalSearch.Group group) {
        switch (group) {
            case FAVOURITE:
                return R.string.search_group_favourites;
            case LIVE:
                return R.string.search_group_live;
            case MOVIE:
                return R.string.search_group_movies;
            case SERIES:
                return R.string.search_group_series;
            case OFFLINE:
                return R.string.search_group_offline;
            case DOWNLOAD:
                return R.string.search_group_downloads;
            case YOUTUBE:
            default:
                return R.string.search_group_youtube;
        }
    }

    private static int filterLabel(UniversalSearch.Group group) {
        switch (group) {
            case FAVOURITE:
                return R.string.search_filter_favourites;
            case LIVE:
                return R.string.search_filter_live;
            case MOVIE:
                return R.string.search_filter_movies;
            case SERIES:
                return R.string.search_filter_series;
            case OFFLINE:
                return R.string.search_filter_offline;
            case DOWNLOAD:
                return R.string.search_filter_downloads;
            case YOUTUBE:
            default:
                return R.string.search_filter_youtube;
        }
    }

    private static String glyphFor(UniversalSearch.Group group) {
        switch (group) {
            case FAVOURITE:
                return "★";
            case MOVIE:
            case YOUTUBE:
                return "▶";
            case SERIES:
                return "≡";
            case OFFLINE:
                return "▣";
            case DOWNLOAD:
                return "↓";
            case LIVE:
            default:
                return "▭";
        }
    }

    private int tintFor(UniversalSearch.Group group) {
        switch (group) {
            case FAVOURITE:
                return Theme.color(this, R.color.deck_amber);
            case OFFLINE:
            case DOWNLOAD:
                return Theme.color(this, R.color.deck_success);
            case YOUTUBE:
                return Theme.color(this, R.color.deck_danger);
            case LIVE:
            case MOVIE:
            case SERIES:
            default:
                return Theme.color(this, R.color.deck_accent);
        }
    }
}
