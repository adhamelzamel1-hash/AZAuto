package org.adham.drivdeck;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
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
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LocalMediaActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<LocalVideo> videos = new ArrayList<>();

    private PlaybackClient client;
    private TextView status;
    private ListView list;
    private ArrayAdapter<LocalVideo> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        client = new PlaybackClient(this);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(getColor(R.color.deck_background));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), 0);
        screen.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(UiKit.eyebrow(this, "AZAUTO"));
        content.addView(UiKit.title(this, getString(R.string.local_title)));

        LinearLayout headerCard = UiKit.card(this);
        TextView note = UiKit.muted(this, getString(R.string.local_note));
        note.setPadding(0, 0, 0, dp(12));
        headerCard.addView(note, UiKit.fullWidth(this));
        Button refresh = UiKit.button(this, getString(R.string.local_refresh),
                UiKit.ButtonStyle.SECONDARY);
        refresh.setOnClickListener(v -> loadVideos());
        headerCard.addView(refresh, UiKit.fullWidth(this));
        status = UiKit.status(this, "");
        status.setPadding(0, dp(12), 0, 0);
        headerCard.addView(status, UiKit.fullWidth(this));
        content.addView(headerCard);

        list = new ListView(this);
        list.setBackgroundColor(getColor(R.color.deck_background));
        list.setClipToPadding(false);
        list.setPadding(dp(16), dp(4), dp(16), dp(24));
        list.setDivider(new android.graphics.drawable.ColorDrawable(
                getColor(R.color.deck_border)));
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
        requestVideoPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasVideoPermission()) {
            loadVideos();
        }
    }

    @Override
    protected void onDestroy() {
        if (client != null) {
            client.release();
        }
        executor.shutdown();
        super.onDestroy();
    }

    private boolean hasVideoPermission() {
        String permission = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestVideoPermission() {
        if (hasVideoPermission()) {
            return;
        }
        String permission = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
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

    private void loadVideos() {
        status.setText(R.string.local_loading);
        executor.execute(() -> {
            List<LocalVideo> loaded = new ArrayList<>();
            String[] projection = {
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_MODIFIED
            };
            try (Cursor cursor = getContentResolver().query(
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
            } catch (Exception e) {
                handler.post(() -> status.setText(getString(R.string.local_load_failed,
                        safeError(e))));
                return;
            }
            handler.post(() -> {
                videos.clear();
                videos.addAll(loaded);
                adapter.notifyDataSetChanged();
                if (loaded.isEmpty()) {
                    status.setText(R.string.local_empty);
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

        @Override
        public String toString() {
            return name;
        }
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
