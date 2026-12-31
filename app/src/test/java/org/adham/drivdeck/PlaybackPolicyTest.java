package org.adham.drivdeck;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The rules behind the playback options, checked without Android. */
public final class PlaybackPolicyTest {

    @Test
    public void auto_resumes_asks_or_restarts_only_between_the_start_and_the_end() {
        assertEquals(PlaybackPolicy.RESUME_NO,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_AUTO, 0f));
        assertEquals(PlaybackPolicy.RESUME_NO,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_AUTO, 0.01f));
        assertEquals(PlaybackPolicy.RESUME_NO,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_AUTO, 0.95f));
        assertEquals(PlaybackPolicy.RESUME_NO,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_AUTO, Float.NaN));
        assertEquals(PlaybackPolicy.RESUME_YES,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_AUTO, 0.4f));
        assertEquals(PlaybackPolicy.RESUME_YES,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_AUTO, 0.94f));
        assertEquals(PlaybackPolicy.RESUME_NO,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_AUTO, 0.96f));
    }

    @Test
    public void ask_and_beginning_override_auto_only_for_a_real_saved_position() {
        assertEquals(PlaybackPolicy.RESUME_ASK,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_ASK, 0.5f));
        assertEquals(PlaybackPolicy.RESUME_NO,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_ASK, 0f));
        assertEquals(PlaybackPolicy.RESUME_NO,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_ASK, 1f));
        assertEquals(PlaybackPolicy.RESUME_NO,
                PlaybackPolicy.resumeDecision(PlaybackPrefs.RESUME_BEGINNING, 0.5f));
    }

    @Test
    public void retry_modes_pick_their_attempt_count_and_only_patient_sets_delays() {
        assertEquals(PlaybackPolicy.STANDARD_RETRIES,
                PlaybackPolicy.retryCount(PlaybackPrefs.RETRY_STANDARD));
        assertEquals(PlaybackPolicy.PATIENT_RETRIES,
                PlaybackPolicy.retryCount(PlaybackPrefs.RETRY_PATIENT));
        assertEquals(0, PlaybackPolicy.retryCount(PlaybackPrefs.RETRY_OFF));

        assertEquals(-1L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_STANDARD, 1));
        assertEquals(-1L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_OFF, 1));

        assertEquals(1000L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_PATIENT, 1));
        assertEquals(2000L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_PATIENT, 2));
        assertEquals(4000L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_PATIENT, 3));
        assertEquals(8000L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_PATIENT, 4));
        assertEquals(15000L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_PATIENT, 5));
        assertEquals(-1L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_PATIENT, 0));
        assertEquals(-1L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_PATIENT, 6));
        assertEquals(-1L, PlaybackPolicy.retryDelayMs(PlaybackPrefs.RETRY_PATIENT, 60));
    }

    @Test
    public void a_refused_sound_is_asked_for_again_until_the_ladder_runs_out() {
        assertEquals(400L, PlaybackPolicy.focusRetryDelayMs(1));
        assertEquals(800L, PlaybackPolicy.focusRetryDelayMs(2));
        assertEquals(1600L, PlaybackPolicy.focusRetryDelayMs(3));
        assertEquals(3200L, PlaybackPolicy.focusRetryDelayMs(4));
        assertEquals(6400L, PlaybackPolicy.focusRetryDelayMs(5));
        assertEquals(-1L, PlaybackPolicy.focusRetryDelayMs(0));
        assertEquals(-1L, PlaybackPolicy.focusRetryDelayMs(-3));
        assertEquals(-1L, PlaybackPolicy.focusRetryDelayMs(PlaybackPolicy.FOCUS_RETRIES + 1));
        long total = 0L;
        for (int attempt = 1; attempt <= PlaybackPolicy.FOCUS_RETRIES; attempt++) {
            total += PlaybackPolicy.focusRetryDelayMs(attempt);
        }
        assertEquals(12400L, total);
    }

    @Test
    public void a_skip_lands_between_the_start_and_a_known_duration() {
        assertEquals(9000L, PlaybackPolicy.seekTarget(19_000L, -10_000L, 0L));
        assertEquals(0L, PlaybackPolicy.seekTarget(3_000L, -10_000L, 0L));
        assertEquals(29_000L, PlaybackPolicy.seekTarget(19_000L, 10_000L, 60_000L));
        assertEquals(60_000L, PlaybackPolicy.seekTarget(55_000L, 10_000L, 60_000L));
        assertEquals(29_000L, PlaybackPolicy.seekTarget(19_000L, 10_000L, -1L));
    }

    @Test
    public void a_sleep_timer_only_accepts_a_sane_number_of_minutes() {
        assertEquals(0L, PlaybackPolicy.sleepMillis(0));
        assertEquals(60_000L, PlaybackPolicy.sleepMillis(1));
        assertEquals(15 * 60_000L, PlaybackPolicy.sleepMillis(15));
        assertEquals(12 * 60 * 60_000L, PlaybackPolicy.sleepMillis(720));
        assertEquals(0L, PlaybackPolicy.sleepMillis(721));
        assertEquals(0L, PlaybackPolicy.sleepMillis(-5));
    }

    @Test
    public void remaining_sleep_time_reads_as_minutes_then_hours() {
        assertEquals("", PlaybackPolicy.formatRemaining(0L));
        assertEquals("", PlaybackPolicy.formatRemaining(-100L));
        assertEquals("0:01", PlaybackPolicy.formatRemaining(1L));
        assertEquals("0:05", PlaybackPolicy.formatRemaining(5_000L));
        assertEquals("1:00", PlaybackPolicy.formatRemaining(60_000L));
        assertEquals("15:00", PlaybackPolicy.formatRemaining(15 * 60_000L));
        assertEquals("1:00:00", PlaybackPolicy.formatRemaining(60 * 60_000L));
        assertEquals("1:01:05", PlaybackPolicy.formatRemaining(3_665_000L));
    }

    @Test
    public void stored_values_fall_back_to_the_old_defaults_when_unknown() {
        assertEquals(PlaybackPrefs.RESUME_AUTO, PlaybackPrefs.sanitizeResume(null));
        assertEquals(PlaybackPrefs.RESUME_AUTO, PlaybackPrefs.sanitizeResume("later"));
        assertEquals(PlaybackPrefs.RESUME_ASK, PlaybackPrefs.sanitizeResume("ask"));
        assertEquals(PlaybackPrefs.RESUME_BEGINNING, PlaybackPrefs.sanitizeResume("beginning"));

        assertEquals(10, PlaybackPrefs.sanitizeSeek(7));
        assertEquals(5, PlaybackPrefs.sanitizeSeek(5));
        assertEquals(60, PlaybackPrefs.sanitizeSeek(60));

        assertEquals(PlaybackPrefs.RETRY_STANDARD, PlaybackPrefs.sanitizeRetry("sometimes"));
        assertEquals(PlaybackPrefs.RETRY_PATIENT, PlaybackPrefs.sanitizeRetry("patient"));
        assertEquals(PlaybackPrefs.RETRY_OFF, PlaybackPrefs.sanitizeRetry("off"));

        assertEquals(1f, PlaybackPrefs.sanitizeSpeed(1f), 0f);
        assertEquals(1.5f, PlaybackPrefs.sanitizeSpeed(1.5f), 0f);
        assertEquals(0.75f, PlaybackPrefs.sanitizeSpeed(0.75f), 0f);
        assertEquals(2f, PlaybackPrefs.sanitizeSpeed(2f), 0f);
        assertEquals(1f, PlaybackPrefs.sanitizeSpeed(3f), 0f);
        assertEquals(1f, PlaybackPrefs.sanitizeSpeed(Float.NaN), 0f);
        assertEquals(1f, PlaybackPrefs.sanitizeSpeed(0f), 0f);
    }

    @Test
    public void language_tags_are_trimmed_lowercased_and_bounded() {
        assertEquals("ar", PlaybackPrefs.sanitizeLanguage(" AR "));
        assertEquals("eng", PlaybackPrefs.sanitizeLanguage("Eng"));
        assertEquals("", PlaybackPrefs.sanitizeLanguage("english"));
        assertEquals("", PlaybackPrefs.sanitizeLanguage("e"));
        assertEquals("", PlaybackPrefs.sanitizeLanguage("a1"));
        assertEquals("", PlaybackPrefs.sanitizeLanguage(null));
    }
}
