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

    /** Where the run log lives, shared with the storage screen and the diagnostic screen. */
    static File logFile(Context context) {
        File dir = context.getExternalFilesDir(null);
        return new File(dir != null ? dir : context.getFilesDir(), FILE_NAME);
    }

    static void log(Context context, String message) {
        String line = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                .format(new Date()) + " " + message;
        Log.i(TAG, line);
        try {
            File file = logFile(context);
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

    /** Forgets the recorded run lines; the log starts again with the next launch. */
    static void clear(Context context) {
        try {
            File file = logFile(context);
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        } catch (Exception ignored) {
        }
    }
}
