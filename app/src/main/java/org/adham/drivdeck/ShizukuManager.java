package org.adham.drivdeck;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.IBinder;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuRemoteProcess;

public final class ShizukuManager {
    public interface InstallCallback {
        void onProgress(String message);
        void onFinished(boolean success, String message);
    }

    private static final int SHIZUKU_PERMISSION_CODE = 4001;
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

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
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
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

    private static ShizukuRemoteProcess runCommand(String[] cmd) throws Exception {
        // Shizuku.newProcess via reflection or requireService()
        try {
            Method newProcessMethod = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            newProcessMethod.setAccessible(true);
            return (ShizukuRemoteProcess) newProcessMethod.invoke(null, (Object) cmd, null, null);
        } catch (Throwable t) {
            Method requireServiceMethod = Shizuku.class.getDeclaredMethod("requireService");
            requireServiceMethod.setAccessible(true);
            IShizukuService service = (IShizukuService) requireServiceMethod.invoke(null);
            if (service == null) {
                throw new IllegalStateException("Shizuku service is not available");
            }
            IRemoteProcess remoteProcess = service.newProcess(cmd, null, null);
            Constructor<ShizukuRemoteProcess> constructor = ShizukuRemoteProcess.class.getDeclaredConstructor(IRemoteProcess.class);
            constructor.setAccessible(true);
            return constructor.newInstance(remoteProcess);
        }
    }

    /**
     * Installs the specified APK file using Shizuku with Google Play Store as the installer package:
     * pm install -i com.android.vending -r <apkPath>
     */
    public static void installAsPlayStore(Context context, File apkFile, InstallCallback callback) {
        if (!isShizukuAvailable()) {
            if (callback != null) {
                callback.onFinished(false, "Shizuku is not running.");
            }
            return;
        }
        if (!hasPermission()) {
            if (callback != null) {
                callback.onFinished(false, "Shizuku permission not granted.");
            }
            return;
        }
        if (apkFile == null || !apkFile.exists()) {
            if (callback != null) {
                callback.onFinished(false, "APK file not found.");
            }
            return;
        }

        EXECUTOR.execute(() -> {
            try {
                if (callback != null) {
                    callback.onProgress("Installing via Shizuku with Play Store identity...");
                }

                String cmd = "pm install -i com.android.vending -r \"" + apkFile.getAbsolutePath() + "\"";
                ShizukuRemoteProcess process = runCommand(new String[]{"sh", "-c", cmd});

                StringBuilder output = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        output.append(line).append("\n");
                    }
                }

                try (BufferedReader errReader = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                    String line;
                    while ((line = errReader.readLine()) != null) {
                        output.append("ERR: ").append(line).append("\n");
                    }
                }

                int exitCode = process.waitFor();
                String result = output.toString().trim();
                boolean success = (exitCode == 0 && (result.contains("Success") || result.isEmpty()));

                if (callback != null) {
                    callback.onFinished(success, success ? "Installed successfully as Play Store package." : result);
                }
            } catch (Throwable e) {
                if (callback != null) {
                    callback.onFinished(false, "Error: " + e.getMessage());
                }
            }
        });
    }

    /**
     * Adopts Google Play Store installer identity for the current app if already installed.
     * pm set-installer org.adham.drivdeck com.android.vending
     */
    public static void adoptPlayStoreInstaller(String packageName, InstallCallback callback) {
        if (!isShizukuAvailable()) {
            if (callback != null) {
                callback.onFinished(false, "Shizuku is not running.");
            }
            return;
        }
        if (!hasPermission()) {
            if (callback != null) {
                callback.onFinished(false, "Shizuku permission not granted.");
            }
            return;
        }

        EXECUTOR.execute(() -> {
            try {
                if (callback != null) {
                    callback.onProgress("Setting installer to com.android.vending...");
                }

                String cmd = "pm set-installer " + packageName + " com.android.vending";
                ShizukuRemoteProcess process = runCommand(new String[]{"sh", "-c", cmd});

                StringBuilder output = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        output.append(line).append("\n");
                    }
                }

                try (BufferedReader errReader = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                    String line;
                    while ((line = errReader.readLine()) != null) {
                        output.append("ERR: ").append(line).append("\n");
                    }
                }

                int exitCode = process.waitFor();
                String result = output.toString().trim();
                boolean success = (exitCode == 0 && !result.toLowerCase().contains("error"));

                if (callback != null) {
                    callback.onFinished(success, success ? "Installer identity updated to Google Play Store." : result);
                }
            } catch (Throwable e) {
                if (callback != null) {
                    callback.onFinished(false, "Error: " + e.getMessage());
                }
            }
        });
    }
}
