package org.adham.drivdeck;

import android.content.Context;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;

public final class DeckItem {
    public enum Kind {
        DEMO,
        IPTV,
        LOCAL,
        YOUTUBE
    }

    public final String id;
    public final String title;
    public final String subtitle;
    public final String uri;
    public final Kind kind;

    public DeckItem(String id, String title, String subtitle, String uri, Kind kind) {
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
        this.uri = uri;
        this.kind = kind;
    }

    public static DeckItem demo(Context context) {
        return new DeckItem(
                "demo-big-buck-bunny",
                context.getString(R.string.demo_title),
                context.getString(R.string.demo_subtitle),
                "asset:///demo.mp4",
                Kind.DEMO);
    }

    public MediaItem toMediaItem() {
        return new MediaItem.Builder()
                .setMediaId(id)
                .setUri(uri)
                .setMediaMetadata(new MediaMetadata.Builder()
                        .setTitle(title)
                        .setArtist(subtitle)
                        .setIsPlayable(true)
                        .build())
                .build();
    }
}
