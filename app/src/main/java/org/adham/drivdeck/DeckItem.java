package org.adham.drivdeck;

import android.content.Context;
import android.os.Bundle;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;

import java.util.ArrayList;

public final class DeckItem {
    public enum Kind {
        DEMO,
        IPTV,
        LOCAL,
        YOUTUBE
    }

    public static final String EXTRA_ALTERNATES = "azauto_alt_uris";

    public final String id;
    public final String title;
    public final String subtitle;
    public final String uri;
    public final Kind kind;
    public final ArrayList<String> alternates;
    public final ArrayList<MediaItem.SubtitleConfiguration> subtitles;

    public DeckItem(String id, String title, String subtitle, String uri, Kind kind) {
        this(id, title, subtitle, uri, kind, null, null);
    }

    public DeckItem(String id, String title, String subtitle, String uri, Kind kind,
                    ArrayList<String> alternates) {
        this(id, title, subtitle, uri, kind, alternates, null);
    }

    public DeckItem(String id, String title, String subtitle, String uri, Kind kind,
                    ArrayList<String> alternates,
                    ArrayList<MediaItem.SubtitleConfiguration> subtitles) {
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
        this.uri = uri;
        this.kind = kind;
        this.alternates = alternates == null ? new ArrayList<>() : new ArrayList<>(alternates);
        this.subtitles = subtitles == null ? new ArrayList<>() : new ArrayList<>(subtitles);
    }

    public static DeckItem demo(Context context) {
        return new DeckItem(
                "demo-azauto",
                context.getString(R.string.demo_title),
                context.getString(R.string.demo_subtitle),
                "asset:///demo.mp4",
                Kind.DEMO);
    }

    public MediaItem toMediaItem() {
        MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(subtitle)
                .setIsPlayable(true);
        if (!alternates.isEmpty()) {
            Bundle extras = new Bundle();
            extras.putStringArrayList(EXTRA_ALTERNATES, new ArrayList<>(alternates));
            metadata.setExtras(extras);
        }
        MediaItem.Builder builder = new MediaItem.Builder()
                .setMediaId(id)
                .setUri(uri)
                .setMediaMetadata(metadata.build());
        if (!subtitles.isEmpty()) {
            builder.setSubtitleConfigurations(subtitles);
        }
        return builder.build();
    }
}
