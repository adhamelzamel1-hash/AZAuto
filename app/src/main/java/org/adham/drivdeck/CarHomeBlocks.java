package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The four blocks the car home is made of, built once and handed to whoever hosts them: the head
 * unit browser, or the phone screen that shows the dashboard before it is applied. Keeping the
 * construction here is what makes the preview the same dashboard rather than a drawing of it —
 * the sizes, the glass, the ticker styling and the clock view all come from one place.
 *
 * Content is not this class's business. It builds empty views and reports what they were called,
 * so the host can fill them with live data or with a snapshot.
 */
final class CarHomeBlocks {
    /** What a tap or an attach means where the blocks are hosted. */
    interface Host {
        void openNews();

        void openHero();

        void tickerAttached();

        void tickerDetached();

        void playHistory(List<DeckItem> queue, int position, boolean loop);

        void showHistoryActions(MediaHistory.Entry entry);

        void openShelf(String shelfId);
    }

    /**
     * Which cards are switched on. The head unit reads them from storage, the phone preview reads
     * them from the draft it is showing, and the blocks themselves only ever ask this object.
     */
    static final class Cards {
        final boolean hero;
        final boolean continuing;
        final boolean recent;
        final boolean news;
        final boolean weather;

        Cards(boolean hero, boolean continuing, boolean recent, boolean news, boolean weather) {
            this.hero = hero;
            this.continuing = continuing;
            this.recent = recent;
            this.news = news;
            this.weather = weather;
        }

        static Cards stored(Context context) {
            return new Cards(CarHomeCards.shown(context, CarHomeCards.HERO),
                    CarHomeCards.shown(context, CarHomeCards.CONTINUE),
                    CarHomeCards.shown(context, CarHomeCards.RECENT),
                    CarHomeCards.shown(context, CarHomeCards.NEWS),
                    CarHomeCards.shown(context, CarHomeCards.WEATHER));
        }
    }

    /** The views that were built, in the order the home screen needs to talk to them again. */
    static final class Parts {
        LinearLayout topStrip;
        TextView weatherPill;
        LinearLayout tickerCard;
        FrameLayout tickerClip;
        TextView ticker;
        TextView tickerBadge;
        View hero;
        LinearLayout heroTopRow;
        TextView heroBadge;
        TextView heroTime;
        LinearLayout heroHistory;
        LinearLayout heroCategoryRow;
        TextView heroCategory;
        TextView heroTitle;
        TextView heroSubtitle;
        ProgressBar heroProgress;
        LinearLayout clockCard;
        CarClockView clock;
    }

    private CarHomeBlocks() {
    }

    /**
     * The whole home set: the two strip cards, the hero, and the clock column. Nothing is parented
     * yet, because the stacked home puts the strip cards inside a row while the arranged home hands
     * them to the stage one at a time.
     */
    static Parts build(Context context, Host host) {
        Parts parts = new Parts();
        buildWeatherPill(context, parts, host);
        buildTickerCard(context, parts, host);
        buildHero(context, parts, host);
        buildClockCard(context, parts);
        return parts;
    }

