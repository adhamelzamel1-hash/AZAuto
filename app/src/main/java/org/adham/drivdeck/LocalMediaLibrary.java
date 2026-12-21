package org.adham.drivdeck;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class LocalMediaLibrary {
    private static final String PREFERENCES = "local_media";
    private static final String KEY_FOLDER = "folder_uri";
    private static final String KEY_FOLDER_NAME = "folder_name";

    private LocalMediaLibrary() {
    }

    static Uri getSelectedFolder(Context context) {
        String value = preferences(context).getString(KEY_FOLDER, null);
        return value == null || value.isEmpty() ? null : Uri.parse(value);
    }

    static String getSelectedFolderName(Context context) {
        return preferences(context).getString(KEY_FOLDER_NAME, "");
    }

    static String getFolderLabel(Context context) {
        Uri folder = getSelectedFolder(context);
        if (folder == null) {
            return context.getString(R.string.local_all_videos);
        }
        String name = getSelectedFolderName(context);
        return name == null || name.isEmpty()
                ? context.getString(R.string.local_folder_selected)
                : name;
    }

    static boolean hasVideoPermission(Context context) {
        String permission = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    static void selectFolder(Context context, Uri folder, int permissionFlags) {
        Uri previous = getSelectedFolder(context);
        int flags = (permissionFlags & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        if (flags == 0) {
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        }
        context.getContentResolver().takePersistableUriPermission(folder, flags);
        String name = readFolderName(context, folder);
        preferences(context).edit()
                .putString(KEY_FOLDER, folder.toString())
                .putString(KEY_FOLDER_NAME, name)
                .apply();
        if (previous == null || !previous.equals(folder)) {
            releaseFolderPermission(context, previous);
        }
    }

    static void useAllVideos(Context context) {
        releaseFolderPermission(context, getSelectedFolder(context));
        preferences(context).edit().remove(KEY_FOLDER).remove(KEY_FOLDER_NAME).apply();
    }

    /**
     * Restores a folder saved in a profile. A folder the app may no longer read (its permission
     * was granted on another install) is refused rather than crashing, and the current choice
     * stays. An empty address returns to all videos.
     */
    static boolean restoreFolder(Context context, String uriText, String name) {
        String value = uriText == null ? "" : uriText.trim();
        if (value.isEmpty()) {
            if (getSelectedFolder(context) != null) {
                useAllVideos(context);
            }
            return true;
        }
        if (!value.startsWith("content://") || value.contains(" ")) {
            return false;
        }
        Uri folder = Uri.parse(value);
        Uri current = getSelectedFolder(context);
        if (folder.equals(current)) {
            return true;
        }
        boolean readable = false;
        for (android.content.UriPermission permission
                : context.getContentResolver().getPersistedUriPermissions()) {
            if (permission.isReadPermission() && folder.equals(permission.getUri())) {
                readable = true;
                break;
            }
        }
        if (!readable) {
            return false;
        }
        String label = name == null ? "" : name.trim();
        if (label.isEmpty()) {
            label = readFolderName(context, folder);
        }
        preferences(context).edit()
                .putString(KEY_FOLDER, folder.toString())
                .putString(KEY_FOLDER_NAME, label)
                .apply();
        if (current != null) {
            releaseFolderPermission(context, current);
        }
        return true;
    }

    static List<LocalVideo> load(Context context) throws Exception {
        Uri folder = getSelectedFolder(context);
        return folder == null ? loadAllVideos(context) : loadFolder(context, folder);
    }

    private static List<LocalVideo> loadAllVideos(Context context) {
        List<LocalVideo> videos = new ArrayList<>();
        String[] projection = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE
        };
        try (Cursor cursor = context.getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                MediaStore.Video.Media.DATE_MODIFIED + " DESC")) {
            if (cursor == null) {
                return videos;
            }
            int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            int durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
            int sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idColumn);
                videos.add(new LocalVideo(
                        Long.toString(id),
                        cursor.getString(nameColumn),
                        ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                        cursor.getLong(durationColumn),
                        cursor.getLong(sizeColumn)));
            }
        }
        return videos;
    }

    private static List<LocalVideo> loadFolder(Context context, Uri folder) {
        List<LocalVideo> videos = new ArrayList<>();
        ArrayDeque<Uri> pending = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        pending.add(DocumentsContract.buildChildDocumentsUriUsingTree(
                folder, DocumentsContract.getTreeDocumentId(folder)));
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };
        while (!pending.isEmpty()) {
            Uri children = pending.removeFirst();
            if (!visited.add(children.toString())) {
                continue;
            }
            try (Cursor cursor = context.getContentResolver().query(
                    children, projection, null, null, null)) {
                if (cursor == null) {
                    continue;
                }
                int idColumn = cursor.getColumnIndexOrThrow(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                int nameColumn = cursor.getColumnIndexOrThrow(
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                int mimeColumn = cursor.getColumnIndexOrThrow(
                        DocumentsContract.Document.COLUMN_MIME_TYPE);
                int sizeColumn = cursor.getColumnIndexOrThrow(
                        DocumentsContract.Document.COLUMN_SIZE);
                while (cursor.moveToNext()) {
                    String documentId = cursor.getString(idColumn);
                    String name = cursor.getString(nameColumn);
                    String mimeType = cursor.getString(mimeColumn);
                    Uri documentUri = DocumentsContract.buildDocumentUriUsingTree(
                            folder, documentId);
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType)) {
                        pending.addLast(DocumentsContract.buildChildDocumentsUriUsingTree(
                                folder, documentId));
                    } else if (isVideo(name, mimeType)) {
                        videos.add(new LocalVideo(documentId,
                                name == null || name.isEmpty() ? documentId : name,
                                documentUri,
                                0,
                                cursor.getLong(sizeColumn)));
                    }
                }
            }
        }
        videos.sort(Comparator.comparing(video -> video.name.toLowerCase(Locale.getDefault())));
        return videos;
    }

    private static boolean isVideo(String name, String mimeType) {
        if (mimeType != null && mimeType.toLowerCase(Locale.US).startsWith("video/")) {
            return true;
        }
        if (name == null) {
            return false;
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return false;
        }
        String extension = name.substring(dot + 1).toLowerCase(Locale.US);
        return extension.equals("mp4") || extension.equals("mkv")
                || extension.equals("webm") || extension.equals("mov")
                || extension.equals("m4v") || extension.equals("3gp")
                || extension.equals("avi") || extension.equals("ts")
                || extension.equals("mpeg") || extension.equals("mpg");
    }

    private static String readFolderName(Context context, Uri folder) {
        Uri document = DocumentsContract.buildDocumentUriUsingTree(
                folder, DocumentsContract.getTreeDocumentId(folder));
        try (Cursor cursor = context.getContentResolver().query(
                document,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                if (column >= 0 && !cursor.isNull(column)) {
                    return cursor.getString(column);
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static void releaseFolderPermission(Context context, Uri folder) {
        if (folder == null) {
            return;
        }
        try {
            context.getContentResolver().releasePersistableUriPermission(
                    folder, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ignored) {
        }
    }

    private static android.content.SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
