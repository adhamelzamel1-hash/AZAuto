package org.adham.drivdeck;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LocalMediaActivity extends LocaleActivity {
    private static final int PICK_FOLDER_REQUEST = 30;
    static final String EXTRA_PICK_FOLDER = "pick_folder";
    private static final int ACTION_PLAY = 0;
    private static final int ACTION_PLAYLIST = 1;
    private static final int ACTION_SUBTITLES = 2;
    private static final int ACTION_WATCH = 3;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Runnable filterTick = () -> applyView();
    private final List<LocalVideo> videos = new ArrayList<>();
    private final List<LocalVideo> shown = new ArrayList<>();
    private final Map<String, LocalLibrary.Watch> watch = new HashMap<>();
    private final Set<String> duplicateIds = new HashSet<>();

    private PlaybackClient client;
    private TextView status;
    private TextView folderLabel;
    private EditText search;
    private LinearLayout sortRow;
    private LinearLayout filterRow;
    private ListView list;
    private ArrayAdapter<LocalVideo> adapter;
    private int loadGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        client = new PlaybackClient(this);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackground(UiKit.appBackground(this));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), 0);
        screen.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(UiKit.header(this, getString(R.string.local_title)));

        LinearLayout headerCard = UiKit.card(this);
        TextView note = UiKit.muted(this, getString(R.string.local_note));
        note.setPadding(0, 0, 0, dp(12));
        headerCard.addView(note, UiKit.fullWidth(this));
        headerCard.addView(UiKit.section(this, getString(R.string.local_folder)));
        folderLabel = UiKit.text(this, LocalMediaLibrary.getFolderLabel(this), 17,
                Theme.color(this, R.color.deck_accent), true);
        folderLabel.setPadding(0, dp(4), 0, dp(12));
        headerCard.addView(folderLabel, UiKit.fullWidth(this));
        LinearLayout folderButtons = UiKit.row(this);
        Button chooseFolder = UiKit.button(this, getString(R.string.local_choose_folder),
                UiKit.ButtonStyle.PRIMARY);
        chooseFolder.setOnClickListener(v -> openFolderPicker());
        Button allVideos = UiKit.button(this, getString(R.string.local_all_videos),
                UiKit.ButtonStyle.SECONDARY);
        allVideos.setOnClickListener(v -> showAllVideos());
        folderButtons.addView(chooseFolder, UiKit.weighted(this));
        folderButtons.addView(allVideos, UiKit.weighted(this));
        headerCard.addView(folderButtons, UiKit.fullWidth(this));
        TextView folderNote = UiKit.muted(this, getString(R.string.local_folder_note));
        folderNote.setPadding(0, dp(8), 0, dp(12));
        headerCard.addView(folderNote, UiKit.fullWidth(this));
        Button refresh = UiKit.button(this, getString(R.string.local_refresh),
                UiKit.ButtonStyle.SECONDARY);
        refresh.setOnClickListener(v -> loadVideos(true));
        headerCard.addView(refresh, UiKit.fullWidth(this));
        status = UiKit.text(this, "", 13, Theme.color(this, R.color.deck_accent), true);
        status.setPadding(0, dp(12), 0, 0);
        headerCard.addView(status, UiKit.fullWidth(this));
        content.addView(headerCard);

        search = UiKit.input(this, getString(R.string.local_search_hint), false);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                handler.removeCallbacks(filterTick);
                handler.postDelayed(filterTick, 150L);
            }
        });
        LinearLayout.LayoutParams searchParams = UiKit.fullWidth(this);
        searchParams.topMargin = dp(10);
        content.addView(search, searchParams);

        sortRow = new LinearLayout(this);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(chipStrip(sortRow), stripParams());

        filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(chipStrip(filterRow), stripParams());

        LinearLayout tools = UiKit.row(this);
        Button foldersButton = UiKit.button(this, getString(R.string.local_folders_button),
                UiKit.ButtonStyle.SECONDARY);
        foldersButton.setOnClickListener(v -> showFolders());
        Button playlistsButton = UiKit.button(this, getString(R.string.local_playlists_button),
                UiKit.ButtonStyle.SECONDARY);
        playlistsButton.setOnClickListener(v -> showPlaylists());
        Button subtitlesButton = UiKit.button(this, getString(R.string.local_subtitles_button),
                UiKit.ButtonStyle.SECONDARY);
        subtitlesButton.setOnClickListener(v -> showSubtitlePrefs());
        tools.addView(foldersButton, UiKit.weighted(this));
        tools.addView(playlistsButton, UiKit.weighted(this));
        tools.addView(subtitlesButton, UiKit.weighted(this));
        content.addView(tools, UiKit.fullWidth(this));

        list = new ListView(this);
        list.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        list.setClipToPadding(false);
        list.setPadding(dp(16), dp(4), dp(16), dp(24));
        list.setDivider(new android.graphics.drawable.ColorDrawable(
                Theme.color(this, R.color.deck_border)));
        list.setDividerHeight(dp(8));
        adapter = new ArrayAdapter<LocalVideo>(this, 0, shown) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : UiKit.listItem(LocalMediaActivity.this, "", "");
                LocalVideo video = getItem(position);
                if (video != null) {
                    UiKit.bindListItem(row, video.name, rowDetail(video));
                }
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < shown.size()) {
                playVideos(java.util.Collections.singletonList(shown.get(position)), 0);
            }
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < shown.size()) {
                showVideoOptions(shown.get(position));
                return true;
            }
            return false;
        });
        screen.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(screen);
        UiKit.applySystemBarInsets(screen);
        updateFolderLabel();
        rebuildChips();
        requestVideoPermission();
        if (getIntent().getBooleanExtra(EXTRA_PICK_FOLDER, false)) {
            handler.post(this::openFolderPicker);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateFolderLabel();
        if (LocalMediaLibrary.getSelectedFolder(this) != null || hasVideoPermission()) {
            loadVideos(false);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (client != null) {
            client.release();
        }
        executor.shutdown();
        super.onDestroy();
    }

    private boolean hasVideoPermission() {
        return LocalMediaLibrary.hasVideoPermission(this);
    }

    private void requestVideoPermission() {
        if (LocalMediaLibrary.getSelectedFolder(this) != null || hasVideoPermission()) {
            return;
        }
        String permission = Build.VERSION.SDK_INT >= 33
                ? android.Manifest.permission.READ_MEDIA_VIDEO
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
        requestPermissions(new String[]{permission}, 20);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != 20) {
            return;
        }
        if (hasVideoPermission()) {
            loadVideos(true);
        } else {
            status.setText(R.string.local_permission_denied);
        }
    }

    private void openFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            startActivityForResult(intent, PICK_FOLDER_REQUEST);
        } catch (Exception error) {
            status.setText(getString(R.string.local_folder_picker_failed, safeError(error)));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FOLDER_REQUEST || resultCode != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        Uri folder = data.getData();
        int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            LocalMediaLibrary.selectFolder(this, folder, flags);
            updateFolderLabel();
            loadVideos(true);
        } catch (Exception error) {
            status.setText(getString(R.string.local_folder_access_failed));
        }
    }

    private void showAllVideos() {
        LocalMediaLibrary.useAllVideos(this);
        updateFolderLabel();
        requestVideoPermission();
        if (hasVideoPermission()) {
            loadVideos(false);
        }
    }

    private void updateFolderLabel() {
        folderLabel.setText(LocalMediaLibrary.getFolderLabel(this));
    }

    private void loadVideos(boolean forceScan) {
        boolean selectedFolder = LocalMediaLibrary.getSelectedFolder(this) != null;
        if (!selectedFolder && !hasVideoPermission()) {
            status.setText(R.string.local_permission_denied);
            return;
        }
        if (!forceScan) {
            List<LocalVideo> cached = LocalMediaLibrary.loadCached(this);
            if (cached != null) {
                applyLoaded(cached);
                return;
            }
        }
        status.setText(R.string.local_loading);
        final int generation = ++loadGeneration;
        executor.execute(() -> {
            List<LocalVideo> loaded = new ArrayList<>();
            try {
                loaded.addAll(LocalMediaLibrary.load(this));
            } catch (Exception e) {
                handler.post(() -> {
                    if (generation == loadGeneration) {
                        status.setText(selectedFolder && e instanceof SecurityException
                                ? getString(R.string.local_folder_access_failed)
                                : getString(R.string.local_load_failed, safeError(e)));
                    }
                });
                return;
            }
            handler.post(() -> {
                if (generation != loadGeneration) {
                    return;
                }
                applyLoaded(loaded);
            });
        });
    }

    private void applyLoaded(List<LocalVideo> loaded) {
        videos.clear();
        videos.addAll(loaded);
        duplicateIds.clear();
        duplicateIds.addAll(LocalLibrary.duplicateIds(videos));
        refreshWatch();
        applyView();
    }

    private void refreshWatch() {
        watch.clear();
        try {
            MediaHistory history = new MediaHistory(this);
            for (MediaHistory.Entry entry : history.load()) {
                if (entry == null || entry.kind != DeckItem.Kind.LOCAL || entry.id == null
                        || !entry.id.startsWith("local-")) {
                    continue;
                }
                watch.put(entry.id.substring(6),
                        new LocalLibrary.Watch(entry.fraction, entry.watched, entry.updatedAt));
            }
        } catch (Exception ignored) {
        }
    }

    private void applyView() {
        String query = search == null ? "" : search.getText().toString();
        List<LocalVideo> result = LocalLibrary.view(
                videos,
                query,
                LocalLibraryPrefs.sort(this),
                LocalLibraryPrefs.filter(this),
                LocalLibraryPrefs.hiddenFolders(this),
                LocalLibraryPrefs.pinnedFolders(this),
                LocalLibraryPrefs.favouriteFolders(this),
                watch,
                LocalLibraryPrefs.duplicatesOnly(this),
                duplicateIds,
                System.currentTimeMillis());
        shown.clear();
        shown.addAll(result);
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        if (status == null) {
            return;
        }
        boolean selectedFolder = LocalMediaLibrary.getSelectedFolder(this) != null;
        if (videos.isEmpty()) {
            status.setText(selectedFolder
                    ? R.string.local_folder_empty : R.string.local_empty);
        } else if (shown.isEmpty()) {
            status.setText(R.string.local_no_matches);
        } else if (shown.size() == videos.size()) {
            status.setText(getString(R.string.local_loaded, videos.size()));
        } else {
            status.setText(getString(R.string.local_shown, shown.size(), videos.size()));
        }
    }

    private String rowDetail(LocalVideo video) {
        StringBuilder detail = new StringBuilder(video.getDetail());
        LocalLibrary.Watch state = watch.get(video.id);
        if (state == null) {
            state = LocalLibrary.Watch.NONE;
        }
        if (state.watched) {
            detail.append(" · ").append(getString(R.string.local_watched_mark));
        } else if (state.fraction > 0.005f) {
            detail.append(" · ").append(getString(R.string.local_progress,
                    LocalLibrary.completionPercent(state.fraction)));
        }
        if (duplicateIds.contains(video.id)) {
            detail.append(" · ").append(getString(R.string.local_duplicate_mark));
        }
        if (!video.subtitles.isEmpty()) {
            detail.append(" · ").append(getString(R.string.local_subtitles_count,
                    video.subtitles.size()));
        }
        if (LocalMediaLibrary.getSelectedFolder(this) == null) {
            String label = LocalLibrary.folderLabel(video.folder);
            detail.append(" · ").append(label.isEmpty()
                    ? getString(R.string.local_folder_root) : label);
        }
        return detail.toString();
    }

    // ---- Sort and filter chips ----

    private HorizontalScrollView chipStrip(LinearLayout row) {
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return strip;
    }

    private LinearLayout.LayoutParams stripParams() {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.topMargin = dp(8);
        return params;
    }

    private Button chipButton(String label, boolean active, Runnable action) {
        Button chip = UiKit.button(this, label,
                active ? UiKit.ButtonStyle.PRIMARY : UiKit.ButtonStyle.SECONDARY);
        chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f);
        chip.setPadding(dp(12), 0, dp(12), 0);
        chip.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(42));
        params.setMarginEnd(dp(6));
        chip.setLayoutParams(params);
        return chip;
    }

    private String sortLabel(String mode) {
        switch (mode) {
            case LocalLibrary.SORT_NAME:
                return getString(R.string.local_sort_name);
            case LocalLibrary.SORT_DURATION:
                return getString(R.string.local_sort_duration);
            case LocalLibrary.SORT_SIZE:
                return getString(R.string.local_sort_size);
            case LocalLibrary.SORT_ADDED:
                return getString(R.string.local_sort_added);
            case LocalLibrary.SORT_WATCHED:
                return getString(R.string.local_sort_watched);
            default:
                return getString(R.string.local_sort_default);
        }
    }

    private String filterLabel(String mode) {
        switch (mode) {
            case LocalLibrary.FILTER_UNWATCHED:
                return getString(R.string.local_filter_unwatched);
            case LocalLibrary.FILTER_WATCHED:
                return getString(R.string.local_filter_watched);
            case LocalLibrary.FILTER_RECENT:
                return getString(R.string.local_filter_recent);
            default:
                return getString(R.string.local_filter_all);
        }
    }

    private void rebuildChips() {
        if (sortRow == null || filterRow == null) {
            return;
        }
        sortRow.removeAllViews();
        String sort = LocalLibraryPrefs.sort(this);
        for (String mode : LocalLibrary.SORTS) {
            sortRow.addView(chipButton(sortLabel(mode), mode.equals(sort), () -> {
                LocalLibraryPrefs.setSort(this, mode);
                rebuildChips();
                applyView();
            }));
        }
        filterRow.removeAllViews();
        String filter = LocalLibraryPrefs.filter(this);
        for (String mode : LocalLibrary.FILTERS) {
            filterRow.addView(chipButton(filterLabel(mode), mode.equals(filter), () -> {
                LocalLibraryPrefs.setFilter(this, mode);
                rebuildChips();
                applyView();
            }));
        }
        boolean duplicatesOnly = LocalLibraryPrefs.duplicatesOnly(this);
        filterRow.addView(chipButton(getString(R.string.local_filter_duplicates), duplicatesOnly,
                () -> {
                    LocalLibraryPrefs.setDuplicatesOnly(this, !duplicatesOnly);
                    rebuildChips();
                    applyView();
                }));
    }

    // ---- Folders ----

    private void showFolders() {
        if (videos.isEmpty()) {
            Toast.makeText(this, LocalMediaLibrary.getSelectedFolder(this) != null
                    ? R.string.local_folder_empty : R.string.local_empty,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        List<LocalLibrary.FolderInfo> folders = LocalLibrary.folders(videos);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView note = UiKit.muted(this, getString(R.string.local_folders_note));
        note.setPadding(0, 0, 0, dp(8));
        box.addView(note, UiKit.fullWidth(this));
        for (LocalLibrary.FolderInfo folder : folders) {
            String label = folder.label.isEmpty()
                    ? getString(R.string.local_folder_root) : folder.label;
            TextView title = UiKit.text(this, getString(R.string.local_folder_entry, label,
                    folder.count), 15, Theme.color(this, R.color.deck_text), true);
            title.setPadding(0, dp(10), 0, 0);
            box.addView(title, UiKit.fullWidth(this));
            LinearLayout controls = UiKit.row(this);
            CheckBox visible = UiKit.checkBox(this, getString(R.string.local_folder_visible));
            visible.setChecked(!LocalLibraryPrefs.hiddenFolders(this).contains(folder.key));
            visible.setOnCheckedChangeListener((button, checked) -> {
                Set<String> next = new LinkedHashSet<>(LocalLibraryPrefs.hiddenFolders(this));
                if (checked) {
                    next.remove(folder.key);
                } else {
                    next.add(folder.key);
                }
                LocalLibraryPrefs.setHiddenFolders(this, next);
                applyView();
            });
            CheckBox pin = UiKit.checkBox(this, getString(R.string.local_folder_pin));
            pin.setChecked(LocalLibraryPrefs.pinnedFolders(this).contains(folder.key));
            pin.setOnCheckedChangeListener((button, checked) -> {
                Set<String> next = new LinkedHashSet<>(LocalLibraryPrefs.pinnedFolders(this));
                if (checked) {
                    next.add(folder.key);
                } else {
                    next.remove(folder.key);
                }
                LocalLibraryPrefs.setPinnedFolders(this, next);
                applyView();
            });
            CheckBox favourite = UiKit.checkBox(this, getString(R.string.local_folder_favourite));
            favourite.setChecked(LocalLibraryPrefs.favouriteFolders(this).contains(folder.key));
            favourite.setOnCheckedChangeListener((button, checked) -> {
                Set<String> next = new LinkedHashSet<>(LocalLibraryPrefs.favouriteFolders(this));
                if (checked) {
                    next.add(folder.key);
                } else {
                    next.remove(folder.key);
                }
                LocalLibraryPrefs.setFavouriteFolders(this, next);
                applyView();
            });
            controls.addView(visible, UiKit.weighted(this));
            controls.addView(pin, UiKit.weighted(this));
            controls.addView(favourite, UiKit.weighted(this));
            box.addView(controls, UiKit.fullWidth(this));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        UiKit.dialog(this)
                .setTitle(R.string.local_folders_title)
                .setView(scroll)
                .setPositiveButton(R.string.local_done, null)
                .show();
    }

    // ---- Playlists ----

    private void showPlaylists() {
        List<LocalLibrary.Playlist> playlists = LocalLibraryPrefs.playlists(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView note = UiKit.muted(this, getString(R.string.local_playlist_note));
        note.setPadding(0, 0, 0, dp(8));
        box.addView(note, UiKit.fullWidth(this));
        if (playlists.isEmpty()) {
            box.addView(UiKit.muted(this, getString(R.string.local_playlist_empty)),
                    UiKit.fullWidth(this));
        }
        AlertDialog[] holder = new AlertDialog[1];
        for (LocalLibrary.Playlist playlist : playlists) {
            CheckedTextView row = UiKit.listItem(this, playlist.name,
                    getString(R.string.local_playlist_count, playlist.entries.size()));
            row.setOnClickListener(v -> {
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
                showPlaylist(playlist.id);
            });
            row.setOnLongClickListener(v -> {
                confirmDeletePlaylist(playlist.id);
                return true;
            });
            LinearLayout.LayoutParams rowParams = UiKit.fullWidth(this);
            rowParams.bottomMargin = dp(6);
            box.addView(row, rowParams);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        AlertDialog dialog = UiKit.dialog(this)
                .setTitle(R.string.local_playlists_title)
                .setView(scroll)
                .setPositiveButton(R.string.local_done, null)
                .setNeutralButton(R.string.local_playlist_new, (d, which) -> createPlaylist(null))
                .create();
        holder[0] = dialog;
        dialog.show();
    }

    private void createPlaylist(LocalVideo addVideo) {
        EditText input = UiKit.input(this, getString(R.string.local_playlist_name_hint), false);
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(input, UiKit.fullWidth(this));
        UiKit.dialog(this)
                .setTitle(R.string.local_playlist_new)
                .setView(wrapper)
                .setPositiveButton(R.string.local_done, (d, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, R.string.local_playlist_name_missing,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    List<LocalLibrary.Playlist> all = LocalLibraryPrefs.playlists(this);
                    if (all.size() >= LocalLibrary.MAX_PLAYLISTS) {
                        Toast.makeText(this, R.string.local_playlist_limit,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String id = "pl-" + System.currentTimeMillis() + "-" + all.size();
                    LocalLibrary.Playlist created = LocalLibrary.newPlaylist(id, name);
                    if (addVideo != null) {
                        LocalLibrary.addToPlaylist(created, addVideo);
                    }
                    all.add(created);
                    LocalLibraryPrefs.savePlaylists(this, all);
                    Toast.makeText(this, R.string.local_playlist_created, Toast.LENGTH_SHORT)
                            .show();
                    if (addVideo == null) {
                        showPlaylists();
                    }
                })
                .setNegativeButton(R.string.local_cancel, null)
                .show();
    }

    private void confirmDeletePlaylist(String playlistId) {
        UiKit.dialog(this)
                .setTitle(R.string.local_playlist_delete_title)
                .setMessage(R.string.local_playlist_delete_message)
                .setPositiveButton(R.string.local_playlist_delete_confirm, (d, which) -> {
                    List<LocalLibrary.Playlist> all = LocalLibraryPrefs.playlists(this);
                    for (int i = all.size() - 1; i >= 0; i--) {
                        if (playlistId.equals(all.get(i).id)) {
                            all.remove(i);
                        }
                    }
                    LocalLibraryPrefs.savePlaylists(this, all);
                    showPlaylists();
                })
                .setNegativeButton(R.string.local_cancel, null)
                .show();
    }

    private void showAddToPlaylist(LocalVideo video) {
        List<LocalLibrary.Playlist> playlists = LocalLibraryPrefs.playlists(this);
        if (playlists.isEmpty()) {
            createPlaylist(video);
            return;
        }
        String[] names = new String[playlists.size()];
        for (int i = 0; i < playlists.size(); i++) {
            names[i] = getString(R.string.local_playlist_entry_label, playlists.get(i).name,
                    playlists.get(i).entries.size());
        }
        UiKit.dialog(this)
                .setTitle(R.string.local_playlist_choose_title)
                .setItems(names, (d, which) -> {
                    List<LocalLibrary.Playlist> all = LocalLibraryPrefs.playlists(this);
                    if (which < 0 || which >= all.size()) {
                        return;
                    }
                    boolean added = LocalLibrary.addToPlaylist(all.get(which), video);
                    LocalLibraryPrefs.savePlaylists(this, all);
                    Toast.makeText(this,
                            added ? R.string.local_playlist_added : R.string.local_playlist_exists,
                            Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton(R.string.local_playlist_new, (d, which) -> createPlaylist(video))
                .setNegativeButton(R.string.local_cancel, null)
                .show();
    }

    private void showPlaylist(String playlistId) {
        List<LocalLibrary.Playlist> all = LocalLibraryPrefs.playlists(this);
        final LocalLibrary.Playlist playlist = LocalLibrary.findPlaylist(all, playlistId);
        if (playlist == null) {
            showPlaylists();
            return;
        }
        Map<String, LocalVideo> byId = new HashMap<>();
        for (LocalVideo video : videos) {
            byId.put(video.id, video);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView note = UiKit.muted(this, getString(R.string.local_remove_ref_message));
        note.setPadding(0, 0, 0, dp(8));
        box.addView(note, UiKit.fullWidth(this));
        AlertDialog[] holder = new AlertDialog[1];
        final List<LocalVideo> playable = new ArrayList<>();
        if (playlist.entries.isEmpty()) {
            box.addView(UiKit.muted(this, getString(R.string.local_playlist_empty)),
                    UiKit.fullWidth(this));
        }
        for (final LocalLibrary.PlaylistEntry entry : playlist.entries) {
            final LocalVideo video = byId.get(entry.videoId);
            final boolean missing = video == null;
            final String title = video != null ? video.name
                    : (entry.name.isEmpty() ? entry.videoId : entry.name);
            final String subtitle = missing ? getString(R.string.local_missing_file)
                    : video.getDetail();
            if (!missing) {
                playable.add(video);
            }
            CheckedTextView row = UiKit.listItem(this, title, subtitle);
            row.setOnClickListener(v -> {
                if (missing) {
                    Toast.makeText(this, R.string.local_missing_file, Toast.LENGTH_SHORT).show();
                    return;
                }
                int index = -1;
                for (int i = 0; i < playable.size(); i++) {
                    if (playable.get(i) == video) {
                        index = i;
                        break;
                    }
                }
                if (index < 0) {
                    return;
                }
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
                playVideos(playable, index);
            });
            row.setOnLongClickListener(v -> {
                confirmRemoveFromPlaylist(playlistId, entry.videoId);
                return true;
            });
            LinearLayout.LayoutParams rowParams = UiKit.fullWidth(this);
            rowParams.bottomMargin = dp(6);
            box.addView(row, rowParams);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        AlertDialog dialog = UiKit.dialog(this)
                .setTitle(playlist.name)
                .setView(scroll)
                .setPositiveButton(R.string.local_done, null)
                .create();
        holder[0] = dialog;
        dialog.show();
    }

    private void confirmRemoveFromPlaylist(String playlistId, String videoId) {
        UiKit.dialog(this)
                .setTitle(R.string.local_remove_ref_title)
                .setMessage(R.string.local_remove_ref_message)
                .setPositiveButton(R.string.local_remove_ref_confirm, (d, which) -> {
                    List<LocalLibrary.Playlist> all = LocalLibraryPrefs.playlists(this);
                    LocalLibrary.Playlist playlist = LocalLibrary.findPlaylist(all, playlistId);
                    if (playlist != null) {
                        LocalLibrary.removeFromPlaylist(playlist, videoId);
                        LocalLibraryPrefs.savePlaylists(this, all);
                    }
                    showPlaylist(playlistId);
                })
                .setNegativeButton(R.string.local_cancel, null)
                .show();
    }

    // ---- Video actions and subtitles ----

    private void showVideoOptions(LocalVideo video) {
        LocalLibrary.Watch state = watch.get(video.id);
        if (state == null) {
            state = LocalLibrary.Watch.NONE;
        }
        final List<Integer> actions = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        actions.add(ACTION_PLAY);
        labels.add(getString(R.string.local_action_play));
        actions.add(ACTION_PLAYLIST);
        labels.add(getString(R.string.local_action_add_playlist));
        if (!video.subtitles.isEmpty()) {
            actions.add(ACTION_SUBTITLES);
            labels.add(getString(R.string.local_action_subtitles));
        }
        actions.add(ACTION_WATCH);
        labels.add(getString(state.watched
                ? R.string.local_action_mark_unwatched : R.string.local_action_mark_watched));
        final boolean watched = state.watched;
        UiKit.dialog(this)
                .setTitle(video.name)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (which < 0 || which >= actions.size()) {
                        return;
                    }
                    int action = actions.get(which);
                    if (action == ACTION_PLAY) {
                        playVideos(java.util.Collections.singletonList(video), 0);
                    } else if (action == ACTION_PLAYLIST) {
                        showAddToPlaylist(video);
                    } else if (action == ACTION_SUBTITLES) {
                        showSubtitleChoice(video);
                    } else {
                        toggleWatched(video, watched);
                    }
                })
                .show();
    }

    private void toggleWatched(LocalVideo video, boolean currentlyWatched) {
        try {
            MediaHistory history = new MediaHistory(this);
            String id = "local-" + video.id;
            if (currentlyWatched) {
                history.markUnwatched(id);
            } else {
                if (!watch.containsKey(video.id)) {
                    history.record(localItem(video), 1f);
                }
                history.markWatched(id);
            }
        } catch (Exception ignored) {
        }
        refreshWatch();
        applyView();
    }

    private void showSubtitleChoice(LocalVideo video) {
        String current = LocalLibraryPrefs.subtitleAssociation(this, video.id);
        List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.local_subtitle_auto));
        labels.add(getString(R.string.local_subtitle_off));
        int checked = current == null ? 0
                : (LocalLibrary.SUBTITLE_OFF.equals(current) ? 1 : 0);
        for (int i = 0; i < video.subtitles.size(); i++) {
            LocalVideo.Subtitle subtitle = video.subtitles.get(i);
            labels.add(subtitle.language.isEmpty() ? subtitle.name
                    : getString(R.string.local_subtitle_entry, subtitle.name,
                            subtitle.language.toUpperCase(java.util.Locale.ROOT)));
            if (current != null && current.equals(subtitle.uri)) {
                checked = i + 2;
            }
        }
        UiKit.dialog(this)
                .setTitle(R.string.local_subtitles_title)
                .setSingleChoiceItems(labels.toArray(new String[0]), checked, (d, which) -> {
                    if (which == 0) {
                        LocalLibraryPrefs.setSubtitleAssociation(this, video.id, null);
                    } else if (which == 1) {
                        LocalLibraryPrefs.setSubtitleAssociation(this, video.id,
                                LocalLibrary.SUBTITLE_OFF);
                    } else if (which - 2 >= 0 && which - 2 < video.subtitles.size()) {
                        LocalLibraryPrefs.setSubtitleAssociation(this, video.id,
                                video.subtitles.get(which - 2).uri);
                    }
                    d.dismiss();
                })
                .setNegativeButton(R.string.local_cancel, null)
                .show();
    }

    private void showSubtitlePrefs() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        CheckBox auto = UiKit.checkBox(this, getString(R.string.local_subtitles_auto_label));
        auto.setChecked(LocalLibraryPrefs.subtitleAuto(this));
        box.addView(auto, UiKit.fullWidth(this));
        TextView label = UiKit.muted(this, getString(R.string.local_subtitles_languages_label));
        label.setPadding(0, dp(8), 0, dp(4));
        box.addView(label, UiKit.fullWidth(this));
        EditText languages = UiKit.input(this,
                getString(R.string.local_subtitles_languages_hint), false);
        languages.setText(LocalLibrary.joinLanguages(LocalLibraryPrefs.subtitleLanguages(this)));
        box.addView(languages, UiKit.fullWidth(this));
        TextView note = UiKit.muted(this, getString(R.string.local_subtitles_note));
        note.setPadding(0, dp(8), 0, 0);
        box.addView(note, UiKit.fullWidth(this));
        UiKit.dialog(this)
                .setTitle(R.string.local_subtitles_title)
                .setView(box)
                .setPositiveButton(R.string.local_done, (d, which) -> {
                    LocalLibraryPrefs.setSubtitleAuto(this, auto.isChecked());
                    LocalLibraryPrefs.setSubtitleLanguages(this, languages.getText().toString());
                    applyView();
                })
                .setNegativeButton(R.string.local_cancel, null)
                .show();
    }

    private DeckItem localItem(LocalVideo video) {
        return new DeckItem("local-" + video.id, video.name, video.getDetail(),
                video.uri.toString(), DeckItem.Kind.LOCAL, null,
                LocalLibraryPrefs.subtitleConfigsFor(this, video));
    }

    private void playVideos(List<LocalVideo> queue, int index) {
        if (queue == null || queue.isEmpty() || index < 0 || index >= queue.size()) {
            return;
        }
        if (!CarConnectionState.isConnected(this)) {
            status.setText(R.string.car_not_connected_message);
            Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
            return;
        }
        client.connect(controller -> {
            if (!CarConnectionState.isConnected(LocalMediaActivity.this)) {
                status.setText(R.string.car_not_connected_message);
                Toast.makeText(LocalMediaActivity.this,
                        R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
                return;
            }
            List<MediaItem> items = new ArrayList<>(queue.size());
            for (LocalVideo video : queue) {
                items.add(localItem(video).toMediaItem());
            }
            controller.setMediaItems(items, index, 0L);
            controller.prepare();
            controller.play();
            CarSessionState.commandYouTube("if (window.player) player.pauseVideo();");
            CarSessionState.youtubeActive = false;
            CarSessionState.youtubeRequestGeneration++;
            CarSessionState.showPlayer = true;
            CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
            Toast.makeText(this, R.string.local_started, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private String safeError(Exception error) {
        String message = error.getMessage();
        return message == null || message.isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
