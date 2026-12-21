package org.adham.drivdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.util.DisplayMetrics;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Optional appearance overrides for the phone. Every value is absent until the viewer opens the
 * appearance screen and picks something, so the shipped look stays exactly what it was. The car
 * display keeps its own look and never reads these.
 */
public final class AppearancePrefs {
    public static final String PREFS = "app_appearance_v1";

    public static final String ACCENT_DEFAULT = "default";
    public static final String ACCENT_EMBER = "ember";
    public static final String ACCENT_CUSTOM = "custom";

    public static final String THEME_DEFAULT = "default";
    public static final String THEME_AMOLED = "amoled";
    public static final String THEME_BLUE = "blue";
    public static final String THEME_GRAPHITE = "graphite";

    public static final int[] OPACITY_CHOICES = {40, 60, 80, 100};
    public static final int[] FONT_CHOICES = {85, 100, 115, 130};
    public static final int[] ANIM_SPEED_CHOICES = {50, 100, 150};
    public static final int DEFAULT_PERCENT = 100;
    public static final int MIN_OPACITY = 30;
    public static final int MIN_FONT = 85;
    public static final int MAX_FONT = 130;

    public static final int EMBER_DARK = 0xFFFF6B3D;
    public static final int EMBER_DAY = 0xFFC2410C;
    public static final int INK_DARK = 0xFF090D16;
    public static final int INK_LIGHT = 0xFFFFFFFF;

    private static final String KEY_ACCENT = "accent";
    private static final String KEY_CUSTOM_ACCENT = "custom_accent";
    private static final String KEY_VARIANT = "theme_variant";
    private static final String KEY_BG_OPACITY = "background_opacity";
    private static final String KEY_CARD_OPACITY = "card_opacity";
    private static final String KEY_FONT = "font_scale";
    private static final String KEY_ANIMATIONS = "animations";
    private static final String KEY_ANIM_SPEED = "animation_speed";
    private static final String KEY_WALLPAPER = "wallpaper";
    private static final String KEY_PROFILES = "profiles";

    public static final String EXPORT_SCHEMA = "azauto.appearance";
    public static final int EXPORT_VERSION = 1;
    private static final int MAX_PROFILE_NAME = 40;
    private static final int MAX_PROFILES = 20;
    private static final int MAX_IMPORT_CHARS = 16384;

    private static final String WALLPAPER_FILE = "appearance_wallpaper";

    private static String cachedWallpaperPath;
    private static long cachedWallpaperStamp;
    private static Bitmap cachedWallpaper;

    private AppearancePrefs() {
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ── sanitizers ─────────────────────────────────────────────────────────────────────────────

    public static String sanitizeAccent(String value) {
        if (ACCENT_EMBER.equals(value) || ACCENT_CUSTOM.equals(value)) {
            return value;
        }
        return ACCENT_DEFAULT;
    }

    /** Accepts "#RRGGBB" or "RRGGBB" and answers "#RRGGBB" in upper case, or "" if unusable. */
    public static String sanitizeHex(String value) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        if (!text.matches("[0-9a-fA-F]{6}")) {
            return "";
        }
        return "#" + text.toUpperCase(Locale.US);
    }

    public static String sanitizeVariant(String value) {
        if (THEME_AMOLED.equals(value) || THEME_BLUE.equals(value)
                || THEME_GRAPHITE.equals(value)) {
            return value;
        }
        return THEME_DEFAULT;
    }

    public static int sanitizeOpacity(int percent) {
        return Math.max(MIN_OPACITY, Math.min(100, percent));
    }

    public static int sanitizeFont(int percent) {
        return Math.max(MIN_FONT, Math.min(MAX_FONT, percent));
    }

    public static int sanitizeAnimSpeed(int percent) {
        return percent <= 0 ? DEFAULT_PERCENT
                : Math.max(25, Math.min(200, percent));
    }

    // ── pure colour maths ──────────────────────────────────────────────────────────────────────

