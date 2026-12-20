package org.adham.drivdeck;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** Last valid M3U playlist per provider, kept so refresh failures never empty the list. */
public final class PlaylistCache {
    private static final String DIR = StorageAudit.CHANNELS_DIR;

    private PlaylistCache() {
    }

    private static File directory(Context context) {
        File dir = new File(context.getApplicationContext().getFilesDir(), DIR);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private static File fileFor(Context context, String sourceId) {
        String safe = sourceId == null ? "default" : sourceId.replaceAll("[^A-Za-z0-9_-]", "_");
        return new File(directory(context), safe + ".m3u");
    }

    public static synchronized boolean has(Context context, String sourceId) {
        File file = fileFor(context, sourceId);
        return file.exists() && file.length() > 0;
    }

    public static synchronized void write(Context context, String sourceId, String content) {
        if (content == null || content.isEmpty()) {
            return;
        }
        try (FileOutputStream output = new FileOutputStream(fileFor(context, sourceId))) {
            output.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    public static synchronized String read(Context context, String sourceId) {
        File file = fileFor(context, sourceId);
        if (!file.exists() || file.length() == 0) {
            return null;
        }
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int offset = 0;
            while (offset < data.length) {
                int read = input.read(data, offset, data.length - offset);
                if (read < 0) {
                    break;
                }
                offset += read;
            }
            return new String(data, 0, offset, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static synchronized void clear(Context context, String sourceId) {
        File file = fileFor(context, sourceId);
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    public static synchronized void clearAll(Context context) {
        File dir = directory(context);
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}
