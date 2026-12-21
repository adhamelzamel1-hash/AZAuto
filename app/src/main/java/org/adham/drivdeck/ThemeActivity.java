package org.adham.drivdeck;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
import java.util.List;

/**
 * The existing Appearance screen: the day/night choice first, then optional phone-only looks
 * (palette, accent, opacity, text size, motion, wallpaper), saved looks and export/import.
 * Nothing here is pre-selected; an install that never opens this screen looks exactly as before.
 */
public final class ThemeActivity extends LocaleActivity {
    private static final int REQ_WALLPAPER = 4101;
    private static final int REQ_EXPORT = 4102;
    private static final int REQ_IMPORT = 4103;
    private static final String STATE_SCROLL = "appearance_scroll";

    private ScrollView scroll;
    private int restoreScroll;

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

        root.addView(UiKit.header(this, getString(R.string.theme_title)));
        TextView note = UiKit.muted(this, getString(R.string.theme_note));
        note.setPadding(0, 0, 0, dp(14));
        root.addView(note, UiKit.fullWidth(this));

        LinearLayout card = UiKit.card(this);
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        addOption(group, Theme.AUTO, getString(R.string.theme_mode_auto));
        addOption(group, Theme.DAY, getString(R.string.theme_mode_day));
        addOption(group, Theme.NIGHT, getString(R.string.theme_mode_night));
        String current = Theme.mode(this);
        int index = Theme.DAY.equals(current) ? 1 : Theme.NIGHT.equals(current) ? 2 : 0;
        group.check(group.getChildAt(index).getId());
        group.setOnCheckedChangeListener((radioGroup, checkedId) -> {
            View child = radioGroup.findViewById(checkedId);
            String mode = (String) child.getTag();
            if (!mode.equals(Theme.mode(this))) {
                Theme.setMode(this, mode);
                recreate();
            }
        });
        card.addView(group, UiKit.fullWidth(this));
        root.addView(card);

        buildColorsCard(root);
        buildReadabilityCard(root);
        buildMotionCard(root);
        buildWallpaperCard(root);
        buildProfilesCard(root);
        buildBackupCard(root);
        buildReset(root);

        setContentView(scroll);
        UiKit.applySystemBarInsets(scroll);
        if (restoreScroll > 0) {
            scroll.post(() -> scroll.scrollTo(0, restoreScroll));
        }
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

    private void addOption(RadioGroup group, String mode, String label) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setTag(mode);
        button.setText(label);
        UiKit.sp(button, 18);
        button.setTextColor(Theme.color(this, R.color.deck_text));
        button.setMinHeight(dp(56));
        button.setPadding(dp(8), dp(12), dp(8), dp(12));
        button.setButtonTintList(android.content.res.ColorStateList.valueOf(
                Theme.color(this, R.color.deck_accent)));
        group.addView(button, new RadioGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.bottomMargin = dp(12);
        return params;
    }

    private TextView caption(int textRes) {
        TextView view = UiKit.text(this, getString(textRes), 15,
                Theme.color(this, R.color.deck_text), true);
        return view;
    }

    private void addWithTop(LinearLayout card, View view, int topDp) {
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.topMargin = dp(topDp);
        card.addView(view, params);
    }

    // ── theme, accent ──────────────────────────────────────────────────────────────────────────

