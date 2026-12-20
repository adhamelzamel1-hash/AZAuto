package org.adham.drivdeck;

/**
 * Decides when the speed sign is red and when it is allowed to make a noise.
 *
 * <p>A GPS speed wobbles by a kilometre or two around a steady value, so the alarm needs slack on
 * both sides: it arms above the limit and clears below it, otherwise a driver sitting exactly on
 * the limit would hear it fire continuously.
 */
public final class SpeedAlert {
    /** km/h of slack, so a reading that grazes the limit does not chatter. */
    public static final double HYSTERESIS = 2.5;
    /** How often the warning repeats while the car stays over the limit. */
    public static final long REPEAT_MS = 5_000L;

    private boolean over;
    private long lastBeepAt = Long.MIN_VALUE;

    /**
     * Feeds the current speed in and reports whether a beep is due: once on crossing the limit and
     * then on the repeat interval. {@link #isOver()} says whether the sign should be red.
     */
    public boolean update(double kmh, int limit, long nowMs) {
        if (limit <= 0) {
            reset();
            return false;
        }
        if (!over && kmh > limit + HYSTERESIS) {
            over = true;
            lastBeepAt = nowMs;
            return true;
        }
        if (over && kmh < limit - HYSTERESIS) {
            reset();
            return false;
        }
        if (over && nowMs - lastBeepAt >= REPEAT_MS) {
            lastBeepAt = nowMs;
            return true;
        }
        return false;
    }

    public boolean isOver() {
        return over;
    }

    public void reset() {
        over = false;
        lastBeepAt = Long.MIN_VALUE;
    }
}
