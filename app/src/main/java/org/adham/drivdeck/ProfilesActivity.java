package org.adham.drivdeck;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Optional personalization profiles: the built-in Default plus any named bundles of the choices
 * already found across the app. Nothing changes until a profile is applied, and profiles hold no
 * provider credentials.
 */
public final class ProfilesActivity extends LocaleActivity {
    private static final int REQ_EXPORT = 4201;
    private static final int REQ_IMPORT = 4202;
    private static final String STATE_SCROLL = "profiles_scroll";

    private ScrollView scroll;
    private int restoreScroll;
    private String pendingExport;

    private int dp(int value) {
        return UiKit.dp(this, value);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            restoreScroll = savedInstanceState.getInt(STATE_SCROLL, 0);
        }
        scroll = new ScrollView(this);
        scroll.setBackground(UiKit.appBackground(this));
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(UiKit.header(this, getString(R.string.profiles_title)));
        TextView note = UiKit.muted(this, getString(R.string.profiles_note));
        note.setPadding(0, 0, 0, dp(14));
        root.addView(note, UiKit.fullWidth(this));

        buildProfilesCard(root);
        buildBackupCard(root);

        setContentView(scroll);
        scroll.post(() -> scroll.scrollTo(0, restoreScroll));
        UiKit.applySystemBarInsets(scroll);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (scroll != null) {
            outState.putInt(STATE_SCROLL, scroll.getScrollY());
        }
    }

    private void changed() {
        Theme.bumpGeneration();
        recreate();
    }

    private void toast(int messageRes) {
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show();
    }

    private void toastSaveResult(int result) {
        if (result == PersonalizationProfiles.OK) {
            toast(R.string.profiles_saved);
        } else if (result == PersonalizationProfiles.FULL) {
            toast(R.string.profiles_full);
        } else if (result == PersonalizationProfiles.EXISTS) {
            toast(R.string.profiles_exists);
        } else {
            toast(R.string.profiles_bad_name);
        }
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.bottomMargin = dp(12);
        return params;
    }

    private void addWithTop(LinearLayout card, View view, int topDp) {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.topMargin = dp(topDp);
        card.addView(view, params);
    }

    // ── the profiles card ─────────────────────────────────────────────────────────────────────

    private void buildProfilesCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.profiles_section_saved)),
                UiKit.fullWidth(this));

        Button save = UiKit.button(this, getString(R.string.profiles_save),
                UiKit.ButtonStyle.SECONDARY);
        save.setOnClickListener(v -> promptText(R.string.profiles_name_dialog, "",
                getString(R.string.profiles_name_hint), typed -> {
                    int result = PersonalizationProfiles.saveCurrent(this, typed);
                    if (result == PersonalizationProfiles.OK) {
                        changed();
                    }
                    toastSaveResult(result);
                }));
        addWithTop(card, save, 10);

        addWithTop(card, UiKit.divider(this), 12);
        TextView defaultName = UiKit.text(this,
                getString(R.string.profiles_default_name), 15,
                Theme.color(this, R.color.deck_text), true);
        defaultName.setSingleLine(true);
        defaultName.setEllipsize(TextUtils.TruncateAt.END);
        addWithTop(card, defaultName, 12);
        addWithTop(card, UiKit.muted(this, getString(R.string.profiles_default_note)), 4);

        LinearLayout defaultFirst = UiKit.row(this);
        Button applyDefault = smallButton(R.string.profiles_apply, UiKit.ButtonStyle.PRIMARY);
        applyDefault.setOnClickListener(v -> apply(PersonalizationProfiles.BUILT_IN_NAME));
        Button duplicateDefault = smallButton(R.string.profiles_duplicate,
                UiKit.ButtonStyle.SECONDARY);
        duplicateDefault.setOnClickListener(v -> duplicate(PersonalizationProfiles.BUILT_IN_NAME));
        defaultFirst.addView(applyDefault, UiKit.weighted(this));
        LinearLayout.LayoutParams gapOne = UiKit.weighted(this);
        gapOne.setMarginStart(dp(8));
        defaultFirst.addView(duplicateDefault, gapOne);
        Button exportDefault = smallButton(R.string.profiles_export,
                UiKit.ButtonStyle.SECONDARY);
        exportDefault.setOnClickListener(v -> export(PersonalizationProfiles.BUILT_IN_NAME));
        LinearLayout.LayoutParams gapTwo = UiKit.weighted(this);
        gapTwo.setMarginStart(dp(8));
        defaultFirst.addView(exportDefault, gapTwo);
        addWithTop(card, defaultFirst, 8);

        List<PersonalizationProfiles.Profile> profiles = PersonalizationProfiles.profiles(this);
        for (PersonalizationProfiles.Profile profile : profiles) {
            addWithTop(card, UiKit.divider(this), 12);
            TextView name = UiKit.text(this, profile.name, 15,
                    Theme.color(this, R.color.deck_text), true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            addWithTop(card, name, 12);

            LinearLayout first = UiKit.row(this);
            Button apply = smallButton(R.string.profiles_apply, UiKit.ButtonStyle.PRIMARY);
            apply.setOnClickListener(v -> apply(profile.name));
            Button rename = smallButton(R.string.profiles_rename,
                    UiKit.ButtonStyle.SECONDARY);
            rename.setOnClickListener(v -> promptText(R.string.profiles_rename, profile.name,
                    getString(R.string.profiles_name_hint), typed -> {
                        int result = PersonalizationProfiles.renameProfile(this,
                                profile.name, typed);
                        if (result == PersonalizationProfiles.OK) {
                            changed();
                            toast(R.string.profiles_renamed);
                        } else {
                            toastSaveResult(result);
                        }
                    }));
            first.addView(apply, UiKit.weighted(this));
            LinearLayout.LayoutParams gap = UiKit.weighted(this);
            gap.setMarginStart(dp(8));
            first.addView(rename, gap);
            addWithTop(card, first, 8);

            LinearLayout second = UiKit.row(this);
            Button duplicate = smallButton(R.string.profiles_duplicate,
                    UiKit.ButtonStyle.SECONDARY);
            duplicate.setOnClickListener(v -> duplicate(profile.name));
            Button export = smallButton(R.string.profiles_export,
                    UiKit.ButtonStyle.SECONDARY);
            export.setOnClickListener(v -> export(profile.name));
            second.addView(duplicate, UiKit.weighted(this));
            LinearLayout.LayoutParams gapSecond = UiKit.weighted(this);
            gapSecond.setMarginStart(dp(8));
            second.addView(export, gapSecond);
            addWithTop(card, second, 8);

            Button delete = smallButton(R.string.profiles_delete, UiKit.ButtonStyle.DANGER);
            delete.setOnClickListener(v -> UiKit.dialog(this)
                    .setTitle(R.string.profiles_delete_title)
                    .setMessage(getString(R.string.profiles_delete_message, profile.name))
                    .setNegativeButton(R.string.profiles_cancel, null)
                    .setPositiveButton(R.string.profiles_delete_yes, (dialog, which) -> {
                        PersonalizationProfiles.deleteProfile(this, profile.name);
                        changed();
                    })
                    .show());
            addWithTop(card, delete, 8);
        }
        root.addView(card, cardParams());
    }

    private void apply(String name) {
        if (PersonalizationProfiles.applyProfile(this, name)) {
            toast(R.string.profiles_applied);
            changed();
        } else {
            toast(R.string.profiles_missing);
        }
    }

    private void duplicate(String from) {
        String suggestion = PersonalizationProfiles.freeName(this,
                from + getString(R.string.profiles_copy_suffix));
        promptText(R.string.profiles_duplicate, suggestion,
                getString(R.string.profiles_name_hint), typed -> {
                    int result = PersonalizationProfiles.duplicateProfile(this, from, typed);
                    if (result == PersonalizationProfiles.OK) {
                        changed();
                    }
                    toastSaveResult(result);
                });
    }

    private Button smallButton(int labelRes, UiKit.ButtonStyle style) {
        Button button = UiKit.button(this, getString(labelRes), style);
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setMinHeight(dp(44));
        button.setMinWidth(0);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        return button;
    }

    // ── backup card ───────────────────────────────────────────────────────────────────────────

    private void buildBackupCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.profiles_section_backup)),
                UiKit.fullWidth(this));
        addWithTop(card, UiKit.muted(this, getString(R.string.profiles_backup_note)), 8);
        Button importButton = UiKit.button(this, getString(R.string.profiles_import),
                UiKit.ButtonStyle.SECONDARY);
        importButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            try {
                startActivityForResult(intent, REQ_IMPORT);
            } catch (Exception unavailable) {
                toast(R.string.profiles_import_invalid);
            }
        });
        addWithTop(card, importButton, 10);
        root.addView(card, cardParams());
    }

    private void export(String name) {
        String document = PersonalizationProfiles.encodeExport(this, name);
        if (document == null) {
            toast(R.string.profiles_missing);
            return;
        }
        pendingExport = document;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "azauto-profile-"
                + fileSlug(PersonalizationProfiles.isBuiltIn(name)
                ? PersonalizationProfiles.BUILT_IN_NAME : name) + ".json");
        try {
            startActivityForResult(intent, REQ_EXPORT);
        } catch (Exception unavailable) {
            pendingExport = null;
            toast(R.string.profiles_export_failed);
        }
    }

    private static String fileSlug(String name) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length() && out.length() < 32; i++) {
            char c = name.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')) {
                out.append(Character.toLowerCase(c));
            } else if (out.length() > 0 && out.charAt(out.length() - 1) != '-') {
                out.append('-');
            }
        }
        String slug = out.toString();
        while (slug.endsWith("-")) {
            slug = slug.substring(0, slug.length() - 1);
        }
        return slug.isEmpty() ? "profile" : slug;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == REQ_EXPORT) {
                pendingExport = null;
            }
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
                toast(R.string.profiles_exported);
            } catch (Exception failed) {
                toast(R.string.profiles_export_failed);
            }
        } else if (requestCode == REQ_IMPORT) {
            String text;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                text = AppearancePrefs.readSmallText(in);
            } catch (Exception failed) {
                text = null;
            }
            PersonalizationProfiles.Profile imported = PersonalizationProfiles.parseExport(text);
            if (imported == null) {
                toast(R.string.profiles_import_invalid);
                return;
            }
            String base = imported.name.isEmpty()
                    ? getString(R.string.profiles_import_fallback) : imported.name;
            String suggestion = PersonalizationProfiles.freeName(this, base);
            if (suggestion.isEmpty()) {
                suggestion = base;
            }
            promptText(R.string.profiles_import_name, suggestion,
                    getString(R.string.profiles_name_hint), typed -> {
                        int result = PersonalizationProfiles.saveNamed(this, typed,
                                imported.settings);
                        if (result == PersonalizationProfiles.OK) {
                            changed();
                            toast(R.string.profiles_imported);
                        } else {
                            toastSaveResult(result);
                        }
                    });
        }
    }

    // ── dialog text input ─────────────────────────────────────────────────────────────────────

    private void promptText(int titleRes, String initial, String hint,
                            java.util.function.Consumer<String> onOk) {
        EditText input = UiKit.input(this, hint, false);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setText(initial);
        input.setSelection(input.getText().length());
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        UiKit.dialog(this)
                .setTitle(titleRes)
                .setView(box)
                .setNegativeButton(R.string.profiles_cancel, null)
                .setPositiveButton(R.string.playback_language_save, (dialog, which) -> {
                    String typed = input.getText() == null ? "" : input.getText().toString();
                    onOk.accept(typed);
                })
                .show();
    }
}
