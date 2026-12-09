package org.adham.drivdeck;

final class ShizukuInstallPolicy {
    private static final long MAX_APK_BYTES = 300L * 1024 * 1024;

    static String[] buildInstallCommand(int userId, long apkSize) {
        if (userId < 0 || apkSize < 1 || apkSize > MAX_APK_BYTES) {
            throw new IllegalArgumentException("Invalid install parameters");
        }
        return new String[]{
                "/system/bin/cmd", "package", "install", "-r", "--user",
                Integer.toString(userId), "-i", "com.android.vending",
                "-S", Long.toString(apkSize)
        };
    }

    private ShizukuInstallPolicy() {
    }
}
