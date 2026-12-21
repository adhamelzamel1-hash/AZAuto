package org.adham.drivdeck;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One search box over everything AZAuto can already offer the car: favourites, live channels,
 * movies, series, files on this phone, downloads and YouTube references.
 *
 * The index owns nothing. Adding a hit copies what the screen already holds, and clearing the
 * index leaves favourites, downloads, providers and files exactly where they were. Matching goes
 * through {@link SearchText}, so a title typed without diacritics still finds the provider's
 * spelling, and every hit carries the identity its screen would have played.
 */
public final class UniversalSearch {
    public enum Group {
        FAVOURITE,
        LIVE,
        MOVIE,
        SERIES,
        OFFLINE,
        DOWNLOAD,
        YOUTUBE
    }

    /** One playable row; a YouTube reference holds its video id instead of a DeckItem. */
    public static final class Hit {
        public final Group group;
        public final String title;
        public final String subtitle;
        public final String folded;
        public final DeckItem item;
        public final String sourceId;
        public final String providerName;
        public final String youtubeId;

        private Hit(Group group, String title, String subtitle, DeckItem item, String sourceId,
                    String providerName, String youtubeId) {
            this.group = group == null ? Group.LIVE : group;
            this.title = title == null ? "" : title;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.folded = SearchText.fold(this.title);
            this.item = item;
            this.sourceId = sourceId == null ? "" : sourceId;
            this.providerName = providerName == null ? "" : providerName;
            this.youtubeId = youtubeId == null ? "" : youtubeId;
        }

        public static Hit media(Group group, DeckItem item) {
            if (item == null) {
                return null;
            }
            return new Hit(group, item.title, item.subtitle, item, "", "", null);
        }

        /** A series is not playable on its own; the screen asks the provider for its episodes. */
        public static Hit series(String sourceId, String providerName, String id, String name) {
            String provider = providerName == null ? "" : providerName;
            DeckItem item = new DeckItem(id == null ? "" : id, name == null ? "" : name,
                    provider, "", DeckItem.Kind.IPTV);
            return new Hit(Group.SERIES, name, provider, item, sourceId, provider, null);
        }

        public static Hit youtube(String videoId, String title) {
            if (videoId == null || videoId.isEmpty()) {
                return null;
            }
            return new Hit(Group.YOUTUBE, title, "", null, "", "", videoId);
        }

        public String key() {
            String id = item != null ? item.id : youtubeId;
            return group.name() + "|" + id;
        }
    }

    private UniversalSearch() {
    }

    /** A thread-safe bag of hits; adding the same identity twice keeps the first copy only. */
    public static final class Index {
        private final List<Hit> hits = new ArrayList<>();
        private final Set<String> seen = new HashSet<>();

        public synchronized boolean add(Hit hit) {
            if (hit == null || hit.folded.isEmpty()) {
                return false;
            }
            if (!seen.add(hit.key())) {
                return false;
            }
            hits.add(hit);
            return true;
        }

        public synchronized int size() {
            return hits.size();
        }

        public synchronized void clear() {
            hits.clear();
            seen.clear();
        }

        /**
         * Hits whose title contains every token of the query, grouped in {@link Group} order and
         * capped per group. Within a group, titles that begin a word with the first token come
         * before those that merely contain it.
         */
        public synchronized List<Hit> find(String query, Group filter, int limitPerGroup) {
            List<Hit> results = new ArrayList<>();
            List<String> tokens = SearchText.tokens(query);
            if (tokens.isEmpty()) {
                return results;
            }
            String first = tokens.get(0);
            int limit = limitPerGroup <= 0 ? Integer.MAX_VALUE : limitPerGroup;
            for (Group group : Group.values()) {
                if (filter != null && filter != group) {
                    continue;
                }
                List<Hit> leading = new ArrayList<>();
                List<Hit> inside = new ArrayList<>();
                for (Hit hit : hits) {
                    if (hit.group != group || !SearchText.matches(hit.folded, tokens)) {
                        continue;
                    }
                    if (hit.folded.startsWith(first) || hit.folded.contains(" " + first)) {
                        leading.add(hit);
                    } else {
                        inside.add(hit);
                    }
                }
                int added = 0;
                for (Hit hit : leading) {
                    if (added >= limit) {
                        break;
                    }
                    results.add(hit);
                    added++;
                }
                for (Hit hit : inside) {
                    if (added >= limit) {
                        break;
                    }
                    results.add(hit);
                    added++;
                }
            }
            return results;
        }
    }
}
