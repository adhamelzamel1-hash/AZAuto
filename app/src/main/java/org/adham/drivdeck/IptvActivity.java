package org.adham.drivdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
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

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class IptvActivity extends LocaleActivity implements EpgSheet.Host {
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
    private final Map<String, long[]> downloadRateSamples = new HashMap<>();
    private volatile String downloadsSummary = "";
    private final Runnable filterTick = () -> applyFilter();
    private final Runnable downloadsTicker = new Runnable() {
        @Override
        public void run() {
            if (mode != Mode.DOWNLOADS) {
                return;
            }
            refreshDownloads();
        }
    };
    private final List<IptvSource> sources = new ArrayList<>();
    private final List<IptvParser.Channel> allChannels = new ArrayList<>();
    private final List<IptvParser.Channel> organizedChannels = new ArrayList<>();
    private final List<IptvParser.Channel> visibleChannels = new ArrayList<>();
    private final List<IptvParser.Category> categories = new ArrayList<>();
    private final List<IptvParser.Category> rawCategories = new ArrayList<>();
    private final List<IptvRepository.Favourite> favourites = new ArrayList<>();
    private final List<IptvRepository.DownloadItem> downloads = new ArrayList<>();
    private static final int[] REFRESH_HOURS = {0, 6, 12, 24, 48, 168};
    private static final String[] QUALITY_VALUES = {"default", "auto", "sd", "hd", "fhd", "uhd"};
    private static final int[] QUALITY_LABELS = {R.string.iptv_quality_default,
            R.string.iptv_quality_auto, R.string.iptv_quality_sd, R.string.iptv_quality_hd,
            R.string.iptv_quality_fhd, R.string.iptv_quality_uhd};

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
    private EditText importInput;
    private CheckBox allowHttpInput;
    private Spinner refreshSpinner;
    private CheckBox wifiOnlyInput;
    private CheckBox remindersInput;
    private LinearLayout sourceForm;
    private Button sourceToggle;
    private TextView status;
    private TextView providerStatus;
    private TextView accountInfoView;
    private TextView refreshInfoView;
    private TextView selectionStatus;
    private ListView channelList;
    /** The browse card and the page it lives on, so the list can be lifted to full height. */
    private LinearLayout browseCard;
    private ScrollView browseScroll;
    private LinearLayout expandedHost;
    private boolean listExpanded;
    /** Where the borrowed filter rows sat, so collapsing can put them back in order. */
    private int categorySlot;
    private int searchSlot;
    private int listSlot;
    private ArrayAdapter<IptvParser.Channel> channelAdapter;
    private Button playSelectedButton;
    private Button favouriteButton;
    private Button downloadSelectedButton;
    private Button deleteDownloadButton;
    private Button retryDownloadButton;
    private Button cancelDownloadButton;
    private Button downloadSettingsButton;
    private Button clearDownloadsButton;
    private LinearLayout downloadActionRow;
    private LinearLayout downloadManageRow;
    private Button backToSeriesButton;
    private String editingId;
    private boolean loadingForm;
    private boolean loadingCategories;
    private boolean sourceFormExpanded = true;
    private Mode mode = Mode.LIVE;
    private int libraryGeneration;
    private String loadedCategoryId;
    private Mode loadedCategoryMode;
    private String selectedCategoryId = "";
    private String allCategoryLabel = "";
    private ChannelOrganizer.Options organizeOptions = new ChannelOrganizer.Options();
    private boolean organizeExpanded = false;
    private boolean loadingOrganize;
    private LinearLayout organizePanel;
    private LinearLayout organizeChannelSection;
    private Button organizeToggle;
    private CheckBox groupDuplicatesInput;
    private Spinner preferredQualitySpinner;
    private CheckBox showHiddenInput;
    private CheckBox fallbackInput;
    private Button renameChannelButton;
    private Button hideChannelButton;
    private Button pinChannelButton;
    private Button channelQualityButton;
    private Button multiCategoryButton;
    private CheckBox multiSelectInput;
    private final Set<String> multiSelectedIds = new LinkedHashSet<>();
    private Button hideCategoryButton;
    private TextView organizeStatus;
    private LinearLayout favouriteGroupPanel;
    private Button favGroupNewButton;
    private Button favGroupRenameButton;
    private Button favGroupDeleteButton;
    private Button favGroupUpButton;
    private Button favGroupDownButton;
    private Button favGroupAddButton;
    private Button favGroupRemoveButton;
    private Button favGroupMoveButton;
    private IptvParser.Channel selectedChannel;
    private IptvRepository.Favourite selectedFavourite;
    private IptvRepository.DownloadItem selectedDownload;
    private Button guideButton;
    private Button epgSettingsButton;
    private TextView epgSelection;
    private int epgLookupGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repository = new IptvRepository(this);
        client = new PlaybackClient(this);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackground(UiKit.appBackground(this));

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
        browseScroll = scroll;

        content.addView(UiKit.header(this, getString(R.string.iptv_title)));
        TextView note = UiKit.muted(this, getString(R.string.iptv_note));
        note.setPadding(0, 0, 0, dp(14));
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

        LinearLayout connectionRow = UiKit.row(this);
        Button testConnectionButton = UiKit.button(this,
                getString(R.string.provider_test_connection), UiKit.ButtonStyle.SECONDARY);
        testConnectionButton.setOnClickListener(v -> testConnection());
        Button refreshNowButton = UiKit.button(this,
                getString(R.string.provider_refresh_now), UiKit.ButtonStyle.SECONDARY);
        refreshNowButton.setOnClickListener(v -> refreshSelectedSource());
        connectionRow.addView(testConnectionButton, UiKit.weighted(this));
        connectionRow.addView(refreshNowButton, UiKit.weighted(this));
        sourceCard.addView(connectionRow, UiKit.fullWidth(this));

        providerStatus = UiKit.text(this, "", 13, Theme.color(this, R.color.deck_accent), true);
        providerStatus.setPadding(0, dp(8), 0, 0);
        providerStatus.setVisibility(View.GONE);
        sourceCard.addView(providerStatus, UiKit.fullWidth(this));

        accountInfoView = UiKit.muted(this, "");
        accountInfoView.setPadding(0, dp(6), 0, 0);
        accountInfoView.setVisibility(View.GONE);
        sourceCard.addView(accountInfoView, UiKit.fullWidth(this));

        sourceForm = new LinearLayout(this);
        sourceForm.setOrientation(LinearLayout.VERTICAL);
        sourceCard.addView(sourceForm, UiKit.fullWidth(this));

        sourceForm.addView(fieldLabel(getString(R.string.provider_import_label)));
        importInput = UiKit.input(this, getString(R.string.provider_import_hint), false);
        importInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        sourceForm.addView(importInput, UiKit.fullWidth(this));
        LinearLayout importRow = UiKit.row(this);
        Button pasteButton = UiKit.button(this, getString(R.string.provider_paste),
                UiKit.ButtonStyle.SECONDARY);
        pasteButton.setOnClickListener(v -> pasteFromClipboard());
        Button importButton = UiKit.button(this, getString(R.string.provider_import),
                UiKit.ButtonStyle.SECONDARY);
        importButton.setOnClickListener(v -> importFromInput());
        importRow.addView(pasteButton, UiKit.weighted(this));
        importRow.addView(importButton, UiKit.weighted(this));
        LinearLayout.LayoutParams importParams = UiKit.fullWidth(this);
        importParams.topMargin = dp(8);
        sourceForm.addView(importRow, importParams);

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

        sourceForm.addView(fieldLabel(getString(R.string.provider_refresh_section)));
        refreshSpinner = UiKit.spinner(this);
        ArrayAdapter<String> refreshAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                getResources().getStringArray(R.array.provider_refresh_intervals));
        refreshAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        refreshSpinner.setAdapter(refreshAdapter);
        sourceForm.addView(refreshSpinner, UiKit.fullWidth(this, 48));
        wifiOnlyInput = UiKit.checkBox(this, getString(R.string.provider_wifi_only));
        sourceForm.addView(wifiOnlyInput, UiKit.fullWidth(this));
        remindersInput = UiKit.checkBox(this, getString(R.string.provider_reminders));
        sourceForm.addView(remindersInput, UiKit.fullWidth(this));
        refreshInfoView = UiKit.muted(this, "");
        refreshInfoView.setPadding(0, 0, 0, dp(8));
        refreshInfoView.setVisibility(View.GONE);
        sourceForm.addView(refreshInfoView, UiKit.fullWidth(this));

        Button save = UiKit.button(this, getString(R.string.iptv_save_source),
                UiKit.ButtonStyle.PRIMARY);
        save.setOnClickListener(v -> saveSource());
        sourceForm.addView(save, UiKit.fullWidth(this, 50));
        content.addView(sourceCard);

        LinearLayout libraryCard = UiKit.card(this);
        libraryCard.addView(UiKit.section(this, getString(R.string.iptv_library)));
        status = UiKit.text(this, "", 13, Theme.color(this, R.color.deck_accent), true);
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
        browseCard = browserCard;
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
                handler.removeCallbacks(filterTick);
                handler.postDelayed(filterTick, 180L);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        LinearLayout.LayoutParams searchParams = UiKit.fullWidth(this);
        searchParams.topMargin = dp(8);
        browserCard.addView(searchInput, searchParams);

        organizeToggle = UiKit.button(this, getString(R.string.iptv_organize_toggle),
                UiKit.ButtonStyle.GHOST);
        organizeToggle.setOnClickListener(v -> {
            organizeExpanded = !organizeExpanded;
            updateOrganizeVisibility();
        });
        LinearLayout.LayoutParams organizeToggleParams = UiKit.fullWidth(this, 44);
        organizeToggleParams.topMargin = dp(8);
        browserCard.addView(organizeToggle, organizeToggleParams);
        browserCard.addView(buildOrganizePanel(), UiKit.fullWidth(this));

        selectionStatus = UiKit.muted(this, "");
        selectionStatus.setPadding(0, dp(10), 0, dp(6));
        browserCard.addView(selectionStatus, UiKit.fullWidth(this));

        epgSelection = UiKit.text(this, "", 13, Theme.color(this, R.color.deck_accent), false);
        epgSelection.setPadding(0, 0, 0, dp(8));
        epgSelection.setVisibility(View.GONE);
        browserCard.addView(epgSelection, UiKit.fullWidth(this));

        LinearLayout epgRow = UiKit.row(this);
        guideButton = UiKit.button(this, getString(R.string.epg_title),
                UiKit.ButtonStyle.SECONDARY);
        guideButton.setOnClickListener(v -> showEpgGuide());
        epgSettingsButton = UiKit.button(this, getString(R.string.epg_settings),
                UiKit.ButtonStyle.SECONDARY);
        epgSettingsButton.setOnClickListener(v ->
                EpgSettings.show(this, selectedSource(), () -> updateEpgViews()));
        epgRow.addView(guideButton, UiKit.weighted(this));
        epgRow.addView(epgSettingsButton, UiKit.weighted(this));
        browserCard.addView(epgRow, UiKit.fullWidth(this));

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

        downloadActionRow = UiKit.row(this);
        retryDownloadButton = UiKit.button(this, getString(R.string.iptv_retry_download),
                UiKit.ButtonStyle.SECONDARY);
        retryDownloadButton.setOnClickListener(v -> retrySelectedDownload());
        cancelDownloadButton = UiKit.button(this, getString(R.string.iptv_cancel_download),
                UiKit.ButtonStyle.DANGER);
        cancelDownloadButton.setOnClickListener(v -> cancelSelectedDownload());
        downloadActionRow.addView(retryDownloadButton, UiKit.weighted(this));
        downloadActionRow.addView(cancelDownloadButton, UiKit.weighted(this));
        downloadActionRow.setVisibility(View.GONE);
        browserCard.addView(downloadActionRow, UiKit.fullWidth(this));

        downloadManageRow = UiKit.row(this);
        downloadSettingsButton = UiKit.button(this,
                getString(R.string.download_settings_title), UiKit.ButtonStyle.SECONDARY);
        downloadSettingsButton.setOnClickListener(v -> showDownloadSettings());
        clearDownloadsButton = UiKit.button(this, getString(R.string.iptv_clear_downloads),
                UiKit.ButtonStyle.SECONDARY);
        clearDownloadsButton.setOnClickListener(v -> confirmClearFinished());
        downloadManageRow.addView(downloadSettingsButton, UiKit.weighted(this));
        downloadManageRow.addView(clearDownloadsButton, UiKit.weighted(this));
        downloadManageRow.setVisibility(View.GONE);
        browserCard.addView(downloadManageRow, UiKit.fullWidth(this));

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
        channelList.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        channelList.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < visibleChannels.size()) {
                if (multiSelectActive()) {
                    IptvParser.Channel channel = visibleChannels.get(position);
                    // ListView toggles the check state itself in CHOICE_MODE_MULTIPLE.
                    boolean checked = channelList.isItemChecked(position);
                    if (checked) {
                        multiSelectedIds.add(channel.id);
                    } else {
                        multiSelectedIds.remove(channel.id);
                    }
                    updateSelectionViews();
                    return;
                }
                selectedChannel = visibleChannels.get(position);
                selectedFavourite = mode == Mode.FAVOURITES
                        ? findFavourite(selectedChannel) : null;
                selectedDownload = mode == Mode.DOWNLOADS
                        ? findDownload(selectedChannel) : null;
                updateSelectionViews();
            }
        });
        browserCard.addView(channelList, UiKit.fullWidth(this, 360));
        Button expandListButton = UiKit.button(this, getString(R.string.iptv_expand_list),
                UiKit.ButtonStyle.GHOST);
        expandListButton.setOnClickListener(v -> setListExpanded(true));
        LinearLayout.LayoutParams expandParams = UiKit.fullWidth(this, 44);
        expandParams.topMargin = dp(4);
        browserCard.addView(expandListButton, expandParams);
        content.addView(browserCard);
        screen.addView(buildExpandedHost(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        actionBar.setBackgroundColor(Theme.color(this, R.color.deck_surface));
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
                onCategorySelected(position);
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        loadSources();
        ProviderMaintenance.ensureScheduled(this);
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
            int active = indexOfSource(ProviderPrefs.getActiveSourceId(this));
            if (active < 0) {
                active = 0;
            }
            sourceSpinner.setSelection(active);
            populateForm(sources.get(active));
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
        JSONObject prefs = ProviderPrefs.getSource(this, source.id);
        int hours = prefs.optInt("refreshHours", 0);
        int selection = 0;
        for (int i = 0; i < REFRESH_HOURS.length; i++) {
            if (REFRESH_HOURS[i] == hours) {
                selection = i;
                break;
            }
        }
        refreshSpinner.setSelection(selection);
        wifiOnlyInput.setChecked(prefs.optBoolean("wifiOnly", false));
        remindersInput.setChecked(prefs.optBoolean("reminders", false));
        importInput.setText("");
        setProviderStatus("");
        long lastRefresh = prefs.optLong("lastRefreshAt", 0);
        if (lastRefresh > 0) {
            refreshInfoView.setText(getString(R.string.provider_last_refresh,
                    formatDate(lastRefresh, "yyyy-MM-dd HH:mm", null)));
            refreshInfoView.setVisibility(View.VISIBLE);
        } else {
            refreshInfoView.setText("");
            refreshInfoView.setVisibility(View.GONE);
        }
        showSavedAccountInfo(prefs);
        ProviderPrefs.setActiveSourceId(this, source.id);
        clearLibrary();
        loadOrganizeOptions(source.id);
    }

    private void clearForm() {
        editingId = null;
        nameInput.setText("");
        urlInput.setText("");
        usernameInput.setText("");
        passwordInput.setText("");
        allowHttpInput.setChecked(false);
        typeSpinner.setSelection(0);
        refreshSpinner.setSelection(0);
        wifiOnlyInput.setChecked(false);
        remindersInput.setChecked(false);
        importInput.setText("");
        refreshInfoView.setText("");
        refreshInfoView.setVisibility(View.GONE);
        setProviderStatus("");
        accountInfoView.setText("");
        accountInfoView.setVisibility(View.GONE);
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
        IptvSource.Type type = typeSpinner.getSelectedItemPosition() == 1
                ? IptvSource.Type.XTREAM : IptvSource.Type.M3U;
        IptvSource source = editingId == null
                ? IptvSource.create(name, type, url, username, password, allowHttp)
                : new IptvSource(editingId, name, type, url, username, password, allowHttp);
        int error = validateForm(source, true);
        if (error != 0) {
            status.setText(error);
            return;
        }
        IptvSource duplicate = findDuplicate(source);
        if (duplicate != null) {
            UiKit.dialog(this)
                    .setTitle(R.string.provider_duplicate_title)
                    .setMessage(getString(R.string.provider_duplicate_message, duplicate.name))
                    .setNegativeButton(android.R.string.cancel, (dialog, which) ->
                            setProviderStatus(getString(R.string.provider_duplicate_cancelled)))
                    .setPositiveButton(android.R.string.ok, (dialog, which) ->
                            commitSource(source))
                    .show();
            return;
        }
        commitSource(source);
    }

    private int validateForm(IptvSource source, boolean requireName) {
        if ((requireName && source.name.isEmpty()) || source.url.isEmpty()) {
            return R.string.iptv_name_url_required;
        }
        try {
            URI uri = URI.create(source.url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
            if (!scheme.equals("https") && !scheme.equals("http")) {
                return R.string.iptv_invalid_url;
            }
            if (scheme.equals("http") && !source.allowHttp) {
                return R.string.iptv_http_required;
            }
        } catch (Exception e) {
            return R.string.iptv_invalid_url;
        }
        if (source.type == IptvSource.Type.XTREAM
                && (source.username.isEmpty() || source.password.isEmpty())) {
            return R.string.iptv_credentials_required;
        }
        return 0;
    }

    private IptvSource findDuplicate(IptvSource candidate) {
        String url = normalizeUrl(candidate.url);
        for (IptvSource existing : sources) {
            if (existing.id.equals(candidate.id)) {
                continue;
            }
            if (existing.type == candidate.type
                    && normalizeUrl(existing.url).equals(url)
                    && existing.username.equals(candidate.username)
                    && existing.password.equals(candidate.password)) {
                return existing;
            }
        }
        return null;
    }

    private static String normalizeUrl(String url) {
        String value = url == null ? "" : url.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value.toLowerCase(Locale.US);
    }

    private void commitSource(IptvSource source) {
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
        final boolean resetConnectionData = connectionChanged;
        executor.execute(() -> {
            try {
                repository.save(updated);
                List<IptvRepository.Favourite> updatedFavourites = repository.loadFavourites();
                if (connectionChanged) {
                    List<IptvRepository.Favourite> kept = new ArrayList<>();
                    for (IptvRepository.Favourite favourite : updatedFavourites) {
                        if (!favourite.sourceId.equals(source.id)) {
                            kept.add(favourite);
                        }
                    }
                    updatedFavourites = kept;
                    repository.saveFavourites(updatedFavourites);
                }
                List<IptvRepository.Favourite> savedFavourites = updatedFavourites;
                handler.post(() -> {
                    if (resetConnectionData) {
                        clearProviderConnectionData(source.id);
                    }
                    saveProviderOptions(source.id);
                    ProviderPrefs.setActiveSourceId(this, source.id);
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
                    if (remindersInput.isChecked() && !notificationsEnabled()) {
                        setProviderStatus(getString(R.string.provider_reminders_off_note));
                    }
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(R.string.iptv_save_failed));
            }
        });
    }

    private void saveProviderOptions(String sourceId) {
        if (sourceId == null) {
            return;
        }
        int position = refreshSpinner.getSelectedItemPosition();
        int hours = position >= 0 && position < REFRESH_HOURS.length ? REFRESH_HOURS[position] : 0;
        JSONObject data = ProviderPrefs.getSource(this, sourceId);
        try {
            data.put("refreshHours", hours);
            data.put("wifiOnly", wifiOnlyInput.isChecked());
            data.put("reminders", remindersInput.isChecked());
        } catch (Exception ignored) {
        }
        ProviderPrefs.putSource(this, sourceId, data);
        ProviderMaintenance.ensureScheduled(this);
    }

    private void clearProviderConnectionData(String sourceId) {
        PlaylistCache.clear(this, sourceId);
        JSONObject data = ProviderPrefs.getSource(this, sourceId);
        for (String key : new String[]{"status", "expiry", "maxConnections", "activeConnections",
                "formats", "timezone", "lastConnectedAt", "lastRefreshAt", "reminderKey"}) {
            data.remove(key);
        }
        ProviderPrefs.putSource(this, sourceId, data);
    }

    private void deleteSelectedSource() {
        int index = sourceSpinner.getSelectedItemPosition();
        if (index < 0 || index >= sources.size()) {
            return;
        }
        IptvSource source = sources.get(index);
        UiKit.dialog(this)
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
                                ProviderPrefs.removeSource(this, source.id);
                                PlaylistCache.clear(this, source.id);
                                ProviderMaintenance.ensureScheduled(this);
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
        loadLibrary(source, source.type == IptvSource.Type.XTREAM
                ? savedCategoryId(source, Mode.LIVE) : "", true);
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
        loadLibrary(source, savedCategoryId(source, requested), true);
    }

    private void loadFavourites() {
        mode = Mode.FAVOURITES;
        int generation = ++libraryGeneration;
        backToSeriesButton.setVisibility(android.view.View.GONE);
        status.setText(R.string.iptv_loading_favourites);
        executor.execute(() -> {
            try {
                List<IptvRepository.Favourite> loaded = repository.loadFavourites();
                List<FavouriteGroups.Group> groups = LibraryPrefs.loadFavouriteGroups(this);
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
                    setCategories(favouriteGroupCategories(groups), R.string.iptv_all_favourites,
                            !groups.isEmpty());
                    applyFilter();
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(getString(R.string.iptv_load_failed,
                        friendlyError(e.getMessage(), e))));
            }
        });
    }

    private void loadDownloads() {
        mode = Mode.DOWNLOADS;
        int generation = ++libraryGeneration;
        backToSeriesButton.setVisibility(android.view.View.GONE);
        status.setText(R.string.iptv_loading_downloads);
        handler.removeCallbacks(downloadsTicker);
        executor.execute(() -> {
            try {
                downloadRateSamples.clear();
                List<IptvRepository.DownloadItem> loaded = DownloadQueue.pump(this);
                List<IptvParser.Channel> channels = buildDownloadChannels(loaded);
                handler.post(() -> {
                    if (generation != libraryGeneration || mode != Mode.DOWNLOADS) {
                        return;
                    }
                    downloads.clear();
                    downloads.addAll(loaded);
                    showChannels(channels, R.string.iptv_downloads_loaded);
                    status.setText(downloadsSummary.isEmpty()
                            ? getString(R.string.iptv_downloads_loaded, loaded.size())
                            : downloadsSummary);
                    setCategories(new ArrayList<>(), R.string.iptv_all_downloads, false);
                    scheduleDownloadsTick(generation);
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(getString(R.string.iptv_load_failed,
                        friendlyError(e.getMessage(), e))));
            }
        });
    }

    private void scheduleDownloadsTick(int generation) {
        handler.removeCallbacks(downloadsTicker);
        handler.postDelayed(() -> {
            if (generation == libraryGeneration && mode == Mode.DOWNLOADS) {
                refreshDownloads();
            }
        }, 1000L);
    }

    private void refreshDownloads() {
        if (mode != Mode.DOWNLOADS) {
            return;
        }
        int generation = libraryGeneration;
        executor.execute(() -> {
            if (generation != libraryGeneration || mode != Mode.DOWNLOADS) {
                return;
            }
            try {
                List<IptvRepository.DownloadItem> loaded = DownloadQueue.pump(this);
                List<IptvParser.Channel> channels = buildDownloadChannels(loaded);
                handler.post(() -> {
                    if (generation != libraryGeneration || mode != Mode.DOWNLOADS) {
                        return;
                    }
                    applyDownloadsUpdate(loaded, channels);
                    scheduleDownloadsTick(generation);
                });
            } catch (Exception e) {
                handler.post(() -> {
                    if (generation == libraryGeneration && mode == Mode.DOWNLOADS) {
                        scheduleDownloadsTick(generation);
                    }
                });
            }
        });
    }

    private List<IptvParser.Channel> buildDownloadChannels(
            List<IptvRepository.DownloadItem> loaded) {
        boolean wifiOnly = DownloadQueue.wifiOnly(this);
        long used = DownloadQueue.usedMediaBytes(this);
        int limitMb = DownloadQueue.storageLimitMb(this);
        String hold = DownloadQueue.holdReason(wifiOnly, DownloadQueue.isUnmetered(this), used,
                limitMb);
        long now = System.currentTimeMillis();
        int active = 0;
        int waiting = 0;
        int failed = 0;
        long offlineBytes = 0L;
        List<IptvParser.Channel> channels = new ArrayList<>();
        Set<String> liveKeys = new HashSet<>();
        for (IptvRepository.DownloadItem download : loaded) {
            String key = OfflineDownloads.taskKey(download);
            liveKeys.add(key);
            OfflineDownloads.State state = OfflineDownloads.query(this, download);
            switch (state.status) {
                case RUNNING:
                case PAUSED:
                    active++;
                    break;
                case QUEUED:
                    waiting++;
                    break;
                case FAILED:
                    failed++;
                    break;
                case COMPLETE:
                    offlineBytes += new File(download.filePath).length();
                    break;
                default:
                    break;
            }
            String detail = downloadStatusText(download, state, hold, now, key);
            String uri = state.status == OfflineDownloads.Status.COMPLETE
                    ? Uri.fromFile(new File(download.filePath)).toString() : "";
            channels.add(new IptvParser.Channel(OfflineDownloads.channelId(download),
                    download.title, detail, "", uri, ""));
        }
        downloadRateSamples.keySet().retainAll(liveKeys);
        List<String> parts = new ArrayList<>();
        if (active > 0) {
            parts.add(getString(R.string.download_summary_active, active));
        }
        if (waiting > 0) {
            parts.add(getString(R.string.download_summary_queued, waiting));
        }
        if (offlineBytes > 0L) {
            parts.add(getString(R.string.download_summary_offline,
                    DownloadPolicy.formatBytes(offlineBytes)));
        }
        if (waiting > 0 && DownloadQueue.HOLD_WIFI.equals(hold)) {
            parts.add(getString(R.string.download_summary_waiting_wifi));
        }
        if (waiting > 0 && DownloadQueue.HOLD_STORAGE_LIMIT.equals(hold)) {
            parts.add(getString(R.string.download_summary_waiting_storage));
        }
        long free = DownloadQueue.freeBytes(this);
        if (free > 0L && DownloadPolicy.lowStorage(free)) {
            parts.add(getString(R.string.download_low_storage_now,
                    DownloadPolicy.formatBytes(free)));
        }
        StringBuilder summary = new StringBuilder();
        for (String part : parts) {
            if (summary.length() > 0) {
                summary.append(" · ");
            }
            summary.append(part);
        }
        downloadsSummary = summary.toString();
        return channels;
    }

    private String downloadStatusText(IptvRepository.DownloadItem item,
                                      OfflineDownloads.State state, String hold, long now,
                                      String key) {
        switch (state.status) {
            case QUEUED:
                if (DownloadQueue.HOLD_WIFI.equals(hold)) {
                    return getString(R.string.download_waiting_wifi);
                }
                if (DownloadQueue.HOLD_STORAGE_LIMIT.equals(hold)) {
                    return getString(R.string.download_waiting_storage_limit);
                }
                return getString(R.string.download_queued);
            case RUNNING: {
                long speed = sampleSpeed(key, state.downloadedBytes, now);
                String progress = state.totalBytes > 0L
                        ? getString(R.string.download_progress,
                                DownloadPolicy.progressPercent(state.downloadedBytes,
                                        state.totalBytes),
                                DownloadPolicy.formatBytes(state.downloadedBytes),
                                DownloadPolicy.formatBytes(state.totalBytes))
                        : getString(R.string.download_progress_unknown,
                                DownloadPolicy.formatBytes(state.downloadedBytes));
                String text = getString(R.string.iptv_download_running) + " · " + progress;
                if (speed > 0L) {
                    text += " · " + DownloadPolicy.formatSpeed(speed);
                    long eta = DownloadPolicy.etaSeconds(state.totalBytes,
                            state.downloadedBytes, speed);
                    if (eta >= 0L) {
                        text += " · " + getString(R.string.download_eta,
                                DownloadPolicy.formatEta(eta));
                    }
                }
                return text;
            }
            case PAUSED: {
                downloadRateSamples.remove(key);
                String text = getString(R.string.iptv_download_paused);
                if (state.totalBytes > 0L && state.downloadedBytes > 0L) {
                    text += " · " + DownloadPolicy.progressPercent(state.downloadedBytes,
                            state.totalBytes) + "%";
                }
                return text;
            }
            case COMPLETE: {
                downloadRateSamples.remove(key);
                long size = new File(item.filePath).length();
                return size > 0L
                        ? getString(R.string.iptv_download_complete) + " · "
                                + DownloadPolicy.formatBytes(size)
                        : getString(R.string.iptv_download_complete);
            }
            case MISSING:
                downloadRateSamples.remove(key);
                return getString(R.string.iptv_download_missing);
            case FAILED:
            default:
                downloadRateSamples.remove(key);
                return getString(R.string.iptv_download_failed_status);
        }
    }

    private long sampleSpeed(String key, long downloaded, long now) {
        long[] previous = downloadRateSamples.get(key);
        downloadRateSamples.put(key, new long[]{downloaded, now});
        if (previous == null) {
            return 0L;
        }
        return DownloadPolicy.speedBytesPerSecond(downloaded, previous[0], now - previous[1]);
    }

    private void applyDownloadsUpdate(List<IptvRepository.DownloadItem> loaded,
                                      List<IptvParser.Channel> channels) {
        String previousId = selectedChannel != null ? selectedChannel.id : null;
        int previousTop = channelList.getFirstVisiblePosition();
        downloads.clear();
        downloads.addAll(loaded);
        allChannels.clear();
        allChannels.addAll(channels);
        rebuildOrganizedChannels();
        applyFilter();
        if (previousId != null) {
            for (int i = 0; i < visibleChannels.size(); i++) {
                IptvParser.Channel channel = visibleChannels.get(i);
                if (channel.id.equals(previousId)) {
                    selectedChannel = channel;
                    selectedDownload = findDownload(channel);
                    channelList.setItemChecked(i, true);
                    break;
                }
            }
        }
        channelList.setSelectionFromTop(previousTop, 0);
        status.setText(downloadsSummary.isEmpty()
                ? getString(R.string.iptv_downloads_loaded, loaded.size())
                : downloadsSummary);
        updateSelectionViews();
    }

    private void loadLibrary(IptvSource source, String categoryId, boolean includeCategories) {
        Mode requestedMode = mode;
        int generation = ++libraryGeneration;
        loadedCategoryId = categoryId;
        loadedCategoryMode = requestedMode;
        status.setText(loadingText(requestedMode));
        executor.execute(() -> {
            try {
                List<IptvParser.Category> loadedCategories = new ArrayList<>();
                List<IptvParser.Channel> channels = new ArrayList<>();
                if (source.type == IptvSource.Type.M3U) {
                    String content;
                    try {
                        content = new IptvNetwork(this).fetch(source.url, source);
                        if (!content.toUpperCase(Locale.US).contains("#EXTM3U")) {
                            throw new IOException(getString(R.string.provider_err_playlist));
                        }
                        PlaylistCache.write(this, source.id, content);
                    } catch (Exception fetchError) {
                        String cached = PlaylistCache.read(this, source.id);
                        if (cached == null) {
                            throw fetchError;
                        }
                        content = cached;
                    }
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
                        loadedCategories.addAll(new IptvNetwork(this).loadCategories(source));
                    }
                    channels.addAll(new IptvNetwork(this).loadChannels(source, categoryId));
                } else if (requestedMode == Mode.MOVIES) {
                    if (includeCategories) {
                        loadedCategories.addAll(new IptvNetwork(this).loadVodCategories(source));
                    }
                    for (IptvParser.Video video : new IptvNetwork(this).loadVod(source, categoryId)) {
                        channels.add(new IptvParser.Channel(video.id, video.name,
                                getString(R.string.iptv_movie), video.logo, video.uri,
                                video.categoryId));
                    }
                } else if (requestedMode == Mode.SERIES) {
                    if (includeCategories) {
                        loadedCategories.addAll(new IptvNetwork(this).loadSeriesCategories(source));
                    }
                    for (IptvParser.Series series : new IptvNetwork(this).loadSeries(source, categoryId)) {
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
                        String preselect = source.type == IptvSource.Type.XTREAM
                                ? categoryId : savedCategoryId(source, requestedMode);
                        setCategories(loadedCategories, allText(requestedMode), true, preselect);
                        applyFilter();
                    }
                });
            } catch (Exception e) {
                handler.post(() -> {
                    if (generation == libraryGeneration) {
                        status.setText(getString(R.string.iptv_load_failed,
                                friendlyError(e.getMessage(), e)));
                        loadedCategoryId = null;
                    }
                });
            }
        });
    }

    private void onCategorySelected(int position) {
        if (loadingCategories || position < 0 || position >= categories.size()) {
            return;
        }
        String categoryId = categories.get(position).id;
        selectedCategoryId = categoryId;
        if (mode == Mode.FAVOURITES) {
            applyFilter();
            return;
        }
        IptvSource source = selectedSource();
        if (source == null) {
            return;
        }
        if (source.type == IptvSource.Type.M3U) {
            saveLastCategory(source, mode, categoryId);
            applyFilter();
            return;
        }
        if (mode != Mode.LIVE && mode != Mode.MOVIES && mode != Mode.SERIES) {
            return;
        }
        if (loadedCategoryId != null && loadedCategoryId.equals(categoryId)
                && loadedCategoryMode == mode) {
            saveLastCategory(source, mode, categoryId);
            return;
        }
        saveLastCategory(source, mode, categoryId);
        loadLibrary(source, categoryId, false);
    }

    private static String lastCategoryKey(Mode value) {
        switch (value) {
            case MOVIES:
                return "lastCategory_movies";
            case SERIES:
                return "lastCategory_series";
            default:
                return "lastCategory_live";
        }
    }

    private String savedCategoryId(IptvSource source, Mode forMode) {
        if (source == null) {
            return "";
        }
        return ProviderPrefs.getSource(this, source.id).optString(lastCategoryKey(forMode), "");
    }

    private void saveLastCategory(IptvSource source, Mode forMode, String categoryId) {
        if (source == null || forMode == null) {
            return;
        }
        if (forMode != Mode.LIVE && forMode != Mode.MOVIES && forMode != Mode.SERIES) {
            return;
        }
        ProviderPrefs.putValue(this, source.id, lastCategoryKey(forMode),
                categoryId == null ? "" : categoryId);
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
                List<IptvParser.Episode> episodes = new IptvNetwork(this)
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
                        status.setText(getString(R.string.iptv_load_failed,
                                friendlyError(e.getMessage(), e)));
                    }
                });
            }
        });
    }

    private void showChannels(List<IptvParser.Channel> channels, int statusResource) {
        allChannels.clear();
        allChannels.addAll(channels);
        rebuildOrganizedChannels();
        clearSelection();
        applyFilter();
        updateOrganizeVisibility();
        status.setText(getString(statusResource, channels.size()));
    }

    private void setCategories(List<IptvParser.Category> loaded, int allLabel, boolean enabled) {
        setCategories(loaded, allLabel, enabled, null);
    }

    private void setCategories(List<IptvParser.Category> loaded, int allLabel, boolean enabled,
                               String preselectId) {
        rawCategories.clear();
        rawCategories.addAll(loaded);
        allCategoryLabel = getString(allLabel);
        rebuildCategories(preselectId, enabled);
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
        java.util.Collection<String> favouriteGroupKeys = null;
        if (mode == Mode.FAVOURITES && group.startsWith(FavouriteGroups.PREFIX)) {
            favouriteGroupKeys = LibraryPrefs.favouriteGroupKeys(this,
                    group.substring(FavouriteGroups.PREFIX.length()));
            if (favouriteGroupKeys.isEmpty()) {
                favouriteGroupKeys = null;
                visibleChannels.clear();
                channelAdapter.notifyDataSetChanged();
                clearSelection();
                return;
            }
        }
        visibleChannels.clear();
        for (IptvParser.Channel channel : organizedChannels) {
            if (!query.isEmpty() && !channel.name.toLowerCase(Locale.US).contains(query)) {
                continue;
            }
            if (favouriteGroupKeys != null) {
                IptvRepository.Favourite favourite = findFavourite(channel);
                if (favourite == null || !favouriteGroupKeys.contains(favourite.key())) {
                    continue;
                }
            }
            if (mode != Mode.FAVOURITES && source != null
                    && source.type == IptvSource.Type.M3U
                    && !group.isEmpty() && !channel.group.equals(group)) {
                continue;
            }
            visibleChannels.add(channel);
        }
        if (multiSelectActive()) {
            multiSelectedIds.clear();
            channelList.clearChoices();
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
        if (mode == Mode.LIVE || mode == Mode.MOVIES || mode == Mode.SERIES
                || mode == Mode.EPISODES) {
            IptvSource current = selectedSource();
            if (current != null) {
                ProviderPrefs.putValue(this, current.id, "lastChannel", channel.id);
            }
        }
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
                    channel.uri, DeckItem.Kind.IPTV,
                    new ArrayList<>(channel.alternates));
            controller.setMediaItem(item.toMediaItem(), true);
            controller.prepare();
            controller.play();
            CarSessionState.showPlayer = true;
            CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
            Toast.makeText(this, R.string.iptv_channel_started, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    /** Opens the programme guide for the selected live channel. */
    private void showEpgGuide() {
        IptvSource source = selectedSource();
        if (source == null) {
            status.setText(R.string.epg_select_source);
            return;
        }
        if (mode != Mode.LIVE || selectedChannel == null) {
            status.setText(R.string.epg_select_channel);
            return;
        }
        EpgSheet.show(this, source, selectedChannel, this);
    }

    @Override
    public List<IptvParser.Channel> liveChannels() {
        return new ArrayList<>(allChannels);
    }

    @Override
    public void epgChanged() {
        updateEpgViews();
    }

    @Override
    public void playCatchup(IptvSource from, IptvParser.Channel channel, EpgProgramme programme) {
        String url;
        try {
            url = EpgCatchup.url(from, channel, programme, System.currentTimeMillis(),
                    EpgManager.offsetMillis(this, from.id),
                    EpgManager.providerZone(this, from.id));
        } catch (Exception error) {
            status.setText(getString(R.string.epg_catchup_failed, ErrorText.of(error)));
            return;
        }
        if (url == null || url.isEmpty()) {
            status.setText(R.string.epg_catchup_unavailable);
            return;
        }
        status.setText(getString(R.string.epg_catchup_starting, programme.title));
        playChannel(new IptvParser.Channel(channel.id, channel.name, channel.group, channel.logo,
                url, channel.categoryId, new ArrayList<String>(), channel.epgId,
                channel.streamId, 0, "", ""));
    }

    /** Compact now/next line for the selected channel; lookups stay off the main thread. */
    private void updateEpgViews() {
        if (guideButton == null) {
            return;
        }
        IptvSource source = selectedSource();
        boolean guideable = mode == Mode.LIVE && selectedChannel != null && source != null;
        UiKit.setEnabled(guideButton, guideable);
        UiKit.setEnabled(epgSettingsButton, source != null);
        final int generation = ++epgLookupGeneration;
        if (!guideable) {
            epgSelection.setText("");
            epgSelection.setVisibility(View.GONE);
            return;
        }
        final IptvParser.Channel channel = selectedChannel;
        final String sourceId = source.id;
        executor.execute(() -> {
            EpgCache.Data data = EpgManager.cached(this, sourceId);
            String key = EpgMatcher.resolveEpgId(channel, data,
                    LibraryPrefs.loadEpgMappings(this, sourceId));
            List<EpgProgramme> programmes = key.isEmpty() ? new ArrayList<EpgProgramme>()
                    : data.programmesFor(key);
            final String line = EpgManager.compactLine(this, programmes,
                    System.currentTimeMillis(), EpgManager.offsetMillis(this, sourceId));
            handler.post(() -> {
                if (generation != epgLookupGeneration || selectedChannel != channel) {
                    return;
                }
                epgSelection.setText(line);
                epgSelection.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
            });
        });
    }

    private void setProviderStatus(CharSequence text) {
        if (providerStatus == null) {
            return;
        }
        providerStatus.setText(text == null ? "" : text);
        providerStatus.setVisibility(text == null || text.length() == 0
                ? View.GONE : View.VISIBLE);
    }

    private boolean notificationsEnabled() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        return manager != null && manager.areNotificationsEnabled();
    }

    private void pasteFromClipboard() {
        try {
            ClipboardManager manager = getSystemService(ClipboardManager.class);
            ClipData clip = manager == null ? null : manager.getPrimaryClip();
            CharSequence text = clip != null && clip.getItemCount() > 0
                    ? clip.getItemAt(0).coerceToText(this) : null;
            if (text == null || text.toString().trim().isEmpty()) {
                setProviderStatus(getString(R.string.provider_import_empty));
                return;
            }
            importInput.setText(text.toString().trim());
        } catch (Exception e) {
            setProviderStatus(getString(R.string.provider_import_empty));
        }
    }

    private void importFromInput() {
        String raw = importInput.getText().toString().trim();
        if (raw.isEmpty()) {
            setProviderStatus(getString(R.string.provider_import_empty));
            return;
        }
        ProviderUrlParser.Result result = ProviderUrlParser.parse(raw);
        if (!result.recognized()) {
            setProviderStatus(getString(R.string.provider_import_unrecognized));
            return;
        }
        if (nameInput.getText().toString().trim().isEmpty() && !result.host.isEmpty()) {
            nameInput.setText(result.host);
        }
        typeSpinner.setSelection(result.sourceType() == IptvSource.Type.XTREAM ? 1 : 0);
        urlInput.setText(result.url);
        if (result.kind == ProviderUrlParser.Kind.XTREAM && result.hasCredentials()) {
            usernameInput.setText(result.username);
            passwordInput.setText(result.password);
        }
        if (result.url.toLowerCase(Locale.US).startsWith("http://")) {
            allowHttpInput.setChecked(true);
        }
        importInput.setText("");
        sourceFormExpanded = true;
        updateSourceFormVisibility();
        String shown = ProviderUrlParser.safeDisplay(result.url);
        if (shown.isEmpty()) {
            shown = result.host;
        }
        setProviderStatus(getString(R.string.provider_import_done, shown));
    }

    private void testConnection() {
        String url = urlInput.getText().toString().trim();
        String username = usernameInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        IptvSource.Type type = typeSpinner.getSelectedItemPosition() == 1
                ? IptvSource.Type.XTREAM : IptvSource.Type.M3U;
        String id = editingId == null ? "test" : editingId;
        IptvSource source = new IptvSource(id, nameInput.getText().toString().trim(), type, url,
                username, password, allowHttpInput.isChecked());
        int error = validateForm(source, false);
        if (error != 0) {
            setProviderStatus(getString(error));
            return;
        }
        setProviderStatus(getString(R.string.provider_testing));
        executor.execute(() -> {
            try {
                if (source.type == IptvSource.Type.M3U) {
                    String content = new IptvNetwork(this).fetch(source.url, source);
                    if (!content.toUpperCase(Locale.US).contains("#EXTM3U")) {
                        throw new IOException(getString(R.string.provider_err_playlist));
                    }
                    int count = 0;
                    for (String line : content.split("\n")) {
                        if (line.trim().startsWith("#EXTINF:")) {
                            count++;
                        }
                    }
                    String message = getString(R.string.provider_test_ok_playlist, count);
                    handler.post(() -> setProviderStatus(message));
                    return;
                }
                String body = new IptvNetwork(this).fetchAccount(source);
                XtreamAccount account = XtreamAccount.parse(body);
                if (!account.parsed) {
                    String message = getString(R.string.provider_test_failed,
                            getString(R.string.provider_err_response));
                    handler.post(() -> setProviderStatus(message));
                    return;
                }
                handler.post(() -> {
                    if (account.authorized) {
                        setProviderStatus(account.status.isEmpty()
                                ? getString(R.string.provider_test_ok)
                                : getString(R.string.provider_test_ok_xtream, account.status));
                        showAccountInfo(account);
                        if (savedMatches(source)) {
                            ProviderMaintenance.saveAccount(this, source.id, account);
                        }
                    } else {
                        String detail = account.status.isEmpty()
                                ? getString(R.string.provider_err_response) : account.status;
                        setProviderStatus(getString(R.string.provider_test_unauthorized, detail));
                    }
                });
            } catch (Exception e) {
                String message = getString(R.string.provider_test_failed,
                        friendlyError(e.getMessage(), e));
                handler.post(() -> setProviderStatus(message));
            }
        });
    }

    private boolean savedMatches(IptvSource candidate) {
        int index = indexOfSource(candidate.id);
        if (index < 0) {
            return false;
        }
        IptvSource saved = sources.get(index);
        return saved.type == candidate.type && saved.url.equals(candidate.url)
                && saved.username.equals(candidate.username)
                && saved.password.equals(candidate.password)
                && saved.allowHttp == candidate.allowHttp;
    }

    private void refreshSelectedSource() {
        int index = sourceSpinner.getSelectedItemPosition();
        if (index < 0 || index >= sources.size()) {
            setProviderStatus(getString(R.string.iptv_no_sources));
            return;
        }
        IptvSource source = sources.get(index);
        setProviderStatus(getString(R.string.provider_refreshing));
        executor.execute(() -> {
            ProviderMaintenance.RefreshResult result =
                    ProviderMaintenance.refreshNow(getApplicationContext(), source);
            handler.post(() -> {
                if (result.success) {
                    setProviderStatus(getString(source.type == IptvSource.Type.M3U
                            ? R.string.provider_refresh_done
                            : R.string.provider_refresh_done_xtream));
                    if (source.id.equals(editingId)) {
                        refreshInfoView.setText(getString(R.string.provider_last_refresh,
                                formatDate(System.currentTimeMillis(), "yyyy-MM-dd HH:mm", null)));
                        refreshInfoView.setVisibility(View.VISIBLE);
                        showSavedAccountInfo(ProviderPrefs.getSource(this, source.id));
                    }
                } else {
                    setProviderStatus(getString(R.string.provider_refresh_failed,
                            friendlyError(result.error, null)));
                }
            });
        });
    }

    private String friendlyError(String message, Exception error) {
        if (error instanceof UnknownHostException) {
            return getString(R.string.provider_err_host);
        }
        if (error instanceof SocketTimeoutException) {
            return getString(R.string.provider_err_timeout);
        }
        if (error instanceof ConnectException) {
            return getString(R.string.provider_err_refused);
        }
        String raw = message == null ? "" : message;
        if (raw.startsWith("Unable to resolve host")) {
            return getString(R.string.provider_err_host);
        }
        if (raw.contains("timed out")) {
            return getString(R.string.provider_err_timeout);
        }
        if (raw.contains("Connection refused")) {
            return getString(R.string.provider_err_refused);
        }
        if (raw.equals("Invalid playlist")) {
            return getString(R.string.provider_err_playlist);
        }
        if (raw.equals("Unexpected server response")) {
            return getString(R.string.provider_err_response);
        }
        if (raw.isEmpty()) {
            return error == null ? getString(R.string.provider_err_response)
                    : error.getClass().getSimpleName();
        }
        return ErrorText.sanitize(raw);
    }

    private void showAccountInfo(XtreamAccount account) {
        long lastConnected = account.authorized ? System.currentTimeMillis() : 0;
        String info = formatAccountInfo(account.status, account.expiryMillis,
                account.maxConnections, account.activeConnections,
                android.text.TextUtils.join(", ", account.formats), account.timezone,
                lastConnected);
        accountInfoView.setText(info);
        accountInfoView.setVisibility(info.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showSavedAccountInfo(JSONObject prefs) {
        if (prefs == null) {
            accountInfoView.setText("");
            accountInfoView.setVisibility(View.GONE);
            return;
        }
        String info = formatAccountInfo(prefs.optString("status", ""),
                prefs.optLong("expiry", 0), prefs.optInt("maxConnections", -1),
                prefs.optInt("activeConnections", -1), prefs.optString("formats", ""),
                prefs.optString("timezone", ""), prefs.optLong("lastConnectedAt", 0));
        accountInfoView.setText(info);
        accountInfoView.setVisibility(info.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private String formatAccountInfo(String statusValue, long expiryMillis, int maxConnections,
                                     int activeConnections, String formatsValue,
                                     String timezoneValue, long lastConnectedAt) {
        List<String> lines = new ArrayList<>();
        if (statusValue != null && !statusValue.isEmpty()) {
            lines.add(getString(R.string.provider_info_status, statusValue));
        }
        if (expiryMillis > 0) {
            String date = formatDate(expiryMillis, "yyyy-MM-dd", TimeZone.getTimeZone("UTC"));
            long diff = expiryMillis - System.currentTimeMillis();
            int days = diff <= 0 ? 0 : (int) ((diff + 86_400_000L - 1) / 86_400_000L);
            String relative = days <= 0 ? getString(R.string.provider_info_expired)
                    : getString(R.string.provider_info_days_left, days);
            lines.add(getString(R.string.provider_info_expiry_with_days, date, relative));
        }
        if (maxConnections >= 0) {
            lines.add(getString(R.string.provider_info_connections,
                    Math.max(activeConnections, 0), maxConnections));
        }
        if (formatsValue != null && !formatsValue.isEmpty()) {
            lines.add(getString(R.string.provider_info_formats, formatsValue));
        }
        if (timezoneValue != null && !timezoneValue.isEmpty()) {
            lines.add(getString(R.string.provider_info_timezone, timezoneValue));
        }
        if (lastConnectedAt > 0) {
            lines.add(getString(R.string.provider_info_last_connected,
                    formatDate(lastConnectedAt, "yyyy-MM-dd HH:mm", null)));
        }
        return android.text.TextUtils.join("\n", lines);
    }

    private String formatDate(long millis, String pattern, TimeZone zone) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
        if (zone != null) {
            format.setTimeZone(zone);
        }
        return format.format(new Date(millis));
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
            LibraryPrefs.saveFavouriteGroups(this, FavouriteGroups.removeKeyEverywhere(
                    LibraryPrefs.loadFavouriteGroups(this), removing.key()));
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
                List<IptvRepository.DownloadItem> updated = DownloadQueue.add(
                        this, channel, source);
                handler.post(() -> {
                    downloads.clear();
                    downloads.addAll(updated);
                    status.setText(R.string.iptv_download_started);
                    updateSelectionViews();
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(getString(R.string.iptv_download_failed,
                        friendlyError(e.getMessage(), e))));
            }
        });
    }

    private void deleteSelectedDownload() {
        if (selectedDownload == null) {
            status.setText(R.string.iptv_select_item);
            return;
        }
        IptvRepository.DownloadItem download = selectedDownload;
        UiKit.dialog(this)
                .setTitle(R.string.iptv_delete_download)
                .setMessage(getString(R.string.iptv_delete_download_confirm, download.title))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> executor.execute(() -> {
                    try {
                        List<IptvRepository.DownloadItem> updated = repository.loadDownloads();
                        List<IptvRepository.DownloadItem> kept = new ArrayList<>();
                        for (IptvRepository.DownloadItem item : updated) {
                            if (OfflineDownloads.sameTask(item, download)) {
                                OfflineDownloads.delete(this, item);
                            } else {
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
            if (OfflineDownloads.channelId(download).equals(channel.id)) {
                return download;
            }
        }
        return null;
    }

    private void retrySelectedDownload() {
        if (selectedDownload == null) {
            status.setText(R.string.iptv_select_item);
            return;
        }
        IptvRepository.DownloadItem download = selectedDownload;
        if (OfflineDownloads.extension(download.url) == null) {
            status.setText(R.string.download_retry_unavailable);
            return;
        }
        executor.execute(() -> {
            try {
                downloadRateSamples.remove(OfflineDownloads.taskKey(download));
                List<IptvRepository.DownloadItem> updated = DownloadQueue.retry(this, download);
                List<IptvParser.Channel> channels = buildDownloadChannels(updated);
                handler.post(() -> {
                    if (mode != Mode.DOWNLOADS) {
                        return;
                    }
                    applyDownloadsUpdate(updated, channels);
                    status.setText(R.string.iptv_download_started);
                });
            } catch (Exception e) {
                handler.post(() -> status.setText(getString(R.string.iptv_download_failed,
                        friendlyError(e.getMessage(), e))));
            }
        });
    }

    private void cancelSelectedDownload() {
        if (selectedDownload == null) {
            status.setText(R.string.iptv_select_item);
            return;
        }
        IptvRepository.DownloadItem download = selectedDownload;
        UiKit.dialog(this)
                .setTitle(R.string.iptv_cancel_download)
                .setMessage(getString(R.string.iptv_cancel_download_confirm, download.title))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> executor.execute(() -> {
                    try {
                        downloadRateSamples.remove(OfflineDownloads.taskKey(download));
                        List<IptvRepository.DownloadItem> updated = DownloadQueue.cancel(
                                this, download);
                        List<IptvParser.Channel> channels = buildDownloadChannels(updated);
                        handler.post(() -> {
                            if (mode != Mode.DOWNLOADS) {
                                return;
                            }
                            applyDownloadsUpdate(updated, channels);
                            status.setText(R.string.download_cancelled);
                        });
                    } catch (Exception e) {
                        handler.post(() -> status.setText(R.string.iptv_save_failed));
                    }
                }))
                .show();
    }

    private void confirmClearFinished() {
        UiKit.dialog(this)
                .setTitle(R.string.download_clear_title)
                .setMessage(R.string.download_clear_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> executor.execute(() -> {
                    try {
                        List<IptvRepository.DownloadItem> kept = DownloadQueue.clearFinished(this);
                        List<IptvParser.Channel> channels = buildDownloadChannels(kept);
                        handler.post(() -> {
                            if (mode != Mode.DOWNLOADS) {
                                return;
                            }
                            applyDownloadsUpdate(kept, channels);
                            status.setText(R.string.download_cleared);
                        });
                    } catch (Exception e) {
                        handler.post(() -> status.setText(R.string.iptv_save_failed));
                    }
                }))
                .show();
    }

    private void showDownloadSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        TextView concurrentLabel = UiKit.muted(this,
                getString(R.string.download_settings_concurrent_label));
        box.addView(concurrentLabel, UiKit.fullWidth(this));
        EditText concurrentInput = UiKit.input(this,
                getString(R.string.download_settings_concurrent_hint), false);
        concurrentInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        concurrentInput.setText(Integer.toString(DownloadQueue.maxConcurrent(this)));
        box.addView(concurrentInput, UiKit.fullWidth(this));

        CheckBox wifiOnly = UiKit.checkBox(this, getString(R.string.download_settings_wifi));
        wifiOnly.setChecked(DownloadQueue.wifiOnly(this));
        box.addView(wifiOnly, UiKit.fullWidth(this));

        TextView limitLabel = UiKit.muted(this,
                getString(R.string.download_settings_limit_label));
        limitLabel.setPadding(0, dp(8), 0, dp(4));
        box.addView(limitLabel, UiKit.fullWidth(this));
        EditText limitInput = UiKit.input(this,
                getString(R.string.download_settings_limit_hint), false);
        limitInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        limitInput.setText(Integer.toString(DownloadQueue.storageLimitMb(this)));
        box.addView(limitInput, UiKit.fullWidth(this));

        CheckBox notifyInput = UiKit.checkBox(this,
                getString(R.string.download_settings_notifications));
        notifyInput.setChecked(DownloadQueue.notifications(this));
        box.addView(notifyInput, UiKit.fullWidth(this));

        long used = DownloadQueue.usedMediaBytes(this);
        long free = DownloadQueue.freeBytes(this);
        StringBuilder noteText = new StringBuilder(getString(R.string.download_settings_note,
                DownloadPolicy.formatBytes(used), DownloadPolicy.formatBytes(free)));
        int limitMb = DownloadQueue.storageLimitMb(this);
        if (limitMb > 0) {
            noteText.append("\n").append(getString(R.string.download_settings_limit_now,
                    DownloadPolicy.formatBytes(DownloadPolicy.limitBytes(limitMb))));
        }
        if (free > 0L && DownloadPolicy.lowStorage(free)) {
            noteText.append("\n").append(getString(R.string.download_low_storage_now,
                    DownloadPolicy.formatBytes(free)));
        }
        TextView note = UiKit.muted(this, noteText.toString());
        note.setPadding(0, dp(8), 0, 0);
        box.addView(note, UiKit.fullWidth(this));

        UiKit.dialog(this)
                .setTitle(R.string.download_settings_title)
                .setView(box)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    int concurrent = parseInputInt(concurrentInput.getText().toString(),
                            DownloadPolicy.DEFAULT_CONCURRENT);
                    int limit = Math.max(0, parseInputInt(limitInput.getText().toString(), 0));
                    DownloadQueue.setMaxConcurrent(this, concurrent);
                    DownloadQueue.setWifiOnly(this, wifiOnly.isChecked());
                    DownloadQueue.setStorageLimitMb(this, limit);
                    DownloadQueue.setNotifications(this, notifyInput.isChecked());
                    status.setText(R.string.download_settings_saved);
                    loadDownloads();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static int parseInputInt(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private void updateSelectionViews() {
        boolean downloadsMode = mode == Mode.DOWNLOADS;
        if (multiSelectActive()) {
            int count = multiSelectedIds.size();
            selectionStatus.setText(count == 0 ? getString(R.string.iptv_org_multi_hint)
                    : getString(R.string.iptv_org_selected_count, count));
            UiKit.setEnabled(playSelectedButton, false);
            UiKit.setEnabled(favouriteButton, false);
            downloadSelectedButton.setVisibility(android.view.View.GONE);
            deleteDownloadButton.setVisibility(android.view.View.GONE);
            downloadActionRow.setVisibility(android.view.View.GONE);
            downloadManageRow.setVisibility(android.view.View.GONE);
            updateOrganizeButtons();
            updateEpgViews();
            return;
        }
        if (selectedChannel == null) {
            selectionStatus.setText("");
            favouriteButton.setText(R.string.iptv_add_favourite);
            favouriteButton.setVisibility(downloadsMode ? android.view.View.GONE
                    : android.view.View.VISIBLE);
            downloadSelectedButton.setVisibility(android.view.View.GONE);
            deleteDownloadButton.setVisibility(android.view.View.GONE);
            downloadActionRow.setVisibility(android.view.View.GONE);
            updateDownloadManageRow(downloadsMode);
            UiKit.setEnabled(playSelectedButton, false);
            UiKit.setEnabled(favouriteButton, false);
            updateOrganizeButtons();
            updateEpgViews();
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
        boolean retryVisible = false;
        boolean cancelVisible = false;
        if (downloadsMode && selectedDownload != null) {
            OfflineDownloads.State selectedState = OfflineDownloads.query(this, selectedDownload);
            retryVisible = selectedState.status == OfflineDownloads.Status.FAILED
                    || selectedState.status == OfflineDownloads.Status.MISSING;
            cancelVisible = selectedState.status == OfflineDownloads.Status.QUEUED
                    || selectedState.status == OfflineDownloads.Status.RUNNING
                    || selectedState.status == OfflineDownloads.Status.PAUSED;
            if (retryVisible && OfflineDownloads.extension(selectedDownload.url) == null) {
                retryVisible = false;
            }
        }
        retryDownloadButton.setVisibility(retryVisible ? android.view.View.VISIBLE
                : android.view.View.GONE);
        cancelDownloadButton.setVisibility(cancelVisible ? android.view.View.VISIBLE
                : android.view.View.GONE);
        downloadActionRow.setVisibility(retryVisible || cancelVisible
                ? android.view.View.VISIBLE : android.view.View.GONE);
        updateDownloadManageRow(downloadsMode);
        updateOrganizeButtons();
        updateEpgViews();
    }

    private void updateDownloadManageRow(boolean downloadsMode) {
        if (downloadManageRow == null) {
            return;
        }
        downloadManageRow.setVisibility(downloadsMode ? android.view.View.VISIBLE
                : android.view.View.GONE);
        boolean hasFinished = false;
        if (downloadsMode) {
            for (IptvRepository.DownloadItem item : downloads) {
                OfflineDownloads.State state = OfflineDownloads.query(this, item);
                if (state.status == OfflineDownloads.Status.COMPLETE
                        || state.status == OfflineDownloads.Status.MISSING
                        || state.status == OfflineDownloads.Status.FAILED) {
                    hasFinished = true;
                    break;
                }
            }
        }
        clearDownloadsButton.setVisibility(downloadsMode && hasFinished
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
        organizedChannels.clear();
        rawCategories.clear();
        selectedCategoryId = "";
        allCategoryLabel = "";
        categories.clear();
        organizeOptions = new ChannelOrganizer.Options();
        if (multiSelectActive()) {
            loadingOrganize = true;
            multiSelectInput.setChecked(false);
            loadingOrganize = false;
            applyMultiSelectMode(false);
        }
        syncOrganizeUi();
        searchInput.setText("");
        categorySpinner.setAdapter(null);
        applyFilter();
        status.setText("");
    }

    private View buildOrganizePanel() {
        organizePanel = new LinearLayout(this);
        organizePanel.setOrientation(LinearLayout.VERTICAL);
        organizePanel.setPadding(0, dp(4), 0, dp(4));
        organizeChannelSection = new LinearLayout(this);
        organizeChannelSection.setOrientation(LinearLayout.VERTICAL);

        TextView hint = UiKit.muted(this, getString(R.string.iptv_organize_hint));
        hint.setPadding(0, 0, 0, dp(6));
        organizeChannelSection.addView(hint, UiKit.fullWidth(this));

        groupDuplicatesInput = UiKit.checkBox(this,
                getString(R.string.iptv_org_group_duplicates));
        groupDuplicatesInput.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loadingOrganize) {
                return;
            }
            IptvSource source = selectedSource();
            if (source == null) {
                return;
            }
            LibraryPrefs.setGroupDuplicates(this, source.id, isChecked);
            loadOrganizeOptions(source.id);
            applyFilter();
        });
        organizeChannelSection.addView(groupDuplicatesInput, UiKit.fullWidth(this));
        TextView groupHint = UiKit.muted(this,
                getString(R.string.iptv_org_group_duplicates_hint));
        groupHint.setPadding(0, 0, 0, dp(6));
        organizeChannelSection.addView(groupHint, UiKit.fullWidth(this));

        TextView qualityLabel = UiKit.muted(this, getString(R.string.iptv_org_preferred_quality));
        qualityLabel.setPadding(0, dp(4), 0, dp(4));
        organizeChannelSection.addView(qualityLabel, UiKit.fullWidth(this));
        preferredQualitySpinner = UiKit.spinner(this);
        List<String> qualityLabels = new ArrayList<>();
        for (int label : QUALITY_LABELS) {
            qualityLabels.add(getString(label));
        }
        ArrayAdapter<String> qualityAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, qualityLabels);
        qualityAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        preferredQualitySpinner.setAdapter(qualityAdapter);
        preferredQualitySpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               View view, int position, long id) {
                        if (loadingOrganize || position < 0
                                || position >= QUALITY_VALUES.length) {
                            return;
                        }
                        IptvSource source = selectedSource();
                        if (source == null) {
                            return;
                        }
                        LibraryPrefs.setPreferredQuality(IptvActivity.this, source.id,
                                QUALITY_VALUES[position]);
                        loadOrganizeOptions(source.id);
                        applyFilter();
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                });
        organizeChannelSection.addView(preferredQualitySpinner, UiKit.fullWidth(this, 48));

        showHiddenInput = UiKit.checkBox(this, getString(R.string.iptv_org_show_hidden));
        showHiddenInput.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loadingOrganize) {
                return;
            }
            organizeOptions.showHidden = isChecked;
            rebuildOrganizedChannels();
            rebuildCategories(selectedCategoryId, categorySpinner.isEnabled());
            applyFilter();
            updateOrganizeButtons();
        });
        organizeChannelSection.addView(showHiddenInput, UiKit.fullWidth(this));

        fallbackInput = UiKit.checkBox(this, getString(R.string.iptv_org_fallback));
        fallbackInput.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loadingOrganize) {
                return;
            }
            LibraryPrefs.setFallbackEnabled(this, isChecked);
        });
        organizeChannelSection.addView(fallbackInput, UiKit.fullWidth(this));
        TextView fallbackHint = UiKit.muted(this, getString(R.string.iptv_org_fallback_hint));
        fallbackHint.setPadding(0, 0, 0, dp(6));
        organizeChannelSection.addView(fallbackHint, UiKit.fullWidth(this));

        organizePanel.addView(organizeChannelSection, UiKit.fullWidth(this));
        favouriteGroupPanel = new LinearLayout(this);
        favouriteGroupPanel.setOrientation(LinearLayout.VERTICAL);
        favouriteGroupPanel.setPadding(0, dp(6), 0, dp(2));
        TextView favGroupHint = UiKit.muted(this, getString(R.string.iptv_fav_group_hint));
        favGroupHint.setPadding(0, 0, 0, dp(6));
        favouriteGroupPanel.addView(favGroupHint, UiKit.fullWidth(this));

        favGroupNewButton = UiKit.button(this, getString(R.string.iptv_fav_group_new),
                UiKit.ButtonStyle.SECONDARY);
        favGroupNewButton.setOnClickListener(v -> promptNewFavouriteGroup());
        favGroupRenameButton = UiKit.button(this, getString(R.string.iptv_fav_group_rename),
                UiKit.ButtonStyle.SECONDARY);
        favGroupRenameButton.setOnClickListener(v -> promptRenameFavouriteGroup());
        favGroupDeleteButton = UiKit.button(this, getString(R.string.iptv_fav_group_delete),
                UiKit.ButtonStyle.DANGER);
        favGroupDeleteButton.setOnClickListener(v -> confirmDeleteFavouriteGroup());
        LinearLayout favGroupRow1 = new LinearLayout(this);
        favGroupRow1.setOrientation(LinearLayout.HORIZONTAL);
        favGroupRow1.addView(favGroupNewButton, UiKit.weighted(this));
        favGroupRow1.addView(favGroupRenameButton, UiKit.weighted(this));
        favGroupRow1.addView(favGroupDeleteButton, UiKit.weighted(this));
        favouriteGroupPanel.addView(favGroupRow1, UiKit.fullWidth(this));

        favGroupUpButton = UiKit.button(this, getString(R.string.iptv_fav_group_up),
                UiKit.ButtonStyle.SECONDARY);
        favGroupUpButton.setOnClickListener(v -> moveFavouriteGroup(-1));
        favGroupDownButton = UiKit.button(this, getString(R.string.iptv_fav_group_down),
                UiKit.ButtonStyle.SECONDARY);
        favGroupDownButton.setOnClickListener(v -> moveFavouriteGroup(1));
        LinearLayout favGroupRow2 = new LinearLayout(this);
        favGroupRow2.setOrientation(LinearLayout.HORIZONTAL);
        favGroupRow2.addView(favGroupUpButton, UiKit.weighted(this));
        favGroupRow2.addView(favGroupDownButton, UiKit.weighted(this));
        favouriteGroupPanel.addView(favGroupRow2, UiKit.fullWidth(this));

        favGroupAddButton = UiKit.button(this, getString(R.string.iptv_fav_group_add),
                UiKit.ButtonStyle.SECONDARY);
        favGroupAddButton.setOnClickListener(v -> promptAddSelectedToGroup());
        favGroupRemoveButton = UiKit.button(this, getString(R.string.iptv_fav_group_remove),
                UiKit.ButtonStyle.SECONDARY);
        favGroupRemoveButton.setOnClickListener(v -> removeSelectedFromFavouriteGroup());
        favGroupMoveButton = UiKit.button(this, getString(R.string.iptv_fav_group_move),
                UiKit.ButtonStyle.SECONDARY);
        favGroupMoveButton.setOnClickListener(v -> promptMoveSelectedToGroup());
        LinearLayout favGroupRow3 = new LinearLayout(this);
        favGroupRow3.setOrientation(LinearLayout.HORIZONTAL);
        favGroupRow3.addView(favGroupAddButton, UiKit.weighted(this));
        favGroupRow3.addView(favGroupRemoveButton, UiKit.weighted(this));
        favGroupRow3.addView(favGroupMoveButton, UiKit.weighted(this));
        favouriteGroupPanel.addView(favGroupRow3, UiKit.fullWidth(this));
        favouriteGroupPanel.setVisibility(View.GONE);
        organizePanel.addView(favouriteGroupPanel, UiKit.fullWidth(this));

        multiSelectInput = UiKit.checkBox(this, getString(R.string.iptv_org_multi_select));
        multiSelectInput.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loadingOrganize) {
                return;
            }
            applyMultiSelectMode(isChecked);
            clearSelection();
        });
        organizeChannelSection.addView(multiSelectInput, UiKit.fullWidth(this));
        TextView multiHint = UiKit.muted(this, getString(R.string.iptv_org_multi_hint));
        multiHint.setPadding(0, 0, 0, dp(6));
        organizeChannelSection.addView(multiHint, UiKit.fullWidth(this));

        LinearLayout channelRow = new LinearLayout(this);
        channelRow.setOrientation(LinearLayout.HORIZONTAL);
        renameChannelButton = UiKit.button(this,
                getString(R.string.iptv_org_rename_channel), UiKit.ButtonStyle.SECONDARY);
        renameChannelButton.setOnClickListener(v -> renameSelectedChannel());
        hideChannelButton = UiKit.button(this, getString(R.string.iptv_org_hide_channel),
                UiKit.ButtonStyle.SECONDARY);
        hideChannelButton.setOnClickListener(v -> toggleSelectedChannelHidden());
        pinChannelButton = UiKit.button(this, getString(R.string.iptv_org_pin_channel),
                UiKit.ButtonStyle.SECONDARY);
        pinChannelButton.setOnClickListener(v -> toggleSelectedChannelPinned());
        channelRow.addView(renameChannelButton, UiKit.weighted(this));
        channelRow.addView(hideChannelButton, UiKit.weighted(this));
        channelRow.addView(pinChannelButton, UiKit.weighted(this));
        organizeChannelSection.addView(channelRow, UiKit.fullWidth(this));

        channelQualityButton = UiKit.button(this,
                getString(R.string.iptv_org_channel_quality), UiKit.ButtonStyle.SECONDARY);
        channelQualityButton.setOnClickListener(v -> promptChannelQuality());
        multiCategoryButton = UiKit.button(this, getString(R.string.iptv_org_category_multi),
                UiKit.ButtonStyle.SECONDARY);
        multiCategoryButton.setOnClickListener(v -> promptCategoryMultiSelect());
        LinearLayout qualityRow = new LinearLayout(this);
        qualityRow.setOrientation(LinearLayout.HORIZONTAL);
        qualityRow.addView(channelQualityButton, UiKit.weighted(this));
        qualityRow.addView(multiCategoryButton, UiKit.weighted(this));
        organizeChannelSection.addView(qualityRow, UiKit.fullWidth(this));

        LinearLayout categoryRow = new LinearLayout(this);
        categoryRow.setOrientation(LinearLayout.HORIZONTAL);
        Button renameCategoryButton = UiKit.button(this,
                getString(R.string.iptv_org_rename_category), UiKit.ButtonStyle.SECONDARY);
        renameCategoryButton.setOnClickListener(v -> renameSelectedCategory());
        hideCategoryButton = UiKit.button(this, getString(R.string.iptv_org_hide_category),
                UiKit.ButtonStyle.SECONDARY);
        hideCategoryButton.setOnClickListener(v -> toggleSelectedCategoryHidden());
        categoryRow.addView(renameCategoryButton, UiKit.weighted(this));
        categoryRow.addView(hideCategoryButton, UiKit.weighted(this));
        organizeChannelSection.addView(categoryRow, UiKit.fullWidth(this));

        Button resetButton = UiKit.button(this, getString(R.string.iptv_org_reset),
                UiKit.ButtonStyle.DANGER);
        resetButton.setOnClickListener(v -> confirmResetOrganize());
        organizeChannelSection.addView(resetButton, UiKit.fullWidth(this, 46));

        organizeStatus = UiKit.muted(this, "");
        organizeStatus.setPadding(0, dp(4), 0, 0);
        organizePanel.addView(organizeStatus, UiKit.fullWidth(this));
        organizePanel.setVisibility(View.GONE);
        return organizePanel;
    }

    /**
     * The full-height host the channel list is lifted into. It is built once and left empty: the
     * list itself moves in and out, so a category too long for the card can be read a page at a
     * time without the card changing for anybody who never asks.
     */
    private LinearLayout buildExpandedHost() {
        LinearLayout host = new LinearLayout(this);
        host.setOrientation(LinearLayout.VERTICAL);
        host.setPadding(dp(16), dp(10), dp(16), dp(8));
        host.setVisibility(View.GONE);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.addView(UiKit.section(this, getString(R.string.iptv_browse)), UiKit.weighted(this));
        Button collapse = UiKit.button(this, getString(R.string.iptv_collapse_list),
                UiKit.ButtonStyle.GHOST);
        collapse.setOnClickListener(v -> setListExpanded(false));
        bar.addView(collapse, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        host.addView(bar, UiKit.fullWidth(this));
        expandedHost = host;
        return host;
    }

    /**
     * Moves the channel list, and the two rows that filter it, between their usual place in the
     * browse card and the whole page. They are borrowed rather than copied: a second search box
     * would quietly disagree with the first about what is being filtered, and the card puts them
     * back at the rows they came from.
     */
    private void setListExpanded(boolean expanded) {
        if (channelList == null || expanded == listExpanded) {
            return;
        }
        listExpanded = expanded;
        if (expanded) {
            categorySlot = browseCard.indexOfChild(categorySpinner);
            searchSlot = browseCard.indexOfChild(searchInput);
            listSlot = browseCard.indexOfChild(channelList);
            browseCard.removeView(categorySpinner);
            browseCard.removeView(searchInput);
            browseCard.removeView(channelList);
            browseScroll.setVisibility(View.GONE);
            expandedHost.addView(categorySpinner, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            expandedHost.addView(searchInput, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            expandedHost.addView(channelList, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            expandedHost.setVisibility(View.VISIBLE);
            return;
        }
        expandedHost.setVisibility(View.GONE);
        expandedHost.removeView(channelList);
        expandedHost.removeView(searchInput);
        expandedHost.removeView(categorySpinner);
        browseCard.addView(categorySpinner, keptSlot(categorySlot), UiKit.fullWidth(this, 48));
        LinearLayout.LayoutParams filter = UiKit.fullWidth(this);
        filter.topMargin = dp(8);
        browseCard.addView(searchInput, keptSlot(searchSlot), filter);
        browseCard.addView(channelList, keptSlot(listSlot), UiKit.fullWidth(this, 360));
        browseScroll.setVisibility(View.VISIBLE);
    }

    /** A row the card no longer has still gets put back somewhere it can be seen. */
    private int keptSlot(int slot) {
        int last = Math.max(0, browseCard.getChildCount());
        return slot < 0 ? last : Math.min(slot, last);
    }

    private void updateOrganizeVisibility() {
        if (organizePanel == null || organizeToggle == null) {
            return;
        }
        organizePanel.setVisibility(organizeExpanded ? View.VISIBLE : View.GONE);
        if (organizeChannelSection != null) {
            organizeChannelSection.setVisibility(
                    mode == Mode.FAVOURITES ? View.GONE : View.VISIBLE);
        }
        if (favouriteGroupPanel != null) {
            favouriteGroupPanel.setVisibility(mode == Mode.FAVOURITES ? View.VISIBLE : View.GONE);
        }
        organizeToggle.setText(organizeExpanded ? R.string.iptv_organize_hide
                : R.string.iptv_organize_toggle);
    }

    private void organizeMessage(int res) {
        if (organizeStatus != null) {
            organizeStatus.setText(res);
        }
    }

    private void loadOrganizeOptions(String sourceId) {
        organizeOptions = sourceId == null || sourceId.isEmpty()
                ? new ChannelOrganizer.Options() : LibraryPrefs.loadOptions(this, sourceId);
        organizeOptions.showHidden = showHiddenInput != null && showHiddenInput.isChecked();
        syncOrganizeUi();
        rebuildOrganizedChannels();
    }

    private void syncOrganizeUi() {
        if (groupDuplicatesInput == null) {
            return;
        }
        loadingOrganize = true;
        groupDuplicatesInput.setChecked(organizeOptions.groupDuplicates);
        int selection = 0;
        for (int i = 0; i < QUALITY_VALUES.length; i++) {
            if (QUALITY_VALUES[i].equals(organizeOptions.preferredQuality)) {
                selection = i;
                break;
            }
        }
        preferredQualitySpinner.setSelection(selection);
        showHiddenInput.setChecked(organizeOptions.showHidden);
        fallbackInput.setChecked(LibraryPrefs.isFallbackEnabled(this));
        loadingOrganize = false;
        updateOrganizeButtons();
    }

    private void rebuildOrganizedChannels() {
        organizedChannels.clear();
        if (!allChannels.isEmpty()) {
            if (mode != Mode.LIVE && mode != Mode.MOVIES && mode != Mode.SERIES) {
                organizedChannels.addAll(allChannels);
            } else {
                ChannelOrganizer.Options options = organizeOptions.copy();
                if (mode != Mode.LIVE) {
                    options.groupDuplicates = false;
                }
                organizedChannels.addAll(
                        ChannelOrganizer.organizeChannels(allChannels, options));
            }
        }
        updateOrganizeButtons();
    }

    private void updateOrganizeButtons() {
        if (hideChannelButton == null) {
            return;
        }
        boolean channelModes = mode == Mode.LIVE || mode == Mode.MOVIES || mode == Mode.SERIES;
        boolean multi = multiSelectActive();
        boolean hasChannel = channelModes && selectedChannel != null;
        boolean channelHidden = hasChannel
                && organizeOptions.hiddenIds.contains(selectedChannel.id);
        if (multi) {
            boolean any = channelModes && !multiSelectedIds.isEmpty();
            boolean allHidden = any;
            boolean allPinned = any;
            for (String id : multiSelectedIds) {
                if (!organizeOptions.hiddenIds.contains(id)) {
                    allHidden = false;
                }
                if (!organizeOptions.pinnedIds.contains(id)) {
                    allPinned = false;
                }
            }
            hideChannelButton.setText(allHidden ? R.string.iptv_org_show_selected
                    : R.string.iptv_org_hide_selected);
            pinChannelButton.setText(allPinned ? R.string.iptv_org_unpin_selected
                    : R.string.iptv_org_pin_selected);
            UiKit.setEnabled(renameChannelButton, false);
            UiKit.setEnabled(hideChannelButton, any);
            UiKit.setEnabled(pinChannelButton, any);
            UiKit.setEnabled(channelQualityButton, false);
        } else {
            hideChannelButton.setText(channelHidden ? R.string.iptv_org_show_channel
                    : R.string.iptv_org_hide_channel);
            renameChannelButton.setText(R.string.iptv_org_rename_channel);
            pinChannelButton.setText(R.string.iptv_org_pin_channel);
            UiKit.setEnabled(renameChannelButton, hasChannel);
            UiKit.setEnabled(hideChannelButton, hasChannel);
            UiKit.setEnabled(pinChannelButton, hasChannel);
            UiKit.setEnabled(channelQualityButton, hasChannel);
        }
        int pos = categorySpinner == null ? -1 : categorySpinner.getSelectedItemPosition();
        boolean hasCategory = channelModes && pos > 0 && pos < categories.size();
        boolean categoryHidden = hasCategory
                && organizeOptions.hiddenCategories.contains(categories.get(pos).id);
        hideCategoryButton.setText(categoryHidden ? R.string.iptv_org_show_category
                : R.string.iptv_org_hide_category);
        UiKit.setEnabled(hideCategoryButton, hasCategory);
        UiKit.setEnabled(multiCategoryButton, channelModes && !rawCategories.isEmpty());
        if (favGroupNewButton != null) {
            boolean favouritesMode = mode == Mode.FAVOURITES;
            if (organizeChannelSection != null) {
                organizeChannelSection.setVisibility(
                        favouritesMode ? View.GONE : View.VISIBLE);
            }
            if (favouriteGroupPanel != null) {
                favouriteGroupPanel.setVisibility(
                        favouritesMode ? View.VISIBLE : View.GONE);
            }
            FavouriteGroups.Group selectedGroup = favouritesMode
                    ? selectedFavouriteGroup() : null;
            boolean hasGroup = selectedGroup != null;
            boolean hasMember = favouritesMode && selectedChannel != null
                    && findFavourite(selectedChannel) != null;
            UiKit.setEnabled(favGroupNewButton, favouritesMode);
            UiKit.setEnabled(favGroupRenameButton, hasGroup);
            UiKit.setEnabled(favGroupDeleteButton, hasGroup);
            UiKit.setEnabled(favGroupUpButton, hasGroup);
            UiKit.setEnabled(favGroupDownButton, hasGroup);
            UiKit.setEnabled(favGroupAddButton, hasMember);
            UiKit.setEnabled(favGroupRemoveButton, hasGroup && hasMember);
            UiKit.setEnabled(favGroupMoveButton, hasGroup && hasMember);
        }
    }

    private void rebuildCategories(String keepId, boolean enabled) {
        List<IptvParser.Category> organized = ChannelOrganizer.organizeCategories(
                rawCategories, organizeOptions);
        categories.clear();
        categories.add(new IptvParser.Category("", allCategoryLabel));
        categories.addAll(organized);
        List<String> labels = new ArrayList<>();
        for (IptvParser.Category category : categories) {
            labels.add(category.name);
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        loadingCategories = true;
        categorySpinner.setAdapter(adapter);
        int selection = 0;
        if (keepId != null && !keepId.isEmpty()) {
            for (int i = 1; i < categories.size(); i++) {
                if (categories.get(i).id.equals(keepId)) {
                    selection = i;
                    break;
                }
            }
        }
        categorySpinner.setSelection(selection);
        categorySpinner.setEnabled(enabled);
        selectedCategoryId = selection > 0 ? categories.get(selection).id : "";
        handler.post(() -> loadingCategories = false);
        updateOrganizeButtons();
    }

    private void showRenameDialog(int titleRes, String initial,
                                  java.util.function.Consumer<String> onResult) {
        showTextDialog(titleRes, R.string.iptv_org_rename_hint, initial, onResult);
    }

    private void showTextDialog(int titleRes, int hintRes, String initial,
                                java.util.function.Consumer<String> onResult) {
        EditText field = UiKit.input(this, getString(hintRes), false);
        field.setText(initial == null ? "" : initial);
        field.setSelection(field.getText().length());
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(dp(24), dp(8), dp(24), 0);
        wrap.addView(field, UiKit.fullWidth(this));
        UiKit.dialog(this)
                .setTitle(titleRes)
                .setView(wrap)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) ->
                        onResult.accept(field.getText().toString().trim()))
                .show();
    }

    private static List<IptvParser.Category> favouriteGroupCategories(
            List<FavouriteGroups.Group> groups) {
        List<IptvParser.Category> out = new ArrayList<>();
        if (groups != null) {
            for (FavouriteGroups.Group group : groups) {
                out.add(new IptvParser.Category(FavouriteGroups.PREFIX + group.id, group.name));
            }
        }
        return out;
    }

    private FavouriteGroups.Group selectedFavouriteGroup() {
        if (!selectedCategoryId.startsWith(FavouriteGroups.PREFIX)) {
            return null;
        }
        return FavouriteGroups.find(LibraryPrefs.loadFavouriteGroups(this),
                selectedCategoryId.substring(FavouriteGroups.PREFIX.length()));
    }

    private IptvRepository.Favourite selectedFavouriteForGroup() {
        if (mode != Mode.FAVOURITES || selectedChannel == null) {
            return null;
        }
        return findFavourite(selectedChannel);
    }

    private void reloadFavouriteGroups(String keepId) {
        List<FavouriteGroups.Group> groups = LibraryPrefs.loadFavouriteGroups(this);
        setCategories(favouriteGroupCategories(groups), R.string.iptv_all_favourites,
                !groups.isEmpty(), keepId);
        if (mode == Mode.FAVOURITES) {
            applyFilter();
        }
    }

    private void showFavouriteGroupChooser(int titleRes, List<FavouriteGroups.Group> groups,
                                           java.util.function.Consumer<String> onPick) {
        String[] labels = new String[groups.size()];
        for (int i = 0; i < groups.size(); i++) {
            labels[i] = groups.get(i).name;
        }
        UiKit.dialog(this)
                .setTitle(titleRes)
                .setSingleChoiceItems(labels, -1, (dialog, which) -> {
                    dialog.dismiss();
                    if (which >= 0 && which < groups.size()) {
                        onPick.accept(groups.get(which).id);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void promptNewFavouriteGroup() {
        if (mode != Mode.FAVOURITES) {
            return;
        }
        showTextDialog(R.string.iptv_fav_group_new, R.string.iptv_fav_group_name_hint, "",
                name -> {
                    if (name == null || name.trim().isEmpty()) {
                        organizeMessage(R.string.iptv_fav_group_name_required);
                        return;
                    }
                    String id = FavouriteGroups.newId();
                    LibraryPrefs.saveFavouriteGroups(this, FavouriteGroups.create(
                            LibraryPrefs.loadFavouriteGroups(this), id, name));
                    reloadFavouriteGroups(FavouriteGroups.PREFIX + id);
                    organizeMessage(R.string.iptv_fav_group_created);
                });
    }

    private void promptRenameFavouriteGroup() {
        FavouriteGroups.Group group = selectedFavouriteGroup();
        if (group == null) {
            organizeMessage(R.string.iptv_fav_group_select);
            return;
        }
        showTextDialog(R.string.iptv_fav_group_rename, R.string.iptv_fav_group_name_hint,
                group.name, name -> {
                    if (name == null || name.trim().isEmpty()) {
                        organizeMessage(R.string.iptv_fav_group_name_required);
                        return;
                    }
                    LibraryPrefs.saveFavouriteGroups(this, FavouriteGroups.rename(
                            LibraryPrefs.loadFavouriteGroups(this), group.id, name));
                    reloadFavouriteGroups(FavouriteGroups.PREFIX + group.id);
                    organizeMessage(R.string.iptv_fav_group_renamed);
                });
    }

    private void confirmDeleteFavouriteGroup() {
        FavouriteGroups.Group group = selectedFavouriteGroup();
        if (group == null) {
            organizeMessage(R.string.iptv_fav_group_select);
            return;
        }
        UiKit.dialog(this)
                .setTitle(R.string.iptv_fav_group_delete)
                .setMessage(getString(R.string.iptv_fav_group_delete_confirm, group.name))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    LibraryPrefs.saveFavouriteGroups(this, FavouriteGroups.delete(
                            LibraryPrefs.loadFavouriteGroups(this), group.id));
                    reloadFavouriteGroups("");
                    organizeMessage(R.string.iptv_fav_group_deleted);
                })
                .show();
    }

    private void moveFavouriteGroup(int delta) {
        FavouriteGroups.Group group = selectedFavouriteGroup();
        if (group == null) {
            organizeMessage(R.string.iptv_fav_group_select);
            return;
        }
        List<FavouriteGroups.Group> before = LibraryPrefs.loadFavouriteGroups(this);
        List<FavouriteGroups.Group> after = FavouriteGroups.move(before, group.id, delta);
        if (FavouriteGroups.indexOf(after, group.id)
                == FavouriteGroups.indexOf(before, group.id)) {
            return;
        }
        LibraryPrefs.saveFavouriteGroups(this, after);
        reloadFavouriteGroups(FavouriteGroups.PREFIX + group.id);
        organizeMessage(R.string.iptv_fav_group_moved);
    }

    private void promptAddSelectedToGroup() {
        IptvRepository.Favourite favourite = selectedFavouriteForGroup();
        if (favourite == null) {
            organizeMessage(R.string.iptv_fav_group_select_favourite);
            return;
        }
        List<FavouriteGroups.Group> groups = LibraryPrefs.loadFavouriteGroups(this);
        if (groups.isEmpty()) {
            organizeMessage(R.string.iptv_fav_group_none);
            return;
        }
        showFavouriteGroupChooser(R.string.iptv_fav_group_add, groups, groupId -> {
            LibraryPrefs.saveFavouriteGroups(this, FavouriteGroups.addKey(
                    LibraryPrefs.loadFavouriteGroups(this), groupId, favourite.key()));
            reloadFavouriteGroups(selectedCategoryId);
            organizeMessage(R.string.iptv_fav_group_added);
        });
    }

    private void removeSelectedFromFavouriteGroup() {
        IptvRepository.Favourite favourite = selectedFavouriteForGroup();
        if (favourite == null) {
            organizeMessage(R.string.iptv_fav_group_select_favourite);
            return;
        }
        FavouriteGroups.Group group = selectedFavouriteGroup();
        if (group == null) {
            organizeMessage(R.string.iptv_fav_group_select);
            return;
        }
        if (!group.keys.contains(favourite.key())) {
            organizeMessage(R.string.iptv_fav_group_not_member);
            return;
        }
        LibraryPrefs.saveFavouriteGroups(this, FavouriteGroups.removeKey(
                LibraryPrefs.loadFavouriteGroups(this), group.id, favourite.key()));
        reloadFavouriteGroups(FavouriteGroups.PREFIX + group.id);
        organizeMessage(R.string.iptv_fav_group_removed_channel);
    }

    private void promptMoveSelectedToGroup() {
        IptvRepository.Favourite favourite = selectedFavouriteForGroup();
        if (favourite == null) {
            organizeMessage(R.string.iptv_fav_group_select_favourite);
            return;
        }
        FavouriteGroups.Group group = selectedFavouriteGroup();
        if (group == null) {
            organizeMessage(R.string.iptv_fav_group_select);
            return;
        }
        if (!group.keys.contains(favourite.key())) {
            organizeMessage(R.string.iptv_fav_group_not_member);
            return;
        }
        List<FavouriteGroups.Group> others = new ArrayList<>();
        for (FavouriteGroups.Group item : LibraryPrefs.loadFavouriteGroups(this)) {
            if (!item.id.equals(group.id)) {
                others.add(item);
            }
        }
        if (others.isEmpty()) {
            organizeMessage(R.string.iptv_fav_group_none_other);
            return;
        }
        showFavouriteGroupChooser(R.string.iptv_fav_group_move, others, targetId -> {
            LibraryPrefs.saveFavouriteGroups(this, FavouriteGroups.moveKey(
                    LibraryPrefs.loadFavouriteGroups(this), group.id, targetId,
                    favourite.key()));
            reloadFavouriteGroups(FavouriteGroups.PREFIX + group.id);
            organizeMessage(R.string.iptv_fav_group_moved_channel);
        });
    }

    private void renameSelectedChannel() {
        IptvSource source = selectedSource();
        if (source == null || selectedChannel == null) {
            organizeMessage(R.string.iptv_org_select_channel);
            return;
        }
        String channelId = selectedChannel.id;
        String current = organizeOptions.renames.get(channelId);
        showRenameDialog(R.string.iptv_org_rename_channel,
                current != null ? current : selectedChannel.name, name -> {
                    LibraryPrefs.setChannelRename(this, source.id, channelId, name);
                    loadOrganizeOptions(source.id);
                    applyFilter();
                    organizeMessage(name.isEmpty() ? R.string.iptv_org_channel_restored
                            : R.string.iptv_org_channel_renamed);
                });
    }

    private boolean multiSelectActive() {
        return multiSelectInput != null && multiSelectInput.isChecked();
    }

    private void applyMultiSelectMode(boolean enabled) {
        multiSelectedIds.clear();
        if (channelList != null) {
            channelList.clearChoices();
            channelList.setChoiceMode(enabled ? ListView.CHOICE_MODE_MULTIPLE
                    : ListView.CHOICE_MODE_SINGLE);
            if (channelAdapter != null) {
                channelAdapter.notifyDataSetChanged();
            }
        }
    }

    private void promptChannelQuality() {
        IptvSource source = selectedSource();
        if (source == null || selectedChannel == null) {
            organizeMessage(R.string.iptv_org_select_channel);
            return;
        }
        if (mode != Mode.LIVE || !organizeOptions.groupDuplicates) {
            organizeMessage(R.string.iptv_org_quality_need_group);
            return;
        }
        ChannelQuality.Parsed parsed = ChannelQuality.parse(selectedChannel.name);
        if (!parsed.grouped()) {
            organizeMessage(R.string.iptv_org_no_quality_versions);
            return;
        }
        final String groupKey = parsed.key;
        String current = organizeOptions.channelQuality.get(groupKey);
        int checked = 0;
        for (int i = 0; i < QUALITY_VALUES.length; i++) {
            if (QUALITY_VALUES[i].equals(current)) {
                checked = i;
                break;
            }
        }
        String[] labels = new String[QUALITY_LABELS.length];
        for (int i = 0; i < QUALITY_LABELS.length; i++) {
            labels[i] = getString(QUALITY_LABELS[i]);
        }
        UiKit.dialog(this)
                .setTitle(R.string.iptv_org_channel_quality)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which < 0 || which >= QUALITY_VALUES.length) {
                        return;
                    }
                    String value = QUALITY_VALUES[which];
                    boolean isDefault = ChannelOrganizer.PREF_DEFAULT.equals(value);
                    LibraryPrefs.setChannelQuality(this, source.id, groupKey,
                            isDefault ? "" : value);
                    loadOrganizeOptions(source.id);
                    applyFilter();
                    organizeMessage(isDefault ? R.string.iptv_org_quality_reset
                            : R.string.iptv_org_quality_saved);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private boolean applyCategoryVisibility(IptvSource source, List<String> categoryIds,
                                            boolean hide) {
        if (source == null || categoryIds == null || categoryIds.isEmpty()) {
            organizeMessage(R.string.iptv_org_select_none);
            return false;
        }
        LibraryPrefs.setCategoriesHidden(this, source.id, categoryIds, hide);
        loadOrganizeOptions(source.id);
        boolean currentHidden = hide && !organizeOptions.showHidden
                && categoryIds.contains(selectedCategoryId);
        if (currentHidden) {
            selectedCategoryId = "";
            saveLastCategory(source, mode, "");
            rebuildCategories("", true);
            if (source.type == IptvSource.Type.XTREAM
                    && (mode == Mode.LIVE || mode == Mode.MOVIES || mode == Mode.SERIES)
                    && !"".equals(loadedCategoryId)) {
                loadLibrary(source, "", false);
            } else {
                applyFilter();
            }
        } else {
            rebuildCategories(selectedCategoryId, true);
            applyFilter();
        }
        return true;
    }

    private static List<String> checkedCategoryIds(List<IptvParser.Category> list,
                                                   List<CheckBox> boxes) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < list.size() && i < boxes.size(); i++) {
            String id = list.get(i).id;
            if (boxes.get(i).isChecked() && id != null && !id.isEmpty()) {
                ids.add(id);
            }
        }
        return ids;
    }

    private void promptCategoryMultiSelect() {
        final IptvSource source = selectedSource();
        if (source == null || rawCategories.isEmpty()) {
            organizeMessage(R.string.iptv_org_select_category);
            return;
        }
        ChannelOrganizer.Options all = organizeOptions.copy();
        all.showHidden = true;
        final List<IptvParser.Category> list =
                ChannelOrganizer.organizeCategories(rawCategories, all);
        if (list.isEmpty()) {
            return;
        }
        String hiddenTag = getString(R.string.iptv_org_hidden_tag);
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        final List<CheckBox> boxes = new ArrayList<>();
        for (IptvParser.Category category : list) {
            boolean hidden = organizeOptions.hiddenCategories.contains(category.id);
            CheckBox box = UiKit.checkBox(this,
                    hidden ? category.name + " · " + hiddenTag : category.name);
            box.setChecked(hidden);
            boxes.add(box);
            choices.addView(box, UiKit.fullWidth(this));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(choices);
        Button showButton = UiKit.button(this, getString(R.string.iptv_org_show_selected),
                UiKit.ButtonStyle.SECONDARY);
        Button hideButton = UiKit.button(this, getString(R.string.iptv_org_hide_selected),
                UiKit.ButtonStyle.SECONDARY);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(8), 0, dp(4));
        actions.addView(showButton, UiKit.weighted(this));
        actions.addView(hideButton, UiKit.weighted(this));
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(12), dp(8), dp(12), 0);
        wrap.addView(scroll, UiKit.fullWidth(this, 320));
        wrap.addView(actions, UiKit.fullWidth(this));
        final AlertDialog dialog = UiKit.dialog(this)
                .setTitle(R.string.iptv_org_category_multi)
                .setView(wrap)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        showButton.setOnClickListener(v -> {
            dialog.dismiss();
            if (applyCategoryVisibility(source, checkedCategoryIds(list, boxes), false)) {
                organizeMessage(R.string.iptv_org_categories_updated);
            }
        });
        hideButton.setOnClickListener(v -> {
            dialog.dismiss();
            if (applyCategoryVisibility(source, checkedCategoryIds(list, boxes), true)) {
                organizeMessage(R.string.iptv_org_categories_updated);
            }
        });
        dialog.show();
    }

    private void toggleSelectedChannelHidden() {
        IptvSource source = selectedSource();
        if (source == null) {
            organizeMessage(R.string.iptv_org_select_channel);
            return;
        }
        if (multiSelectActive()) {
            if (multiSelectedIds.isEmpty()) {
                organizeMessage(R.string.iptv_org_select_none);
                return;
            }
            boolean hide = false;
            for (String id : multiSelectedIds) {
                if (!organizeOptions.hiddenIds.contains(id)) {
                    hide = true;
                    break;
                }
            }
            LibraryPrefs.setChannelsHidden(this, source.id, new ArrayList<>(multiSelectedIds),
                    hide);
            loadOrganizeOptions(source.id);
            applyFilter();
            organizeMessage(hide ? R.string.iptv_org_channels_hidden
                    : R.string.iptv_org_channels_shown);
            return;
        }
        if (selectedChannel == null) {
            organizeMessage(R.string.iptv_org_select_channel);
            return;
        }
        String id = selectedChannel.id;
        boolean hide = !organizeOptions.hiddenIds.contains(id);
        LibraryPrefs.setChannelHidden(this, source.id, id, hide);
        loadOrganizeOptions(source.id);
        applyFilter();
        organizeMessage(hide ? R.string.iptv_org_channel_hidden
                : R.string.iptv_org_channel_shown);
    }

    private void toggleSelectedChannelPinned() {
        IptvSource source = selectedSource();
        if (source == null) {
            organizeMessage(R.string.iptv_org_select_channel);
            return;
        }
        if (multiSelectActive()) {
            if (multiSelectedIds.isEmpty()) {
                organizeMessage(R.string.iptv_org_select_none);
                return;
            }
            boolean allPinned = true;
            for (String id : multiSelectedIds) {
                if (!organizeOptions.pinnedIds.contains(id)) {
                    allPinned = false;
                    break;
                }
            }
            boolean pin = !allPinned;
            LibraryPrefs.setPinned(this, source.id, new ArrayList<>(multiSelectedIds), pin);
            loadOrganizeOptions(source.id);
            applyFilter();
            organizeMessage(pin ? R.string.iptv_org_channels_pinned
                    : R.string.iptv_org_channels_unpinned);
            return;
        }
        if (selectedChannel == null) {
            organizeMessage(R.string.iptv_org_select_channel);
            return;
        }
        String id = selectedChannel.id;
        boolean pin = !organizeOptions.pinnedIds.contains(id);
        LibraryPrefs.setPinned(this, source.id, id, pin);
        loadOrganizeOptions(source.id);
        applyFilter();
        organizeMessage(pin ? R.string.iptv_org_channel_pinned
                : R.string.iptv_org_channel_unpinned);
    }

    private void renameSelectedCategory() {
        IptvSource source = selectedSource();
        int pos = categorySpinner.getSelectedItemPosition();
        if (source == null || pos <= 0 || pos >= categories.size()) {
            organizeMessage(R.string.iptv_org_select_category);
            return;
        }
        String categoryId = categories.get(pos).id;
        String current = organizeOptions.categoryRenames.get(categoryId);
        showRenameDialog(R.string.iptv_org_rename_category,
                current != null ? current : categories.get(pos).name, name -> {
                    LibraryPrefs.setCategoryRename(this, source.id, categoryId, name);
                    loadOrganizeOptions(source.id);
                    rebuildCategories(selectedCategoryId, true);
                    organizeMessage(R.string.iptv_org_category_renamed);
                });
    }

    private void toggleSelectedCategoryHidden() {
        IptvSource source = selectedSource();
        int pos = categorySpinner.getSelectedItemPosition();
        if (source == null || pos <= 0 || pos >= categories.size()) {
            organizeMessage(R.string.iptv_org_select_category);
            return;
        }
        String categoryId = categories.get(pos).id;
        boolean hide = !organizeOptions.hiddenCategories.contains(categoryId);
        applyCategoryVisibility(source, java.util.Collections.singletonList(categoryId), hide);
        organizeMessage(hide ? R.string.iptv_org_category_hidden
                : R.string.iptv_org_category_shown);
    }

    private void confirmResetOrganize() {
        IptvSource source = selectedSource();
        if (source == null) {
            return;
        }
        UiKit.dialog(this)
                .setTitle(R.string.iptv_org_reset)
                .setMessage(R.string.iptv_org_reset_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    LibraryPrefs.resetChannelChanges(this, source.id);
                    loadOrganizeOptions(source.id);
                    rebuildCategories(selectedCategoryId, categorySpinner.isEnabled());
                    applyFilter();
                    organizeMessage(R.string.iptv_org_reset_done);
                })
                .show();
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
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        if (client != null) {
            client.release();
        }
        super.onDestroy();
    }
}
