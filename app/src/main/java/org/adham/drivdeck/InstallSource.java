package org.adham.drivdeck;

import android.content.Context;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageManager;

final class InstallSource {
    private static final String SHELL = "com.android.shell";

    final boolean installed;
    final String installing;
    final String initiating;
    final String originating;

    private InstallSource(boolean installed, String installing, String initiating,
                          String originating) {
        this.installed = installed;
        this.installing = installing;
        this.initiating = initiating;
        this.originating = originating;
    }

    static InstallSource read(Context context) {
        try {
            InstallSourceInfo info = context.getPackageManager()
                    .getInstallSourceInfo(context.getPackageName());
            return new InstallSource(true, info.getInstallingPackageName(),
                    info.getInitiatingPackageName(), info.getOriginatingPackageName());
        } catch (PackageManager.NameNotFoundException missing) {
            return new InstallSource(false, null, null, null);
        }
    }

    boolean viaPlayStore() {
        return ShizukuInstallPolicy.PLAY_STORE.equals(installing);
    }

    boolean matchesExpected(PackageManager manager, String authority) {
        return installed && matchesExpectedPair(installing, initiating,
                SystemInstallerResolver.isSystemInstaller(manager, initiating, authority));
    }

    static boolean matchesExpectedPair(String installing, String initiating,
                                       boolean systemInstaller) {
        return ShizukuInstallPolicy.PLAY_STORE.equals(installing)
                && initiating != null
                && !SHELL.equals(initiating)
                && (ShizukuInstallPolicy.PLAY_STORE.equals(initiating) || systemInstaller);
    }

    String describe() {
        if (!installed) {
            return "not installed";
        }
        return "Installed by: " + show(installing) + "\nRequested by: " + show(initiating)
                + "\nOriginating: " + show(originating);
    }

    private static String show(String value) {
        return value == null ? "none" : value;
    }
}
