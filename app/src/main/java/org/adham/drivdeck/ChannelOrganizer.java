package org.adham.drivdeck;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java channel and category organisation: hide, rename, pin, custom order,
 * optional duplicate-quality grouping and preferred quality selection.
 * Never modifies the original playlist; returns a new ordered list.
 */
public final class ChannelOrganizer {
    public static final String PREF_DEFAULT = "default";
    public static final String PREF_AUTO = "auto";

    public static final class Options {
        public boolean groupDuplicates = false;
        public String preferredQuality = PREF_DEFAULT;
        public boolean showHidden = false;
        public Set<String> hiddenIds = new HashSet<>();
        public Map<String, String> renames = new HashMap<>();
        public List<String> pinnedIds = new ArrayList<>();
        public List<String> customOrder = new ArrayList<>();
        public Set<String> hiddenCategories = new HashSet<>();
        public Map<String, String> categoryRenames = new HashMap<>();
        public List<String> categoryOrder = new ArrayList<>();
        public Map<String, String> channelQuality = new HashMap<>();

        public boolean hasChannelChanges() {
            return !hiddenIds.isEmpty() || !renames.isEmpty() || !pinnedIds.isEmpty()
                    || !customOrder.isEmpty();
        }

        public boolean hasCategoryChanges() {
            return !hiddenCategories.isEmpty() || !categoryRenames.isEmpty()
                    || !categoryOrder.isEmpty();
        }

        public String qualityFor(String groupKey, String providerDefault) {
            if (groupKey != null) {
                String override = channelQuality.get(groupKey);
                if (override != null && !override.isEmpty()) {
                    return override;
                }
            }
            if (preferredQuality != null && !preferredQuality.isEmpty()) {
                return preferredQuality;
            }
            return providerDefault == null ? PREF_DEFAULT : providerDefault;
        }

        public Options copy() {
            Options copy = new Options();
            copy.groupDuplicates = groupDuplicates;
            copy.preferredQuality = preferredQuality;
            copy.showHidden = showHidden;
            copy.hiddenIds = new HashSet<>(hiddenIds);
            copy.renames = new HashMap<>(renames);
            copy.pinnedIds = new ArrayList<>(pinnedIds);
            copy.customOrder = new ArrayList<>(customOrder);
            copy.hiddenCategories = new HashSet<>(hiddenCategories);
            copy.categoryRenames = new HashMap<>(categoryRenames);
            copy.categoryOrder = new ArrayList<>(categoryOrder);
            copy.channelQuality = new HashMap<>(channelQuality);
            return copy;
        }
    }

    private static final class Variant {
        final IptvParser.Channel channel;
        final int index;
        final ChannelQuality.Parsed parsed;
        final int fps;
        final int codec;

        Variant(IptvParser.Channel channel, int index, ChannelQuality.Parsed parsed,
                int fps, int codec) {
            this.channel = channel;
            this.index = index;
            this.parsed = parsed;
            this.fps = fps;
            this.codec = codec;
        }
    }

    private static final Comparator<Variant> BEST_FIRST = new Comparator<Variant>() {
        @Override
        public int compare(Variant a, Variant b) {
            int tier = Integer.compare(ChannelQuality.rank(b.parsed.tier),
                    ChannelQuality.rank(a.parsed.tier));
            if (tier != 0) {
                return tier;
            }
            int fps = Integer.compare(b.fps, a.fps);
            if (fps != 0) {
                return fps;
            }
            int codec = Integer.compare(b.codec, a.codec);
            if (codec != 0) {
                return codec;
            }
            return Integer.compare(a.index, b.index);
        }
    };

    private ChannelOrganizer() {
    }

