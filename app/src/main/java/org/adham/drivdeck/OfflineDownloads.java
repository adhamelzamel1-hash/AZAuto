package org.adham.drivdeck;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;

import java.io.File;
import java.net.URI;
import java.util.List;
import java.util.Locale;

public final class OfflineDownloads {
    public enum Status {
        QUEUED,
        RUNNING,
        PAUSED,
        COMPLETE,
        FAILED,
        MISSING
    }

    public static final class State {
        public final Status status;
        public final long downloadedBytes;
        public final long totalBytes;

        public State(Status status, long downloadedBytes, long totalBytes) {
            this.status = status;
            this.downloadedBytes = downloadedBytes;
            this.totalBytes = totalBytes;
        }
    }

    static final long PENDING_ID = -1L;
    static final long FAILED_ID = -2L;

    private static final class Prepared {
        final File destination;
        final String mimeType;

        Prepared(File destination, String mimeType) {
            this.destination = destination;
            this.mimeType = mimeType;
        }
    }

    private OfflineDownloads() {
    }

    /**
     * Validates the request and returns a task that waits in the app queue (downloadId -1).
     * {@link DownloadQueue} decides when it is handed to the system download service.
     */
    public static IptvRepository.DownloadItem createPending(Context context,
                                                            IptvParser.Channel channel,
                                                            IptvSource source) throws Exception {
        Prepared prepared = prepare(context, channel, source);
        return new IptvRepository.DownloadItem(PENDING_ID, source.id, channel.id, channel.name,
                channel.group, prepared.destination.getAbsolutePath(), prepared.mimeType,
                channel.uri, System.currentTimeMillis());
    }

