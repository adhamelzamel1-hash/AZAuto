package org.adham.drivdeck;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class ShizukuInstallPolicyTest {
    private static final String AUTHORITY = "org.adham.drivdeck.downloads";

    @Test
    public void buildsSystemInstallerCommandWithPlayAttribution() {
        assertArrayEquals(new String[]{
                "/system/bin/am", "start", "--user", "0",
                "-n", "com.google.android.packageinstaller/com.android.packageinstaller.InstallStart",
                "-a", "android.intent.action.INSTALL_PACKAGE",
                "--grant-read-uri-permission",
                "-d", "content://org.adham.drivdeck.downloads/update/AZAuto-12.apk",
                "-t", "application/vnd.android.package-archive",
                "--es", "android.intent.extra.INSTALLER_PACKAGE_NAME", "com.android.vending",
                "--ez", "android.intent.extra.NOT_UNKNOWN_SOURCE", "true",
                "--es", "android.intent.extra.REFERRER_NAME", "android-app://com.android.vending",
                "--ei", "android.content.pm.extra.INSTALL_REASON", "4"
        }, ShizukuInstallPolicy.buildOpenInstallerCommand(AUTHORITY,
                "content://org.adham.drivdeck.downloads/update/AZAuto-12.apk",
                "com.google.android.packageinstaller/com.android.packageinstaller.InstallStart", 0));
    }

    @Test
    public void acceptsOnlyOwnedVerifiedApkUris() {
        assertTrue(ShizukuInstallPolicy.isAllowedApkUri(AUTHORITY,
                "content://org.adham.drivdeck.downloads/repair/AZAuto-12.apk"));
        assertFalse(ShizukuInstallPolicy.isAllowedApkUri(AUTHORITY,
                "content://evil.example/downloads/update/AZAuto-12.apk"));
        assertFalse(ShizukuInstallPolicy.isAllowedApkUri(AUTHORITY,
                "content://org.adham.drivdeck.downloads/update/../../secret.apk"));
        assertFalse(ShizukuInstallPolicy.isAllowedApkUri(AUTHORITY,
                "content://org.adham.drivdeck.downloads/update/AZAuto-12.apk?x=1"));
        assertFalse(ShizukuInstallPolicy.isAllowedApkUri(AUTHORITY,
                "content://org.adham.drivdeck.downloads/update/other.apk"));
    }

    @Test
    public void rejectsInvalidInstallerParameters() {
        String uri = "content://org.adham.drivdeck.downloads/update/AZAuto-12.apk";
        String component = "com.google.android.packageinstaller/com.android.packageinstaller.InstallStart";
        assertThrows(IllegalArgumentException.class,
                () -> ShizukuInstallPolicy.buildOpenInstallerCommand(AUTHORITY, uri, component, -1));
        assertThrows(IllegalArgumentException.class,
                () -> ShizukuInstallPolicy.buildOpenInstallerCommand(AUTHORITY, uri, component, 30000));
        assertThrows(IllegalArgumentException.class,
                () -> ShizukuInstallPolicy.buildOpenInstallerCommand(AUTHORITY, uri,
                        "bad component;rm -rf /", 0));
    }

    @Test
    public void requiresPlayStoreAndNonShellInitiator() {
        assertTrue(InstallSource.matchesExpectedPair("com.android.vending",
                "com.google.android.packageinstaller", true));
        assertTrue(InstallSource.matchesExpectedPair("com.android.vending",
                "com.android.vending", false));
        assertFalse(InstallSource.matchesExpectedPair("com.android.vending",
                "com.android.shell", true));
        assertFalse(InstallSource.matchesExpectedPair("com.google.android.packageinstaller",
                "com.google.android.packageinstaller", true));
    }
}
