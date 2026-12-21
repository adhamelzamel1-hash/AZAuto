package org.adham.drivdeck;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Local backup and restore: export a plain or passphrase-encrypted file through the system file
 * picker, preview a chosen backup, pick sections, merge or replace with confirmation. Nothing is
 * written until the file has been validated and the user confirms.
 */
public final class BackupActivity extends LocaleActivity {
    private static final int REQ_EXPORT = 4401;
    private static final int REQ_IMPORT = 4402;

    private final Handler main = new Handler(Looper.getMainLooper());
    private EditText passphrase;
    private Button exportButton;
    private Button importButton;
    private boolean busy;
    private String pendingExport;

    private int dp(int value) {
        return UiKit.dp(this, value);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.backup_title)));
        TextView note = UiKit.muted(this, getString(R.string.backup_note));
        note.setPadding(0, 0, 0, dp(14));
        root.addView(note, UiKit.fullWidth(this));

        buildExportCard(root);
        buildImportCard(root);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
    }

    private void buildExportCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.backup_export_title)),
                UiKit.fullWidth(this));
        TextView note = UiKit.muted(this, getString(R.string.backup_export_note));
        note.setPadding(0, dp(8), 0, 0);
        card.addView(note, UiKit.fullWidth(this));

        passphrase = UiKit.input(this, getString(R.string.backup_passphrase_hint), true);
        LinearLayout.LayoutParams passParams = UiKit.fullWidth(this);
        passParams.topMargin = dp(12);
        card.addView(passphrase, passParams);

        TextView passNote = UiKit.muted(this, getString(R.string.backup_passphrase_note));
        passNote.setPadding(0, dp(6), 0, 0);
        card.addView(passNote, UiKit.fullWidth(this));

        exportButton = UiKit.button(this, getString(R.string.backup_export_action),
                UiKit.ButtonStyle.PRIMARY);
        exportButton.setOnClickListener(v -> startExport());
        LinearLayout.LayoutParams exportParams = UiKit.fullWidth(this);
        exportParams.topMargin = dp(12);
        card.addView(exportButton, exportParams);

        root.addView(card, UiKit.fullWidth(this));
    }

    private void buildImportCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.backup_import_title)),
                UiKit.fullWidth(this));
        TextView note = UiKit.muted(this, getString(R.string.backup_import_note));
        note.setPadding(0, dp(8), 0, 0);
        card.addView(note, UiKit.fullWidth(this));

        importButton = UiKit.button(this, getString(R.string.backup_import_action),
                UiKit.ButtonStyle.SECONDARY);
        importButton.setOnClickListener(v -> pickBackupFile());
        LinearLayout.LayoutParams importParams = UiKit.fullWidth(this);
        importParams.topMargin = dp(12);
        card.addView(importButton, importParams);

        LinearLayout.LayoutParams cardParams = UiKit.fullWidth(this);
        cardParams.topMargin = dp(14);
        root.addView(card, cardParams);
    }

    // ── export ───────────────────────────────────────────────────────────────────────────────

    private void startExport() {
        if (busy) {
            return;
        }
        String typed = passphrase.getText() == null ? "" : passphrase.getText().toString();
        final String pass = typed.trim();
        setBusy(true);
        Thread thread = new Thread(() -> {
            String document = null;
            try {
                document = BackupStore.export(this, pass);
            } catch (Exception ignored) {
            }
            final String result = document;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                if (result == null) {
                    toast(R.string.backup_export_failed);
                    return;
                }
                pendingExport = result;
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
                        .format(new Date());
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                intent.putExtra(Intent.EXTRA_TITLE, "azauto-backup-" + stamp
                        + (pass.isEmpty() ? "" : "-encrypted") + ".json");
                try {
                    startActivityForResult(intent, REQ_EXPORT);
                } catch (Exception unavailable) {
                    pendingExport = null;
                    toast(R.string.backup_write_failed);
                }
            });
        }, "backup-export");
        thread.setDaemon(true);
        thread.start();
    }

    // ── import ───────────────────────────────────────────────────────────────────────────────

    private void pickBackupFile() {
        if (busy) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_IMPORT);
        } catch (Exception unavailable) {
            toast(R.string.backup_import_invalid);
        }
    }

    private void handleImportText(String text) {
        BackupFormat.Header header;
        try {
            header = BackupFormat.inspect(text);
        } catch (BackupFormat.InvalidBackupException invalid) {
            showImportError(invalid.reason);
            return;
        }
        if (header.encrypted) {
            askPassphrase(text);
        } else {
            openBackup(text, null);
        }
    }

    private void askPassphrase(String text) {
        EditText input = UiKit.input(this, getString(R.string.backup_passphrase_hint), true);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        UiKit.dialog(this)
                .setTitle(R.string.backup_ask_passphrase_title)
                .setView(box)
                .setNegativeButton(R.string.backup_cancel, null)
                .setPositiveButton(R.string.backup_unlock, (dialog, which) -> {
                    String typed = input.getText() == null ? ""
                            : input.getText().toString();
                    if (typed.isEmpty()) {
                        toast(R.string.backup_passphrase_required);
                        return;
                    }
                    openBackup(text, typed);
                })
                .show();
    }

    private void openBackup(String text, String passphraseText) {
        JSONObject sections;
        BackupFormat.Header header;
        try {
            sections = BackupFormat.sections(text, passphraseText);
            header = BackupFormat.inspect(text);
        } catch (BackupFormat.InvalidBackupException invalid) {
            showImportError(invalid.reason);
            return;
        }
        showPreview(header, sections);
    }

    private void showImportError(int reason) {
        int message;
        if (reason == BackupFormat.ERR_NEWER_VERSION) {
            message = R.string.backup_error_newer;
        } else if (reason == BackupFormat.ERR_PASSPHRASE_REQUIRED) {
            message = R.string.backup_passphrase_required;
        } else if (reason == BackupFormat.ERR_WRONG_PASSPHRASE) {
            message = R.string.backup_error_passphrase;
        } else if (reason == BackupFormat.ERR_CORRUPT) {
            message = R.string.backup_error_corrupt;
        } else {
            message = R.string.backup_error_invalid;
        }
        UiKit.dialog(this)
                .setTitle(R.string.backup_error_title)
                .setMessage(message)
                .setPositiveButton(R.string.backup_cancel, null)
                .show();
    }

    // ── preview and restore ──────────────────────────────────────────────────────────────────

    private void showPreview(BackupFormat.Header header, final JSONObject sections) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), 0);

        String when = DiagnosticsReport.formatTimestamp(header.createdAt);
        if (when.isEmpty()) {
            when = "—";
        }
        TextView title = UiKit.text(this, getString(R.string.backup_preview_title, when), 15,
                Theme.color(this, R.color.deck_text), true);
        box.addView(title, UiKit.fullWidth(this));
        String kind = getString(header.encrypted ? R.string.backup_kind_encrypted
                : R.string.backup_kind_plain);
        TextView summary = UiKit.muted(this, getString(R.string.backup_preview_summary, kind,
                header.app.isEmpty() ? "AZAuto" : header.app));
        summary.setPadding(0, dp(2), 0, dp(10));
        box.addView(summary, UiKit.fullWidth(this));

        TextView pick = UiKit.muted(this, getString(R.string.backup_preview_pick));
        pick.setPadding(0, 0, 0, dp(4));
        box.addView(pick, UiKit.fullWidth(this));

        final List<String> sectionIds = new ArrayList<>();
        final List<CheckBox> boxes = new ArrayList<>();
        for (final String id : BackupFormat.SECTIONS) {
            if (!sections.has(id)) {
                continue;
            }
            int count = BackupFormat.count(id, sections.opt(id));
            CheckBox check = UiKit.checkBox(this, getString(sectionLabel(id)) + " (" + count + ")");
            check.setChecked(true);
            check.setGravity(Gravity.CENTER_VERTICAL);
            check.setPadding(0, 0, dp(8), 0);
            check.setMinHeight(dp(48));
            check.setTextColor(Theme.color(this, R.color.deck_text));
            check.setButtonTintList(ColorStateList.valueOf(
                    Theme.color(this, R.color.deck_accent)));
            boxes.add(check);
            sectionIds.add(id);
            box.addView(check, UiKit.fullWidth(this));
        }

        TextView modeTitle = UiKit.muted(this, getString(R.string.backup_mode_title));
        modeTitle.setPadding(0, dp(10), 0, dp(2));
        box.addView(modeTitle, UiKit.fullWidth(this));

        RadioGroup mode = new RadioGroup(this);
        mode.setOrientation(RadioGroup.VERTICAL);
        final RadioButton merge = new RadioButton(this);
        merge.setId(View.generateViewId());
        merge.setText(R.string.backup_mode_merge);
        final RadioButton replace = new RadioButton(this);
        replace.setId(View.generateViewId());
        replace.setText(R.string.backup_mode_replace);
        for (RadioButton radio : new RadioButton[]{merge, replace}) {
            radio.setTextColor(Theme.color(this, R.color.deck_text));
            UiKit.sp(radio, 14);
            radio.setMinHeight(dp(48));
            radio.setButtonTintList(ColorStateList.valueOf(
                    Theme.color(this, R.color.deck_accent)));
            mode.addView(radio);
        }
        merge.setChecked(true);
        box.addView(mode, UiKit.fullWidth(this));

        UiKit.dialog(this)
                .setTitle(R.string.backup_restore_action)
                .setView(box)
                .setNegativeButton(R.string.backup_cancel, null)
                .setPositiveButton(R.string.backup_restore_action, (dialog, which) -> {
                    List<String> picked = new ArrayList<>();
                    for (int i = 0; i < boxes.size(); i++) {
                        if (boxes.get(i).isChecked()) {
                            picked.add(sectionIds.get(i));
                        }
                    }
                    if (picked.isEmpty()) {
                        toast(R.string.backup_select_section);
                        return;
                    }
                    boolean replaceMode = mode.getCheckedRadioButtonId() == replace.getId();
                    if (replaceMode) {
                        confirmReplace(sections, picked, header.encrypted);
                    } else {
                        runRestore(sections, picked, false, header.encrypted);
                    }
                })
                .show();
    }

    private void confirmReplace(final JSONObject sections, final List<String> picked,
                                final boolean encrypted) {
        UiKit.dialog(this)
                .setTitle(R.string.backup_replace_title)
                .setMessage(R.string.backup_replace_message)
                .setNegativeButton(R.string.backup_cancel, null)
                .setPositiveButton(R.string.backup_replace_confirm,
                        (dialog, which) -> runRestore(sections, picked, true, encrypted))
                .show();
    }

    private void runRestore(final JSONObject sections, final List<String> picked,
                            final boolean replace, final boolean encrypted) {
        if (busy) {
            return;
        }
        setBusy(true);
        Thread thread = new Thread(() -> {
            final boolean ok = BackupStore.restore(this, sections, picked, replace, encrypted);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setBusy(false);
                toast(ok ? R.string.backup_restored : R.string.backup_restore_failed);
            });
        }, "backup-restore");
        thread.setDaemon(true);
        thread.start();
    }

    private int sectionLabel(String id) {
        switch (id) {
            case BackupFormat.GENERAL:
                return R.string.backup_section_general;
            case BackupFormat.APPEARANCE:
                return R.string.backup_section_appearance;
            case BackupFormat.PROFILES:
                return R.string.backup_section_profiles;
            case BackupFormat.WEATHER:
                return R.string.backup_section_weather;
            case BackupFormat.NEWS:
                return R.string.backup_section_news;
            case BackupFormat.HOME:
                return R.string.backup_section_home;
            case BackupFormat.LIBRARY:
                return R.string.backup_section_library;
            case BackupFormat.FAV_GROUPS:
                return R.string.backup_section_favgroups;
            case BackupFormat.COLLECTIONS:
                return R.string.backup_section_collections;
            case BackupFormat.FAVOURITES:
                return R.string.backup_section_favourites;
            case BackupFormat.HISTORY:
                return R.string.backup_section_history;
            default:
                return R.string.backup_section_providers;
        }
    }

    // ── result handling ──────────────────────────────────────────────────────────────────────

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_EXPORT && resultCode != RESULT_OK) {
            pendingExport = null;
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT) {
            String document = pendingExport;
            pendingExport = null;
            if (document == null) {
                return;
            }
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new java.io.IOException("no stream");
                }
                out.write(document.getBytes(StandardCharsets.UTF_8));
                out.flush();
                toast(R.string.backup_exported);
            } catch (Exception failed) {
                toast(R.string.backup_write_failed);
            }
        } else if (requestCode == REQ_IMPORT) {
            String text;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                text = BackupFormat.readText(in, BackupFormat.MAX_BYTES);
            } catch (Exception failed) {
                text = null;
            }
            if (text == null) {
                toast(R.string.backup_import_invalid);
                return;
            }
            handleImportText(text);
        }
    }

    private void setBusy(boolean value) {
        busy = value;
        UiKit.setEnabled(exportButton, !value);
        UiKit.setEnabled(importButton, !value);
    }

    private void toast(int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
