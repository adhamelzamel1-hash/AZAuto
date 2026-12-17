package org.adham.drivdeck;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.session.MediaController;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LocalMediaActivity extends LocaleActivity {
    private static final int PICK_FOLDER_REQUEST = 30;
    static final String EXTRA_PICK_FOLDER = "pick_folder";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<LocalVideo> videos = new ArrayList<>();

    private PlaybackClient client;
    private TextView status;
    private TextView folderLabel;
    private ListView list;
    private ArrayAdapter<LocalVideo> adapter;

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
        refresh.setOnClickListener(v -> loadVideos());
        headerCard.addView(refresh, UiKit.fullWidth(this));
        status = UiKit.text(this, "", 13, Theme.color(this, R.color.deck_accent), true);
        status.setPadding(0, dp(12), 0, 0);
        headerCard.addView(status, UiKit.fullWidth(this));
        content.addView(headerCard);

        list = new ListView(this);
        list.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        list.setClipToPadding(false);
        list.setPadding(dp(16), dp(4), dp(16), dp(24));
        list.setDivider(new android.graphics.drawable.ColorDrawable(
                Theme.color(this, R.color.deck_border)));
        list.setDividerHeight(dp(8));
        adapter = new ArrayAdapter<LocalVideo>(this, 0, videos) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = convertView instanceof CheckedTextView
                        ? (CheckedTextView) convertView
                        : UiKit.listItem(LocalMediaActivity.this, "", "");
                LocalVideo video = getItem(position);
                if (video != null) {
                    UiKit.bindListItem(row, video.name, video.getDetail());
                }
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < videos.size()) {
                playVideo(videos.get(position));
            }
        });
        screen.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(screen);
        UiKit.applySystemBarInsets(screen);
        updateFolderLabel();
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
            loadVideos();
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
            loadVideos();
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
            loadVideos();
        } catch (Exception error) {
            status.setText(getString(R.string.local_folder_access_failed));
        }
    }

    private void showAllVideos() {
        LocalMediaLibrary.useAllVideos(this);
        updateFolderLabel();
        requestVideoPermission();
        if (hasVideoPermission()) {
            loadVideos();
        }
    }

    private void updateFolderLabel() {
        folderLabel.setText(LocalMediaLibrary.getFolderLabel(this));
    }

    private void loadVideos() {
        boolean selectedFolder = LocalMediaLibrary.getSelectedFolder(this) != null;
        if (!selectedFolder && !hasVideoPermission()) {
            status.setText(R.string.local_permission_denied);
            return;
        }
        status.setText(R.string.local_loading);
        executor.execute(() -> {
            List<LocalVideo> loaded = new ArrayList<>();
            try {
                loaded.addAll(LocalMediaLibrary.load(this));
            } catch (Exception e) {
                handler.post(() -> status.setText(selectedFolder && e instanceof SecurityException
                        ? getString(R.string.local_folder_access_failed)
                        : getString(R.string.local_load_failed, safeError(e))));
                return;
            }
            handler.post(() -> {
                videos.clear();
                videos.addAll(loaded);
                adapter.notifyDataSetChanged();
                if (loaded.isEmpty()) {
                    status.setText(selectedFolder
                            ? R.string.local_folder_empty : R.string.local_empty);
                } else {
                    status.setText(getString(R.string.local_loaded, loaded.size()));
                }
            });
        });
    }

    private void playVideo(LocalVideo video) {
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
            DeckItem item = new DeckItem("local-" + video.id, video.name, video.getDetail(),
                    video.uri.toString(), DeckItem.Kind.LOCAL);
            controller.setMediaItem(item.toMediaItem(), true);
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
