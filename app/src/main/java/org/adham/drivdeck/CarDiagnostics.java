package org.adham.drivdeck;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class CarDiagnostics {
    private static final String TAG = "AzAutoCar";
    private static final String FILE_NAME = StorageAudit.LOG_FILE;
    private static final long MAX_BYTES = 256 * 1024;

    private CarDiagnostics() {
    }

    static void log(Context context, String message) {
        String line = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                .format(new Date()) + " " + message;
        Log.i(TAG, line);
        try {
            File dir = context.getExternalFilesDir(null);
            File file = new File(dir != null ? dir : context.getFilesDir(), FILE_NAME);
            if (file.length() > MAX_BYTES) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            FileWriter writer = new FileWriter(file, true);
            writer.write(line + "\n");
            writer.close();
        } catch (Exception ignored) {
        }
    }
}
