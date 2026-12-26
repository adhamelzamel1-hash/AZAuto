package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * What the user has said about the news: which subjects to read, which feeds to read them from,
 * which words to keep out and which to bring forward, and how the strip on the dashboard should
 * behave. Every default here is the behaviour that shipped before these options existed, so a
 * head unit that never opens this screen crawls the same headlines in the same type as before.
 *
 * <p>The arithmetic is kept apart from the preferences on purpose: {@link #ticker}, {@link #headline}
 * and the feed encoding are plain functions a test can call without a device.
 */
public final class NewsSettings {
    /** Headlines arrive in whichever language the application is showing. */
    public static final int LANGUAGE_APP = 0;
    public static final int LANGUAGE_ARABIC = 1;
    public static final int LANGUAGE_ENGLISH = 2;
    /** Both, merged into one list, for a household that reads either. */
    public static final int LANGUAGE_BOTH = 3;

    /** One headline crawls across the strip, which is what shipped. */
    public static final int TICKER_SCROLL = 0;
    /** One headline at a time, held still and swapped, for a screen nobody can lean towards. */
    public static final int TICKER_ROTATE = 1;

    public static final int SEPARATOR_BULLET = 0;
    public static final int SEPARATOR_DASH = 1;
    public static final int SEPARATOR_STAR = 2;
    public static final int SEPARATOR_ARROW = 3;
    public static final int SEPARATOR_NONE = 4;

    public static final int COLOR_THEME = 0;
    public static final int COLOR_ACCENT = 1;
    public static final int COLOR_AMBER = 2;
    public static final int COLOR_LIGHT = 3;

    /** Where each slider's travel starts and ends, in percent of the shipped value. */
    static final int SPEED_MIN = 25, SPEED_MAX = 250;
    static final int TEXT_MIN = 70, TEXT_MAX = 200;
    static final int BACKGROUND_MIN = 0, BACKGROUND_MAX = 200;
    static final int SPACING_MIN = 0, SPACING_MAX = 40;
    private static final int FULL = 100;

    /** How many feeds one refresh is worth asking, whatever the user selected. */
    public static final int MAX_FEEDS = 8;
    /** Headlines kept from every feed, before the shared list is trimmed. */
    public static final int ITEMS_PER_FEED = 12;
    /** The whole list a screen shows, after duplicates and unwanted words are gone. */
    public static final int MAX_HEADLINES = 40;
    /** Saved articles, newest first, which is as far back as anybody scrolls. */
    public static final int MAX_SAVED = 30;
    /** Read headlines remembered so a long trip does not repeat itself. */
    private static final int MAX_READ = 200;
    /** Roughly a minute of speech, which is as long as a headline list should be read for. */
    public static final int MAX_SPOKEN_CHARS = 900;

    static final String PREFS = "azauto_news_v1";
    private static final String KEY_CATEGORIES = "categories";
    private static final String KEY_FEEDS = "custom_feeds";
    private static final String KEY_FEED_ORDER = "feed_order";
    private static final String KEY_LANGUAGE = "language_mode";
    private static final String KEY_BLOCKED = "blocked_keywords";
    private static final String KEY_PRIORITY = "priority_keywords";
    private static final String KEY_SPEED = "speed_percent";
    private static final String KEY_TEXT = "text_percent";
    private static final String KEY_COLOR = "text_color";
    private static final String KEY_BACKGROUND = "background_percent";
    /** Text over the scene with no strip behind it, which is a different wish from thin glass. */
    private static final String KEY_BARE = "bare_text";
    private static final String KEY_SPACING = "spacing_dp";
    private static final String KEY_SEPARATOR = "separator";
    private static final String KEY_SOURCE = "show_source";
    private static final String KEY_TIME = "show_time";
    private static final String KEY_MODE = "ticker_mode";
    private static final String KEY_READ = "read_links";
    private static final String KEY_LAST_SHOWN = "last_shown";

    private NewsSettings() {
    }

    /**
     * A subject the user can switch on. {@code segment} is a section Google News already publishes;
     * when it is empty the subject is a search phrase, which is how the app reaches the countries and
     * the hobbies that have no section of their own.
     */
    public static final class Category {
        public final String id;
        public final int labelRes;
        public final String segment;
        public final int queryRes;

        Category(String id, int labelRes, String segment, int queryRes) {
            this.id = id;
            this.labelRes = labelRes;
            this.segment = segment == null ? "" : segment;
            this.queryRes = queryRes;
        }
    }

    /** A feed the user typed in, kept in the order they left it. */
    public static final class Feed {
        public final String name;
        public final String url;

        public Feed(String name, String url) {
            this.name = name == null ? "" : name;
            this.url = url == null ? "" : url;
        }
    }

    /** Everything the strip needs to draw one headline, with the user's numbers already applied. */
    public static final class Ticker {
        public final boolean enabled;
        public final float speed;
        public final float textScale;
        public final int color;
        public final float background;
        public final int spacingDp;
        public final int separator;
        public final boolean showSource;
        public final boolean showTime;
        public final boolean rotate;
        /** The words crawl with no card behind them at all: no fill, no edge, no badge. */
        public final boolean bare;

        Ticker(boolean enabled, float speed, float textScale, int color, float background,
                int spacingDp, int separator, boolean showSource, boolean showTime,
                boolean rotate, boolean bare) {
            this.enabled = enabled;
            this.speed = speed;
            this.textScale = textScale;
            this.color = color;
            this.background = background;
            this.spacingDp = spacingDp;
            this.separator = separator;
            this.showSource = showSource;
            this.showTime = showTime;
            this.rotate = rotate;
            this.bare = bare;
        }
    }

    public static final List<Category> CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            new Category("world", R.string.news_cat_world, "", R.string.news_query_world),
            new Category("saudi", R.string.news_cat_saudi, "", R.string.news_query_saudi),
            new Category("egypt", R.string.news_cat_egypt, "", R.string.news_query_egypt),
            new Category("middle_east", R.string.news_cat_middle_east, "",
                    R.string.news_query_middle_east),
            new Category("business", R.string.news_cat_business, "BUSINESS", 0),
            new Category("finance", R.string.news_cat_finance, "", R.string.news_query_finance),
            new Category("technology", R.string.news_cat_technology, "TECHNOLOGY", 0),
            new Category("automotive", R.string.news_cat_automotive, "",
                    R.string.news_query_automotive),
            new Category("football", R.string.news_cat_football, "", R.string.news_query_football),
            new Category("sports", R.string.news_cat_sports, "SPORTS", 0),
            new Category("entertainment", R.string.news_cat_entertainment, "ENTERTAINMENT", 0)));

    /**
     * The pure half of the strip's settings. A hundred percent on every slider, the bullet separator
     * and both badges off reproduce the ticker that shipped.
     */
    public static Ticker ticker(int speedPercent, int textPercent, int colorIndex,
            int backgroundPercent, int spacingDp, int separator, boolean showSource,
            boolean showTime, int mode, boolean enabled, boolean bare) {
        return new Ticker(enabled,
                clamp(speedPercent, SPEED_MIN, SPEED_MAX, FULL) / 100f,
                clamp(textPercent, TEXT_MIN, TEXT_MAX, FULL) / 100f,
                clamp(colorIndex, COLOR_THEME, COLOR_LIGHT, COLOR_THEME),
                clamp(backgroundPercent, BACKGROUND_MIN, BACKGROUND_MAX, FULL) / 100f,
                clamp(spacingDp, SPACING_MIN, SPACING_MAX, 0),
                clamp(separator, SEPARATOR_BULLET, SEPARATOR_NONE, SEPARATOR_BULLET),
                showSource, showTime, mode == TICKER_ROTATE, bare);
    }

    /** A stored number that fell outside its travel, pulled back or replaced by its default. */
    static int clamp(int value, int min, int max, int fallback) {
        return value < min || value > max ? fallback : value;
    }

    /** What goes between one headline and the next. */
    public static String separatorText(int separator) {
        switch (separator) {
            case SEPARATOR_DASH:
                return " \u2014 ";
            case SEPARATOR_STAR:
                return " \u2605 ";
            case SEPARATOR_ARROW:
                return " \u2192 ";
            case SEPARATOR_NONE:
                return "   ";
            default:
                return " \u2022 ";
        }
    }

    /**
     * One headline as the strip should say it: the words, then the paper and the hour if the user
     * asked for them, then the separator that hands over to the next one.
     */
    public static String headline(String title, String source, String when, Ticker ticker) {
        StringBuilder text = new StringBuilder(title == null ? "" : title.trim());
        if (ticker.showSource && source != null && !source.trim().isEmpty()) {
            if (text.length() > 0) {
                text.append(" \u00B7 ");
            }
            text.append(source.trim());
        }
        if (ticker.showTime && when != null && !when.isEmpty()) {
            if (text.length() > 0) {
                text.append(" \u00B7 ");
            }
            text.append(when);
        }
        text.append(separatorText(ticker.separator));
        return text.toString();
    }

    /**
     * The screen read out loud: plain sentences, no paper names or timestamps, and short enough that
     * somebody can hear the news without being stuck in a traffic jam listening to it.
     */
    public static String spoken(List<NewsWeatherRepository.NewsItem> items) {
        StringBuilder speech = new StringBuilder();
        for (int index = 0; index < items.size(); index++) {
            String title = items.get(index).title == null
                    ? "" : items.get(index).title.trim();
            if (title.isEmpty()) {
                continue;
            }
            if (speech.length() > 0) {
                speech.append(". ");
            }
            speech.append(title);
            if (speech.length() >= MAX_SPOKEN_CHARS) {
                break;
            }
        }
        return speech.toString();
    }

    /**
     * Words the user typed, split the way they typed them. Commas and newlines both work because
     * neither is worth thinking about while typing.
     */
    public static List<String> keywords(String raw) {
        List<String> words = new ArrayList<>();
        if (raw == null) {
            return words;
        }
        for (String part : raw.split("[,;\n]")) {
            String word = part.trim().toLowerCase(Locale.ROOT);
            if (!word.isEmpty() && !words.contains(word) && words.size() < 40) {
                words.add(word);
            }
        }
        return words;
    }

    /**
     * The phrase the search feed should ask for, in the language that feed is being read in. Asking
     * an Arabic edition for "cars" finds lorries in Kansas, so the phrase travels with the language.
     */
    public static String queryText(Context context, Category category, String language) {
        if (category.queryRes == 0) {
            return "";
        }
        if (language == null || language.isEmpty()
                || language.equals(Locale.getDefault().getLanguage())) {
            return context.getString(category.queryRes);
        }
        android.content.res.Configuration copy =
                new android.content.res.Configuration(context.getResources().getConfiguration());
        copy.setLocale(new Locale(language));
        return context.createConfigurationContext(copy).getString(category.queryRes);
    }

    /**
     * Where a subject's headlines come from. A section Google News publishes is asked for directly;
     * anything else is a search, which is what the app already does for the country's own stories.
     */
    public static String feedUrl(Category category, String countryIso, String language,
            String phrase) {
        String ceid = countryIso + ":" + language;
        if (!category.segment.isEmpty()) {
            return "https://news.google.com/rss/headlines/section/topic/" + category.segment
                    + "?hl=" + language + "&gl=" + countryIso + "&ceid=" + ceid;
        }
        return NewsWeatherRepository.searchUrl(phrase, countryIso, language);
    }

    /** True for an address worth asking: http or https, a host, and no password hidden in it. */
    public static boolean isFeedUrl(String url) {
        if (url == null) {
            return false;
        }
        String value = url.trim();
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            return false;
        }
        int schemeEnd = value.indexOf("://") + 3;
        int pathStart = value.indexOf('/', schemeEnd);
        String host = pathStart < 0 ? value.substring(schemeEnd) : value.substring(schemeEnd, pathStart);
        return !host.isEmpty() && host.indexOf('@') < 0 && host.indexOf(' ') < 0
                && value.indexOf('@') < 0;
    }

    /** Custom feeds as one stored line: name and address, then the same pair again. */
    public static String encodeFeeds(List<Feed> feeds) {
        StringBuilder text = new StringBuilder();
        for (Feed feed : feeds) {
            if (feed.url.isEmpty() || !isFeedUrl(feed.url)) {
                continue;
            }
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(safe(feed.name)).append('|').append(feed.url.trim());
        }
        return text.toString();
    }

    /** An unreadable address costs one feed, never the whole list. */
    public static List<Feed> decodeFeeds(String stored) {
        List<Feed> feeds = new ArrayList<>();
        if (stored == null || stored.isEmpty()) {
            return feeds;
        }
        for (String part : stored.split(";")) {
            int split = part.indexOf('|');
            if (split <= 0) {
                continue;
            }
            String url = part.substring(split + 1).trim();
            if (!isFeedUrl(url)) {
                continue;
            }
            String name = part.substring(0, split).trim();
            feeds.add(new Feed(name.isEmpty() ? hostOf(url) : name, url));
            if (feeds.size() >= 20) {
                break;
            }
        }
        return feeds;
    }

    /** The last resort for a feed nobody named: the address without its scheme. */
    public static String hostOf(String url) {
        String value = url == null ? "" : url.trim();
        int schemeEnd = value.indexOf("://");
        String rest = schemeEnd < 0 ? value : value.substring(schemeEnd + 3);
        int pathStart = rest.indexOf('/');
        return pathStart < 0 ? rest : rest.substring(0, pathStart);
    }

    /** A name and an address that cannot break the way they are stored again. */
    public static Feed cleanFeed(String name, String url) {
        if (!isFeedUrl(url)) {
            return null;
        }
        String cleanName = safe(name == null || name.trim().isEmpty()
                ? hostOf(url) : name.trim());
        return new Feed(cleanName, url.trim());
    }

    private static String safe(String value) {
        return value == null ? "" : value.replace(";", ",").replace("|", "/")
                .replace("\n", " ").trim();
    }

    /**
     * The list one step up or down the running order, which is how priority is set without dragging
     * anything on a screen that is two metres from the driver.
     */
    public static List<String> move(List<String> ids, int index, boolean up) {
        List<String> order = new ArrayList<>(ids);
        int target = up ? index - 1 : index + 1;
        if (index < 0 || index >= order.size() || target < 0 || target >= order.size()) {
            return order;
        }
        Collections.swap(order, index, target);
        return order;
    }

    /** A source the user can put first: a subject by its id, or one of their own feeds by address. */
    public static final String FEED_PREFIX = "feed:";

    /**
     * The running order the user left, with anything they only just switched on appended. A source
     * that went away, a feed removed on another phone, is dropped instead of holding its place.
     */
    public static List<String> arrange(List<String> stored, List<String> available) {
        List<String> order = new ArrayList<>();
        for (String key : stored) {
            if (available.contains(key) && !order.contains(key)) {
                order.add(key);
            }
        }
        for (String key : available) {
            if (!order.contains(key)) {
                order.add(key);
            }
        }
        return order;
    }

    public static List<String> sourceOrder(Context context) {
        String stored = preferences(context).getString(KEY_FEED_ORDER, "");
        List<String> ids = new ArrayList<>();
        if (stored != null && !stored.isEmpty()) {
            Collections.addAll(ids, stored.split(","));
        }
        return ids;
    }

    public static void setSourceOrder(Context context, List<String> ids) {
        preferences(context).edit().putString(KEY_FEED_ORDER, String.join(",", ids)).apply();
    }

    /** The country's own stories first, as they have always come, then everything else in order. */
    public static final String BASE_SOURCE = "base";

    /** Every address one refresh asks for, in the order the user left them, and no more than a few. */
    public static List<String> feedUrls(Context context, String countryIso, String countryName) {
        List<String> urls = new ArrayList<>();
        List<Category> chosen = enabledCategories(context);
        List<Feed> feeds = customFeeds(context);
        List<String> available = new ArrayList<>();
        available.add(BASE_SOURCE);
        for (Category category : chosen) {
            available.add(category.id);
        }
        for (Feed feed : feeds) {
            available.add(FEED_PREFIX + feed.url);
        }
        List<String> order = arrange(sourceOrder(context), available);
        for (String language : languages(context, NewsWeatherStore.getNewsLanguage(context))) {
            for (String key : order) {
                if (urls.size() >= MAX_FEEDS) {
                    return urls;
                }
                String url = urlFor(context, key, chosen, countryIso, countryName, language);
                if (!url.isEmpty() && !urls.contains(url)) {
                    urls.add(url);
                }
            }
        }
        return urls;
    }

    private static String urlFor(Context context, String key, List<Category> categories,
            String countryIso, String countryName, String language) {
        if (BASE_SOURCE.equals(key)) {
            return NewsWeatherRepository.searchUrl(countryName, countryIso, language);
        }
        if (key.startsWith(FEED_PREFIX)) {
            return key.substring(FEED_PREFIX.length());
        }
        for (Category category : categories) {
            if (category.id.equals(key)) {
                return feedUrl(category, countryIso, language,
                        queryText(context, category, language));
            }
        }
        return "";
    }

    /** Subjects switched on, in the order they were offered. */
    public static List<Category> enabledCategories(Context context) {
        List<String> saved = Arrays.asList(preferences(context)
                .getString(KEY_CATEGORIES, "").split(","));
        List<Category> chosen = new ArrayList<>();
        for (Category category : CATEGORIES) {
            if (saved.contains(category.id)) {
                chosen.add(category);
            }
        }
        return chosen;
    }

    public static void setCategories(Context context, List<String> ids) {
        preferences(context).edit().putString(KEY_CATEGORIES, String.join(",", ids)).apply();
    }

    public static List<Feed> customFeeds(Context context) {
        return decodeFeeds(preferences(context).getString(KEY_FEEDS, ""));
    }

    public static void setCustomFeeds(Context context, List<Feed> feeds) {
        preferences(context).edit().putString(KEY_FEEDS, encodeFeeds(feeds)).apply();
    }

    public static int languageMode(Context context) {
        return clamp(preferences(context).getInt(KEY_LANGUAGE, LANGUAGE_APP),
                LANGUAGE_APP, LANGUAGE_BOTH, LANGUAGE_APP);
    }

    public static void setLanguageMode(Context context, int mode) {
        preferences(context).edit().putInt(KEY_LANGUAGE, mode).apply();
    }

    /** Languages the feeds should be asked in, which is one request more when both were chosen. */
    public static List<String> languages(Context context, String appLanguage) {
        return languagesOf(languageMode(context), appLanguage);
    }

    public static List<String> languagesOf(int mode, String appLanguage) {
        if (mode == LANGUAGE_ARABIC) {
            return Collections.singletonList("ar");
        }
        if (mode == LANGUAGE_ENGLISH) {
            return Collections.singletonList("en");
        }
        if (mode == LANGUAGE_BOTH) {
            List<String> both = new ArrayList<>();
            both.add("ar");
            if (!"ar".equals(appLanguage)) {
                both.add("en");
            }
            return both;
        }
        return Collections.singletonList(appLanguage);
    }

    public static List<String> blocked(Context context) {
        return keywords(preferences(context).getString(KEY_BLOCKED, ""));
    }

    public static List<String> priority(Context context) {
        return keywords(preferences(context).getString(KEY_PRIORITY, ""));
    }

    public static void setKeywords(Context context, String blocked, String priority) {
        preferences(context).edit()
                .putString(KEY_BLOCKED, blocked == null ? "" : blocked.trim())
                .putString(KEY_PRIORITY, priority == null ? "" : priority.trim())
                .apply();
    }

    public static Ticker ticker(Context context) {
        SharedPreferences saved = preferences(context);
        return ticker(saved.getInt(KEY_SPEED, FULL), saved.getInt(KEY_TEXT, FULL),
                saved.getInt(KEY_COLOR, COLOR_THEME), saved.getInt(KEY_BACKGROUND, FULL),
                saved.getInt(KEY_SPACING, 0), saved.getInt(KEY_SEPARATOR, SEPARATOR_BULLET),
                saved.getBoolean(KEY_SOURCE, false), saved.getBoolean(KEY_TIME, false),
                saved.getInt(KEY_MODE, TICKER_SCROLL), tickerEnabled(context),
                saved.getBoolean(KEY_BARE, false));
    }

    public static void setTicker(Context context, Ticker value) {
        preferences(context).edit()
                .putInt(KEY_SPEED, Math.round(value.speed * 100f))
                .putInt(KEY_TEXT, Math.round(value.textScale * 100f))
                .putInt(KEY_COLOR, value.color)
                .putInt(KEY_BACKGROUND, Math.round(value.background * 100f))
                .putInt(KEY_SPACING, value.spacingDp)
                .putInt(KEY_SEPARATOR, value.separator)
                .putBoolean(KEY_SOURCE, value.showSource)
                .putBoolean(KEY_TIME, value.showTime)
                .putInt(KEY_MODE, value.rotate ? TICKER_ROTATE : TICKER_SCROLL)
                .putBoolean(KEY_BARE, value.bare)
                .apply();
    }

    /**
     * Keys that change how the ticker looks. Read history and saved articles share this file
     * and are written while the ticker runs, so a listener must ignore them.
     */
    public static boolean isTickerStyleKey(String key) {
        if (key == null) {
            return true;
        }
        return KEY_SPEED.equals(key) || KEY_TEXT.equals(key) || KEY_COLOR.equals(key)
                || KEY_BACKGROUND.equals(key) || KEY_SPACING.equals(key)
                || KEY_SEPARATOR.equals(key) || KEY_SOURCE.equals(key)
                || KEY_TIME.equals(key) || KEY_MODE.equals(key) || KEY_BARE.equals(key);
    }

    /**
     * The strip on the dashboard. This is the same switch the car layout screen uses, because two
     * places hiding one card is how a card ends up hidden with nobody able to find the reason.
     */
    public static boolean tickerEnabled(Context context) {
        return CarHomeCards.shown(context, CarHomeCards.NEWS);
    }

    public static void setTickerEnabled(Context context, boolean enabled) {
        CarHomeCards.setShown(context, CarHomeCards.NEWS, enabled);
    }

    /** A headline the user stopped for, newest first, so the list reads like a queue. */
    public static final class Saved {
        public final String title;
        public final String link;
        public final String source;
        public final long savedAtMillis;

        Saved(String title, String link, String source, long savedAtMillis) {
            this.title = title;
            this.link = link;
            this.source = source;
            this.savedAtMillis = savedAtMillis;
        }
    }

    public static List<Saved> saved(Context context) {
        return decodeSaved(preferences(context).getString("saved_articles", ""));
    }

    public static List<Saved> decodeSaved(String stored) {
        List<Saved> items = new ArrayList<>();
        if (stored == null || stored.isEmpty()) {
            return items;
        }
        for (String part : stored.split(";")) {
            String[] fields = part.split("\\|");
            if (fields.length < 2 || fields[0].isEmpty() || fields[1].isEmpty()) {
                continue;
            }
            long when = 0;
            try {
                when = Long.parseLong(fields[fields.length - 1]);
            } catch (NumberFormatException ignored) {
            }
            items.add(new Saved(fields[0], fields[1],
                    fields.length > 3 ? fields[2] : "", when));
            if (items.size() >= MAX_SAVED) {
                break;
            }
        }
        return items;
    }

    public static String encodeSaved(List<Saved> items) {
        StringBuilder text = new StringBuilder();
        for (Saved item : items) {
            if (item.title.isEmpty() || item.link.isEmpty()) {
                continue;
            }
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(safe(item.title)).append('|').append(item.link).append('|')
                    .append(safe(item.source)).append('|').append(item.savedAtMillis);
        }
        return text.toString();
    }

    /** Keeps an article, or drops it again when it was already there. Returns whether it is kept. */
    public static boolean toggleSaved(Context context, String title, String link, String source) {
        List<Saved> items = saved(context);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).link.equals(link)) {
                items.remove(i);
                preferences(context).edit()
                        .putString("saved_articles", encodeSaved(items)).apply();
                return false;
            }
        }
        items.add(0, new Saved(safe(title), link, safe(source), System.currentTimeMillis()));
        while (items.size() > MAX_SAVED) {
            items.remove(items.size() - 1);
        }
        preferences(context).edit().putString("saved_articles", encodeSaved(items)).apply();
        return true;
    }

    public static boolean isSaved(Context context, String link) {
        for (Saved item : saved(context)) {
            if (item.link.equals(link)) {
                return true;
            }
        }
        return false;
    }

    /** Headlines the strip or the list already showed, newest last. */
    public static List<String> readLinks(Context context) {
        String stored = preferences(context).getString(KEY_READ, "");
        List<String> links = new ArrayList<>();
        if (stored == null || stored.isEmpty()) {
            return links;
        }
        Collections.addAll(links, stored.split(";"));
        return links;
    }

    public static void markRead(Context context, String link) {
        if (link == null || link.isEmpty()) {
            return;
        }
        List<String> links = readLinks(context);
        if (links.contains(link)) {
            return;
        }
        links.add(link);
        while (links.size() > MAX_READ) {
            links.remove(0);
        }
        preferences(context).edit().putString(KEY_READ, String.join(";", links)).apply();
    }

    /** Everything on the screen at once, so the strip never repeats a headline still in view. */
    public static void markAllRead(Context context,
            List<NewsWeatherRepository.NewsItem> items) {
        List<String> links = readLinks(context);
        boolean changed = false;
        for (NewsWeatherRepository.NewsItem item : items) {
            if (item.link.isEmpty() || links.contains(item.link)) {
                continue;
            }
            links.add(item.link);
            changed = true;
        }
        while (links.size() > MAX_READ) {
            links.remove(0);
        }
        if (changed) {
            preferences(context).edit().putString(KEY_READ, String.join(";", links)).apply();
        }
    }

    /** The headline the strip crawled last, so a refresh picks up after it instead of at the top. */
    public static String lastShown(Context context) {
        return preferences(context).getString(KEY_LAST_SHOWN, "");
    }

    public static void setLastShown(Context context, String link) {
        if (link != null && !link.isEmpty()) {
            preferences(context).edit().putString(KEY_LAST_SHOWN, link).apply();
        }
    }

    /** Bytes the remembered read headlines take, which is all the news cache keeps on disk. */
    public static long cacheBytes(Context context) {
        SharedPreferences prefs = preferences(context);
        String read = prefs.getString(KEY_READ, "");
        String last = prefs.getString(KEY_LAST_SHOWN, "");
        long bytes = read == null ? 0
                : read.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        return bytes + (last == null ? 0
                : last.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
    }

    /** How many headlines the news cache remembers as read. */
    public static int cacheEntries(Context context) {
        return readLinks(context).size();
    }

    /** Forgets which headlines were read and where the strip stopped; settings and saved articles stay. */
    public static void clearCache(Context context) {
        preferences(context).edit()
                .remove(KEY_READ)
                .remove(KEY_LAST_SHOWN)
                .apply();
    }

    /** Back to the sources the app shipped with: no extra subjects, no feeds of anybody's own. */
    public static void restoreSources(Context context) {
        preferences(context).edit()
                .remove(KEY_CATEGORIES)
                .remove(KEY_FEEDS)
                .remove(KEY_FEED_ORDER)
                .remove(KEY_LANGUAGE)
                .remove(KEY_BLOCKED)
                .remove(KEY_PRIORITY)
                .apply();
    }

    /**
     * Everything, including the strip's look and the articles kept for later. Whether the strip is on
     * at all belongs to the layout screen and is left exactly where that screen put it.
     */
    public static void clear(Context context) {
        restoreSources(context);
        preferences(context).edit()
                .remove(KEY_SPEED)
                .remove(KEY_TEXT)
                .remove(KEY_COLOR)
                .remove(KEY_BACKGROUND)
                .remove(KEY_SPACING)
                .remove(KEY_SEPARATOR)
                .remove(KEY_SOURCE)
                .remove(KEY_TIME)
                .remove(KEY_MODE)
                .remove(KEY_READ)
                .remove(KEY_LAST_SHOWN)
                .remove("saved_articles")
                .apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