    /** The top row of the stacked home: the weather pill and the ticker side by side. */
    static LinearLayout buildStrip(Context context, Parts parts) {
        LinearLayout strip = UiKit.row(context);
        strip.addView(parts.weatherPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams tickerParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        tickerParams.setMargins(dp(context, 4), 0, dp(context, 4), 0);
        strip.addView(parts.tickerCard, tickerParams);
        parts.topStrip = strip;
        return strip;
    }

    /** The translucent surface every home card sits on. */
    static int glassSurface(Context context) {
        return UiKit.withAlpha(Theme.color(context, R.color.deck_surface),
                Theme.isDark(context) ? 0xD6 : 0xE8);
    }

    static TextView newsBadge(Context context, String label, int tint, int size) {
        TextView badge = UiKit.text(context, label, size, tint, true);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setPadding(dp(context, 5), dp(context, 1), dp(context, 5), dp(context, 1));
        badge.setBackground(UiKit.shape(UiKit.withAlpha(tint, 40), dp(context, 5), 0, 0));
        return badge;
    }

    static int tickerSize(NewsSettings.Ticker style) {
        return Math.max(9, Math.round(13 * style.textScale));
    }

    static int tickerTextColor(Context context, NewsSettings.Ticker style) {
        switch (style.color) {
            case NewsSettings.COLOR_ACCENT:
                return Theme.color(context, R.color.deck_accent);
            case NewsSettings.COLOR_AMBER:
                return Theme.color(context, R.color.deck_amber);
            case NewsSettings.COLOR_LIGHT:
                return 0xFFFFFFFF;
            default:
                return Theme.color(context, R.color.deck_text);
        }
    }

    /** The strip's glass, thinned or thickened by the opacity the user left it on. */
    static int tickerSurface(Context context, NewsSettings.Ticker style) {
        int base = glassSurface(context);
        int alpha = Math.round(Color.alpha(base) * style.background);
        return UiKit.withAlpha(base, Math.max(0, Math.min(255, alpha)));
    }

    /** Re-reads the ticker styling onto the views that are already on screen. */
    static void applyTickerStyle(Context context, Parts parts, NewsSettings.Ticker style) {
        if (parts.ticker == null) {
            return;
        }
        parts.ticker.setTextSize(TypedValue.COMPLEX_UNIT_SP, tickerSize(style));
        parts.ticker.setTextColor(tickerTextColor(context, style));
        // Bare is the words on the road itself: no glass, no edge, no badge. The shadow is what
        // keeps a headline legible over a bright sky and a dark tunnel without a strip behind it.
        parts.ticker.setShadowLayer(style.bare ? dp(context, 3) : 0f, 0f, dp(context, 1),
                UiKit.withAlpha(0xFF000000, style.bare ? 200 : 0));
        if (parts.tickerBadge != null) {
            parts.tickerBadge.setVisibility(style.bare ? View.GONE : View.VISIBLE);
        }
        if (parts.tickerCard != null) {
            parts.tickerCard.setBackground(style.bare ? null : UiKit.ripple(
                    tickerSurface(context, style),
                    Theme.color(context, R.color.deck_surface_elevated), dp(context, 10),
                    Theme.color(context, R.color.deck_border), dp(context, 1)));
        }
    }

    /** The wash the cards sit on, so a preview dims the moving scene exactly as the car does. */
    static View scrim(Context context) {
        View scrim = new View(context);
        // Light enough that the moving road and the car stay sharp; the cards carry their own
        // surfaces, so only the text edges need help from the darker bottom of the gradient.
        scrim.setBackground(UiKit.gradient(Theme.isDark(context)
                ? new int[]{0x14040A14, 0x4D040A14}
                : new int[]{0x14F3F6FA, 0x40F3F6FA}));
        return scrim;
    }

    /** The hero's own lines, together: the car shows them only while something is playing. */
    static void setMediaVisible(Parts parts, boolean visible) {
        if (parts == null) {
            return;
        }
        int state = visible ? View.VISIBLE : View.GONE;
        if (parts.heroCategoryRow != null) {
            parts.heroCategoryRow.setVisibility(state);
        }
        if (parts.heroTitle != null) {
            parts.heroTitle.setVisibility(state);
        }
        if (parts.heroSubtitle != null) {
            parts.heroSubtitle.setVisibility(state);
        }
        if (parts.heroProgress != null) {
            parts.heroProgress.setVisibility(state);
        }
    }

    /** The weather the strip's other half carries: a place, a number, and what it says about it. */
    static void renderWeatherPill(Context context, Parts parts, String head, int headColor,
                                  String city, String detail) {
        if (parts == null || parts.weatherPill == null) {
            return;
        }
        String text = city == null || city.isEmpty() ? head : city + " \u00B7 " + head;
        parts.weatherPill.setText(text);
        parts.weatherPill.setTextColor(headColor);
        parts.weatherPill.setContentDescription(
                detail == null || detail.isEmpty() ? text : text + " \u00B7 " + detail);
    }

    private static void buildWeatherPill(Context context, Parts parts, Host host) {
        TextView pill = UiKit.text(context, "—", 13,
                Theme.color(context, R.color.deck_accent), true);
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setPadding(dp(context, 10), 0, dp(context, 10), 0);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(UiKit.ripple(glassSurface(context),
                Theme.color(context, R.color.deck_surface_elevated), dp(context, 10),
                Theme.color(context, R.color.deck_border), dp(context, 1)));
        pill.setOnClickListener(v -> host.openNews());
        parts.weatherPill = pill;
    }

    private static void buildTickerCard(Context context, Parts parts, Host host) {
        NewsSettings.Ticker style = NewsSettings.ticker(context);
        LinearLayout ticker = UiKit.row(context);
        ticker.setPadding(dp(context, 8), 0, dp(context, 8), 0);
        ticker.setClickable(true);
        ticker.setOnClickListener(v -> host.openNews());
        TextView badge = newsBadge(context, "NEWS", Theme.color(context, R.color.deck_amber), 10);
        ticker.addView(badge, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout clip = new FrameLayout(context);
        clip.setClipChildren(true);
        TextView headline = UiKit.text(context, "", tickerSize(style),
                tickerTextColor(context, style), false);
        headline.setSingleLine(true);
        headline.setHorizontallyScrolling(true);
        headline.setPadding(dp(context, 8), 0, 0, 0);
        clip.addView(headline, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL));
        headline.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                host.tickerAttached();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                host.tickerDetached();
            }
        });
        LinearLayout.LayoutParams clipParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        clipParams.setMargins(dp(context, 6), dp(context, 3), 0, dp(context, 3));
        ticker.addView(clip, clipParams);
        parts.tickerCard = ticker;
        parts.tickerClip = clip;
        parts.ticker = headline;
        parts.tickerBadge = badge;
        applyTickerStyle(context, parts, style);
    }

    private static void buildHero(Context context, Parts parts, Host host) {
        FrameLayout hero = new FrameLayout(context);
        hero.setClickable(true);
        hero.setOnClickListener(v -> host.openHero());

        LinearLayout info = new LinearLayout(context);
        info.setOrientation(LinearLayout.VERTICAL);
        // The circle used to float here; the whole card is the control, so the text can
        // stretch the full width of the column.
        info.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));
        hero.addView(info, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = UiKit.row(context);
        TextView badge = UiKit.text(context, "", 10,
                context.getColor(R.color.deck_accent_dark), true);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setPadding(dp(context, 8), dp(context, 2), dp(context, 8), dp(context, 2));
        badge.setBackground(UiKit.shape(context.getColor(R.color.deck_accent),
                dp(context, 6), 0, 0));
        top.addView(badge, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        top.addView(new TextView(context), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView time = UiKit.text(context, "", 11,
                context.getColor(R.color.deck_muted), true);
        time.setSingleLine(true);
        time.setGravity(Gravity.END);
        top.addView(time, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        info.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout history = new LinearLayout(context);
        history.setOrientation(LinearLayout.VERTICAL);
        info.addView(history, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        info.addView(new View(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView category = UiKit.text(context, "", 9,
                context.getColor(R.color.deck_accent), true);
        category.setSingleLine(true);
        category.setLetterSpacing(0.1f);
        LinearLayout categoryRow = UiKit.row(context);
        ImageView mark = new ImageView(context);
        mark.setImageResource(R.drawable.brand_mark);
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(
                dp(context, 13), dp(context, 13));
        markParams.setMarginEnd(dp(context, 4));
        categoryRow.addView(mark, markParams);
        categoryRow.addView(category, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        info.addView(categoryRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView title = UiKit.text(context, "", 18,
                context.getColor(R.color.deck_text), true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView subtitle = UiKit.text(context, "", 11,
                context.getColor(R.color.deck_muted), false);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(subtitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ProgressBar progress = new ProgressBar(context, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(
                context.getColor(R.color.deck_accent)));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(
                context.getColor(R.color.deck_border)));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 3));
        progressParams.topMargin = dp(context, 5);
        info.addView(progress, progressParams);

        parts.hero = hero;
        parts.heroTopRow = top;
        parts.heroBadge = badge;
        parts.heroTime = time;
        parts.heroHistory = history;
        parts.heroCategoryRow = categoryRow;
        parts.heroCategory = category;
        parts.heroTitle = title;
        parts.heroSubtitle = subtitle;
        parts.heroProgress = progress;
    }

    /**
     * The history the hero card carries: what is part-watched, then what was finished most recently.
     * The two switches are separate because a person may want one and not the other, and an entry
     * that is neither is left out rather than shown twice. The shelves the viewer built on the
     * phone ride underneath as one scrollable strip, so any number of them fits the card.
     */
    static void renderHistory(Context context, Parts parts, Host host, Cards cards,
                              List<MediaHistory.Entry> entries,
                              List<MediaCollections.Group> shelves) {
        LinearLayout holder = parts.heroHistory;
        if (holder == null) {
            return;
        }
        holder.removeAllViews();
        List<MediaHistory.Entry> continuing = new ArrayList<>();
        List<MediaHistory.Entry> recent = new ArrayList<>();
        for (MediaHistory.Entry entry : entries) {
            if (inProgress(entry) && continuing.size() < 2) {
                continuing.add(entry);
            } else if (recent.size() < (continuing.isEmpty() ? 4 : 2)) {
                recent.add(entry);
            }
        }
        if (!cards.continuing) {
            continuing.clear();
        }
        if (!cards.recent) {
            recent.clear();
        }
        boolean hasHistory = !continuing.isEmpty() || !recent.isEmpty();
        boolean hasShelves = shelves != null && !shelves.isEmpty();
        if (!hasHistory && !hasShelves) {
            holder.setVisibility(View.GONE);
            return;
        }
        if (hasHistory) {
            List<MediaHistory.Entry> shown = new ArrayList<>(continuing);
            shown.addAll(recent);
            List<DeckItem> queue = new ArrayList<>(shown.size());
            for (MediaHistory.Entry entry : shown) {
                queue.add(entry.toDeckItem());
            }
            if (!continuing.isEmpty()) {
                addHistoryHeader(context, parts,
                        context.getString(R.string.car_continue_watching).toUpperCase(
                                Locale.getDefault()), true);
                for (int index = 0; index < continuing.size(); index++) {
                    holder.addView(historyRow(context, host, continuing.get(index), index,
                            queue));
                }
            }
            if (!recent.isEmpty()) {
                addHistoryHeader(context, parts,
                        context.getString(R.string.car_recently_watched).toUpperCase(
                                Locale.getDefault()), continuing.isEmpty());
                for (int index = 0; index < recent.size(); index++) {
                    holder.addView(historyRow(context, host, recent.get(index),
                            continuing.size() + index, queue));
                }
            }
        }
        if (hasShelves) {
            addShelfStrip(context, parts, host, shelves, !hasHistory);
        }
        holder.setVisibility(View.VISIBLE);
    }

    /** The viewer's own shelves, one chip each, scrolling sideways when they outgrow the card. */
    private static void addShelfStrip(Context context, Parts parts, Host host,
                                      List<MediaCollections.Group> shelves, boolean first) {
        addHistoryHeader(context, parts,
                context.getString(R.string.collections_title).toUpperCase(Locale.getDefault()),
                first);
        LinearLayout chips = UiKit.row(context);
        int accent = Theme.color(context, R.color.deck_accent);
        for (MediaCollections.Group group : shelves) {
            String label = group.name + " \u00B7 "
                    + context.getString(R.string.collections_count, group.keys.size());
            TextView chip = UiKit.text(context, label, 11.5f, accent, true);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));
            chip.setBackground(UiKit.ripple(UiKit.withAlpha(accent, 34),
                    Theme.color(context, R.color.deck_surface_elevated), dp(context, 9),
                    accent, dp(context, 1)));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> host.openShelf(group.id));
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipParams.setMarginEnd(dp(context, 6));
            chips.addView(chip, chipParams);
        }
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(chips, new android.widget.HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollParams.bottomMargin = dp(context, 4);
        parts.heroHistory.addView(scroll, scrollParams);
    }

    /** An episode that was started and not finished is the one worth offering again. */
    static boolean inProgress(MediaHistory.Entry entry) {
        return !entry.watched && entry.kind != DeckItem.Kind.IPTV
                && entry.fraction > 0.01f && entry.fraction < 0.95f;
    }

    private static void addHistoryHeader(Context context, Parts parts, String label, boolean first) {
        TextView header = UiKit.text(context, label, 9,
                Theme.color(context, R.color.deck_accent), true);
        header.setSingleLine(true);
        header.setLetterSpacing(0.1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!first) {
            params.topMargin = dp(context, 6);
        }
        params.bottomMargin = dp(context, 3);
        parts.heroHistory.addView(header, params);
    }

    private static View historyRow(Context context, Host host, MediaHistory.Entry entry,
                                   int position, List<DeckItem> queue) {
        boolean inProgress = inProgress(entry);
        LinearLayout row = UiKit.row(context);
        row.setPadding(dp(context, 6), dp(context, 4), dp(context, 6), dp(context, 4));
        row.setBackground(UiKit.ripple(glassSurface(context),
                Theme.color(context, R.color.deck_surface_elevated), dp(context, 10),
                UiKit.withAlpha(0xFFFFFF, 26), dp(context, 1)));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> host.playHistory(queue, position,
                entry.kind == DeckItem.Kind.IPTV));

        int tint = kindTint(context, entry.kind);
        TextView glyph = UiKit.text(context, kindGlyph(entry.kind), 13, tint, true);
        glyph.setGravity(Gravity.CENTER);
        glyph.setBackground(UiKit.shape(UiKit.withAlpha(tint, 40), dp(context, 7), 0, 0));
        LinearLayout.LayoutParams glyphParams =
                new LinearLayout.LayoutParams(dp(context, 28), dp(context, 28));
        glyphParams.setMarginEnd(dp(context, 8));
        row.addView(glyph, glyphParams);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = UiKit.text(context, entry.title, 12.5f,
                Theme.color(context, R.color.deck_text), true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        String caption = entry.subtitle == null ? "" : entry.subtitle;
        if (entry.watched) {
            caption = caption.isEmpty() ? context.getString(R.string.history_watched)
                    : caption + " \u00B7 " + context.getString(R.string.history_watched);
        } else if (inProgress) {
            String percent = Math.round(entry.fraction * 100) + "%";
            caption = caption.isEmpty() ? percent : caption + " \u00B7 " + percent;
        }
        TextView captionView = UiKit.text(context, caption, 9.5f,
                Theme.color(context, R.color.deck_muted), false);
        captionView.setSingleLine(true);
        captionView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(captionView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (inProgress) {
            ProgressBar bar = new ProgressBar(context, null,
                    android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgress(Math.round(entry.fraction * 1000));
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(
                    Theme.color(context, R.color.deck_accent)));
            bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    Theme.color(context, R.color.deck_border)));
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 2));
            barParams.topMargin = dp(context, 3);
            texts.addView(bar, barParams);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView actions = UiKit.text(context, "\u22EF", 16,
                Theme.color(context, R.color.deck_muted), true);
        actions.setGravity(Gravity.CENTER);
        actions.setClickable(true);
        actions.setFocusable(true);
        actions.setContentDescription(context.getString(R.string.history_actions));
        actions.setBackground(UiKit.ripple(0x00000000, UiKit.withAlpha(0xFFFFFF, 40),
                dp(context, 9), 0, 0));
        actions.setOnClickListener(v -> host.showHistoryActions(entry));
        LinearLayout.LayoutParams actionParams =
                new LinearLayout.LayoutParams(dp(context, 32), dp(context, 32));
        actionParams.setMarginStart(dp(context, 4));
        row.addView(actions, actionParams);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(context, 4);
        row.setLayoutParams(rowParams);
        return row;
    }

    private static String kindGlyph(DeckItem.Kind kind) {
        switch (kind) {
            case IPTV:
                return "\u25AD";
            case YOUTUBE:
                return "\u25B6";
            case LOCAL:
                return "\u25A6";
            case DEMO:
            default:
                return "\u25B6";
        }
    }

    private static int kindTint(Context context, DeckItem.Kind kind) {
        switch (kind) {
            case IPTV:
                return 0xFF22D3EE;
            case YOUTUBE:
                return 0xFFFF5252;
            case LOCAL:
                return 0xFF22C55E;
            case DEMO:
            default:
                return Theme.color(context, R.color.deck_accent);
        }
    }

    private static void buildClockCard(Context context, Parts parts) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        CarClockView clock = new CarClockView(context);
        card.addView(clock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        parts.clockCard = card;
        parts.clock = clock;
    }

    private static int dp(Context context, int value) {
        return UiKit.dp(context, value);
    }
}