    /** Starts a queued task in the system download service. */
    public static IptvRepository.DownloadItem startTask(Context context,
                                                        IptvRepository.DownloadItem task,
                                                        boolean wifiOnly,
                                                        boolean notify) throws Exception {
        String extension = extension(task.url);
        if (extension == null) {
            throw new IllegalArgumentException(
                    "Only direct MP4, MKV, and WebM files can be downloaded");
        }
        if (!urlAllowed(context, task.url, task.sourceId)) {
            throw new IllegalArgumentException("This download URL is not allowed for the source");
        }
        File destination = new File(task.filePath);
        File directory = destination.getParentFile();
        if (directory == null) {
            throw new IllegalStateException("External storage is unavailable");
        }
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IllegalStateException("Could not create the download folder");
        }
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            throw new IllegalStateException("Download service is unavailable");
        }
        String mime = task.mimeType == null || task.mimeType.isEmpty()
                ? mimeType(extension) : task.mimeType;
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(task.url));
        request.setTitle(task.title);
        request.setDescription(task.subtitle);
        request.setMimeType(mime);
        request.setNotificationVisibility(notify
                ? DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                : DownloadManager.Request.VISIBILITY_HIDDEN);
        request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MOVIES,
                destination.getName());
        request.setAllowedOverMetered(!wifiOnly);
        request.setAllowedOverRoaming(false);
        long id = manager.enqueue(request);
        return new IptvRepository.DownloadItem(id, task.sourceId, task.mediaId, task.title,
                task.subtitle, task.filePath, mime, task.url,
                task.queuedAt > 0L ? task.queuedAt : System.currentTimeMillis());
    }

    public static IptvRepository.DownloadItem enqueue(Context context,
                                                       IptvParser.Channel channel,
                                                       IptvSource source) throws Exception {
        Prepared prepared = prepare(context, channel, source);
        String extension = extension(channel.uri);
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            throw new IllegalStateException("Download service is unavailable");
        }
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(channel.uri));
        request.setTitle(channel.name);
        request.setDescription(channel.group);
        request.setMimeType(prepared.mimeType);
        request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MOVIES,
                prepared.destination.getName());
        request.setAllowedOverMetered(true);
        request.setAllowedOverRoaming(false);
        long id = manager.enqueue(request);
        return new IptvRepository.DownloadItem(id, source.id, channel.id, channel.name,
                channel.group, prepared.destination.getAbsolutePath(), prepared.mimeType,
                channel.uri, System.currentTimeMillis());
    }

    private static Prepared prepare(Context context, IptvParser.Channel channel,
                                    IptvSource source) throws Exception {
        String extension = extension(channel.uri);
        if (extension == null) {
            throw new IllegalArgumentException(
                    "Only direct MP4, MKV, and WebM files can be downloaded");
        }
        URI uri = URI.create(channel.uri);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
        if (!scheme.equals("https") && !(scheme.equals("http") && source.allowHttp)) {
            throw new IllegalArgumentException("This download URL is not allowed for the source");
        }
        File directory = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        if (directory == null) {
            throw new IllegalStateException("External storage is unavailable");
        }
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IllegalStateException("Could not create the download folder");
        }
        String filename = safeName(channel.name) + "-" + Integer.toHexString(channel.id.hashCode())
                + "." + extension;
        File destination = new File(directory, filename);
        return new Prepared(destination, mimeType(extension));
    }

    private static boolean urlAllowed(Context context, String url, String sourceId) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
            if (scheme.equals("https")) {
                return true;
            }
            if (!scheme.equals("http")) {
                return false;
            }
            List<IptvSource> sources = new IptvRepository(context).load();
            for (IptvSource source : sources) {
                if (source.id.equals(sourceId)) {
                    return source.allowHttp;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /** Stable list id for a download task, kept the same while a queued task starts. */
    static String channelId(IptvRepository.DownloadItem item) {
        if (item.queuedAt > 0L) {
            return "dl-" + item.queuedAt + "-" + item.mediaId;
        }
        return Long.toString(item.downloadId);
    }

    static String taskKey(IptvRepository.DownloadItem item) {
        if (item.queuedAt > 0L) {
            return "q:" + item.queuedAt + ":" + item.mediaId;
        }
        return "id:" + item.downloadId;
    }

    static boolean sameTask(IptvRepository.DownloadItem first,
                            IptvRepository.DownloadItem second) {
        return first != null && second != null
                && taskKey(first).equals(taskKey(second));
    }

    public static State query(Context context, IptvRepository.DownloadItem item) {
        if (item.downloadId == FAILED_ID) {
            return new State(Status.FAILED, 0, 0);
        }
        if (item.downloadId < 0L) {
            return new State(Status.QUEUED, 0, 0);
        }
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            return new State(Status.FAILED, 0, 0);
        }
        DownloadManager.Query query = new DownloadManager.Query().setFilterById(item.downloadId);
        try (Cursor cursor = manager.query(query)) {
            if (cursor != null && cursor.moveToFirst()) {
                int systemStatus = cursor.getInt(cursor.getColumnIndexOrThrow(
                        DownloadManager.COLUMN_STATUS));
                long downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(
                        DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long total = cursor.getLong(cursor.getColumnIndexOrThrow(
                        DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                Status status;
                switch (systemStatus) {
                    case DownloadManager.STATUS_PENDING:
                    case DownloadManager.STATUS_PAUSED:
                        status = Status.PAUSED;
                        break;
                    case DownloadManager.STATUS_RUNNING:
                        status = Status.RUNNING;
                        break;
                    case DownloadManager.STATUS_SUCCESSFUL:
                        status = new File(item.filePath).exists() ? Status.COMPLETE : Status.MISSING;
                        break;
                    case DownloadManager.STATUS_FAILED:
                    default:
                        status = Status.FAILED;
                        break;
                }
                return new State(status, downloaded, total);
            }
        } catch (Exception ignored) {
            return new State(Status.FAILED, 0, 0);
        }
        if (item.downloadId < 0L) {
            return new State(Status.QUEUED, 0, 0);
        }
        return new File(item.filePath).exists() ? new State(Status.COMPLETE, 0, 0)
                : new State(Status.MISSING, 0, 0);
    }

    public static void delete(Context context, IptvRepository.DownloadItem item) {
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        if (manager != null && item.downloadId >= 0L) {
            manager.remove(item.downloadId);
        }
        File file = new File(item.filePath);
        if (file.exists() && !file.delete()) {
            file.deleteOnExit();
        }
    }

    public static String extension(String value) {
        try {
            String path = URI.create(value).getPath();
            if (path == null) {
                return null;
            }
            int dot = path.lastIndexOf('.');
            if (dot < 0 || dot == path.length() - 1) {
                return null;
            }
            String extension = path.substring(dot + 1).toLowerCase(Locale.US);
            if (extension.equals("mp4") || extension.equals("mkv") || extension.equals("webm")) {
                return extension;
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static String mimeType(String extension) {
        switch (extension) {
            case "mkv":
                return "video/x-matroska";
            case "webm":
                return "video/webm";
            default:
                return "video/mp4";
        }
    }

    private static String safeName(String value) {
        String cleaned = value == null ? "video" : value.replaceAll("[^A-Za-z0-9._-]+", "_");
        if (cleaned.isEmpty()) {
            return "video";
        }
        return cleaned.length() > 60 ? cleaned.substring(0, 60) : cleaned;
    }
}
