package org.adham.drivdeck;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

public final class AzApkProvider extends ContentProvider {
    static final String MIME_TYPE = ShizukuInstallPolicy.APK_MIME;

    static Uri uri(Context context, File file, boolean repair) {
        String folder = repair ? "repair" : "update";
        File expected = directory(context, repair);
        if (!expected.equals(file.getParentFile()) || !file.getName().matches("AZAuto-\\d+\\.apk")) {
            throw new IllegalArgumentException("Invalid AZAuto APK");
        }
        return new Uri.Builder()
                .scheme("content")
                .authority(context.getPackageName() + ".downloads")
                .appendPath(folder)
                .appendPath(file.getName())
                .build();
    }

    static File directory(Context context, boolean repair) {
        return new File(context.getCacheDir(),
                repair ? StorageAudit.REPAIR_DIR : StorageAudit.UPDATES_DIR);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return apk(uri) == null ? null : MIME_TYPE;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = apk(uri);
        if (!"r".equals(mode) || file == null || !file.isFile()) {
            throw new FileNotFoundException();
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        File file = apk(uri);
        if (file == null || !file.isFile()) {
            return null;
        }
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
                : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        Object[] values = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) {
                values[i] = file.getName();
            } else if (OpenableColumns.SIZE.equals(columns[i])) {
                values[i] = file.length();
            }
        }
        cursor.addRow(values);
        return cursor;
    }

    private File apk(Uri uri) {
        Context context = getContext();
        if (context == null || uri == null) {
            return null;
        }
        List<String> segments = uri.getPathSegments();
        if (segments.size() != 2) {
            return null;
        }
        boolean repair;
        if ("repair".equals(segments.get(0))) {
            repair = true;
        } else if ("update".equals(segments.get(0))) {
            repair = false;
        } else {
            return null;
        }
        String name = segments.get(1);
        if (!name.matches("AZAuto-\\d+\\.apk")) {
            return null;
        }
        return new File(directory(context, repair), name);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
