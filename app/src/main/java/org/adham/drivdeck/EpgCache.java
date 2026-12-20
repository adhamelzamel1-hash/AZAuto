package org.adham.drivdeck;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Indexed per-provider EPG cache. Stored as a compact line format grouped by EPG channel so
 * a guide lookup never has to scan other channels. Contains programme data only; never
 * stream URLs or credentials. Entries that ended more than {@link #RETENTION_MS} ago are
 * dropped automatically on every read, write and access.
 */
public final class EpgCache {
    public static final long RETENTION_MS = 24L * 3_600_000L;
    private static final String HEADER = "AZEPG2";

    public static final class Data {
        private long updatedAt;
        private final Map<String, List<String>> names = new LinkedHashMap<>();
        private final Map<String, List<EpgProgramme>> programmes = new LinkedHashMap<>();

        public synchronized long updatedAt() {
            return updatedAt;
        }

        public synchronized void setUpdatedAt(long value) {
            updatedAt = value;
        }

        public synchronized void putNames(String epgId, List<String> displayNames) {
            if (epgId == null || epgId.isEmpty()) {
                return;
            }
            List<String> copy = new ArrayList<>();
            if (displayNames != null) {
                for (String name : displayNames) {
                    if (name != null && !name.trim().isEmpty() && !copy.contains(name.trim())
                            && copy.size() < 8) {
                        copy.add(name.trim());
                    }
                }
            }
            if (copy.isEmpty()) {
                names.remove(epgId);
            } else {
                names.put(epgId, copy);
            }
        }

        public synchronized void putChannel(String epgId, List<EpgProgramme> list) {
            if (epgId == null || epgId.isEmpty()) {
                return;
            }
            if (list == null || list.isEmpty()) {
                programmes.remove(epgId);
                return;
            }
            List<EpgProgramme> copy = new ArrayList<>();
            for (EpgProgramme programme : list) {
                if (programme != null && programme.valid()) {
                    copy.add(programme.channelId.isEmpty()
                            ? new EpgProgramme(epgId, programme.title, programme.description,
                            programme.startMillis, programme.endMillis)
                            : programme);
                }
            }
            Collections.sort(copy);
            if (copy.isEmpty()) {
                programmes.remove(epgId);
            } else {
                programmes.put(epgId, copy);
            }
        }

        public synchronized void prune(long now) {
            long cutoff = now - RETENTION_MS;
            Iterator<Map.Entry<String, List<EpgProgramme>>> iterator = programmes.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, List<EpgProgramme>> entry = iterator.next();
                List<EpgProgramme> list = entry.getValue();
                int drop = 0;
                while (drop < list.size() && list.get(drop).endMillis < cutoff) {
                    drop++;
                }
                if (drop > 0) {
                    list.subList(0, drop).clear();
                }
                if (list.isEmpty()) {
                    iterator.remove();
                }
            }
        }

        public synchronized List<EpgProgramme> programmesFor(String epgId) {
            if (epgId == null || epgId.isEmpty()) {
                return new ArrayList<>();
            }
            List<EpgProgramme> list = programmes.get(epgId);
            if (list == null) {
                String lower = epgId.toLowerCase(Locale.ROOT);
                for (Map.Entry<String, List<EpgProgramme>> entry : programmes.entrySet()) {
                    if (entry.getKey().toLowerCase(Locale.ROOT).equals(lower)) {
                        list = entry.getValue();
                        break;
                    }
                }
            }
            return list == null ? new ArrayList<>() : new ArrayList<>(list);
        }

        public synchronized boolean hasChannel(String epgId) {
            if (epgId == null || epgId.isEmpty()) {
                return false;
            }
            if (programmes.containsKey(epgId)) {
                return true;
            }
            String lower = epgId.toLowerCase(Locale.ROOT);
            for (String key : programmes.keySet()) {
                if (key.toLowerCase(Locale.ROOT).equals(lower)) {
                    return true;
                }
            }
            return false;
        }

        public synchronized List<String> namesFor(String epgId) {
            if (epgId == null || epgId.isEmpty()) {
                return new ArrayList<>();
            }
            List<String> list = names.get(epgId);
            if (list == null) {
                String lower = epgId.toLowerCase(Locale.ROOT);
                for (Map.Entry<String, List<String>> entry : names.entrySet()) {
                    if (entry.getKey().toLowerCase(Locale.ROOT).equals(lower)) {
                        list = entry.getValue();
                        break;
                    }
                }
            }
            return list == null ? new ArrayList<>() : new ArrayList<>(list);
        }

        public synchronized List<String> channelIds() {
            return new ArrayList<>(names.keySet());
        }

        public synchronized Map<String, List<EpgProgramme>> snapshot() {
            Map<String, List<EpgProgramme>> copy = new LinkedHashMap<>();
            for (Map.Entry<String, List<EpgProgramme>> entry : programmes.entrySet()) {
                copy.put(entry.getKey(), new ArrayList<>(entry.getValue()));
            }
            return copy;
        }

        public synchronized Map<String, List<String>> namesSnapshot() {
            Map<String, List<String>> copy = new LinkedHashMap<>();
            for (Map.Entry<String, List<String>> entry : names.entrySet()) {
                copy.put(entry.getKey(), new ArrayList<>(entry.getValue()));
            }
            return copy;
        }

        public synchronized int totalProgrammes() {
            int total = 0;
            for (List<EpgProgramme> list : programmes.values()) {
                total += list.size();
            }
            return total;
        }

        /** Channels that actually have stored programmes. */
        public synchronized int channelCount() {
            return programmes.size();
        }
    }

    private EpgCache() {
    }

    public static File fileFor(File dir, String sourceId) {
        String safe = sourceId == null ? "default" : sourceId.replaceAll("[^A-Za-z0-9_-]", "_");
        return new File(dir, safe + ".epg");
    }

    public static Data read(File file, long now) {
        Data data = new Data();
        if (file == null || !file.exists() || file.length() == 0) {
            return data;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8), 32 * 1024)) {
            String line = reader.readLine();
            if (!HEADER.equals(line)) {
                return data;
            }
            List<EpgProgramme> raw = new ArrayList<>();
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("U ")) {
                    data.setUpdatedAt(parseLong(line.substring(2).trim(), 0L));
                } else if (line.startsWith("C ")) {
                    String[] parts = line.split(" ", -1);
                    if (parts.length >= 2) {
                        String id = decode(parts[1]);
                        if (!id.isEmpty()) {
                            List<String> display = new ArrayList<>();
                            for (int i = 2; i < parts.length; i++) {
                                String name = decode(parts[i]);
                                if (!name.isEmpty()) {
                                    display.add(name);
                                }
                            }
                            data.putNames(id, display);
                        }
                    }
                } else if (line.startsWith("P ")) {
                    String[] parts = line.split(" ", -1);
                    if (parts.length >= 5) {
                        String id = decode(parts[1]);
                        long start = parseLong(parts[2], -1);
                        long end = parseLong(parts[3], -1);
                        String title = decode(parts[4]);
                        String desc = parts.length > 5 ? decode(parts[5]) : "";
                        EpgProgramme programme = new EpgProgramme(id, title, desc, start, end);
                        if (!id.isEmpty() && programme.valid()) {
                            raw.add(programme);
                        }
                    }
                }
            }
            Map<String, List<EpgProgramme>> grouped = new LinkedHashMap<>();
            for (EpgProgramme programme : raw) {
                List<EpgProgramme> list = grouped.get(programme.channelId);
                if (list == null) {
                    list = new ArrayList<>();
                    grouped.put(programme.channelId, list);
                }
                list.add(programme);
            }
            for (Map.Entry<String, List<EpgProgramme>> entry : grouped.entrySet()) {
                data.putChannel(entry.getKey(), entry.getValue());
            }
        } catch (Exception ignored) {
            return new Data();
        }
        data.prune(now);
        return data;
    }

    public static void write(File file, Data data, long now) {
        if (file == null || data == null) {
            return;
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            File temp = new File(file.getPath() + ".tmp");
            synchronized (data) {
                data.prune(now);
                try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                        new FileOutputStream(temp), StandardCharsets.UTF_8), 32 * 1024)) {
                    writer.write(HEADER);
                    writer.newLine();
                    writer.write("U " + data.updatedAt());
                    writer.newLine();
                    for (Map.Entry<String, List<String>> entry : data.names.entrySet()) {
                        StringBuilder line = new StringBuilder("C ").append(encode(entry.getKey()));
                        for (String name : entry.getValue()) {
                            line.append(' ').append(encode(name));
                        }
                        writer.write(line.toString());
                        writer.newLine();
                    }
                    for (Map.Entry<String, List<EpgProgramme>> entry : data.programmes.entrySet()) {
                        String id = encode(entry.getKey());
                        for (EpgProgramme programme : entry.getValue()) {
                            writer.write("P " + id + " " + programme.startMillis + " "
                                    + programme.endMillis + " " + encode(programme.title) + " "
                                    + encode(programme.description));
                            writer.newLine();
                        }
                    }
                }
            }
            if (file.exists() && !file.delete()) {
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
                return;
            }
            if (!temp.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
        } catch (Exception ignored) {
        }
    }

    public static void delete(File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private static String encode(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }

    private static long parseLong(String value, long fallback) {
        try {
            return Long.parseLong(value.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }
}
