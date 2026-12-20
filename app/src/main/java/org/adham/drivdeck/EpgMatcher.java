package org.adham.drivdeck;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reliable channel to EPG matching: identifiers first, then normalised display names. */
public final class EpgMatcher {
    private EpgMatcher() {
    }

    /**
     * Canonical channel name: bracketed notes removed, trailing quality tokens stripped
     * ("HD", "FHD", "4K", "HEVC" ...), lowercase letters and digits only.
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder stripped = new StringBuilder();
        int depth = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '(' || c == '[') {
                depth++;
            } else if (c == ')' || c == ']') {
                if (depth > 0) {
                    depth--;
                }
            } else if (depth == 0) {
                stripped.append(c);
            }
        }
        String base = ChannelQuality.parse(stripped.toString()).baseName;
        return ChannelQuality.normalize(base).replace(" ", "");
    }

    /**
     * Resolves the EPG channel key for a channel: manual mapping, then the playlist/EPG
     * identifier, then a normalised name match against cached XMLTV channels, and finally a
     * per-stream key used to store on-demand short EPG for Xtream channels without an id.
     */
    public static String resolveEpgId(IptvParser.Channel channel, EpgCache.Data data,
                                      Map<String, String> manualMap) {
        if (channel == null) {
            return "";
        }
        if (manualMap != null) {
            String manual = manualMap.get(channel.id);
            if (manual != null && !manual.trim().isEmpty()) {
                return manual.trim();
            }
        }
        String epgId = channel.epgId == null ? "" : channel.epgId.trim();
        if (!epgId.isEmpty()) {
            return epgId;
        }
        String key = normalize(channel.name);
        if (data != null && !key.isEmpty()) {
            String matched = matchByName(data, key);
            if (!matched.isEmpty()) {
                return matched;
            }
        }
        String streamId = channel.streamId == null ? "" : channel.streamId.trim();
        if (!streamId.isEmpty()) {
            return "stream:" + streamId;
        }
        return "";
    }

    private static String matchByName(EpgCache.Data data, String normalizedName) {
        for (Map.Entry<String, List<String>> entry : data.namesSnapshot().entrySet()) {
            String id = entry.getKey();
            if (normalize(id).equals(normalizedName)) {
                return id;
            }
            for (String name : entry.getValue()) {
                if (normalize(name).equals(normalizedName)) {
                    return id;
                }
            }
        }
        return "";
    }

    /** Builds an XMLTV filter that keeps the channels a playlist can reference. */
    public static EpgXmltv.Filter buildFilter(List<IptvParser.Channel> channels,
                                              Map<String, String> manualMap) {
        EpgXmltv.Filter filter = new EpgXmltv.Filter();
        if (channels == null) {
            return filter;
        }
        for (IptvParser.Channel channel : channels) {
            if (channel == null) {
                continue;
            }
            if (manualMap != null) {
                String manual = manualMap.get(channel.id);
                if (manual != null && !manual.trim().isEmpty()) {
                    filter.addId(manual.trim());
                }
            }
            if (!channel.epgId.isEmpty()) {
                filter.addId(channel.epgId);
            }
            filter.addName(channel.name);
        }
        return filter;
    }

    /**
     * Bulk variant of {@link #resolveEpgId} for a whole playlist. The normalised name index is
     * built once so resolving thousands of channels stays linear.
     */
    public static Map<String, String> resolveIndex(List<IptvParser.Channel> channels,
                                                    EpgCache.Data data,
                                                    Map<String, String> manualMap) {
        Map<String, String> resolved = new HashMap<>();
        if (channels == null || channels.isEmpty()) {
            return resolved;
        }
        Map<String, String> byName = nameIndex(data);
        for (IptvParser.Channel channel : channels) {
            if (channel == null) {
                continue;
            }
            String key = manualMap == null ? "" : trim(manualMap.get(channel.id));
            if (key.isEmpty()) {
                key = trim(channel.epgId);
            }
            if (key.isEmpty()) {
                String name = normalize(channel.name);
                String found = name.isEmpty() ? null : byName.get(name);
                key = found == null ? "" : found;
            }
            if (key.isEmpty() && !trim(channel.streamId).isEmpty()) {
                key = "stream:" + channel.streamId.trim();
            }
            if (!key.isEmpty()) {
                resolved.put(channel.id, key);
            }
        }
        return resolved;
    }

    private static Map<String, String> nameIndex(EpgCache.Data data) {
        Map<String, String> index = new HashMap<>();
        if (data == null) {
            return index;
        }
        for (Map.Entry<String, List<String>> entry : data.namesSnapshot().entrySet()) {
            putName(index, entry.getKey(), entry.getKey());
            for (String name : entry.getValue()) {
                putName(index, name, entry.getKey());
            }
        }
        return index;
    }

    private static void putName(Map<String, String> index, String name, String epgId) {
        String key = normalize(name);
        if (!key.isEmpty()) {
            index.put(key, epgId);
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    /** Applies the manual time offset (positive values move programmes later). */
    public static List<EpgProgramme> shifted(List<EpgProgramme> programmes, long offsetMillis) {
        List<EpgProgramme> result = new ArrayList<>();
        if (programmes == null) {
            return result;
        }
        for (EpgProgramme programme : programmes) {
            if (programme != null) {
                result.add(programme.shifted(offsetMillis));
            }
        }
        return result;
    }

    public static EpgProgramme current(List<EpgProgramme> programmes, long now) {
        if (programmes == null) {
            return null;
        }
        for (EpgProgramme programme : programmes) {
            if (programme.contains(now)) {
                return programme;
            }
        }
        return null;
    }

    public static EpgProgramme next(List<EpgProgramme> programmes, long now) {
        if (programmes == null) {
            return null;
        }
        for (EpgProgramme programme : programmes) {
            if (programme.startMillis > now) {
                return programme;
            }
        }
        return null;
    }
}
