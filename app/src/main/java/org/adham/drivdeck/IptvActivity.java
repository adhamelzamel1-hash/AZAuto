package org.adham.drivdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.session.MediaController;

import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class IptvActivity extends LocaleActivity {
    private enum Mode {
        LIVE,
        MOVIES,
        SERIES,
        EPISODES,
        FAVOURITES,
        DOWNLOADS
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<IptvSource> sources = new ArrayList<>();
    private final List<IptvParser.Channel> allChannels = new ArrayList<>();
    private final List<IptvParser.Channel> visibleChannels = new ArrayList<>();
    private final List<IptvParser.Category> categories = new ArrayList<>();
    private final List<IptvRepository.Favourite> favourites = new ArrayList<>();
    private final List<IptvRepository.DownloadItem> downloads = new ArrayList<>();

    private IptvRepository repository;
    private PlaybackClient client;
    private Spinner sourceSpinner;
    private Spinner typeSpinner;
    private Spinner categorySpinner;
    private EditText nameInput;
    private EditText urlInput;
    private EditText usernameInput;
    private EditText passwordInput;
    private EditText searchInput;
    private CheckBox allowHttpInput;
    private LinearLayout sourceForm;
    private Button sourceToggle;
    private TextView status;
    private TextView selectionStatus;
    private ListView channelList;
    private ArrayAdapter<IptvParser.Channel> channelAdapter;
    private Button playSelectedButton;
    private Button favouriteButton;
    private Button downloadSelectedButton;
    private Button deleteDownloadButton;
    private Button backToSeriesButton;
    private String editingId;
    private boolean loadingForm;
    private boolean loadingCategories;
    private boolean sourceFormExpanded = true;
    private Mode mode = Mode.LIVE;
    private int libraryGeneration;
    private IptvParser.Channel selectedChannel;
    private IptvRepository.Favourite selectedFavourite;
    private IptvRepository.DownloadItem selectedDownload;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repository = new IptvRepository(this);
        client = new PlaybackClient(this);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(getColor(R.color.deck_background));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        screen.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        content.addView(UiKit.eyebrow(this, "AZAUTO"));
        content.addView(UiKit.title(this, getString(R.string.iptv_title)));
        TextView note = UiKit.muted(this, getString(R.string.iptv_note));
        note.setPadding(0, 0, 0, dp(16));
        content.addView(note);

        LinearLayout sourceCard = UiKit.card(this);
        sourceCard.addView(UiKit.section(this, getString(R.string.iptv_saved_sources)));
        sourceSpinner = UiKit.spinner(this);
        sourceCard.addView(sourceSpinner, UiKit.fullWidth(this, 48));

        LinearLayout sourceButtons = UiKit.row(this);
        Button newSource = UiKit.button(this, getString(R.string.iptv_new_source),
                UiKit.ButtonStyle.SECONDARY);
        newSource.setOnClickListener(v -> {
            clearForm();
            sourceFormExpanded = true;
            updateSourceFormVisibility();
        });
        Button deleteSource = UiKit.button(this, getString(R.string.iptv_delete_source),
                UiKit.ButtonStyle.DANGER);
        deleteSource.setOnClickListener(v -> deleteSelectedSource());
        sourceButtons.addView(newSource, UiKit.weighted(this));
        sourceButtons.addView(deleteSource, UiKit.weighted(this));
        sourceCard.addView(sourceButtons, UiKit.fullWidth(this));

        sourceToggle = UiKit.button(this, getString(R.string.iptv_edit_source),
                UiKit.ButtonStyle.GHOST);
        sourceToggle.setOnClickListener(v -> {
            sourceFormExpanded = !sourceFormExpanded;
            updateSourceFormVisibility();
        });
        sourceCard.addView(sourceToggle, UiKit.fullWidth(this, 44));

        sourceForm = new LinearLayout(this);
        sourceForm.setOrientation(LinearLayout.VERTICAL);
        sourceCard.addView(sourceForm, UiKit.fullWidth(this));

        sourceForm.addView(fieldLabel(getString(R.string.iptv_source_name)));
        nameInput = UiKit.input(this, getString(R.string.iptv_source_name_hint), false);
        sourceForm.addView(nameInput, UiKit.fullWidth(this));

        sourceForm.addView(fieldLabel(getString(R.string.iptv_source_type)));
        typeSpinner = UiKit.spinner(this);
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                getResources().getStringArray(R.array.iptv_source_types));
        typeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        typeSpinner.setAdapter(typeAdapter);
        sourceForm.addView(typeSpinner, UiKit.fullWidth(this, 48));

        sourceForm.addView(fieldLabel(getString(R.string.iptv_url)));
        urlInput = UiKit.input(this, getString(R.string.iptv_url_hint), false);
        urlInput.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        sourceForm.addView(urlInput, UiKit.fullWidth(this));

        sourceForm.addView(fieldLabel(getString(R.string.iptv_username)));
        usernameInput = UiKit.input(this, getString(R.string.iptv_username_hint), false);
        sourceForm.addView(usernameInput, UiKit.fullWidth(this));

        sourceForm.addView(fieldLabel(getString(R.string.iptv_password)));
        passwordInput = UiKit.input(this, getString(R.string.iptv_password_hint), true);
        sourceForm.addView(passwordInput, UiKit.fullWidth(this));

        allowHttpInput = UiKit.checkBox(this, getString(R.string.iptv_allow_http));
        sourceForm.addView(allowHttpInput, UiKit.fullWidth(this));
        TextView httpWarning = UiKit.muted(this, getString(R.string.iptv_http_warning));
        httpWarning.setPadding(0, 0, 0, dp(12));
        sourceForm.addView(httpWarning, UiKit.fullWidth(this));

        Button save = UiKit.button(this, getString(R.string.iptv_save_source),
                UiKit.ButtonStyle.PRIMARY);
        save.setOnClickListener(v -> saveSource());
        sourceForm.addView(save, UiKit.fullWidth(this, 50));
        content.addView(sourceCard);

        LinearLayout libraryCard = UiKit.card(this);
        libraryCard.addView(UiKit.section(this, getString(R.string.iptv_library)));
        status = UiKit.text(this, "", 13, getColor(R.color.deck_accent), true);
        status.setPadding(0, dp(8), 0, dp(8));
        libraryCard.addView(status, UiKit.fullWidth(this));

        LinearLayout libraryRowOne = UiKit.row(this);
        Button loadLive = UiKit.button(this, getString(R.string.iptv_load_live),
                UiKit.ButtonStyle.SECONDARY);
        loadLive.setOnClickListener(v -> loadLive());
        Button loadMovies = UiKit.button(this, getString(R.string.iptv_load_movies),
                UiKit.ButtonStyle.SECONDARY);
        loadMovies.setOnClickListener(v -> loadXtreamMode(Mode.MOVIES));
        libraryRowOne.addView(loadLive, UiKit.weighted(this));
        libraryRowOne.addView(loadMovies, UiKit.weighted(this));
        libraryCard.addView(libraryRowOne, UiKit.fullWidth(this));

        LinearLayout libraryRowTwo = UiKit.row(this);
        Button loadSeries = UiKit.button(this, getString(R.string.iptv_load_series),
                UiKit.ButtonStyle.SECONDARY);
        loadSeries.setOnClickListener(v -> loadXtreamMode(Mode.SERIES));
        Button loadFavourites = UiKit.button(this, getString(R.string.iptv_load_favourites),
                UiKit.ButtonStyle.SECONDARY);
        loadFavourites.setOnClickListener(v -> loadFavourites());
        libraryRowTwo.addView(loadSeries, UiKit.weighted(this));
        libraryRowTwo.addView(loadFavourites, UiKit.weighted(this));
        libraryCard.addView(libraryRowTwo, UiKit.fullWidth(this));

        Button loadDownloads = UiKit.button(this, getString(R.string.iptv_downloads),
                UiKit.ButtonStyle.SECONDARY);
        loadDownloads.setOnClickListener(v -> loadDownloads());
        libraryCard.addView(loadDownloads, UiKit.fullWidth(this, 48));
        content.addView(libraryCard);

        LinearLayout browserCard = UiKit.card(this);
        browserCard.addView(UiKit.section(this, getString(R.string.iptv_browse)));
        backToSeriesButton = UiKit.button(this, getString(R.string.iptv_back_to_series),
                UiKit.ButtonStyle.GHOST);
        backToSeriesButton.setOnClickListener(v -> loadXtreamMode(Mode.SERIES));
        backToSeriesButton.setVisibility(View.GONE);
        browserCard.addView(backToSeriesButton, UiKit.fullWidth(this, 44));

        categorySpinner = UiKit.spinner(this);
        browserCard.addView(categorySpinner, UiKit.fullWidth(this, 48));
        searchInput = UiKit.input(this, getString(R.string.iptv_search_hint), false);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        LinearLayout.LayoutParams searchParams = UiKit.fullWidth(this);
        searchParams.topMargin = dp(8);
        browserCard.addView(searchInput, searchParams);

        selectionStatus = UiKit.muted(this, "");
        selectionStatus.setPadding(0, dp(10), 0, dp(6));
        browserCard.addView(selectionStatus, UiKit.fullWidth(this));

        downloadSelectedButton = UiKit.button(this, getString(R.string.iptv_download_selected),
                UiKit.ButtonStyle.SECONDARY);
        downloadSelectedButton.setOnClickListener(v -> downloadSelected());
        downloadSelectedButton.setVisibility(View.GONE);
        browserCard.addView(downloadSelectedButton, UiKit.fullWidth(this, 46));

        deleteDownloadButton = UiKit.button(this, getString(R.string.iptv_delete_download),
                UiKit.ButtonStyle.DANGER);
        deleteDownloadButton.setOnClickListener(v -> deleteSelectedDownload());
        deleteDownloadButton.setVisibility(View.GONE);
        browserCard.addView(deleteDownloadButton, UiKit.fullWidth(this, 46));

        channelAdapter = new ArrayAdapter<IptvParser.Channel>(this, 0, visibleChannels) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : UiKit.listItem(IptvActivity.this, "", "");
                IptvParser.Channel channel = getItem(position);
                if (channel != null) {
                    UiKit.bindListItem(row, channel.name, channel.group);
                }
                return row;
            }
        };
        channelList = new ListView(this);
        channelList.setAdapter(channelAdapter);
        channelList.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        channelList.setDivider(null);
        channelList.setDividerHeight(dp(8));
        channelList.setSelector(android.R.color.transparent);
        channelList.setBackgroundColor(getColor(R.color.deck_background));
        channelList.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < visibleChannels.size()) {
                selectedChannel = visibleChannels.get(position);
                selectedFavourite = mode == Mode.FAVOURITES
                        ? findFavourite(selectedChannel) : null;
                selectedDownload = mode == Mode.DOWNLOADS
                        ? findDownload(selectedChannel) : null;
                updateSelectionViews();
            }
        });
        browserCard.addView(channelList, UiKit.fullWidth(this, 360));
        content.addView(browserCard);

        LinearLayout actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        actionBar.setBackgroundColor(getColor(R.color.deck_surface));
        actionBar.setPadding(dp(12), dp(10), dp(12), dp(10));
        actionBar.setElevation(dp(8));
        playSelectedButton = UiKit.button(this, getString(R.string.iptv_play_selected),
                UiKit.ButtonStyle.PRIMARY);
        playSelectedButton.setOnClickListener(v -> playSelected());
        favouriteButton = UiKit.button(this, getString(R.string.iptv_add_favourite),
                UiKit.ButtonStyle.SECONDARY);
        favouriteButton.setOnClickListener(v -> toggleFavourite());
        actionBar.addView(playSelectedButton, UiKit.weighted(this));
        actionBar.addView(favouriteButton, UiKit.weighted(this));
        screen.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(screen);
        UiKit.applySystemBarInsets(screen);
        updateSourceFormVisibility();
        updateSelectionViews();
        sourceSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                if (!loadingForm && position >= 0 && position < sources.size()) {
                    populateForm(sources.get(position));
                }
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        categorySpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                if (!loadingCategories) {
                    loadSelectedCategory();
                }
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        loadSources();
    }

    private void loadSources() {
        status.setText(R.string.iptv_loading_sources);
        executor.execute(() -> {
            List<IptvSource> loaded = repository.load();
            List<IptvRepository.Favourite> loadedFavourites = repository.loadFavourites();
            handler.post(() -> {
                sources.clear();
                sources.addAll(loaded);
                favourites.clear();
                favourites.addAll(loadedFavourites);
                refreshSourceSpinner();
                sourceFormExpanded = loaded.isEmpty();
                updateSourceFormVisibility();
                status.setText(sources.isEmpty() ? R.string.iptv_no_sources : R.string.iptv_sources_ready);
            });
        });
    }

    private void refreshSourceSpinner() {
        List<String> labels = new ArrayList<>();
        for (IptvSource source : sources) {
            labels.add(source.name + " · " + source.type.name());
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        loadingForm = true;
        sourceSpinner.setAdapter(adapter);
        if (!sources.isEmpty()) {
            sourceSpinner.setSelection(0);
            populateForm(sources.get(0));
        } else {
            clearForm();
        }
        updateSourceFormVisibility();
        handler.post(() -> loadingForm = false);
    }

    private void populateForm(IptvSource source) {
        editingId = source.id;
        nameInput.setText(source.name);
        urlInput.setText(source.url);
        usernameInput.setText(source.username);
        passwordInput.setText(source.password);
        allowHttpInput.setChecked(source.allowHttp);
        typeSpinner.setSelection(source.type == IptvSource.Type.XTREAM ? 1 : 0);
        clearLibrary();
    }

    private void clearForm() {
        editingId = null;
        nameInput.setText("");
        urlInput.setText("");
        usernameInput.setText("");
        passwordInput.setText("");
        allowHttpInput.setChecked(false);
        typeSpinner.setSelection(0);
        sourceFormExpanded = true;
        updateSourceFormVisibility();
        clearLibrary();
    }

    private void updateSourceFormVisibility() {
        if (sourceForm == null || sourceToggle == null) {
            return;
        }
        sourceForm.setVisibility(sourceFormExpanded ? View.VISIBLE : View.GONE);
        sourceToggle.setText(sourceFormExpanded ? R.string.iptv_hide_source
                : R.string.iptv_edit_source);
    }

    private void saveSource() {
        String name = nameInput.getText().toString().trim();
        String url = urlInput.getText().toString().trim();
        String username = usernameInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        boolean allowHttp = allowHttpInput.isChecked();
        if (name.isEmpty() || url.isEmpty()) {
            status.setText(R.string.iptv_name_url_required);
            return;
        }
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
            if (!scheme.equals("https") && !scheme.equals("http")) {
                status.setText(R.string.iptv_invalid_url);
                return;
            }
            if (scheme.equals("http") && !allowHttp) {
                status.setText(R.string.iptv_http_required);
                return;
            }
        } catch (Exception e) {
            status.setText(R.string.iptv_invalid_url);
            return;
        }
        IptvSource.Type type = typeSpinner.getSelectedItemPosition() == 1
                ? IptvSource.Type.XTREAM : IptvSource.Type.M3U;
        if (type == IptvSource.Type.XTREAM && (username.isEmpty() || password.isEmpty())) {
            status.setText(R.string.iptv_credentials_required);
            return;
        }
        IptvSource source = editingId == null
                ? IptvSource.create(name, type, url, username, password, allowHttp)
                : new IptvSource(editingId, name, type, url, username, password, allowHttp);
        List<IptvSource> updated = new ArrayList<>(sources);
        boolean found = false;
        for (int i = 0; i < updated.size(); i++) {
            if (updated.get(i).id.equals(source.id)) {
                updated.set(i, source);
                found = true;
                break;
            }
        }
        if (!found) {
            updated.add(source);
        }
        status.setText(R.string.iptv_saving);
        IptvSource previous = null;
        for (IptvSource item : sources) {
            if (item.id.equals(source.id)) {
                previous = item;
                break;
            }
        }
        boolean connectionChanged = previous != null && (!previous.url.equals(source.url)
                || !previous.username.equals(source.username)
                || !previous.password.equals(source.password)
                || previous.type != source.type
                || previous.allowHttp != source.allowHttp);
        IptvSource oldSource = previous;
        executor.execute(() -> {
            try {
                repository.save(updated);
                List<IptvRepository.Favourite> updatedFavourites = repository.loadFavourites();
                if (connectionChanged) {
                    List<IptvRepository.Favourite> kept = new ArrayList<>();
                    for (IptvRepository.Favourite favourite : updatedFavourites) {
                        if (!favourite.sourceId.equals(oldSource.id)) {
                            kept.add(favourite);
                        }
                    }
                    updatedFavourites = kept;
                    repository.saveFavourites(updatedFavourites);
                }
                List<IptvRepository.Favourite> savedFavourites = updatedFavourites;
                handler.post(() -> {
                    sources.clear();
                    sources.addAll(updated);
                    favourites.clear();
                    favourites.addAll(savedFavourites);
                    refreshSourceSpinner();
                    int index = indexOfSource(source.id);
                    if (index >= 0) {
                        sourceSpinner.setSelection(index);
                        populateForm(source);
                    }
                    status.setText(R.string.iptv_source_saved);
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(R.string.iptv_save_failed));
            }
        });
    }

    private void deleteSelectedSource() {
        int index = sourceSpinner.getSelectedItemPosition();
        if (index < 0 || index >= sources.size()) {
            return;
        }
        IptvSource source = sources.get(index);
        new AlertDialog.Builder(this)
                .setTitle(R.string.iptv_delete_source)
                .setMessage(getString(R.string.iptv_delete_confirm, source.name))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    List<IptvSource> updated = new ArrayList<>(sources);
                    updated.remove(source);
                    executor.execute(() -> {
                        try {
                            repository.save(updated);
                            List<IptvRepository.Favourite> kept = new ArrayList<>();
                            for (IptvRepository.Favourite favourite : repository.loadFavourites()) {
                                if (!favourite.sourceId.equals(source.id)) {
                                    kept.add(favourite);
                                }
                            }
                            repository.saveFavourites(kept);
                            handler.post(() -> {
                                sources.clear();
                                sources.addAll(updated);
                                favourites.clear();
                                favourites.addAll(kept);
                                refreshSourceSpinner();
                                clearLibrary();
                                status.setText(R.string.iptv_source_deleted);
                            });
                        } catch (Exception e) {
                            handler.post(() -> status.setText(R.string.iptv_save_failed));
                        }
                    });
                })
                .show();
    }

    private void loadLive() {
        IptvSource source = selectedSource();
        if (source == null) {
            status.setText(R.string.iptv_no_sources);
            return;
        }
        mode = Mode.LIVE;
        backToSeriesButton.setVisibility(android.view.View.GONE);
        loadLibrary(source, "", true);
    }

    private void loadXtreamMode(Mode requested) {
        IptvSource source = selectedSource();
        if (source == null) {
            status.setText(R.string.iptv_no_sources);
            return;
        }
        if (source.type != IptvSource.Type.XTREAM) {
            status.setText(R.string.iptv_xtream_only);
            return;
        }
        mode = requested;
        backToSeriesButton.setVisibility(android.view.View.GONE);
        loadLibrary(source, "", true);
    }

    private void loadFavourites() {
        mode = Mode.FAVOURITES;
        int generation = ++libraryGeneration;
        backToSeriesButton.setVisibility(android.view.View.GONE);
        status.setText(R.string.iptv_loading_favourites);
        executor.execute(() -> {
            try {
                List<IptvRepository.Favourite> loaded = repository.loadFavourites();
                List<IptvParser.Channel> channels = new ArrayList<>();
                for (IptvRepository.Favourite favourite : loaded) {
                    channels.add(new IptvParser.Channel(favourite.mediaId, favourite.title,
                            favourite.sourceName + " · " + favourite.subtitle, "",
                            favourite.uri, ""));
                }
                handler.post(() -> {
                    if (generation != libraryGeneration || mode != Mode.FAVOURITES) {
                        return;
                    }
                    favourites.clear();
                    favourites.addAll(loaded);
                    showChannels(channels, R.string.iptv_favourites_loaded);
                    setCategories(new ArrayList<>(), R.string.iptv_all_favourites, false);
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(getString(R.string.iptv_load_failed,
                        safeError(e))));
            }
        });
    }

    private void loadDownloads() {
        mode = Mode.DOWNLOADS;
        int generation = ++libraryGeneration;
        backToSeriesButton.setVisibility(android.view.View.GONE);
        status.setText(R.string.iptv_loading_downloads);
        executor.execute(() -> {
            try {
                List<IptvRepository.DownloadItem> loaded = repository.loadDownloads();
                List<IptvParser.Channel> channels = new ArrayList<>();
                for (IptvRepository.DownloadItem download : loaded) {
                    OfflineDownloads.State state = OfflineDownloads.query(this, download);
                    String uri = state.status == OfflineDownloads.Status.COMPLETE
                            ? Uri.fromFile(new File(download.filePath)).toString() : "";
                    channels.add(new IptvParser.Channel(Long.toString(download.downloadId),
                            download.title, downloadStatusText(state), "", uri, ""));
                }
                handler.post(() -> {
                    if (generation != libraryGeneration || mode != Mode.DOWNLOADS) {
                        return;
                    }
                    downloads.clear();
                    downloads.addAll(loaded);
                    showChannels(channels, R.string.iptv_downloads_loaded);
                    setCategories(new ArrayList<>(), R.string.iptv_all_downloads, false);
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(getString(R.string.iptv_load_failed,
                        safeError(e))));
            }
        });
    }

    private void loadLibrary(IptvSource source, String categoryId, boolean includeCategories) {
        Mode requestedMode = mode;
        int generation = ++libraryGeneration;
        status.setText(loadingText(requestedMode));
        executor.execute(() -> {
            try {
                List<IptvParser.Category> loadedCategories = new ArrayList<>();
                List<IptvParser.Channel> channels = new ArrayList<>();
                if (source.type == IptvSource.Type.M3U) {
                    String content = new IptvNetwork().fetch(source.url, source);
                    channels.addAll(IptvParser.parseM3u(content, source.url, source.id,
                            source.allowHttp));
                    Set<String> groups = new LinkedHashSet<>();
                    for (IptvParser.Channel channel : channels) {
                        if (!channel.group.isEmpty()) {
                            groups.add(channel.group);
                        }
                    }
                    for (String group : groups) {
                        loadedCategories.add(new IptvParser.Category(group, group));
                    }
                } else if (requestedMode == Mode.LIVE) {
                    if (includeCategories) {
                        loadedCategories.addAll(new IptvNetwork().loadCategories(source));
                    }
                    channels.addAll(new IptvNetwork().loadChannels(source, categoryId));
                } else if (requestedMode == Mode.MOVIES) {
                    if (includeCategories) {
                        loadedCategories.addAll(new IptvNetwork().loadVodCategories(source));
                    }
                    for (IptvParser.Video video : new IptvNetwork().loadVod(source, categoryId)) {
                        channels.add(new IptvParser.Channel(video.id, video.name,
                                getString(R.string.iptv_movie), video.logo, video.uri,
                                video.categoryId));
                    }
                } else if (requestedMode == Mode.SERIES) {
                    if (includeCategories) {
                        loadedCategories.addAll(new IptvNetwork().loadSeriesCategories(source));
                    }
                    for (IptvParser.Series series : new IptvNetwork().loadSeries(source, categoryId)) {
                        channels.add(new IptvParser.Channel(series.providerId, series.name,
                                getString(R.string.iptv_series_label), series.logo, "",
                                series.categoryId));
                    }
                }
                handler.post(() -> {
                    if (generation != libraryGeneration || mode != requestedMode) {
                        return;
                    }
                    showChannels(channels, loadedText(requestedMode));
                    if (includeCategories) {
                        setCategories(loadedCategories, allText(requestedMode), true);
                        applyFilter();
                    }
                });
            } catch (Exception e) {
                handler.post(() -> {
                    if (generation == libraryGeneration) {
                        status.setText(getString(R.string.iptv_load_failed, safeError(e)));
                    }
                });
            }
        });
    }

    private void loadSelectedCategory() {
        int sourceIndex = sourceSpinner.getSelectedItemPosition();
        int categoryIndex = categorySpinner.getSelectedItemPosition();
        if (sourceIndex < 0 || sourceIndex >= sources.size()
                || categoryIndex < 0 || categoryIndex >= categories.size()) {
            return;
        }
        IptvSource source = sources.get(sourceIndex);
        String categoryId = categories.get(categoryIndex).id;
        if (source.type == IptvSource.Type.M3U) {
            applyFilter();
            return;
        }
        loadLibrary(source, categoryId, false);
    }

    private void loadEpisodes(IptvParser.Channel series) {
        IptvSource source = selectedSource();
        if (source == null) {
            status.setText(R.string.iptv_no_sources);
            return;
        }
        mode = Mode.EPISODES;
        int generation = ++libraryGeneration;
        backToSeriesButton.setVisibility(android.view.View.VISIBLE);
        status.setText(getString(R.string.iptv_loading_episodes, series.name));
        executor.execute(() -> {
            try {
                List<IptvParser.Episode> episodes = new IptvNetwork()
                        .loadEpisodes(source, series.id);
                List<IptvParser.Channel> channels = new ArrayList<>();
                for (IptvParser.Episode episode : episodes) {
                    String label = series.name + " · S" + episode.season
                            + " E" + episode.number + " · " + episode.title;
                    channels.add(new IptvParser.Channel(episode.id, label,
                            getString(R.string.iptv_episode), "", episode.uri, ""));
                }
                handler.post(() -> {
                    if (generation != libraryGeneration || mode != Mode.EPISODES) {
                        return;
                    }
                    showChannels(channels, R.string.iptv_episodes_loaded);
                    setCategories(new ArrayList<>(), R.string.iptv_all_episodes, false);
                });
            } catch (Exception e) {
                handler.post(() -> {
                    if (generation == libraryGeneration) {
                        status.setText(getString(R.string.iptv_load_failed, safeError(e)));
                    }
                });
            }
        });
    }

    private void showChannels(List<IptvParser.Channel> channels, int statusResource) {
        allChannels.clear();
        allChannels.addAll(channels);
        clearSelection();
        applyFilter();
        status.setText(getString(statusResource, channels.size()));
    }

    private void setCategories(List<IptvParser.Category> loaded, int allLabel, boolean enabled) {
        categories.clear();
        categories.add(new IptvParser.Category("", getString(allLabel)));
        categories.addAll(loaded);
        List<String> labels = new ArrayList<>();
        for (IptvParser.Category category : categories) {
            labels.add(category.name);
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        loadingCategories = true;
        categorySpinner.setAdapter(adapter);
        categorySpinner.setSelection(0);
        categorySpinner.setEnabled(enabled);
        handler.post(() -> loadingCategories = false);
    }

    private void applyFilter() {
        if (channelAdapter == null) {
            return;
        }
        String query = searchInput.getText().toString().trim().toLowerCase(Locale.US);
        int sourceIndex = sourceSpinner.getSelectedItemPosition();
        int categoryIndex = categorySpinner.getSelectedItemPosition();
        String group = categoryIndex >= 0 && categoryIndex < categories.size()
                ? categories.get(categoryIndex).id : "";
        IptvSource source = sourceIndex >= 0 && sourceIndex < sources.size()
                ? sources.get(sourceIndex) : null;
        visibleChannels.clear();
        for (IptvParser.Channel channel : allChannels) {
            if (!query.isEmpty() && !channel.name.toLowerCase(Locale.US).contains(query)) {
                continue;
            }
            if (source != null && source.type == IptvSource.Type.M3U
                    && !group.isEmpty() && !channel.group.equals(group)) {
                continue;
            }
            visibleChannels.add(channel);
        }
        channelAdapter.notifyDataSetChanged();
        clearSelection();
    }

    private void playSelected() {
        if (selectedChannel == null) {
            status.setText(R.string.iptv_select_item);
            return;
        }
        if (mode == Mode.SERIES && selectedChannel.uri.isEmpty()) {
            loadEpisodes(selectedChannel);
            return;
        }
        if (selectedChannel.uri.isEmpty()) {
            if (mode == Mode.DOWNLOADS && !selectedChannel.group.isEmpty()) {
                status.setText(selectedChannel.group);
            } else {
                status.setText(R.string.iptv_select_item);
            }
            return;
        }
        playChannel(selectedChannel);
    }

    private void playChannel(IptvParser.Channel channel) {
        if (!CarConnectionState.isConnected(this)) {
            status.setText(R.string.car_not_connected_message);
            Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
            return;
        }
        status.setText(getString(R.string.iptv_starting_channel, channel.name));
        client.connect(controller -> {
            if (!CarConnectionState.isConnected(IptvActivity.this)) {
                status.setText(R.string.car_not_connected_message);
                Toast.makeText(IptvActivity.this,
                        R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
                return;
            }
            CarSessionState.commandYouTube("if (window.player) player.pauseVideo();");
            CarSessionState.youtubeActive = false;
            CarSessionState.youtubeRequestGeneration++;
            DeckItem item = new DeckItem(channel.id, channel.name, channel.group,
                    channel.uri, DeckItem.Kind.IPTV);
            controller.setMediaItem(item.toMediaItem(), true);
            controller.prepare();
            controller.play();
            CarSessionState.showPlayer = true;
            CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
            Toast.makeText(this, R.string.iptv_channel_started, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void toggleFavourite() {
        if (selectedChannel == null) {
            status.setText(R.string.iptv_select_item);
            return;
        }
        if (mode == Mode.DOWNLOADS) {
            status.setText(R.string.iptv_download_not_favourite);
            return;
        }
        if (mode == Mode.FAVOURITES) {
            if (selectedFavourite == null) {
                selectedFavourite = findFavourite(selectedChannel);
            }
            if (selectedFavourite == null) {
                return;
            }
            IptvRepository.Favourite removing = selectedFavourite;
            List<IptvRepository.Favourite> updated = new ArrayList<>(favourites);
            updated.remove(removing);
            saveFavourites(updated, true);
            return;
        }
        IptvSource source = selectedSource();
        if (source == null) {
            status.setText(R.string.iptv_no_sources);
            return;
        }
        if (selectedChannel.uri.isEmpty()) {
            status.setText(R.string.iptv_series_not_favourite);
            return;
        }
        IptvRepository.Favourite favourite = new IptvRepository.Favourite(source.id,
                source.name, selectedChannel.id, selectedChannel.name, selectedChannel.group,
                selectedChannel.uri);
        List<IptvRepository.Favourite> updated = new ArrayList<>(favourites);
        boolean existing = false;
        for (IptvRepository.Favourite item : updated) {
            if (item.key().equals(favourite.key())) {
                updated.remove(item);
                existing = true;
                break;
            }
        }
        if (!existing) {
            updated.add(favourite);
        }
        saveFavourites(updated, existing);
    }

    private void downloadSelected() {
        if (selectedChannel == null) {
            status.setText(R.string.iptv_select_item);
            return;
        }
        IptvSource source = selectedSource();
        if (source == null) {
            status.setText(R.string.iptv_no_sources);
            return;
        }
        if (OfflineDownloads.extension(selectedChannel.uri) == null) {
            status.setText(R.string.iptv_download_not_supported);
            return;
        }
        for (IptvRepository.DownloadItem download : downloads) {
            if (download.sourceId.equals(source.id)
                    && download.mediaId.equals(selectedChannel.id)) {
                status.setText(R.string.iptv_download_already);
                return;
            }
        }
        IptvParser.Channel channel = selectedChannel;
        status.setText(R.string.iptv_starting_download);
        executor.execute(() -> {
            try {
                IptvRepository.DownloadItem created = OfflineDownloads.enqueue(
                        this, channel, source);
                List<IptvRepository.DownloadItem> updated = repository.loadDownloads();
                updated.add(created);
                repository.saveDownloads(updated);
                handler.post(() -> {
                    downloads.clear();
                    downloads.addAll(updated);
                    status.setText(R.string.iptv_download_started);
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(getString(R.string.iptv_download_failed,
                        safeError(e))));
            }
        });
    }

    private void deleteSelectedDownload() {
        if (selectedDownload == null) {
            status.setText(R.string.iptv_select_item);
            return;
        }
        IptvRepository.DownloadItem download = selectedDownload;
        new AlertDialog.Builder(this)
                .setTitle(R.string.iptv_delete_download)
                .setMessage(getString(R.string.iptv_delete_download_confirm, download.title))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> executor.execute(() -> {
                    OfflineDownloads.delete(this, download);
                    try {
                        List<IptvRepository.DownloadItem> updated = repository.loadDownloads();
                        List<IptvRepository.DownloadItem> kept = new ArrayList<>();
                        for (IptvRepository.DownloadItem item : updated) {
                            if (item.downloadId != download.downloadId) {
                                kept.add(item);
                            }
                        }
                        repository.saveDownloads(kept);
                        handler.post(() -> {
                            downloads.clear();
                            downloads.addAll(kept);
                            status.setText(R.string.iptv_download_deleted);
                            loadDownloads();
                        });
                    } catch (Exception e) {
                        handler.post(() -> status.setText(R.string.iptv_save_failed));
                    }
                }))
                .show();
    }

    private void saveFavourites(List<IptvRepository.Favourite> updated, boolean removed) {
        status.setText(R.string.iptv_saving);
        executor.execute(() -> {
            try {
                repository.saveFavourites(updated);
                handler.post(() -> {
                    favourites.clear();
                    favourites.addAll(updated);
                    selectedFavourite = null;
                    updateSelectionViews();
                    status.setText(removed ? R.string.iptv_favourite_removed
                            : R.string.iptv_favourite_added);
                    if (mode == Mode.FAVOURITES) {
                        loadFavourites();
                    }
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(R.string.iptv_save_failed));
            }
        });
    }

    private IptvRepository.Favourite findFavourite(IptvParser.Channel channel) {
        for (IptvRepository.Favourite favourite : favourites) {
            if (favourite.mediaId.equals(channel.id)
                    && favourite.title.equals(channel.name)
                    && favourite.uri.equals(channel.uri)) {
                return favourite;
            }
        }
        return null;
    }

    private IptvRepository.DownloadItem findDownload(IptvParser.Channel channel) {
        for (IptvRepository.DownloadItem download : downloads) {
            if (Long.toString(download.downloadId).equals(channel.id)) {
                return download;
            }
        }
        return null;
    }

    private String downloadStatusText(OfflineDownloads.State state) {
        switch (state.status) {
            case RUNNING:
                return getString(R.string.iptv_download_running);
            case PAUSED:
            case QUEUED:
                return getString(R.string.iptv_download_paused);
            case COMPLETE:
                return getString(R.string.iptv_download_complete);
            case MISSING:
                return getString(R.string.iptv_download_missing);
            case FAILED:
            default:
                return getString(R.string.iptv_download_failed_status);
        }
    }

    private void updateSelectionViews() {
        boolean downloadsMode = mode == Mode.DOWNLOADS;
        if (selectedChannel == null) {
            selectionStatus.setText("");
            favouriteButton.setText(R.string.iptv_add_favourite);
            favouriteButton.setVisibility(downloadsMode ? android.view.View.GONE
                    : android.view.View.VISIBLE);
            downloadSelectedButton.setVisibility(android.view.View.GONE);
            deleteDownloadButton.setVisibility(android.view.View.GONE);
            UiKit.setEnabled(playSelectedButton, false);
            UiKit.setEnabled(favouriteButton, false);
            return;
        }
        selectionStatus.setText(getString(R.string.iptv_selected, selectedChannel.name));
        UiKit.setEnabled(playSelectedButton, true);
        UiKit.setEnabled(favouriteButton, true);
        IptvSource source = selectedSource();
        boolean isFavourite = mode == Mode.FAVOURITES && selectedFavourite != null;
        if (mode != Mode.FAVOURITES && source != null) {
            String key = source.id + "|" + selectedChannel.id;
            for (IptvRepository.Favourite favourite : favourites) {
                if (favourite.key().equals(key)) {
                    isFavourite = true;
                    break;
                }
            }
        }
        favouriteButton.setText(isFavourite ? R.string.iptv_remove_favourite
                : R.string.iptv_add_favourite);
        favouriteButton.setVisibility(downloadsMode ? android.view.View.GONE
                : android.view.View.VISIBLE);
        boolean canDownload = !downloadsMode && mode != Mode.FAVOURITES
                && !selectedChannel.uri.isEmpty()
                && OfflineDownloads.extension(selectedChannel.uri) != null;
        downloadSelectedButton.setVisibility(canDownload ? android.view.View.VISIBLE
                : android.view.View.GONE);
        deleteDownloadButton.setVisibility(downloadsMode && selectedDownload != null
                ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    private void clearSelection() {
        selectedChannel = null;
        selectedFavourite = null;
        selectedDownload = null;
        int checked = channelList.getCheckedItemPosition();
        if (checked >= 0) {
            channelList.setItemChecked(checked, false);
        }
        updateSelectionViews();
    }

    private void clearLibrary() {
        libraryGeneration++;
        allChannels.clear();
        categories.clear();
        searchInput.setText("");
        categorySpinner.setAdapter(null);
        applyFilter();
        status.setText("");
    }

    private IptvSource selectedSource() {
        int index = sourceSpinner.getSelectedItemPosition();
        return index >= 0 && index < sources.size() ? sources.get(index) : null;
    }

    private int loadingText(Mode value) {
        switch (value) {
            case MOVIES:
                return R.string.iptv_loading_movies;
            case SERIES:
                return R.string.iptv_loading_series;
            default:
                return R.string.iptv_loading_live;
        }
    }

    private int loadedText(Mode value) {
        switch (value) {
            case MOVIES:
                return R.string.iptv_movies_loaded;
            case SERIES:
                return R.string.iptv_series_loaded;
            default:
                return R.string.iptv_channels_loaded;
        }
    }

    private int allText(Mode value) {
        switch (value) {
            case MOVIES:
                return R.string.iptv_all_movies;
            case SERIES:
                return R.string.iptv_all_series;
            default:
                return R.string.iptv_all_channels;
        }
    }

    private int indexOfSource(String id) {
        for (int i = 0; i < sources.size(); i++) {
            if (sources.get(i).id.equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private String safeError(Exception error) {
        String message = error.getMessage();
        return message == null ? error.getClass().getSimpleName() : message;
    }

    private TextView fieldLabel(String value) {
        TextView view = UiKit.section(this, value);
        view.setPadding(0, dp(12), 0, dp(6));
        return view;
    }

    private int dp(int value) {
        return UiKit.dp(this, value);
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        if (client != null) {
            client.release();
        }
        super.onDestroy();
    }
}
