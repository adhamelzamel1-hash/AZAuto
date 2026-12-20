package org.adham.drivdeck;

/**
 * One EPG entry. Times are UTC epoch milliseconds as delivered by the provider, before
 * any manual time offset the user configures.
 */
public final class EpgProgramme implements Comparable<EpgProgramme> {
    public final String channelId;
    public final String title;
    public final String description;
    public final long startMillis;
    public final long endMillis;

    public EpgProgramme(String channelId, String title, String description, long startMillis,
                        long endMillis) {
        this.channelId = channelId == null ? "" : channelId;
        this.title = title == null ? "" : title;
        this.description = description == null ? "" : description;
        this.startMillis = startMillis;
        this.endMillis = endMillis;
    }

    public boolean valid() {
        return startMillis > 0 && endMillis > startMillis && !title.isEmpty();
    }

    public boolean contains(long now) {
        return startMillis <= now && now < endMillis;
    }

    public boolean ended(long now) {
        return now >= endMillis;
    }

    /** 0..1 completion of this programme at the given moment. */
    public float progress(long now) {
        if (!valid()) {
            return 0f;
        }
        if (now <= startMillis) {
            return 0f;
        }
        if (now >= endMillis) {
            return 1f;
        }
        return (now - startMillis) / (float) (endMillis - startMillis);
    }

    public EpgProgramme shifted(long offsetMillis) {
        if (offsetMillis == 0L) {
            return this;
        }
        return new EpgProgramme(channelId, title, description, startMillis + offsetMillis,
                endMillis + offsetMillis);
    }

    @Override
    public int compareTo(EpgProgramme other) {
        if (other == null) {
            return -1;
        }
        if (startMillis != other.startMillis) {
            return startMillis < other.startMillis ? -1 : 1;
        }
        if (endMillis != other.endMillis) {
            return endMillis < other.endMillis ? -1 : 1;
        }
        return title.compareTo(other.title);
    }
}
