package org.adham.drivdeck;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shelves the viewer names himself. A shelf holds identities only, so emptying one or deleting it
 * leaves the download, the favourite and the provider entry exactly where they were; only the list
 * goes away. Items are chosen from the watch history, which already spans live channels, movies,
 * episodes, videos on this phone and YouTube references.
 */
public final class CollectionsActivity extends LocaleActivity {
    private static final int[] SUGGESTIONS = new int[]{
            R.string.collections_family,
            R.string.collections_kids,
            R.string.collections_travel,
            R.string.collections_football,
            R.string.collections_educational,
            R.string.collections_watch_later,
            R.string.collections_music,
    };

    private LinearLayout shelves;
    private MediaHistory history;
    private PlaybackClient client;
    private android.app.AlertDialog shelfDialog;
    private Map<String, MediaHistory.Entry> known = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        history = new MediaHistory(this);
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

        root.addView(UiKit.header(this, getString(R.string.collections_title)));
        TextView note = UiKit.muted(this, getString(R.string.collections_note));
        note.setPadding(0, 0, 0, UiKit.dp(this, 14));
        root.addView(note, UiKit.fullWidth(this));

        LinearLayout suggested = new LinearLayout(this);
        suggested.setOrientation(LinearLayout.HORIZONTAL);
        suggested.setGravity(Gravity.CENTER_VERTICAL);
        for (int id : SUGGESTIONS) {
            TextView chip = chip(getString(id));
            chip.setOnClickListener(v -> create(id));
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipParams.setMarginEnd(UiKit.dp(this, 6));
            suggested.addView(chip, chipParams);
        }
        HorizontalScrollView suggestedScroll = new HorizontalScrollView(this);
        suggestedScroll.setHorizontalScrollBarEnabled(false);
        suggestedScroll.addView(suggested, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(suggestedScroll, UiKit.fullWidth(this));

        Button add = UiKit.button(this, getString(R.string.collections_new),
                UiKit.ButtonStyle.PRIMARY);
        add.setOnClickListener(v -> askName(null));
        LinearLayout.LayoutParams addParams = UiKit.fullWidth(this);
        addParams.topMargin = UiKit.dp(this, 14);
        root.addView(add, addParams);

        root.addView(UiKit.section(this, getString(R.string.collections_existing)));
        shelves = new LinearLayout(this);
        shelves.setOrientation(LinearLayout.VERTICAL);
        root.addView(shelves, UiKit.fullWidth(this));

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    @Override
    protected void onDestroy() {
        if (shelfDialog != null) {
            shelfDialog.dismiss();
            shelfDialog = null;
        }
        if (client != null) {
            client.release();
        }
        super.onDestroy();
    }

    private void draw() {
        shelves.removeAllViews();
        List<MediaCollections.Group> groups = LibraryPrefs.loadCollections(this);
        if (groups.isEmpty()) {
            TextView empty = UiKit.muted(this, getString(R.string.collections_empty));
            empty.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 4));
            shelves.addView(empty, UiKit.fullWidth(this));
            return;
        }
        for (MediaCollections.Group group : groups) {
            shelves.addView(shelfRow(group), UiKit.fullWidth(this));
        }
    }

    private View shelfRow(MediaCollections.Group group) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 8));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setClickable(true);
        texts.setFocusable(true);
        texts.setOnClickListener(v -> openShelf(group.id));
        TextView name = UiKit.text(this, group.name, 15,
                Theme.color(this, R.color.deck_text), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name, UiKit.fullWidth(this));
        TextView count = UiKit.text(this, String.format(Locale.US,
                getString(R.string.collections_count), group.keys.size()), 12,
                Theme.color(this, R.color.deck_muted), false);
        texts.addView(count, UiKit.fullWidth(this));
        line.addView(texts, UiKit.weighted(this));

        int surface = Theme.color(this, R.color.deck_surface_elevated);
        Button rename = UiKit.circleButton(this, "✎", 40, 17, surface,
                Theme.color(this, R.color.deck_text));
        rename.setContentDescription(getString(R.string.collections_rename));
        rename.setOnClickListener(v -> askName(group));
        line.addView(rename, buttonParams());

        Button delete = UiKit.circleButton(this, "✕", 40, 17, surface,
                Theme.color(this, R.color.deck_danger));
        delete.setContentDescription(getString(R.string.collections_delete));
        delete.setOnClickListener(v -> confirmDelete(group));
        line.addView(delete, buttonParams());
        return line;
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(UiKit.dp(this, 6));
        return params;
    }

    private void create(int label) {
        createNamed(getString(label));
    }

    private void createNamed(String value) {
        List<MediaCollections.Group> groups = LibraryPrefs.loadCollections(this);
        String id = MediaCollections.newId();
        List<MediaCollections.Group> next = MediaCollections.create(groups, id, value);
        if (MediaCollections.find(next, id) == null) {
            Toast.makeText(this, groups.size() >= MediaCollections.MAX_GROUPS
                    ? R.string.collections_full : R.string.collections_name_taken,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        save(next, null);
    }

    /** A name used twice is one shelf, not two, so the second request says so out loud. */
    private void askName(MediaCollections.Group existing) {
        EditText input = UiKit.input(this, getString(R.string.collections_name_hint), false);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        if (existing != null) {
            input.setText(existing.name);
            input.setSelection(input.getText().length());
        }
        UiKit.dialog(this)
                .setTitle(existing == null ? R.string.collections_new : R.string.collections_rename)
                .setView(input)
                .setNegativeButton(R.string.history_dismiss, null)
                .setPositiveButton(R.string.collections_save, (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (value.isEmpty()) {
                        return;
                    }
                    if (existing == null) {
                        createNamed(value);
                        return;
                    }
                    List<MediaCollections.Group> groups = LibraryPrefs.loadCollections(this);
                    List<MediaCollections.Group> next =
                            MediaCollections.rename(groups, existing.id, value);
                    MediaCollections.Group kept = MediaCollections.find(next, existing.id);
                    if (kept == null || !kept.name.equalsIgnoreCase(value)) {
                        Toast.makeText(this, R.string.collections_name_taken,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    save(next, null);
                })
                .show();
    }

    private void confirmDelete(MediaCollections.Group group) {
        UiKit.dialog(this)
                .setTitle(group.name)
                .setMessage(R.string.collections_delete_confirm)
                .setNegativeButton(R.string.history_dismiss, null)
                .setPositiveButton(R.string.collections_delete,
                        (dialog, which) -> save(MediaCollections.delete(
                                LibraryPrefs.loadCollections(this), group.id), null))
                .show();
    }

    /** The shelf opens as the list it holds; a row leaving it loses nothing outside the shelf. */
    private void openShelf(String groupId) {
        MediaCollections.Group group = MediaCollections.find(
                LibraryPrefs.loadCollections(this), groupId);
        if (group == null) {
            return;
        }
        if (shelfDialog != null) {
            shelfDialog.dismiss();
        }
        known = new HashMap<>();
        for (MediaHistory.Entry entry : history.load()) {
            if (!known.containsKey(entry.id)) {
                known.put(entry.id, entry);
            }
        }

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int padding = UiKit.dp(this, 18);
        body.setPadding(padding, padding, padding, padding);

        if (group.keys.isEmpty()) {
            body.addView(UiKit.muted(this, getString(R.string.collections_items_empty)),
                    UiKit.fullWidth(this));
        }
        for (int i = 0; i < group.keys.size(); i++) {
            body.addView(itemRow(group, i, group.keys.get(i)), UiKit.fullWidth(this));
        }

        Button add = UiKit.button(this, getString(R.string.collections_add),
                UiKit.ButtonStyle.SECONDARY);
        LinearLayout.LayoutParams addParams = UiKit.fullWidth(this);
        addParams.topMargin = UiKit.dp(this, 10);
        body.addView(add, addParams);

        shelfDialog = UiKit.dialog(this)
                .setTitle(group.name)
                .setView(body)
                .setNegativeButton(R.string.history_dismiss, null)
                .create();
        add.setOnClickListener(v -> {
            shelfDialog.dismiss();
            pickFromHistory(group.id);
        });
        shelfDialog.show();
    }

    /**
     * A row plays from the shelf it sits on, so the rest of the shelf is already queued behind it.
     * An identity the history no longer knows cannot be played, only taken out of the list.
     */
    private View itemRow(MediaCollections.Group group, int position, String key) {
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, UiKit.dp(this, 6), 0, UiKit.dp(this, 6));
        MediaHistory.Entry entry = known.get(key);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        if (entry != null) {
            texts.setClickable(true);
            texts.setFocusable(true);
            texts.setContentDescription(getString(R.string.collections_play));
            texts.setOnClickListener(v -> play(group, position));
        }
        TextView title = UiKit.text(this, entry == null ? key : entry.title, 14,
                Theme.color(this, R.color.deck_text), true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(title, UiKit.fullWidth(this));
        if (entry == null) {
            TextView gone = UiKit.text(this, getString(R.string.collections_missing), 12,
                    Theme.color(this, R.color.deck_muted), false);
            texts.addView(gone, UiKit.fullWidth(this));
        } else if (entry.subtitle != null && !entry.subtitle.isEmpty()) {
            TextView subtitle = UiKit.text(this, entry.subtitle, 12,
                    Theme.color(this, R.color.deck_muted), false);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(subtitle, UiKit.fullWidth(this));
        }
        line.addView(texts, UiKit.weighted(this));

        if (entry != null) {
            Button play = UiKit.circleButton(this, "▶", 40, 17,
                    Theme.color(this, R.color.deck_surface_elevated),
                    Theme.color(this, R.color.deck_accent));
            play.setContentDescription(getString(R.string.collections_play));
            play.setOnClickListener(v -> play(group, position));
            line.addView(play, buttonParams());
        }

        Button leave = UiKit.circleButton(this, "✕", 40, 17,
                Theme.color(this, R.color.deck_surface_elevated),
                Theme.color(this, R.color.deck_danger));
        leave.setContentDescription(getString(R.string.collections_remove_item));
        leave.setOnClickListener(v -> save(
                MediaCollections.removeKey(LibraryPrefs.loadCollections(this), group.id, key),
                group.id));
        line.addView(leave, buttonParams());
        return line;
    }

    /** Plays the whole shelf starting where the viewer tapped; nothing else is changed. */
    private void play(MediaCollections.Group group, int position) {
        if (!CarConnectionState.isConnected(this)) {
            Toast.makeText(this, R.string.car_not_connected_message, Toast.LENGTH_LONG).show();
            return;
        }
        List<DeckItem> queue = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < group.keys.size(); i++) {
            MediaHistory.Entry entry = known.get(group.keys.get(i));
            if (entry == null) {
                continue;
            }
            if (i == position) {
                start = queue.size();
            }
            queue.add(entry.toDeckItem());
        }
        if (queue.isEmpty()) {
            return;
        }
        final int index = start;
        client.connect(controller -> {
            if (!CarConnectionState.isConnected(CollectionsActivity.this)) {
                Toast.makeText(CollectionsActivity.this, R.string.car_not_connected_message,
                        Toast.LENGTH_LONG).show();
                return;
            }
            List<androidx.media3.common.MediaItem> items = new ArrayList<>();
            for (DeckItem item : queue) {
                items.add(item.toMediaItem());
            }
            controller.setMediaItems(items, index, 0);
            controller.prepare();
            controller.play();
            CarSessionState.commandYouTube("if (window.player) player.pauseVideo();");
            CarSessionState.youtubeActive = false;
            CarSessionState.youtubeRequestGeneration++;
            CarSessionState.showPlayer = true;
            CarSessionState.lastCarMessage = getString(R.string.car_player_opened);
            Toast.makeText(this, R.string.collections_started, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void pickFromHistory(String groupId) {
        List<MediaCollections.Group> groups = LibraryPrefs.loadCollections(this);
        List<String> ids = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (MediaHistory.Entry entry : history.load()) {
            if (entry == null || MediaCollections.holds(groups, groupId, entry.id)) {
                continue;
            }
            ids.add(entry.id);
            labels.add(entry.title);
        }
        if (ids.isEmpty()) {
            Toast.makeText(this, R.string.collections_nothing_to_add, Toast.LENGTH_SHORT).show();
            return;
        }
        boolean[] checked = new boolean[ids.size()];
        UiKit.dialog(this)
                .setTitle(R.string.collections_add)
                .setMultiChoiceItems(labels.toArray(new String[0]), checked,
                        (dialog, which, isChecked) -> checked[which] = isChecked)
                .setNegativeButton(R.string.history_dismiss, null)
                .setPositiveButton(R.string.collections_save, (dialog, which) -> {
                    List<MediaCollections.Group> next = LibraryPrefs.loadCollections(this);
                    for (int i = 0; i < ids.size(); i++) {
                        if (checked[i]) {
                            next = MediaCollections.addKey(next, groupId, ids.get(i));
                        }
                    }
                    save(next, groupId);
                })
                .show();
    }

    private void save(List<MediaCollections.Group> groups, String reopen) {
        if (shelfDialog != null) {
            shelfDialog.dismiss();
            shelfDialog = null;
        }
        LibraryPrefs.saveCollections(this, groups);
        draw();
        if (reopen != null && MediaCollections.find(groups, reopen) != null) {
            openShelf(reopen);
        }
    }

    private TextView chip(String label) {
        int tint = Theme.color(this, R.color.deck_accent);
        TextView chip = UiKit.text(this, label, 13, tint, true);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(UiKit.dp(this, 40));
        chip.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6),
                UiKit.dp(this, 12), UiKit.dp(this, 6));
        chip.setBackground(UiKit.ripple(UiKit.withAlpha(tint, 26),
                Theme.color(this, R.color.deck_border), UiKit.dp(this, 12), tint,
                UiKit.dp(this, 1)));
        return chip;
    }
}