    private void buildColorsCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.appearance_section_colors)),
                UiKit.fullWidth(this));

        addWithTop(card, caption(R.string.appearance_variant), 12);
        String[] variantLabels = {
                getString(R.string.appearance_variant_default),
                getString(R.string.appearance_variant_amoled),
                getString(R.string.appearance_variant_blue),
                getString(R.string.appearance_variant_graphite)};
        String[] variantValues = {
                AppearancePrefs.THEME_DEFAULT, AppearancePrefs.THEME_AMOLED,
                AppearancePrefs.THEME_BLUE, AppearancePrefs.THEME_GRAPHITE};
        addWithTop(card, wrappedChips(variantLabels, variantValues,
                AppearancePrefs.variant(this), picked -> {
                    AppearancePrefs.setVariant(this, picked);
                    changed();
                }), 8);
        addWithTop(card, UiKit.muted(this, getString(R.string.appearance_variant_note)), 6);

        addWithTop(card, caption(R.string.appearance_accent), 14);
        String[] accentLabels = {
                getString(R.string.appearance_accent_default),
                getString(R.string.appearance_accent_ember),
                getString(R.string.appearance_accent_custom)};
        String[] accentValues = {
                AppearancePrefs.ACCENT_DEFAULT, AppearancePrefs.ACCENT_EMBER,
                AppearancePrefs.ACCENT_CUSTOM};
        addWithTop(card, wrappedChips(accentLabels, accentValues,
                AppearancePrefs.accent(this), picked -> {
                    if (AppearancePrefs.ACCENT_CUSTOM.equals(picked)) {
                        askAccentHex();
                        return;
                    }
                    AppearancePrefs.setAccent(this, picked, "");
                    changed();
                }), 8);
        if (AppearancePrefs.ACCENT_CUSTOM.equals(AppearancePrefs.accent(this))) {
            addWithTop(card, UiKit.muted(this,
                    AppearancePrefs.customAccent(this)), 6);
        }
        root.addView(card, cardParams());
    }

    private void askAccentHex() {
        String initial = AppearancePrefs.customAccent(this);
        promptText(R.string.appearance_accent_dialog, initial,
                getString(R.string.appearance_accent_hint), typed -> {
                    String hex = AppearancePrefs.sanitizeHex(typed);
                    if (hex.isEmpty()) {
                        toast(R.string.appearance_accent_invalid);
                        return;
                    }
                    AppearancePrefs.setAccent(this, AppearancePrefs.ACCENT_CUSTOM, hex);
                    changed();
                });
    }

    // ── readability ────────────────────────────────────────────────────────────────────────────

    private void buildReadabilityCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.appearance_section_readability)),
                UiKit.fullWidth(this));

        addWithTop(card, caption(R.string.appearance_bg_opacity), 12);
        addWithTop(card, percentChips(AppearancePrefs.OPACITY_CHOICES,
                AppearancePrefs.backgroundOpacity(this), value -> {
                    AppearancePrefs.setBackgroundOpacity(this, value);
                    changed();
                }), 8);

        addWithTop(card, caption(R.string.appearance_card_opacity), 12);
        addWithTop(card, percentChips(AppearancePrefs.OPACITY_CHOICES,
                AppearancePrefs.cardOpacity(this), value -> {
                    AppearancePrefs.setCardOpacity(this, value);
                    changed();
                }), 8);

        addWithTop(card, caption(R.string.appearance_font), 12);
        addWithTop(card, percentChips(AppearancePrefs.FONT_CHOICES,
                AppearancePrefs.fontPercent(this), value -> {
                    AppearancePrefs.setFontPercent(this, value);
                    changed();
                }), 8);

        addWithTop(card, UiKit.muted(this, getString(R.string.appearance_opacity_note)), 8);
        root.addView(card, cardParams());
    }

    private View percentChips(int[] choices, int current, java.util.function.IntConsumer picked) {
        String[] labels = new String[choices.length];
        String[] values = new String[choices.length];
        for (int i = 0; i < choices.length; i++) {
            labels[i] = getString(R.string.appearance_percent, choices[i]);
            values[i] = String.valueOf(choices[i]);
        }
        return wrappedChips(labels, values, String.valueOf(current),
                pickedValue -> picked.accept(Integer.parseInt(pickedValue)));
    }

    // ── motion ─────────────────────────────────────────────────────────────────────────────────

    private void buildMotionCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.appearance_section_motion)),
                UiKit.fullWidth(this));

        boolean animations = AppearancePrefs.animations(this);
        LinearLayout line = UiKit.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(10), 0, dp(10));
        TextView name = UiKit.text(this, getString(R.string.appearance_animations), 15,
                Theme.color(this, R.color.deck_text), true);
        line.addView(name, UiKit.weighted(this));
        final boolean[] state = {animations};
        TextView chip = UiKit.text(this, "", 13, Theme.color(this, R.color.deck_text), false);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(dp(40));
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.setMarginStart(dp(10));
        line.addView(chip, chipParams);
        Runnable style = () -> {
            boolean on = state[0];
            int tint = Theme.color(this, on ? R.color.deck_accent : R.color.deck_muted);
            chip.setText(getString(on ? R.string.playback_toggle_on
                    : R.string.playback_toggle_off));
            chip.setTextColor(tint);
            chip.getPaint().setFakeBoldText(on);
            chip.setBackground(UiKit.ripple(UiKit.withAlpha(tint, on ? 46 : 26),
                    Theme.color(this, R.color.deck_border), dp(12), tint, dp(1)));
        };
        chip.setOnClickListener(v -> {
            state[0] = !state[0];
            style.run();
            AppearancePrefs.setAnimations(this, state[0]);
            changed();
        });
        style.run();
        addWithTop(card, line, 6);

        addWithTop(card, caption(R.string.appearance_anim_speed), 12);
        String[] labels = {
                getString(R.string.appearance_anim_slow),
                getString(R.string.appearance_anim_normal),
                getString(R.string.appearance_anim_fast)};
        String[] values = new String[AppearancePrefs.ANIM_SPEED_CHOICES.length];
        for (int i = 0; i < values.length; i++) {
            values[i] = String.valueOf(AppearancePrefs.ANIM_SPEED_CHOICES[i]);
        }
        addWithTop(card, wrappedChips(labels, values,
                String.valueOf(AppearancePrefs.animSpeedPercent(this)), picked -> {
                    AppearancePrefs.setAnimSpeedPercent(this, Integer.parseInt(picked));
                    changed();
                }), 8);
        root.addView(card, cardParams());
    }

    // ── wallpaper ──────────────────────────────────────────────────────────────────────────────

    private void buildWallpaperCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.appearance_section_wallpaper)),
                UiKit.fullWidth(this));
        boolean has = AppearancePrefs.hasWallpaper(this);
        TextView status = UiKit.text(this, getString(has ? R.string.appearance_wallpaper_set
                        : R.string.appearance_wallpaper_none), 14,
                Theme.color(this, has ? R.color.deck_accent : R.color.deck_muted), false);
        addWithTop(card, status, 10);

        LinearLayout row = UiKit.row(this);
        Button pick = UiKit.button(this, getString(R.string.appearance_wallpaper_pick),
                UiKit.ButtonStyle.SECONDARY);
        pick.setOnClickListener(v -> pickWallpaper());
        Button remove = UiKit.button(this, getString(R.string.appearance_wallpaper_remove),
                UiKit.ButtonStyle.SECONDARY);
        remove.setOnClickListener(v -> {
            AppearancePrefs.clearWallpaper(this);
            changed();
        });
        UiKit.setEnabled(remove, has);
        row.addView(pick, UiKit.weighted(this));
        LinearLayout.LayoutParams removeParams = UiKit.weighted(this);
        removeParams.setMarginStart(dp(8));
        row.addView(remove, removeParams);
        addWithTop(card, row, 10);
        root.addView(card, cardParams());
    }

    private void pickWallpaper() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_WALLPAPER);
        } catch (Exception unavailable) {
            toast(R.string.appearance_wallpaper_failed);
        }
    }

    // ── saved looks (profiles) ─────────────────────────────────────────────────────────────────

    private void buildProfilesCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.appearance_section_profiles)),
                UiKit.fullWidth(this));
        addWithTop(card, UiKit.muted(this, getString(R.string.appearance_profiles_note)), 8);

        Button save = UiKit.button(this, getString(R.string.appearance_profile_save),
                UiKit.ButtonStyle.SECONDARY);
        save.setOnClickListener(v -> promptText(R.string.appearance_profile_name, "",
                getString(R.string.appearance_profile_name), typed -> {
                    if (AppearancePrefs.saveProfile(this, typed)) {
                        toast(R.string.appearance_profile_saved);
                        changed();
                    } else {
                        toast(R.string.appearance_profile_limit);
                    }
                }));
        addWithTop(card, save, 10);

        List<AppearancePrefs.Profile> profiles = AppearancePrefs.profiles(this);
        for (AppearancePrefs.Profile profile : profiles) {
            addWithTop(card, UiKit.divider(this), 12);
            TextView name = UiKit.text(this, profile.name, 15,
                    Theme.color(this, R.color.deck_text), true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            addWithTop(card, name, 12);

            LinearLayout first = UiKit.row(this);
            Button apply = smallButton(R.string.appearance_profile_apply,
                    UiKit.ButtonStyle.PRIMARY);
            apply.setOnClickListener(v -> {
                if (AppearancePrefs.applyProfile(this, profile.name)) {
                    changed();
                }
            });
            Button rename = smallButton(R.string.appearance_profile_rename,
                    UiKit.ButtonStyle.SECONDARY);
            rename.setOnClickListener(v -> promptText(R.string.appearance_profile_rename,
                    profile.name, getString(R.string.appearance_profile_name), typed -> {
                        if (AppearancePrefs.renameProfile(this, profile.name, typed)) {
                            changed();
                        } else {
                            toast(R.string.appearance_profile_exists);
                        }
                    }));
            first.addView(apply, UiKit.weighted(this));
            LinearLayout.LayoutParams gapOne = UiKit.weighted(this);
            gapOne.setMarginStart(dp(8));
            first.addView(rename, gapOne);
            addWithTop(card, first, 8);

            LinearLayout second = UiKit.row(this);
            Button duplicate = smallButton(R.string.appearance_profile_duplicate,
                    UiKit.ButtonStyle.SECONDARY);
            duplicate.setOnClickListener(v -> promptText(R.string.appearance_profile_duplicate,
                    profile.name + getString(R.string.appearance_profile_copy_suffix),
                    getString(R.string.appearance_profile_name), typed -> {
                        if (AppearancePrefs.duplicateProfile(this, profile.name, typed)) {
                            changed();
                        } else {
                            toast(R.string.appearance_profile_exists);
                        }
                    }));
            Button delete = smallButton(R.string.appearance_profile_delete,
                    UiKit.ButtonStyle.DANGER);
            delete.setOnClickListener(v -> UiKit.dialog(this)
                    .setTitle(R.string.appearance_profile_delete_title)
                    .setMessage(getString(R.string.appearance_profile_delete_message,
                            profile.name))
                    .setNegativeButton(R.string.appearance_cancel, null)
                    .setPositiveButton(R.string.appearance_delete_yes, (dialog, which) -> {
                        AppearancePrefs.deleteProfile(this, profile.name);
                        changed();
                    })
                    .show());
            second.addView(duplicate, UiKit.weighted(this));
            LinearLayout.LayoutParams gapTwo = UiKit.weighted(this);
            gapTwo.setMarginStart(dp(8));
            second.addView(delete, gapTwo);
            addWithTop(card, second, 8);
        }
        root.addView(card, cardParams());
    }

    private Button smallButton(int labelRes, UiKit.ButtonStyle style) {
        Button button = UiKit.button(this, getString(labelRes), style);
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setMinHeight(dp(44));
        button.setMinWidth(0);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return button;
    }

    // ── export / import, reset ─────────────────────────────────────────────────────────────────

    private void buildBackupCard(LinearLayout root) {
        LinearLayout card = UiKit.card(this);
        card.addView(UiKit.section(this, getString(R.string.appearance_section_backup)),
                UiKit.fullWidth(this));
        addWithTop(card, UiKit.muted(this, getString(R.string.appearance_backup_note)), 8);
        LinearLayout row = UiKit.row(this);
        Button export = UiKit.button(this, getString(R.string.appearance_export),
                UiKit.ButtonStyle.SECONDARY);
        export.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "azauto-appearance.json");
            try {
                startActivityForResult(intent, REQ_EXPORT);
            } catch (Exception unavailable) {
                toast(R.string.appearance_export_failed);
            }
        });
        Button importButton = UiKit.button(this, getString(R.string.appearance_import),
                UiKit.ButtonStyle.SECONDARY);
        importButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            try {
                startActivityForResult(intent, REQ_IMPORT);
            } catch (Exception unavailable) {
                toast(R.string.appearance_import_invalid);
            }
        });
        row.addView(export, UiKit.weighted(this));
        LinearLayout.LayoutParams gap = UiKit.weighted(this);
        gap.setMarginStart(dp(8));
        row.addView(importButton, gap);
        addWithTop(card, row, 10);
        root.addView(card, cardParams());
    }

    private void buildReset(LinearLayout root) {
        Button reset = UiKit.button(this, getString(R.string.appearance_reset),
                UiKit.ButtonStyle.DANGER);
        reset.setOnClickListener(v -> UiKit.dialog(this)
                .setTitle(R.string.appearance_reset_title)
                .setMessage(R.string.appearance_reset_message)
                .setNegativeButton(R.string.appearance_cancel, null)
                .setPositiveButton(R.string.appearance_reset, (dialog, which) -> {
                    AppearancePrefs.reset(this);
                    toast(R.string.appearance_reset_done);
                    changed();
                })
                .show());
        LinearLayout.LayoutParams params = UiKit.fullWidth(this);
        params.bottomMargin = dp(16);
        root.addView(reset, params);
    }

    // ── dialog text input ──────────────────────────────────────────────────────────────────────

    private void promptText(int titleRes, String initial, String hint,
                            java.util.function.Consumer<String> onOk) {
        android.widget.EditText input = UiKit.input(this, hint, false);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setText(initial);
        input.setSelection(input.getText().length());
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        UiKit.dialog(this)
                .setTitle(titleRes)
                .setView(box)
                .setNegativeButton(R.string.appearance_cancel, null)
                .setPositiveButton(R.string.playback_language_save, (dialog, which) -> {
                    String typed = input.getText() == null ? "" : input.getText().toString();
                    onOk.accept(typed);
                })
                .show();
    }

    // ── chip rows ──────────────────────────────────────────────────────────────────────────────

    private View wrappedChips(String[] labels, String[] values, String current,
                              java.util.function.Consumer<String> picked) {
        return new Chips(labels, values, current, picked).view;
    }

    private final class Chips {
        final LinearLayout view = new LinearLayout(ThemeActivity.this);
        final java.util.List<TextView> chips = new java.util.ArrayList<>();

        Chips(String[] labels, String[] values, String current,
              java.util.function.Consumer<String> picked) {
            view.setOrientation(LinearLayout.VERTICAL);
            LinearLayout line = null;
            for (int i = 0; i < labels.length; i++) {
                if (i % 3 == 0) {
                    line = UiKit.row(ThemeActivity.this);
                    LinearLayout.LayoutParams lineParams = UiKit.fullWidth(ThemeActivity.this);
                    lineParams.bottomMargin = dp(6);
                    view.addView(line, lineParams);
                }
                final int which = i;
                TextView chip = UiKit.text(ThemeActivity.this, labels[i], 12,
                        Theme.color(ThemeActivity.this, R.color.deck_text), false);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                chip.setMinHeight(dp(44));
                chip.setPadding(dp(4), dp(6), dp(4), dp(6));
                boolean on = values[i].equals(current);
                styleChip(chip, on);
                chip.setOnClickListener(v -> {
                    if (values[which].equals(current)) {
                        return;
                    }
                    picked.accept(values[which]);
                });
                chips.add(chip);
                LinearLayout.LayoutParams chipParams = UiKit.weighted(ThemeActivity.this);
                if (i % 3 != 0) {
                    chipParams.setMarginStart(dp(6));
                }
                line.addView(chip, chipParams);
            }
        }

        void styleChip(TextView chip, boolean on) {
            int accent = Theme.color(ThemeActivity.this, R.color.deck_accent);
            chip.setBackground(UiKit.ripple(UiKit.withAlpha(accent, on ? 46 : 0),
                    Theme.color(ThemeActivity.this, R.color.deck_surface_elevated),
                    dp(12), Theme.color(ThemeActivity.this, R.color.deck_border), dp(1)));
            chip.setTextColor(on ? accent : Theme.color(ThemeActivity.this, R.color.deck_text));
            chip.getPaint().setFakeBoldText(on);
        }
    }

    // ── picked files ───────────────────────────────────────────────────────────────────────────

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_WALLPAPER) {
            boolean ok;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                ok = AppearancePrefs.setWallpaper(this, in);
            } catch (Exception failed) {
                ok = false;
            }
            toast(ok ? R.string.appearance_wallpaper_saved
                    : R.string.appearance_wallpaper_failed);
            if (ok) {
                changed();
            }
        } else if (requestCode == REQ_EXPORT) {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new java.io.IOException("no stream");
                }
                out.write(AppearancePrefs.encodeExport(this)
                        .getBytes(StandardCharsets.UTF_8));
                out.flush();
                toast(R.string.appearance_exported);
            } catch (Exception failed) {
                toast(R.string.appearance_export_failed);
            }
        } else if (requestCode == REQ_IMPORT) {
            String text;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                text = AppearancePrefs.readSmallText(in);
            } catch (Exception failed) {
                text = null;
            }
            JSONObject parsed = AppearancePrefs.parseExport(text);
            if (parsed == null) {
                toast(R.string.appearance_import_invalid);
                return;
            }
            AppearancePrefs.applySettings(this, parsed);
            toast(R.string.appearance_imported);
            changed();
        }
    }
}
