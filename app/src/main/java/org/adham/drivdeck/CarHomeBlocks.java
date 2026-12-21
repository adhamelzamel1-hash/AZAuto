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
    }

    /** The views that were built, in the order the home screen needs to talk to them again. */
    static final class Parts {
        LinearLayout topStrip;
        TextView weatherPill;
        LinearLayout tickerCard;
        FrameLayout tickerClip;
        TextView ticker;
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
        if (parts.tickerCard != null) {
            parts.tickerCard.setBackground(UiKit.ripple(tickerSurface(context, style),
                    Theme.color(context, R.color.deck_surface_elevated), dp(context, 10),
                    Theme.color(context, R.color.deck_border), dp(context, 1)));
        }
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
        ticker.setBackground(UiKit.ripple(tickerSurface(context, style),
                Theme.color(context, R.color.deck_surface_elevated), dp(context, 10),
                Theme.color(context, R.color.deck_border), dp(context, 1)));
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
