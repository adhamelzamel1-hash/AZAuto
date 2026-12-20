package org.adham.drivdeck;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Catch-up (timeshift) links. Only offered when the provider explicitly advertises an
 * archive: Xtream channels with tv_archive enabled and a positive archive length, or M3U
 * entries carrying catch-up attributes.
 */
public final class EpgCatchup {
    public static final String TYPE_XTREAM = "xtream";
    public static final String TYPE_APPEND = "append";

    private EpgCatchup() {
    }

    public static boolean supported(IptvParser.Channel channel) {
        if (channel == null || channel.catchupDays <= 0) {
            return false;
        }
        if (TYPE_XTREAM.equals(channel.catchupType)) {
            return channel.streamId != null && !channel.streamId.isEmpty();
        }
        if (channel.catchupSource != null && !channel.catchupSource.isEmpty()) {
            return true;
        }
        return TYPE_APPEND.equalsIgnoreCase(channel.catchupType);
    }

    /**
     * A programme is eligible for catch-up when it has ended and is still inside the archive
     * window. Programmes carry the times the UI shows, like {@link #url}.
     */
    public static boolean eligible(IptvParser.Channel channel, EpgProgramme programme, long now) {
        if (!supported(channel) || programme == null || !programme.valid()) {
            return false;
        }
        if (!programme.ended(now)) {
            return false;
        }
        return programme.endMillis >= now - channel.catchupDays * 86_400_000L;
    }

    /**
     * Builds the catch-up URL for a finished programme. {@code programme} carries the same
     * times the UI shows (already shifted by the manual offset); the offset is removed here
     * so provider requests always use the original programme times.
     */
    public static String url(IptvSource source, IptvParser.Channel channel,
                             EpgProgramme programme, long now, long offsetMillis,
                             TimeZone serverZone) {
        if (!supported(channel) || programme == null) {
            return "";
        }
        EpgProgramme raw = programme.shifted(-offsetMillis);
        long minutes = Math.max(1L, Math.round((raw.endMillis - raw.startMillis) / 60_000.0));
        if (TYPE_XTREAM.equals(channel.catchupType)) {
            if (source == null || channel.streamId.isEmpty()) {
                return "";
            }
            TimeZone zone = serverZone == null ? TimeZone.getTimeZone("UTC") : serverZone;
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd:HH-mm-ss", Locale.US);
            format.setTimeZone(zone);
            return source.timeshiftUrl(channel.streamId, minutes,
                    format.format(new Date(raw.startMillis)));
        }
        SimpleDateFormat utc = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US);
        utc.setTimeZone(TimeZone.getTimeZone("UTC"));
        if (channel.catchupSource != null && !channel.catchupSource.isEmpty()) {
            return channel.catchupSource
                    .replace("{start}", utc.format(new Date(raw.startMillis)))
                    .replace("{end}", utc.format(new Date(raw.endMillis)))
                    .replace("{end-unix}", Long.toString(raw.endMillis / 1000L))
                    .replace("{utc}", Long.toString(raw.startMillis / 1000L))
                    .replace("{lutc}", Long.toString(now / 1000L))
                    .replace("{duration}", Long.toString(minutes));
        }
        if (TYPE_APPEND.equalsIgnoreCase(channel.catchupType)) {
            String base = channel.uri == null ? "" : channel.uri;
            if (base.isEmpty()) {
                return "";
            }
            return base + (base.contains("?") ? "&" : "?") + "utc=" + (raw.startMillis / 1000L)
                    + "&lutc=" + (now / 1000L);
        }
        return "";
    }
}
