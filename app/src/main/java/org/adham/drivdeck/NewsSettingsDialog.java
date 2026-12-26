package org.adham.drivdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The screen behind {@link NewsSettings}: which subjects to read, in what order, in which language,
 * which words to keep out, and how the strip on the dashboard should behave. Nothing here changes a
 * screen by itself; the values only take effect on the next set of headlines.
 */
public final class NewsSettingsDialog {
    private NewsSettingsDialog() {
    }

    private static final class Row {
        final String key;
        final String label;
        final boolean removable;
        CheckBox toggle;

        Row(String key, String label, boolean removable) {
            this.key = key;
            this.label = label;
            this.removable = removable;
        }
    }

    public static void show(Activity activity, Runnable onSaved) {
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(activity, 4);
        body.setPadding(pad, pad, pad, pad);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        Handler main = new Handler(Looper.getMainLooper());

        List<String> enabled = new ArrayList<>();
        for (NewsSettings.Category category : NewsSettings.enabledCategories(activity)) {
            enabled.add(category.id);
        }
        List<NewsSettings.Feed> feeds = NewsSettings.customFeeds(activity);
        List<String> available = new ArrayList<>();
        for (NewsSettings.Category category : NewsSettings.CATEGORIES) {
            available.add(category.id);
        }
        for (NewsSettings.Feed feed : feeds) {
            available.add(NewsSettings.FEED_PREFIX + feed.url);
        }
        List<String> order = NewsSettings.arrange(NewsSettings.sourceOrder(activity), available);

        body.addView(section(activity, activity.getString(R.string.news_sources_section)));
        body.addView(note(activity, activity.getString(R.string.news_sources_note)));
        TextView baseRow = caption(activity, activity.getString(R.string.news_base_source));
        baseRow.setPadding(baseRow.getPaddingLeft(), UiKit.dp(activity, 6),
                baseRow.getPaddingRight(), UiKit.dp(activity, 2));
        body.addView(baseRow, UiKit.fullWidth(activity));

        List<Row> rows = new ArrayList<>();
        LinearLayout sourceHolder = new LinearLayout(activity);
        sourceHolder.setOrientation(LinearLayout.VERTICAL);
        body.addView(sourceHolder, UiKit.fullWidth(activity));
        Runnable redraw = () -> {
            remember(rows, enabled);
            renderRows(activity, sourceHolder, rows, order, enabled, feeds);
        };
        // The first paint has no rows to read back, so remembering them would clear the ticks.
        renderRows(activity, sourceHolder, rows, order, enabled, feeds);
        Button addFeed = UiKit.button(activity, activity.getString(R.string.news_add_feed),
                UiKit.ButtonStyle.SECONDARY);
        LinearLayout.LayoutParams addParams = UiKit.fullWidth(activity, 46);
        addParams.topMargin = UiKit.dp(activity, 8);
        addFeed.setOnClickListener(v -> addFeed(activity, worker, main, feeds, order, redraw));
        body.addView(addFeed, addParams);

        Button restore = UiKit.button(activity, activity.getString(R.string.news_restore_sources),
                UiKit.ButtonStyle.SECONDARY);
        LinearLayout.LayoutParams restoreParams = UiKit.fullWidth(activity, 46);
        restoreParams.topMargin = UiKit.dp(activity, 8);
        restore.setOnClickListener(v -> {
            NewsSettings.restoreSources(activity);
            enabled.clear();
            feeds.clear();
            order.clear();
            order.add(NewsSettings.BASE_SOURCE);
            for (NewsSettings.Category category : NewsSettings.CATEGORIES) {
                order.add(category.id);
            }
            renderRows(activity, sourceHolder, rows, order, enabled, feeds);
        });
        body.addView(restore, restoreParams);

        body.addView(section(activity, activity.getString(R.string.news_language_mode)));
        final Spinner language = UiKit.spinner(activity);
        language.setAdapter(simpleAdapter(activity, Arrays.asList(
                activity.getString(R.string.news_language_app),
                activity.getString(R.string.news_language_arabic),
                activity.getString(R.string.news_language_english),
                activity.getString(R.string.news_language_both))));
        language.setSelection(NewsSettings.languageMode(activity));
        body.addView(language, UiKit.fullWidth(activity, 48));

        body.addView(section(activity, activity.getString(R.string.news_keywords_section)));
        body.addView(caption(activity, activity.getString(R.string.news_keywords_blocked)));
        body.addView(note(activity, activity.getString(R.string.news_keywords_blocked_note)));
        final EditText blocked = UiKit.input(activity, "", false);
        blocked.setText(String.join(", ", NewsSettings.blocked(activity)));
        body.addView(blocked, UiKit.fullWidth(activity));
        body.addView(caption(activity, activity.getString(R.string.news_keywords_priority)));
        body.addView(note(activity, activity.getString(R.string.news_keywords_priority_note)));
        final EditText priority = UiKit.input(activity, "", false);
        priority.setText(String.join(", ", NewsSettings.priority(activity)));
        body.addView(priority, UiKit.fullWidth(activity));

        body.addView(section(activity, activity.getString(R.string.news_ticker_section)));
        body.addView(note(activity, activity.getString(R.string.news_ticker_note)));
        NewsSettings.Ticker current = NewsSettings.ticker(activity);
        final CheckBox tickerOn = UiKit.checkBox(activity,
                activity.getString(R.string.news_ticker_enabled));
        tickerOn.setChecked(current.enabled);
        body.addView(tickerOn, UiKit.fullWidth(activity));
        final String percent = "%";
        final SeekBar speed = slider(activity, 25, 250, Math.round(current.speed * 100f));
        body.addView(adjustable(activity, activity.getString(R.string.news_ticker_speed),
                speed, 25, percent), UiKit.fullWidth(activity));
        final SeekBar text = slider(activity, 70, 200, Math.round(current.textScale * 100f));
        body.addView(adjustable(activity, activity.getString(R.string.news_ticker_text),
                text, 70, percent), UiKit.fullWidth(activity));
        final SeekBar background = slider(activity, 0, 200, Math.round(current.background * 100f));
        body.addView(adjustable(activity, activity.getString(R.string.news_ticker_background),
                background, 0, percent), UiKit.fullWidth(activity));
        final SeekBar spacing = slider(activity, 0, 40, current.spacingDp);
        body.addView(adjustable(activity, activity.getString(R.string.news_ticker_spacing),
                spacing, 0, ""), UiKit.fullWidth(activity));
        body.addView(caption(activity, activity.getString(R.string.news_ticker_color)));
        final Spinner color = UiKit.spinner(activity);
        color.setAdapter(simpleAdapter(activity, Arrays.asList(
                activity.getString(R.string.news_ticker_color_theme),
                activity.getString(R.string.news_ticker_color_accent),
                activity.getString(R.string.news_ticker_color_amber),
                activity.getString(R.string.news_ticker_color_light))));
        color.setSelection(current.color);
        body.addView(color, UiKit.fullWidth(activity, 48));
        body.addView(caption(activity, activity.getString(R.string.news_ticker_separator)));
        final Spinner separator = UiKit.spinner(activity);
        separator.setAdapter(simpleAdapter(activity, Arrays.asList(
                activity.getString(R.string.news_ticker_separator_bullet),
                activity.getString(R.string.news_ticker_separator_dash),
                activity.getString(R.string.news_ticker_separator_star),
                activity.getString(R.string.news_ticker_separator_arrow),
                activity.getString(R.string.news_ticker_separator_none))));
        separator.setSelection(current.separator);
        body.addView(separator, UiKit.fullWidth(activity, 48));
        body.addView(caption(activity, activity.getString(R.string.news_ticker_mode)));
        final Spinner mode = UiKit.spinner(activity);
        mode.setAdapter(simpleAdapter(activity, Arrays.asList(
                activity.getString(R.string.news_ticker_scroll),
                activity.getString(R.string.news_ticker_rotate))));
        mode.setSelection(current.rotate ? NewsSettings.TICKER_ROTATE
                : NewsSettings.TICKER_SCROLL);
        body.addView(mode, UiKit.fullWidth(activity, 48));
        final CheckBox showSource = UiKit.checkBox(activity,
                activity.getString(R.string.news_ticker_show_source));
        showSource.setChecked(current.showSource);
        body.addView(showSource, UiKit.fullWidth(activity));
        final CheckBox showTime = UiKit.checkBox(activity,
                activity.getString(R.string.news_ticker_show_time));
        showTime.setChecked(current.showTime);
        body.addView(showTime, UiKit.fullWidth(activity));
        final CheckBox bareText = UiKit.checkBox(activity,
                activity.getString(R.string.news_ticker_bare));
        bareText.setChecked(current.bare);
        body.addView(bareText, UiKit.fullWidth(activity));

        Button saved = UiKit.button(activity, savedLabel(activity), UiKit.ButtonStyle.SECONDARY);
        LinearLayout.LayoutParams savedParams = UiKit.fullWidth(activity, 46);
        savedParams.topMargin = UiKit.dp(activity, 12);
        saved.setOnClickListener(v -> showSaved(activity));
        body.addView(saved, savedParams);

        AlertDialog dialog = UiKit.dialog(activity)
                .setTitle(R.string.news_settings)
                .setView(scrolled(activity, body))
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    List<String> chosen = new ArrayList<>();
                    for (Row row : rows) {
                        if (row.toggle != null && row.toggle.isChecked()
                                && !row.key.startsWith(NewsSettings.FEED_PREFIX)) {
                            chosen.add(row.key);
                        }
                    }
                    NewsSettings.setCategories(activity, chosen);
                    NewsSettings.setSourceOrder(activity, order);
                    NewsSettings.setCustomFeeds(activity, feeds);
                    NewsSettings.setLanguageMode(activity, language.getSelectedItemPosition());
                    NewsSettings.setKeywords(activity, blocked.getText().toString(),
                            priority.getText().toString());
                    NewsSettings.setTicker(activity, NewsSettings.ticker(
                            speed.getProgress() + 25, text.getProgress() + 70,
                            color.getSelectedItemPosition(), background.getProgress(),
                            spacing.getProgress(), separator.getSelectedItemPosition(),
                            showSource.isChecked(), showTime.isChecked(),
                            mode.getSelectedItemPosition(), tickerOn.isChecked(),
                            bareText.isChecked()));
                    NewsSettings.setTickerEnabled(activity, tickerOn.isChecked());
                    if (onSaved != null) {
                        onSaved.run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener(ignored -> worker.shutdownNow())
                .create();
        dialog.setButton(AlertDialog.BUTTON_NEUTRAL,
                activity.getString(R.string.news_settings_reset), (d, w) -> {
                    NewsSettings.clear(activity);
                    if (onSaved != null) {
                        onSaved.run();
                    }
                });
        dialog.show();
    }

    /** One row per source: switched on or off, moved up or down, and removed when it is somebody's. */
    private static void renderRows(Activity activity, LinearLayout holder, List<Row> rows,
            List<String> order, List<String> enabled, List<NewsSettings.Feed> feeds) {
        rows.clear();
        holder.removeAllViews();
        List<String> keys = new ArrayList<>();
        for (String key : order) {
            if (!NewsSettings.BASE_SOURCE.equals(key)) {
                keys.add(key);
            }
        }
        for (NewsSettings.Category category : NewsSettings.CATEGORIES) {
            if (!keys.contains(category.id)) {
                keys.add(category.id);
            }
        }
        for (NewsSettings.Feed feed : feeds) {
            String key = NewsSettings.FEED_PREFIX + feed.url;
            if (!keys.contains(key)) {
                keys.add(key);
            }
        }
        order.clear();
        order.add(NewsSettings.BASE_SOURCE);
        order.addAll(keys);
        for (String key : keys) {
            Row row = rowFor(activity, key, feeds);
            if (row == null) {
                continue;
            }
            rows.add(row);
            LinearLayout line = UiKit.row(activity);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, UiKit.dp(activity, 2), 0, UiKit.dp(activity, 2));
            row.toggle = UiKit.checkBox(activity, row.label);
            row.toggle.setMaxLines(1);
            row.toggle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.toggle.setChecked(!key.startsWith(NewsSettings.FEED_PREFIX)
                    ? enabled.contains(key) : true);
            line.addView(row.toggle, UiKit.weighted(activity));
            Button up = small(activity, activity.getString(R.string.news_feed_up));
            up.setOnClickListener(v -> {
                remember(rows, enabled);
                if (shift(order, order.indexOf(key), true)) {
                    renderRows(activity, holder, rows, order, enabled, feeds);
                }
            });
            line.addView(up, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            Button down = small(activity, activity.getString(R.string.news_feed_down));
            down.setOnClickListener(v -> {
                remember(rows, enabled);
                if (shift(order, order.indexOf(key), false)) {
                    renderRows(activity, holder, rows, order, enabled, feeds);
                }
            });
            line.addView(down, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (row.removable) {
                Button remove = small(activity, activity.getString(R.string.news_feed_remove));
                remove.setOnClickListener(v -> {
                    remember(rows, enabled);
                    feeds.removeIf(feed -> (NewsSettings.FEED_PREFIX + feed.url).equals(key));
                    order.remove(key);
                    renderRows(activity, holder, rows, order, enabled, feeds);
                });
                line.addView(remove, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            holder.addView(line, UiKit.fullWidth(activity));
        }
    }

    private static Row rowFor(Activity activity, String key, List<NewsSettings.Feed> feeds) {
        if (key.startsWith(NewsSettings.FEED_PREFIX)) {
            String url = key.substring(NewsSettings.FEED_PREFIX.length());
            for (NewsSettings.Feed feed : feeds) {
                if (feed.url.equals(url)) {
                    return new Row(key, feed.name, true);
                }
            }
            return null;
        }
        for (NewsSettings.Category category : NewsSettings.CATEGORIES) {
            if (category.id.equals(key)) {
                return new Row(key, activity.getString(category.labelRes), false);
            }
        }
        return null;
    }

    /**
     * Moving a row means building the rows again, so what the user has already ticked is read back
     * first. Otherwise a tick made a moment ago would vanish when the row moved.
     */
    private static void remember(List<Row> rows, List<String> enabled) {
        enabled.clear();
        for (Row row : rows) {
            if (row.toggle != null && row.toggle.isChecked()
                    && !row.key.startsWith(NewsSettings.FEED_PREFIX)) {
                enabled.add(row.key);
            }
        }
    }

    /** True when the row actually moved, which is when the list is worth building again. */
    private static boolean shift(List<String> order, int index, boolean up) {
        int target = up ? index - 1 : index + 1;
        if (index <= 0 || target <= 0 || index >= order.size() || target >= order.size()) {
            return false;
        }
        Collections.swap(order, index, target);
        return true;
    }

    private static Button small(Activity activity, String label) {
        Button button = UiKit.button(activity, label, UiKit.ButtonStyle.SECONDARY);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(UiKit.dp(activity, 8), 0, UiKit.dp(activity, 8), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiKit.dp(activity, 34));
        params.setMarginStart(UiKit.dp(activity, 4));
        button.setLayoutParams(params);
        return button;
    }

    /** Name, address, and a test that says how many headlines the address actually carries. */
    private static void addFeed(Activity activity, ExecutorService worker, Handler main,
            List<NewsSettings.Feed> feeds, List<String> order, Runnable redraw) {
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(activity, 16);
        body.setPadding(pad, pad, pad, pad);
        EditText name = UiKit.input(activity, activity.getString(R.string.news_feed_name), false);
        body.addView(name, UiKit.fullWidth(activity));
        EditText url = UiKit.input(activity, activity.getString(R.string.news_feed_url), false);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        body.addView(url, UiKit.fullWidth(activity));
        TextView result = UiKit.muted(activity, "");
        result.setPadding(0, UiKit.dp(activity, 8), 0, 0);
        body.addView(result, UiKit.fullWidth(activity));

        AlertDialog dialog = UiKit.dialog(activity)
                .setTitle(R.string.news_add_feed)
                .setView(body)
                .setPositiveButton(android.R.string.ok, (d, w) -> { })
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.news_feed_test, (d, w) -> { })
                .create();
        dialog.show();
        Button test = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        Button accept = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        test.setOnClickListener(v -> {
            if (!NewsSettings.isFeedUrl(url.getText().toString())) {
                result.setText(R.string.news_feed_invalid);
                return;
            }
            result.setText(R.string.news_loading);
            test.setEnabled(false);
            String address = url.getText().toString().trim();
            try {
                worker.execute(() -> {
                    int count;
                    String failure;
                    try {
                        count = new NewsWeatherRepository().loadFeed(address).size();
                        failure = null;
                    } catch (Exception error) {
                        count = 0;
                        failure = ErrorText.of(error);
                    }
                    final int headlines = count;
                    final String problem = failure;
                    main.post(() -> {
                        test.setEnabled(true);
                        result.setText(headlines > 0
                                ? activity.getString(R.string.news_feed_test_ok, headlines)
                                : activity.getString(R.string.news_feed_test_failed,
                                        problem == null ? "" : problem));
                    });
                });
            } catch (RuntimeException ignored) {
                test.setEnabled(true);
                result.setText(R.string.news_no_internet);
            }
        });
        accept.setOnClickListener(v -> {
            NewsSettings.Feed feed = NewsSettings.cleanFeed(
                    name.getText().toString(), url.getText().toString());
            if (feed == null) {
                result.setText(R.string.news_feed_invalid);
                return;
            }
            for (NewsSettings.Feed existing : feeds) {
                if (existing.url.equals(feed.url)) {
                    result.setText(R.string.news_feed_exists);
                    return;
                }
            }
            feeds.add(feed);
            order.add(NewsSettings.FEED_PREFIX + feed.url);
            redraw.run();
            dialog.dismiss();
        });
    }

    private static String savedLabel(Activity activity) {
        int count = NewsSettings.saved(activity).size();
        return activity.getString(R.string.news_saved_section)
                + (count == 0 ? "" : " (" + count + ")");
    }

    private static void showSaved(Activity activity) {
        List<NewsSettings.Saved> items = NewsSettings.saved(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(activity, 16);
        body.setPadding(pad, pad, pad, pad);
        if (items.isEmpty()) {
            body.addView(UiKit.body(activity, activity.getString(R.string.news_saved_empty)));
        }
        AlertDialog dialog = UiKit.dialog(activity)
                .setTitle(R.string.news_saved_section)
                .setView(scrolled(activity, body))
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        for (NewsSettings.Saved item : items) {
            TextView line = UiKit.body(activity, item.title);
            line.setPadding(0, UiKit.dp(activity, 10), 0, UiKit.dp(activity, 10));
            line.setClickable(true);
            line.setOnClickListener(v -> {
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(item.link)));
                } catch (Exception error) {
                    Toast.makeText(activity, R.string.news_no_browser,
                            Toast.LENGTH_LONG).show();
                }
            });
            line.setOnLongClickListener(v -> {
                NewsSettings.toggleSaved(activity, item.title, item.link, item.source);
                dialog.dismiss();
                Toast.makeText(activity, R.string.news_saved_remove,
                        Toast.LENGTH_SHORT).show();
                return true;
            });
            body.addView(line, UiKit.fullWidth(activity));
        }
        dialog.show();
    }

    private static TextView section(Activity activity, String value) {
        TextView view = UiKit.section(activity, value);
        view.setPadding(0, UiKit.dp(activity, 16), 0, UiKit.dp(activity, 4));
        return view;
    }

    private static TextView caption(Activity activity, String value) {
        TextView view = UiKit.muted(activity, value);
        view.setPadding(0, UiKit.dp(activity, 8), 0, 0);
        return view;
    }

    private static TextView note(Activity activity, String value) {
        TextView view = UiKit.muted(activity, value);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
        view.setPadding(0, UiKit.dp(activity, 2), 0, UiKit.dp(activity, 4));
        return view;
    }

    private static SeekBar slider(Activity activity, int min, int max, int value) {
        SeekBar bar = UiKit.seekBar(activity);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, value - min)));
        return bar;
    }

    /** A caption that says the number the slider is on, and keeps saying it as it moves. */
    private static LinearLayout adjustable(Activity activity, String label, SeekBar bar, int min,
            String unit) {
        LinearLayout line = UiKit.row(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption = UiKit.muted(activity, label);
        line.addView(caption, UiKit.weighted(activity));
        TextView value = UiKit.text(activity, (bar.getProgress() + min) + unit, 13,
                Theme.color(activity, R.color.deck_accent), true);
        line.addView(value, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                value.setText((progress + min) + unit);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        LinearLayout holder = new LinearLayout(activity);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.addView(line, UiKit.fullWidth(activity));
        holder.addView(bar, UiKit.fullWidth(activity));
        return holder;
    }

    private static ArrayAdapter<String> simpleAdapter(Activity activity, List<String> labels) {
        return new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, labels);
    }

    private static ScrollView scrolled(Activity activity, View body) {
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }
}
