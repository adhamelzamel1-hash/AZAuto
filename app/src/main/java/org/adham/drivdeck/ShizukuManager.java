package org.adham.drivdeck;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

import org.adham.drivdeck.shizuku.IAzInstallerService;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import rikka.shizuku.Shizuku;

public final class ShizukuManager {
    public static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";

    public interface OpenCallback {
        void onOpened(boolean opened, String message);
    }

    private static final int SHIZUKU_PERMISSION_CODE = 4001;
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ShizukuManager() {
    }

    public static boolean isShizukuAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean hasPermission() {
        if (!isShizukuAvailable()) {
            return false;
        }
        try {
            if (Shizuku.isPreV11()) {
                return false;
            }
            return Shizuku.checkSelfPermission()
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void requestPermission(Shizuku.OnRequestPermissionResultListener listener) {
        if (!isShizukuAvailable()) {
            return;
        }
        try {
            if (listener != null) {
                Shizuku.addRequestPermissionResultListener(
                        new Shizuku.OnRequestPermissionResultListener() {
                            @Override
                            public void onRequestPermissionResult(int requestCode, int grantResult) {
                                if (requestCode == SHIZUKU_PERMISSION_CODE) {
                                    Shizuku.removeRequestPermissionResultListener(this);
                                    listener.onRequestPermissionResult(requestCode, grantResult);
                                }
                            }
                        });
            }
            Shizuku.requestPermission(SHIZUKU_PERMISSION_CODE);
        } catch (Throwable ignored) {
        }
    }

    public static void openInstaller(Context context, File apk, boolean repair,
                                     OpenCallback callback) {
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            String error = null;
            try {
                launchSystemInstaller(appContext, apk, repair);
            } catch (Exception failure) {
                error = failure.getMessage() == null
                        ? failure.getClass().getSimpleName() : failure.getMessage();
            }
            String result = error;
            MAIN.post(() -> callback.onOpened(result == null, result == null
                    ? "Installer opened" : result));
        });
    }

    private static void launchSystemInstaller(Context context, File apk, boolean repair)
            throws Exception {
        if (apk == null || !apk.isFile()) {
            throw new IOException("The verified APK is missing");
        }
        if (!Shizuku.pingBinder()) {
            throw new IOException("Shizuku is not running");
        }
        Uri uri = AzApkProvider.uri(context, apk, repair);
        String authority = context.getPackageName() + ".downloads";
        ComponentName component = SystemInstallerResolver.resolve(
                context.getPackageManager(), authority);
        grantRead(context, uri, component.getPackageName());
        grantRead(context, uri, "com.android.shell");

        int userId = Process.myUid() / 100000;
        int oldVersion = 0;
        long oldUpdateTime = 0;
        try {
            PackageInfo current = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            oldVersion = current.versionCode;
            oldUpdateTime = current.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        ShizukuInstallTracker.record(context, repair, oldVersion, oldUpdateTime, uri);

        CountDownLatch connected = new CountDownLatch(1);
        AtomicReference<IAzInstallerService> remoteService = new AtomicReference<>();
        ServiceConnection connection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                remoteService.set(IAzInstallerService.Stub.asInterface(binder));
                connected.countDown();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                connected.countDown();
            }
        };
        Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                new ComponentName(context, ShizukuUserService.class))
                .daemon(false)
                .processNameSuffix("installer")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE);
        boolean bound = false;
        try {
            Shizuku.bindUserService(args, connection);
            bound = true;
            if (!connected.await(30, TimeUnit.SECONDS)) {
                throw new IOException("Timed out connecting to the Shizuku installer service");
            }
            IAzInstallerService service = remoteService.get();
            if (service == null) {
                throw new IOException("The Shizuku installer service disconnected");
            }
            int uid = service.uid();
            if (uid != 2000 && uid != 0) {
                throw new IOException("The Shizuku installer service is not running as shell");
            }
            String result = service.openInstaller(uri.toString(),
                    component.flattenToString(), userId);
            if (!activityStarted(result)) {
                throw new IOException(explain(result));
            }
        } catch (Exception failure) {
            ShizukuInstallTracker.clear(context);
            throw failure;
        } finally {
            if (bound) {
                try {
                    Shizuku.unbindUserService(args, connection, true);
                } catch (RuntimeException cleanupFailure) {
                    Log.w("AZAutoShizuku", "Could not stop the installer service",
                            cleanupFailure);
                }
            }
        }
    }

    private static void grantRead(Context context, Uri uri, String packageName) {
        try {
            context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException ignored) {
            // The launch will fail with a readable message if the installer cannot read it.
        }
    }

    private static boolean activityStarted(String result) {
        if (result == null) {
            return false;
        }
        int newline = result.indexOf('\n');
        String head = newline < 0 ? result : result.substring(0, newline);
        String body = newline < 0 ? "" : result.substring(newline + 1);
        int exit;
        try {
            exit = Integer.parseInt(head.trim());
        } catch (NumberFormatException invalid) {
            return false;
        }
        String lower = body.toLowerCase(java.util.Locale.US);
        return exit == 0
                && body.contains("Starting: Intent")
                && !lower.contains("error")
                && !lower.contains("exception")
                && !lower.contains("permission denial");
    }

    private static String explain(String result) {
        if (result == null || result.trim().isEmpty()) {
            return "Android's installer did not open";
        }
        int newline = result.indexOf('\n');
        String body = newline < 0 ? result : result.substring(newline + 1);
        body = body.trim();
        if (body.isEmpty()) {
            return "Android's installer did not open";
        }
        return body.length() > 240 ? body.substring(0, 240) : body;
    }
}
