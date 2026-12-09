package org.adham.drivdeck;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public final class ShizukuInstallPolicyTest {
    @Test
    public void buildsPackageInstallCommandForCurrentUser() {
        assertArrayEquals(new String[]{
                "/system/bin/cmd", "package", "install", "-r", "--user", "0",
                "-i", "com.android.vending", "-S", "12345"
        }, ShizukuInstallPolicy.buildInstallCommand(0, 12345));
    }

    @Test
    public void rejectsInvalidInstallParameters() {
        assertThrows(IllegalArgumentException.class,
                () -> ShizukuInstallPolicy.buildInstallCommand(-1, 100));
        assertThrows(IllegalArgumentException.class,
                () -> ShizukuInstallPolicy.buildInstallCommand(0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> ShizukuInstallPolicy.buildInstallCommand(0, 301L * 1024 * 1024));
    }
}