    public static List<IptvParser.Channel> organizeChannels(
            List<IptvParser.Channel> source, Options options) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>();
        }
        if (options == null) {
            return new ArrayList<>(source);
        }
        List<IptvParser.Channel> visible = new ArrayList<>(source.size());
        for (IptvParser.Channel channel : source) {
            if (channel == null) {
                continue;
            }
            if (!options.showHidden && options.hiddenIds.contains(channel.id)) {
                continue;
            }
            if (!options.showHidden && channel.categoryId != null
                    && !channel.categoryId.isEmpty()
                    && options.hiddenCategories.contains(channel.categoryId)) {
                continue;
            }
            String rename = options.renames.get(channel.id);
            if (rename != null && !rename.trim().isEmpty()) {
                visible.add(new IptvParser.Channel(channel.id, rename.trim(), channel.group,
                        channel.logo, channel.uri, channel.categoryId, channel.alternates));
            } else {
                visible.add(channel);
            }
        }

        List<IptvParser.Channel> merged;
        if (options.groupDuplicates && !options.showHidden) {
            merged = groupDuplicates(visible, options);
        } else {
            merged = visible;
        }
        return applyOrder(merged, options);
    }

    private static List<IptvParser.Channel> groupDuplicates(List<IptvParser.Channel> channels,
                                                             Options options) {
        Map<String, List<Variant>> groups = new LinkedHashMap<>();
        Variant[] byIndex = new Variant[channels.size()];
        for (int i = 0; i < channels.size(); i++) {
            IptvParser.Channel channel = channels.get(i);
            ChannelQuality.Parsed parsed = ChannelQuality.parse(channel.name);
            if (!parsed.grouped()) {
                continue;
            }
            int fps = parsed.label.contains("60FPS") ? 2
                    : parsed.label.contains("50FPS") ? 1 : 0;
            int codec = parsed.label.contains("HEVC") ? 1 : 0;
            Variant variant = new Variant(channel, i, parsed, fps, codec);
            String scope = channel.categoryId != null && !channel.categoryId.isEmpty()
                    ? channel.categoryId : (channel.group == null ? "" : channel.group);
            String key = scope + "\u0001" + parsed.key;
            List<Variant> list = groups.get(key);
            if (list == null) {
                list = new ArrayList<>();
                groups.put(key, list);
            }
            list.add(variant);
            byIndex[i] = variant;
        }
        boolean[] consumed = new boolean[channels.size()];
        IptvParser.Channel[] result = new IptvParser.Channel[channels.size()];
        Set<String> emittedGroups = new HashSet<>();
        for (int i = 0; i < channels.size(); i++) {
            Variant variant = byIndex[i];
            if (variant == null) {
                continue;
            }
            String scope = variant.channel.categoryId != null && !variant.channel.categoryId.isEmpty()
                    ? variant.channel.categoryId
                    : (variant.channel.group == null ? "" : variant.channel.group);
            String key = scope + "\u0001" + variant.parsed.key;
            List<Variant> group = groups.get(key);
            if (group == null || group.size() < 2) {
                continue;
            }
            if (!emittedGroups.add(key)) {
                continue;
            }
            List<Variant> best = new ArrayList<>(group);
            Collections.sort(best, BEST_FIRST);
            Variant primary = pick(best, options.qualityFor(variant.parsed.key,
                    options.preferredQuality));
            List<String> alternates = new ArrayList<>();
            for (Variant other : best) {
                if (other != primary && other.channel.uri != null
                        && !other.channel.uri.equals(primary.channel.uri)
                        && !alternates.contains(other.channel.uri)) {
                    alternates.add(other.channel.uri);
                }
            }
            IptvParser.Channel chosen = primary.channel;
            IptvParser.Channel replacement = new IptvParser.Channel(chosen.id, chosen.name,
                    chosen.group, chosen.logo, chosen.uri, chosen.categoryId, alternates);
            int position = Integer.MAX_VALUE;
            for (Variant member : group) {
                consumed[member.index] = true;
                position = Math.min(position, member.index);
            }
            result[position] = replacement;
        }
        List<IptvParser.Channel> out = new ArrayList<>(channels.size());
        for (int i = 0; i < channels.size(); i++) {
            if (result[i] != null) {
                out.add(result[i]);
            } else if (!consumed[i]) {
                out.add(channels.get(i));
            }
        }
        return out;
    }

    private static Variant pick(List<Variant> bestFirst, String preference) {
        String pref = preference == null ? PREF_DEFAULT : preference;
        if (PREF_DEFAULT.equalsIgnoreCase(pref)) {
            // Provider default: the first version in playlist order.
            Variant first = bestFirst.get(0);
            for (Variant candidate : bestFirst) {
                if (candidate.index < first.index) {
                    first = candidate;
                }
            }
            return first;
        }
        ChannelQuality.Tier wanted = ChannelQuality.tierForPreference(pref);
        if (wanted != null) {
            for (Variant candidate : bestFirst) {
                if (candidate.parsed.tier == wanted) {
                    return candidate;
                }
            }
        }
        // "auto" or requested tier unavailable: best available.
        return bestFirst.get(0);
    }

    private static List<IptvParser.Channel> applyOrder(List<IptvParser.Channel> channels,
                                                        Options options) {
        if (options.pinnedIds.isEmpty() && options.customOrder.isEmpty()) {
            return channels;
        }
        Map<String, IptvParser.Channel> byId = new HashMap<>();
        for (IptvParser.Channel channel : channels) {
            if (!byId.containsKey(channel.id)) {
                byId.put(channel.id, channel);
            }
        }
        List<IptvParser.Channel> out = new ArrayList<>(channels.size());
        Set<String> placed = new HashSet<>();
        for (String id : options.pinnedIds) {
            IptvParser.Channel channel = byId.get(id);
            if (channel != null && placed.add(id)) {
                out.add(channel);
            }
        }
        for (String id : options.customOrder) {
            if (options.pinnedIds.contains(id)) {
                continue;
            }
            IptvParser.Channel channel = byId.get(id);
            if (channel != null && placed.add(id)) {
                out.add(channel);
            }
        }
        for (IptvParser.Channel channel : channels) {
            if (placed.add(channel.id)) {
                out.add(channel);
            }
        }
        return out;
    }

    public static List<IptvParser.Category> organizeCategories(
            List<IptvParser.Category> source, Options options) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>();
        }
        if (options == null) {
            return new ArrayList<>(source);
        }
        Map<String, IptvParser.Category> byId = new LinkedHashMap<>();
        for (IptvParser.Category category : source) {
            if (category == null) {
                continue;
            }
            if (!options.showHidden && options.hiddenCategories.contains(category.id)) {
                continue;
            }
            String rename = options.categoryRenames.get(category.id);
            IptvParser.Category value = rename != null && !rename.trim().isEmpty()
                    ? new IptvParser.Category(category.id, rename.trim()) : category;
            byId.put(category.id, value);
        }
        List<IptvParser.Category> out = new ArrayList<>(byId.size());
        Set<String> placed = new HashSet<>();
        for (String id : options.categoryOrder) {
            IptvParser.Category category = byId.get(id);
            if (category != null && placed.add(id)) {
                out.add(category);
            }
        }
        for (IptvParser.Category category : byId.values()) {
            if (placed.add(category.id)) {
                out.add(category);
            }
        }
        return out;
    }
}