    public static int applyOpacity(int color, int percent) {
        int alpha = Math.round(((color >>> 24) & 0xFF) * (sanitizeOpacity(percent) / 100f));
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    /** The accent the viewer picked, or {@code fallback} for the shipped default. */
    public static int accentColor(String accent, String customHex, boolean dark, int fallback) {
        String mode = sanitizeAccent(accent);
        if (ACCENT_EMBER.equals(mode)) {
            return dark ? EMBER_DARK : EMBER_DAY;
        }
        if (ACCENT_CUSTOM.equals(mode)) {
            String hex = sanitizeHex(customHex);
            if (!hex.isEmpty()) {
                return parseHex(hex);
            }
        }
        return fallback;
    }

    private static int parseHex(String hex) {
        return (int) Long.parseLong(hex.substring(1), 16) | 0xFF000000;
    }

    /** Text and icons drawn on top of the accent: dark ink on bright colours, white on dark ones. */
    public static int accentForeground(int accent) {
        double lum = (0.299 * ((accent >>> 16) & 0xFF) + 0.587 * ((accent >>> 8) & 0xFF)
                + 0.114 * (accent & 0xFF)) / 255.0;
        return lum >= 0.45 ? INK_DARK : INK_LIGHT;
    }

    /** The dark palette a variant swaps in; resources it does not name keep the shipped colour. */
    public static int darkOverride(String variant, int resource, int base) {
        String mode = sanitizeVariant(variant);
        if (THEME_DEFAULT.equals(mode)) {
            return base;
        }
        if (THEME_AMOLED.equals(mode)) {
            if (resource == R.color.deck_background) return 0xFF000000;
            if (resource == R.color.deck_surface) return 0xFF0A0A0A;
            if (resource == R.color.deck_surface_elevated) return 0xFF151515;
            if (resource == R.color.deck_border) return 0xFF262626;
            if (resource == R.color.deck_accent_dark) return 0xFF050505;
        } else if (THEME_BLUE.equals(mode)) {
            if (resource == R.color.deck_background) return 0xFF06101F;
            if (resource == R.color.deck_surface) return 0xFF0D1B30;
            if (resource == R.color.deck_surface_elevated) return 0xFF152742;
            if (resource == R.color.deck_border) return 0xFF20395C;
            if (resource == R.color.deck_accent_dark) return 0xFF040B16;
        } else if (THEME_GRAPHITE.equals(mode)) {
            if (resource == R.color.deck_background) return 0xFF101010;
            if (resource == R.color.deck_surface) return 0xFF1B1B1B;
            if (resource == R.color.deck_surface_elevated) return 0xFF262626;
            if (resource == R.color.deck_border) return 0xFF383838;
            if (resource == R.color.deck_accent_dark) return 0xFF0B0B0B;
        }
        return base;
    }

    /**
     * The gradient behind every phone screen. Unchanged unless a variant or an opacity below a
     * hundred percent was picked.
     */
    public static int[] gradientColors(String variant, int bgOpacity, boolean dark,
                                       int[] defaults) {
        String mode = sanitizeVariant(variant);
        int opacity = sanitizeOpacity(bgOpacity);
        if (THEME_DEFAULT.equals(mode) && opacity == 100) {
            return defaults.clone();
        }
        int[] out = defaults.clone();
        if (dark && !THEME_DEFAULT.equals(mode)) {
            int bottom = darkOverride(mode, R.color.deck_background, out[1]);
            out[0] = lighten(bottom, 0.06f);
            out[1] = bottom;
        }
        if (opacity < 100) {
            for (int i = 0; i < out.length; i++) {
                out[i] = applyOpacity(out[i], opacity);
            }
        }
        return out;
    }

    private static int lighten(int color, float amount) {
        int alpha = (color >>> 24) & 0xFF;
        int r = Math.min(255, Math.round(((color >>> 16) & 0xFF)
                + (255 - ((color >>> 16) & 0xFF)) * amount));
        int g = Math.min(255, Math.round(((color >>> 8) & 0xFF)
                + (255 - ((color >>> 8) & 0xFF)) * amount));
        int b = Math.min(255, Math.round((color & 0xFF)
                + (255 - (color & 0xFF)) * amount));
        return ((alpha & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    // ── stored values ──────────────────────────────────────────────────────────────────────────

    public static String accent(Context context) {
        return sanitizeAccent(preferences(context).getString(KEY_ACCENT, ACCENT_DEFAULT));
    }

    public static String customAccent(Context context) {
        return sanitizeHex(preferences(context).getString(KEY_CUSTOM_ACCENT, ""));
    }

    public static String variant(Context context) {
        return sanitizeVariant(preferences(context).getString(KEY_VARIANT, THEME_DEFAULT));
    }

    public static int backgroundOpacity(Context context) {
        return sanitizeOpacity(preferences(context).getInt(KEY_BG_OPACITY, DEFAULT_PERCENT));
    }

    public static int cardOpacity(Context context) {
        return sanitizeOpacity(preferences(context).getInt(KEY_CARD_OPACITY, DEFAULT_PERCENT));
    }

    public static int fontPercent(Context context) {
        return sanitizeFont(preferences(context).getInt(KEY_FONT, DEFAULT_PERCENT));
    }

    public static float fontScale(Context context) {
        return fontPercent(context) / 100f;
    }

    public static boolean animations(Context context) {
        return preferences(context).getBoolean(KEY_ANIMATIONS, true);
    }

    public static int animSpeedPercent(Context context) {
        return sanitizeAnimSpeed(preferences(context).getInt(KEY_ANIM_SPEED, DEFAULT_PERCENT));
    }

    /** How long an animation of {@code baseMs} should run under the viewer's motion choices. */
    public static long animDuration(Context context, long baseMs) {
        if (!animations(context)) {
            return 0L;
        }
        return Math.max(1L, baseMs * animSpeedPercent(context) / 100L);
    }

    public static void setAccent(Context context, String accent, String customHex) {
        String mode = sanitizeAccent(accent);
        String cleanHex = sanitizeHex(customHex);
        if (ACCENT_CUSTOM.equals(mode) && cleanHex.isEmpty()) {
            mode = ACCENT_DEFAULT;
        }
        SharedPreferences.Editor edit = preferences(context).edit();
        if (ACCENT_DEFAULT.equals(mode)) {
            edit.remove(KEY_ACCENT);
        } else {
            edit.putString(KEY_ACCENT, mode);
        }
        if (ACCENT_CUSTOM.equals(mode)) {
            edit.putString(KEY_CUSTOM_ACCENT, cleanHex);
        } else {
            edit.remove(KEY_CUSTOM_ACCENT);
        }
        edit.commit();
    }

    public static void setVariant(Context context, String variant) {
        String mode = sanitizeVariant(variant);
        SharedPreferences.Editor edit = preferences(context).edit();
        if (THEME_DEFAULT.equals(mode)) {
            edit.remove(KEY_VARIANT);
        } else {
            edit.putString(KEY_VARIANT, mode);
        }
        edit.commit();
    }

    public static void setBackgroundOpacity(Context context, int percent) {
        int value = sanitizeOpacity(percent);
        SharedPreferences.Editor edit = preferences(context).edit();
        if (value == DEFAULT_PERCENT) {
            edit.remove(KEY_BG_OPACITY);
        } else {
            edit.putInt(KEY_BG_OPACITY, value);
        }
        edit.commit();
    }

    public static void setCardOpacity(Context context, int percent) {
        int value = sanitizeOpacity(percent);
        SharedPreferences.Editor edit = preferences(context).edit();
        if (value == DEFAULT_PERCENT) {
            edit.remove(KEY_CARD_OPACITY);
        } else {
            edit.putInt(KEY_CARD_OPACITY, value);
        }
        edit.commit();
    }

    public static void setFontPercent(Context context, int percent) {
        int value = sanitizeFont(percent);
        SharedPreferences.Editor edit = preferences(context).edit();
        if (value == DEFAULT_PERCENT) {
            edit.remove(KEY_FONT);
        } else {
            edit.putInt(KEY_FONT, value);
        }
        edit.commit();
    }

    public static void setAnimations(Context context, boolean enabled) {
        SharedPreferences.Editor edit = preferences(context).edit();
        if (enabled) {
            edit.remove(KEY_ANIMATIONS);
        } else {
            edit.putBoolean(KEY_ANIMATIONS, false);
        }
        edit.commit();
    }

    public static void setAnimSpeedPercent(Context context, int percent) {
        int value = sanitizeAnimSpeed(percent);
        SharedPreferences.Editor edit = preferences(context).edit();
        if (value == DEFAULT_PERCENT) {
            edit.remove(KEY_ANIM_SPEED);
        } else {
            edit.putInt(KEY_ANIM_SPEED, value);
        }
        edit.commit();
    }

    /** True when any override beyond the shipped look is stored. */
    public static boolean isCustomised(Context context) {
        SharedPreferences prefs = preferences(context);
        return !ACCENT_DEFAULT.equals(accent(context))
                || !THEME_DEFAULT.equals(variant(context))
                || backgroundOpacity(context) != DEFAULT_PERCENT
                || cardOpacity(context) != DEFAULT_PERCENT
                || fontPercent(context) != DEFAULT_PERCENT
                || !animations(context)
                || animSpeedPercent(context) != DEFAULT_PERCENT;
    }

    /** Back to the shipped look. Saved profiles are kept; the wallpaper is removed. */
    public static void reset(Context context) {
        SharedPreferences prefs = preferences(context);
        String profiles = prefs.getString(KEY_PROFILES, "");
        clearWallpaper(context);
        prefs.edit().clear().commit();
        if (profiles != null && !profiles.isEmpty()) {
            prefs.edit().putString(KEY_PROFILES, profiles).commit();
        }
    }

    // ── colour resolution hooked into Theme ────────────────────────────────────────────────────

    /**
     * Returns the colour to draw for a theme resource under the saved appearance, or {@code base}
     * when nothing was customised. Never calls back into Theme, so there is no recursion.
     */
    public static int themedColor(Context context, int resource, boolean dark, int base) {
        SharedPreferences prefs = preferences(context);
        String accent = sanitizeAccent(prefs.getString(KEY_ACCENT, ACCENT_DEFAULT));
        String variant = sanitizeVariant(prefs.getString(KEY_VARIANT, THEME_DEFAULT));
        int result = dark ? darkOverride(variant, resource, base) : base;
        if (resource == R.color.deck_accent && !ACCENT_DEFAULT.equals(accent)) {
            result = accentColor(accent, prefs.getString(KEY_CUSTOM_ACCENT, ""), dark, base);
        } else if (resource == R.color.deck_accent_dark && !ACCENT_DEFAULT.equals(accent)) {
            result = accentForeground(
                    accentColor(accent, prefs.getString(KEY_CUSTOM_ACCENT, ""), dark, base));
        } else if (resource == R.color.deck_background) {
            result = applyOpacity(result,
                    sanitizeOpacity(prefs.getInt(KEY_BG_OPACITY, DEFAULT_PERCENT)));
        } else if (resource == R.color.deck_surface || resource == R.color.deck_surface_elevated) {
            result = applyOpacity(result,
                    sanitizeOpacity(prefs.getInt(KEY_CARD_OPACITY, DEFAULT_PERCENT)));
        }
        return result;
    }

    public static int[] gradientColors(Context context, boolean dark, int[] defaults) {
        SharedPreferences prefs = preferences(context);
        return gradientColors(prefs.getString(KEY_VARIANT, THEME_DEFAULT),
                prefs.getInt(KEY_BG_OPACITY, DEFAULT_PERCENT), dark, defaults);
    }

    // ── wallpaper ──────────────────────────────────────────────────────────────────────────────

    public static boolean hasWallpaper(Context context) {
        return wallpaperFile(context).isFile();
    }

    private static File wallpaperFile(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), WALLPAPER_FILE);
    }

    /** Copies the picked picture into private storage. The picker URI is never stored. */
    public static boolean setWallpaper(Context context, InputStream source) {
        if (source == null) {
            return false;
        }
        File target = wallpaperFile(context);
        File temp = new File(target.getParentFile(), WALLPAPER_FILE + ".tmp");
        try (InputStream in = source; FileOutputStream out = new FileOutputStream(temp)) {
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = in.read(buffer)) >= 0) {
                total += read;
                if (total > 12 * 1024 * 1024) {
                    temp.delete();
                    return false;
                }
                out.write(buffer, 0, read);
            }
            out.getFD().sync();
        } catch (Exception failed) {
            temp.delete();
            return false;
        }
        if (Bitmaps.decodeBounds(temp) == null) {
            temp.delete();
            return false;
        }
        if (target.exists() && !target.delete()) {
            temp.delete();
            return false;
        }
        if (!temp.renameTo(target)) {
            temp.delete();
            return false;
        }
        cachedWallpaper = null;
        cachedWallpaperPath = null;
        return true;
    }

