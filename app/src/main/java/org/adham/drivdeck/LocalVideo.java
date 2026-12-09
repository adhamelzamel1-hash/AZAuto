package org.adham.drivdeck;

import android.net.Uri;

import java.util.Locale;

final class LocalVideo {
    final String id;
    final String name;
    final Uri uri;
    final long duration;
    final long size;

    LocalVideo(String id, String name, Uri uri, long duration, long size) {
        this.id = id;
        this.name = name;
        this.uri = uri;
        this.duration = duration;
        this.size = size;
    }

    String getDetail() {
        String durationText = duration > 0 ? formatTime(duration) : "—";
        String sizeText = size > 0
                ? String.format(Locale.US, "%.1f MB", size / (1024f * 1024f))
                : "—";
        return durationText + " · " + sizeText;
    }

    private static String formatTime(long milliseconds) {
        long seconds = Math.max(0, milliseconds / 1000);
        long minutes = seconds / 60;
        long hours = minutes / 60;
        minutes %= 60;
        seconds %= 60;
        return hours > 0
                ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.US, "%d:%02d", minutes, seconds);
    }
}
