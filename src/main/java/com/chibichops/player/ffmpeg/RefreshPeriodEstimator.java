package com.chibichops.player.ffmpeg;

/**
 * Measures the interval between JavaFX pulses, which follow the display refresh (8.3 ms at 120 Hz,
 * 16.7 ms at 60 Hz...).
 * <p>
 * Used to show each frame on the refresh nearest to its timestamp rather than the first one after it:
 * with the decision point half a refresh away from the frame boundaries, timing jitter cannot make a frame
 * alternate between being shown one refresh early and one late, which would look like judder.
 */
final class RefreshPeriodEstimator {

    static final long DEFAULT_PERIOD_NANOS = 16_666_667;
    /** Intervals outside this range (stalls, minimized window) are not refresh periods and are ignored. */
    private static final long MIN_PERIOD_NANOS = 3_000_000;
    private static final long MAX_PERIOD_NANOS = 50_000_000;
    private static final double SMOOTHING = 0.05;

    private double periodNanos = DEFAULT_PERIOD_NANOS;
    private long lastPulseNanos = Long.MIN_VALUE;

    /** Records a pulse at {@code nowNanos}. */
    void onPulse(long nowNanos) {
        if (lastPulseNanos != Long.MIN_VALUE) {
            long interval = nowNanos - lastPulseNanos;
            if (interval >= MIN_PERIOD_NANOS && interval <= MAX_PERIOD_NANOS) {
                periodNanos += (interval - periodNanos) * SMOOTHING;
            }
        }
        lastPulseNanos = nowNanos;
    }

    /** Forgets the last pulse, e.g. after the pulses were stopped for a while. */
    void reset() {
        lastPulseNanos = Long.MIN_VALUE;
    }

    long periodNanos() {
        return Math.round(periodNanos);
    }
}