    public static void clearWallpaper(Context context) {
        File file = wallpaperFile(context);
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
        cachedWallpaper = null;
        cachedWallpaperPath = null;
    }

    /** A centre-cropped picture under a soft dark wash, or null when no wallpaper is set. */
    public static Drawable wallpaperDrawable(Context context) {
        File file = wallpaperFile(context);
        if (!file.isFile()) {
            return null;
        }
        Bitmap bitmap = wallpaperBitmap(context, file);
        if (bitmap == null) {
            return null;
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int width = Math.max(1, metrics.widthPixels);
        int height = Math.max(1, metrics.heightPixels);
        Drawable picture = new BitmapDrawable(context.getResources(), bitmap);
        picture.setBounds(0, 0, width, height);
        LayerDrawable layers = new LayerDrawable(new Drawable[]{
                picture, new ColorDrawable(0x3505070C)});
        layers.setBounds(0, 0, width, height);
        return layers;
    }

    private static Bitmap wallpaperBitmap(Context context, File file) {
        long stamp = file.lastModified();
        String path = file.getAbsolutePath();
        if (cachedWallpaper != null && !cachedWallpaper.isRecycled()
                && path.equals(cachedWallpaperPath) && stamp == cachedWallpaperStamp) {
            return cachedWallpaper;
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int targetW = Math.max(1, metrics.widthPixels);
        int targetH = Math.max(1, metrics.heightPixels);
        int[] bounds = Bitmaps.decodeBounds(file);
        if (bounds == null || bounds[0] <= 0 || bounds[1] <= 0) {
            return null;
        }
        int sample = 1;
        while (bounds[0] / (sample * 2) >= targetW && bounds[1] / (sample * 2) >= targetH) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap decoded;
        try {
            decoded = BitmapFactory.decodeFile(path, options);
        } catch (OutOfMemoryError tooBig) {
            return null;
        }
        if (decoded == null) {
            return null;
        }
        Bitmap cropped = Bitmaps.centerCrop(decoded, targetW, targetH);
        if (cropped != decoded) {
            decoded.recycle();
        }
        cachedWallpaper = cropped;
        cachedWallpaperPath = path;
        cachedWallpaperStamp = stamp;
        return cropped;
    }

    /** Keeps the bitmap helpers together so the appearance rules above stay easy to read. */
    static final class Bitmaps {
        private Bitmaps() {
        }

        static int[] decodeBounds(File file) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (options.outWidth <= 0 || options.outHeight <= 0) {
                return null;
            }
            return new int[]{options.outWidth, options.outHeight};
        }

        static Bitmap centerCrop(Bitmap source, int targetW, int targetH) {
            int w = source.getWidth();
            int h = source.getHeight();
            if (w <= 0 || h <= 0) {
                return source;
            }
            double srcRatio = w / (double) h;
            double dstRatio = targetW / (double) targetH;
            int cropW = w;
            int cropH = h;
            if (srcRatio > dstRatio) {
                cropW = Math.max(1, (int) Math.round(h * dstRatio));
            } else if (srcRatio < dstRatio) {
                cropH = Math.max(1, (int) Math.round(w / dstRatio));
            }
            int x = (w - cropW) / 2;
            int y = (h - cropH) / 2;
            if (x == 0 && y == 0 && cropW == w && cropH == h) {
                return source;
            }
            return Bitmap.createBitmap(source, x, y, cropW, cropH);
        }
    }

    // ── appearance document: export, import, profiles ──────────────────────────────────────────

    /** The overridable appearance choices as one JSON object, ready to store or export. */
    public static JSONObject toJson(Context context) {
        JSONObject json = new JSONObject();
        try {
            json.put("accent", accent(context));
            json.put("customAccent", customAccent(context));
            json.put("variant", variant(context));
            json.put("backgroundOpacity", backgroundOpacity(context));
            json.put("cardOpacity", cardOpacity(context));
            json.put("fontPercent", fontPercent(context));
            json.put("animations", animations(context));
            json.put("animSpeedPercent", animSpeedPercent(context));
        } catch (JSONException ignored) {
        }
        return json;
    }

    /** Validates and normalises one appearance object. Unknown or bad values fall back safely. */
    public static JSONObject sanitizeSettings(JSONObject raw) {
        JSONObject out = new JSONObject();
        if (raw == null) {
            return out;
        }
        String accent = sanitizeAccent(raw.optString("accent", ACCENT_DEFAULT));
        String custom = sanitizeHex(raw.optString("customAccent", ""));
        if (ACCENT_CUSTOM.equals(accent) && custom.isEmpty()) {
            accent = ACCENT_DEFAULT;
        }
        try {
            out.put("accent", accent);
            out.put("customAccent", ACCENT_CUSTOM.equals(accent) ? custom : "");
            out.put("variant", sanitizeVariant(raw.optString("variant", THEME_DEFAULT)));
            out.put("backgroundOpacity",
                    sanitizeOpacity(raw.optInt("backgroundOpacity", DEFAULT_PERCENT)));
            out.put("cardOpacity",
                    sanitizeOpacity(raw.optInt("cardOpacity", DEFAULT_PERCENT)));
            out.put("fontPercent", sanitizeFont(raw.optInt("fontPercent", DEFAULT_PERCENT)));
            out.put("animations", raw.optBoolean("animations", true));
            out.put("animSpeedPercent",
                    sanitizeAnimSpeed(raw.optInt("animSpeedPercent", DEFAULT_PERCENT)));
        } catch (JSONException ignored) {
        }
        return out;
    }

    /** Applies a validated appearance object over the stored one and bumps the theme. */
    public static void applySettings(Context context, JSONObject raw) {
        JSONObject clean = sanitizeSettings(raw);
        setAccent(context, clean.optString("accent", ACCENT_DEFAULT),
                clean.optString("customAccent", ""));
        setVariant(context, clean.optString("variant", THEME_DEFAULT));
        setBackgroundOpacity(context, clean.optInt("backgroundOpacity", DEFAULT_PERCENT));
        setCardOpacity(context, clean.optInt("cardOpacity", DEFAULT_PERCENT));
        setFontPercent(context, clean.optInt("fontPercent", DEFAULT_PERCENT));
        setAnimations(context, clean.optBoolean("animations", true));
        setAnimSpeedPercent(context, clean.optInt("animSpeedPercent", DEFAULT_PERCENT));
    }

    public static String encodeExport(Context context) {
        JSONObject root = new JSONObject();
        try {
            root.put("schema", EXPORT_SCHEMA);
            root.put("version", EXPORT_VERSION);
            root.put("settings", toJson(context));
        } catch (JSONException ignored) {
        }
        return root.toString();
    }

    /** Parses an exported document; null when it is not a valid appearance export. */
    public static JSONObject parseExport(String text) {
        if (text == null || text.trim().isEmpty() || text.length() > MAX_IMPORT_CHARS) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(text.trim());
            if (!EXPORT_SCHEMA.equals(root.optString("schema", ""))) {
                return null;
            }
            int version = root.optInt("version", 0);
            if (version < 1 || version > EXPORT_VERSION) {
                return null;
            }
            JSONObject settings = root.optJSONObject("settings");
            if (settings == null) {
                return null;
            }
            return sanitizeSettings(settings);
        } catch (JSONException notJson) {
            return null;
        }
    }

