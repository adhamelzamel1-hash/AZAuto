package org.adham.drivdeck;

import android.media.AudioManager;
import android.media.ToneGenerator;

/**
 * The one over-limit tone. The head unit sounds it when the car crosses the limit, and the phone
 * screen plays the same one so a driver can hear it before getting on the road.
 */
public final class SpeedTone {
    /** Long enough to notice over the road, short enough not to grate when it repeats. */
    private static final int TONE_MS = 180;
    private static final int VOLUME = 100;

    private SpeedTone() {
    }

    /**
     * Starts a beep on the media stream, which is the stream a car actually plays. The generator is
     * handed back instead of released on the spot: {@code startTone} is asynchronous, and releasing
     * it in the same breath cancels the beep before it begins. A device that cannot make a tone
     * gives back {@code null}, and the sign still turns red.
     */
    public static ToneGenerator play(ToneGenerator kept) {
        try {
            ToneGenerator tone = kept != null ? kept
                    : new ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, TONE_MS);
            return tone;
        } catch (Exception error) {
            release(kept);
            return null;
        }
    }

    public static void release(ToneGenerator tone) {
        if (tone == null) {
            return;
        }
        try {
            tone.release();
        } catch (Exception ignored) {
        }
    }
}
