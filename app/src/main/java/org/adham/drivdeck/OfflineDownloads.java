package org.adham.drivdeck;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;

import java.io.File;
import java.net.URI;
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

    private OfflineDownloads() {
    }

    public static IptvRepository.DownloadItem enqueue(Context context,
                                                       IptvParser.Channel channel,
                                                       IptvSource source) throws Exception {
        String extension = extension(channel.uri);
        if (extension == null) {
            throw new IllegalArgumentException("Only direct MP4, MKV, and WebM files can be downloaded");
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
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            throw new IllegalStateException("Download service is unavailable");
        }
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(channel.uri));
        request.setTitle(channel.name);
        request.setDescription(channel.group);
        request.setMimeType(mimeType(extension));
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MOVIES, filename);
        request.setAllowedOverMetered(true);
        request.setAllowedOverRoaming(false);
        long id = manager.enqueue(request);
        return new IptvRepository.DownloadItem(id, source.id, channel.id, channel.name,
                channel.group, destination.getAbsolutePath(), mimeType(extension));
    }

    public static State query(Context context, IptvRepository.DownloadItem item) {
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
        return new File(item.filePath).exists() ? new State(Status.COMPLETE, 0, 0)
                : new State(Status.MISSING, 0, 0);
    }

    public static void delete(Context context, IptvRepository.DownloadItem item) {
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        if (manager != null) {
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