    public static final class Profile {
        public final String name;
        public final JSONObject settings;

        Profile(String name, JSONObject settings) {
            this.name = name;
            this.settings = sanitizeSettings(settings);
        }
    }

    /** A name fit for a list row: trimmed, single-spaced, capped; "" when nothing is left. */
    public static String cleanProfileName(String value) {
        if (value == null) {
            return "";
        }
        String text = value.trim().replaceAll("\\s+", " ");
        if (text.length() > MAX_PROFILE_NAME) {
            text = text.substring(0, MAX_PROFILE_NAME).trim();
        }
        return text;
    }

    public static List<Profile> profiles(Context context) {
        return decodeProfiles(preferences(context).getString(KEY_PROFILES, ""));
    }

    public static List<Profile> decodeProfiles(String stored) {
        List<Profile> list = new ArrayList<>();
        if (stored == null || stored.trim().isEmpty()) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(stored);
            for (int i = 0; i < array.length() && list.size() < MAX_PROFILES; i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String name = cleanProfileName(item.optString("name", ""));
                JSONObject settings = item.optJSONObject("settings");
                if (name.isEmpty() || settings == null) {
                    continue;
                }
                boolean duplicate = false;
                for (Profile existing : list) {
                    if (existing.name.equalsIgnoreCase(name)) {
                        duplicate = true;
                        break;
                    }
                }
                if (!duplicate) {
                    list.add(new Profile(name, settings));
                }
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    private static void saveProfiles(Context context, List<Profile> list) {
        JSONArray array = new JSONArray();
        for (Profile profile : list) {
            try {
                array.put(new JSONObject().put("name", profile.name)
                        .put("settings", profile.settings));
            } catch (JSONException ignored) {
            }
        }
        if (array.length() == 0) {
            preferences(context).edit().remove(KEY_PROFILES).commit();
        } else {
            preferences(context).edit().putString(KEY_PROFILES, array.toString()).commit();
        }
    }

    /** Saves the current appearance under a name; replaces a profile with the same name. */
    public static boolean saveProfile(Context context, String rawName) {
        String name = cleanProfileName(rawName);
        if (name.isEmpty()) {
            return false;
        }
        List<Profile> list = profiles(context);
        Profile fresh = new Profile(name, toJson(context));
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equalsIgnoreCase(name)) {
                list.set(i, fresh);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            if (list.size() >= MAX_PROFILES) {
                return false;
            }
            list.add(fresh);
        }
        saveProfiles(context, list);
        return true;
    }

    public static boolean renameProfile(Context context, String from, String rawTo) {
        String source = cleanProfileName(from);
        String target = cleanProfileName(rawTo);
        if (source.isEmpty() || target.isEmpty()) {
            return false;
        }
        List<Profile> list = profiles(context);
        int index = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equalsIgnoreCase(source)) {
                index = i;
            } else if (list.get(i).name.equalsIgnoreCase(target)) {
                return false;
            }
        }
        if (index < 0) {
            return false;
        }
        Profile old = list.get(index);
        list.set(index, new Profile(target, old.settings));
        saveProfiles(context, list);
        return true;
    }

    public static boolean duplicateProfile(Context context, String from, String rawTo) {
        String source = cleanProfileName(from);
        String target = cleanProfileName(rawTo);
        if (source.isEmpty() || target.isEmpty()) {
            return false;
        }
        List<Profile> list = profiles(context);
        Profile original = null;
        for (Profile profile : list) {
            if (profile.name.equalsIgnoreCase(target)) {
                return false;
            }
            if (profile.name.equalsIgnoreCase(source)) {
                original = profile;
            }
        }
        if (original == null || list.size() >= MAX_PROFILES) {
            return false;
        }
        list.add(new Profile(target, original.settings));
        saveProfiles(context, list);
        return true;
    }

    public static boolean deleteProfile(Context context, String name) {
        String clean = cleanProfileName(name);
        if (clean.isEmpty()) {
            return false;
        }
        List<Profile> list = profiles(context);
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).name.equalsIgnoreCase(clean)) {
                list.remove(i);
                removed = true;
            }
        }
        if (removed) {
            saveProfiles(context, list);
        }
        return removed;
    }

    public static boolean applyProfile(Context context, String name) {
        String clean = cleanProfileName(name);
        for (Profile profile : profiles(context)) {
            if (profile.name.equalsIgnoreCase(clean)) {
                applySettings(context, profile.settings);
                return true;
            }
        }
        return false;
    }

    /** Reads a small text document from a picked file, or null when unreadable or too big. */
    public static String readSmallText(InputStream in) {
        if (in == null) {
            return null;
        }
        try (InputStream source = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = source.read(buffer)) >= 0) {
                if (out.size() + read > MAX_IMPORT_CHARS) {
                    return null;
                }
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception failed) {
            return null;
        }
    }

    /** Small accessibility-friendly description for a raw colours row in settings. */
    public static String hexLabel(int color) {
        return String.format(Locale.US, "#%06X", color & 0xFFFFFF);
    }
}
