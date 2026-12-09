package org.adham.drivdeck;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.util.Log;

import org.adham.drivdeck.shizuku.IAzInstallCallback;
import org.adham.drivdeck.shizuku.IAzInstallerService;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import rikka.shizuku.Shizuku;

public final class ShizukuManager {
    public static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";
    public interface InstallCallback {
        void onProgress(String message);
        void onFinished(boolean success, String message);
    }

    private static final int SHIZUKU_PERMISSION_CODE = 4001;
    private static final long INSTALL_TIMEOUT_SECONDS = 120;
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
            return Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED;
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
                Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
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

    public static void install(Context context, File apk, InstallCallback callback) {
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            String error = null;
            try {
                installVerifiedApk(appContext, apk);
            } catch (Exception failure) {
                error = failure.getMessage() == null
                        ? failure.getClass().getSimpleName() : failure.getMessage();
            }
            String result = error;
            MAIN.post(() -> callback.onFinished(result == null, result == null
                    ? "Success" : result));
        });
    }

    private static void installVerifiedApk(Context context, File apk) throws Exception {
        if (apk == null || !apk.isFile()) {
            throw new IOException("Verified APK is missing");
        }
        long apkSize = apk.length();
        ShizukuInstallPolicy.buildInstallCommand(0, apkSize);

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
            if (!Shizuku.pingBinder()) {
                throw new IOException("Shizuku is not running");
            }
            Shizuku.bindUserService(args, connection);
            bound = true;
            if (!connected.await(30, TimeUnit.SECONDS)) {
                throw new IOException("Timed out connecting to the Shizuku installer service");
            }
            IAzInstallerService service = remoteService.get();
            if (service == null) {
                throw new IOException("Shizuku installer service disconnected");
            }
            installThroughService(service, apk, apkSize);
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

    private static void installThroughService(IAzInstallerService service, File apk,
                                              long apkSize) throws Exception {
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        ParcelFileDescriptor readEnd = pipe[0];
        ParcelFileDescriptor writeEnd = pipe[1];
        CountDownLatch completed = new CountDownLatch(1);
        AtomicReference<InstallResult> result = new AtomicReference<>();
        try {
            int userId = Process.myUserHandle().hashCode();
            service.install(readEnd, apkSize, userId, new IAzInstallCallback.Stub() {
                @Override
                public void onFinished(boolean success, String message) {
                    result.set(new InstallResult(success, message));
                    completed.countDown();
                }
            });
            readEnd.close();
            try (FileInputStream input = new FileInputStream(apk);
                 ParcelFileDescriptor.AutoCloseOutputStream output =
                         new ParcelFileDescriptor.AutoCloseOutputStream(writeEnd)) {
                copyExact(input, output, apkSize);
            }
            if (!completed.await(INSTALL_TIMEOUT_SECONDS + 30, TimeUnit.SECONDS)) {
                throw new IOException("Shizuku package installation timed out");
            }
            InstallResult installResult = result.get();
            if (installResult == null || !installResult.success) {
                throw new IOException(installResult == null
                        ? "Shizuku package installation returned no result"
                        : installResult.message);
            }
        } finally {
            closeQuietly(readEnd);
            closeQuietly(writeEnd);
        }
    }

    private static void copyExact(InputStream input, OutputStream output, long expectedBytes)
            throws IOException {
        byte[] buffer = new byte[128 * 1024];
        long remaining = expectedBytes;
        while (remaining > 0) {
            int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (count < 0) {
                throw new IOException("Verified APK changed while being installed");
            }
            output.write(buffer, 0, count);
            remaining -= count;
        }
        if (input.read() != -1) {
            throw new IOException("Verified APK changed while being installed");
        }
    }

    private static void closeQuietly(ParcelFileDescriptor descriptor) {
        try {
            descriptor.close();
        } catch (IOException closeFailure) {
            Log.w("AZAutoShizuku", "Could not close installer pipe", closeFailure);
        }
    }

    private static final class InstallResult {
        final boolean success;
        final String message;

        InstallResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }
}
