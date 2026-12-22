package org.adham.drivdeck;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class GitHubUpdater {
    public static final String REPO_OWNER = "adhamelzamel1-hash";
    public static final String REPO_NAME = "AZAuto";
    private static final String RELEASE_API = "https://api.github.com/repos/"
            + REPO_OWNER + "/" + REPO_NAME + "/releases/latest";
    private static final String MANIFEST_ASSET = "AZAuto-release.json";
    static final String SIGNING_CERT_SHA256 =
            "3a0fdaef96f7cec5326fc092909bb2b12c890e47e8e9c5d6b93c52142e4946e3";
    private static final int MAX_JSON_BYTES = 2 * 1024 * 1024;
    private static final int MAX_APK_BYTES = 300 * 1024 * 1024;
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface CheckCallback {
        void onResult(Release release, String error);
    }

    public interface DownloadCallback {
        void onProgress(int percent);

        void onComplete(File apk, String error);
    }

    public static final class Release {
        public final int versionCode;
        public final String versionName;
        public final String tag;
        public final String apkName;
        public final String apkUrl;
        public final String sha256;
        public final String notes;

        private Release(int versionCode, String versionName, String tag, String apkName,
                        String apkUrl, String sha256, String notes) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.tag = tag;
            this.apkName = apkName;
            this.apkUrl = apkUrl;
            this.sha256 = sha256;
            this.notes = notes;
        }
    }

    private GitHubUpdater() {
    }

    public static void check(Context context, CheckCallback callback) {
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            Release release = null;
            String error = null;
            try {
                release = fetchLatestRelease(appContext);
            } catch (Exception failure) {
                error = failure.getMessage() == null
                        ? failure.getClass().getSimpleName() : failure.getMessage();
            }
            Release result = release;
            String message = error;
            MAIN.post(() -> callback.onResult(result, message));
        });
    }

    public static void download(Context context, Release release, DownloadCallback callback) {
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            File apk = null;
            String error = null;
            try {
                if (!DataSaver.mayFetch(appContext)) {
                    throw new IOException(appContext.getString(
                            R.string.updates_wifi_needed));
                }
                if (!isTrustedUrl(release.apkUrl)) {
                    throw new IOException("Untrusted download URL");
                }
                File directory = new File(appContext.getCacheDir(), "updates");
                if (!directory.exists() && !directory.mkdirs()) {
                    throw new IOException("Could not create update folder");
                }
                apk = new File(directory, "AZAuto-" + release.versionCode + ".apk");
                File partial = new File(directory, apk.getName() + ".part");
                if (apk.exists() && sha256(apk).equalsIgnoreCase(release.sha256)) {
                    if (!verifyApk(appContext, apk, release)) {
                        throw new IOException("APK verification failed");
                    }
                } else {
                    if (partial.exists() && !partial.delete()) {
                        throw new IOException("Could not clear partial download");
                    }
                    downloadFile(appContext, release.apkUrl, partial, release, callback);
                    if (partial.length() > MAX_APK_BYTES) {
                        throw new IOException("Update is too large");
                    }
                    if (!sha256(partial).equalsIgnoreCase(release.sha256)) {
                        throw new IOException("Checksum mismatch");
                    }
                    if (!verifyApk(appContext, partial, release)) {
                        throw new IOException("APK verification failed");
                    }
                    if (apk.exists() && !apk.delete()) {
                        throw new IOException("Could not replace old update");
                    }
                    if (!partial.renameTo(apk)) {
                        throw new IOException("Could not save update");
                    }
                }
            } catch (Exception failure) {
                error = failure.getMessage() == null
                        ? failure.getClass().getSimpleName() : failure.getMessage();
                if (apk != null && apk.exists() && (error.contains("Checksum")
                        || error.contains("verification") || error.contains("replace"))) {
                    //noinspection ResultOfMethodCallIgnored
                    apk.delete();
                }
            }
            File result = apk;
            String message = error;
            MAIN.post(() -> callback.onComplete(result, message));
        });
    }

    public static boolean canInstall(Context context) {
        return context.getPackageManager().canRequestPackageInstalls();
    }

    public static boolean hasInternet(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        Network network = manager.getActiveNetwork();
        if (network == null) {
            return false;
        }
        NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
        return capabilities != null
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    public static boolean isNetworkError(String error) {
        if (error == null) {
            return false;
        }
        String value = error.toLowerCase(Locale.US);
        return value.contains("unknownhost")
                || value.contains("unable to resolve host")
                || value.contains("no address associated")
                || value.contains("network is unreachable")
                || value.contains("failed to connect")
                || value.contains("timeout")
                || value.contains("timed out");
    }

    public static boolean install(Context context, File apk) {
        if (!canInstall(context) || apk == null || !apk.isFile()) {
            return false;
        }
        Uri uri = FileProvider.getUriForFile(context,
                context.getPackageName() + ".fileprovider", apk);
        Intent intent = new Intent(Intent.ACTION_INSTALL_PACKAGE);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.setClipData(ClipData.newRawUri("AZAuto update", uri));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, ShizukuInstallPolicy.PLAY_STORE);
        intent.putExtra("android.intent.extra.NOT_UNKNOWN_SOURCE", true);
        intent.putExtra(Intent.EXTRA_REFERRER_NAME,
                "android-app://" + ShizukuInstallPolicy.PLAY_STORE);
        intent.putExtra("android.content.pm.extra.INSTALL_REASON",
                PackageManager.INSTALL_REASON_USER);
        try {
            context.startActivity(intent);
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static Release fetchLatestRelease(Context context) throws Exception {
        JSONObject release = new JSONObject(downloadString(RELEASE_API, true));
        JSONArray assets = release.getJSONArray("assets");
        String manifestUrl = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (MANIFEST_ASSET.equals(asset.optString("name"))) {
                manifestUrl = asset.getString("browser_download_url");
                break;
            }
        }
        if (manifestUrl == null) {
            throw new IOException("Release manifest is missing");
        }
        JSONObject manifest = new JSONObject(downloadString(manifestUrl, false));
        int versionCode = manifest.getInt("versionCode");
        String versionName = manifest.getString("versionName");
        String apkName = manifest.getString("apk");
        String sha256 = manifest.getString("sha256");
        String notes = manifest.optString("notes", "");
        if (versionCode <= 0 || !apkName.matches("AZAuto-[A-Za-z0-9._-]+\\.apk")
                || !sha256.matches("[A-Fa-f0-9]{64}")) {
            throw new IOException("Invalid release manifest");
        }
        String apkUrl = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (apkName.equals(asset.optString("name"))) {
                apkUrl = asset.getString("browser_download_url");
                break;
            }
        }
        if (apkUrl == null) {
            throw new IOException("APK asset is missing");
        }
        return new Release(versionCode, versionName, release.optString("tag_name", ""),
                apkName, apkUrl, sha256.toLowerCase(Locale.US), notes);
    }

    private static String downloadString(String url, boolean api) throws Exception {
        if (!isTrustedUrl(url)) {
            throw new IOException("Untrusted URL");
        }
        HttpURLConnection connection = open(url, api);
        try {
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            if (!isTrustedUrl(connection.getURL().toString())) {
                throw new IOException("Untrusted redirect");
            }
            byte[] data = readLimited(connection.getInputStream(), MAX_JSON_BYTES);
            return new String(data, StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    private static void downloadFile(Context context, String url, File target, Release release,
                                     DownloadCallback callback) throws Exception {
        HttpURLConnection connection = open(url, false);
        boolean succeeded = false;
        try {
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            if (!isTrustedUrl(connection.getURL().toString())) {
                throw new IOException("Untrusted redirect");
            }
            long total = connection.getContentLengthLong();
            long read = 0;
            int lastPercent = -1;
            long lastUpdate = 0;
            byte[] buffer = new byte[128 * 1024];
            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(target)) {
                int count;
                while ((count = input.read(buffer)) != -1) {
                    read += count;
                    if (read > MAX_APK_BYTES) {
                        throw new IOException("Update is too large");
                    }
                    output.write(buffer, 0, count);
                    long now = System.currentTimeMillis();
                    int percent = total > 0 ? (int) Math.min(100, read * 100 / total) : -1;
                    if (percent != lastPercent && now - lastUpdate >= 250) {
                        lastPercent = percent;
                        lastUpdate = now;
                        int value = percent;
                        MAIN.post(() -> callback.onProgress(value));
                    }
                }
            }
            DataLedger.add(context, DataLedger.UPDATE, read);
            if (total > 0 && read != total) {
                throw new IOException("Incomplete download");
            }
            succeeded = true;
        } finally {
            connection.disconnect();
            if (!succeeded && target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
        }
    }

    private static HttpURLConnection open(String url, boolean api) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "AZAuto-Updater");
        connection.setRequestProperty("Accept", api
                ? "application/vnd.github+json" : "application/octet-stream");
        if (api) {
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        }
        return connection;
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        int total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > limit) {
                throw new IOException("Response is too large");
            }
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private static boolean verifyApk(Context context, File file, Release release) throws Exception {
        PackageManager manager = context.getPackageManager();
        PackageInfo info = manager.getPackageArchiveInfo(file.getAbsolutePath(),
                PackageManager.GET_SIGNING_CERTIFICATES);
        if (info == null || !context.getPackageName().equals(info.packageName)
                || info.versionCode != release.versionCode) {
            return false;
        }
        SigningInfo signing = info.signingInfo;
        if (signing == null) {
            return false;
        }
        Signature[] signatures = signing.getApkContentsSigners();
        if (signatures.length == 0) {
            return false;
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (Signature signature : signatures) {
            String actual = hex(digest.digest(signature.toByteArray()));
            if (!SIGNING_CERT_SHA256.equalsIgnoreCase(actual)) {
                return false;
            }
        }
        return true;
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[128 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
        }
        return hex(digest.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder value = new StringBuilder(bytes.length * 2);
        for (byte item : bytes) {
            value.append(String.format(Locale.US, "%02x", item & 0xFF));
        }
        return value.toString();
    }

    private static boolean isTrustedUrl(String value) {
        try {
            java.net.URI uri = new java.net.URI(value);
            String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme()) && host != null
                    && (host.equalsIgnoreCase("github.com")
                    || host.toLowerCase(Locale.US).endsWith(".github.com")
                    || host.toLowerCase(Locale.US).endsWith(".githubusercontent.com"));
        } catch (Exception ignored) {
            return false;
        }
    }
}
