package com.chibichops.player.ffmpeg;

import java.util.function.LongSupplier;

/**
 * Media clock that decides which frame is on screen.
 * <p>
 * It runs on the monotonic system clock, which is smooth, and is steered towards the audio device
 * position, which is what the user hears but only advances in coarse steps. Small differences are
 * corrected gradually ({@link #SLEW_FACTOR} per call), so frames never jump; the clock only snaps when the
 * audio is far ahead. Reported time never goes backwards, except through {@link #reset}.
 */
final class PlaybackClock {

    /** Audio ahead of the clock by more than this is corrected at once (by dropping frames). */
    static final long HARD_RESYNC_MICROS = 150_000;
    /** Fraction of the remaining difference corrected at each {@link #syncTo} call. */
    static final double SLEW_FACTOR = 0.05;

    private final LongSupplier nanoTime;

    private boolean running;
    private long anchorMicros;
    private long anchorNanos;
    private long lastReportedMicros;

    PlaybackClock(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /** Stops the clock at {@code micros}. */
    void reset(long micros) {
        running = false;
        anchorMicros = micros;
        lastReportedMicros = micros;
    }

    void start() {
        if (!running) {
            anchorNanos = nanoTime.getAsLong();
            running = true;
        }
    }

    void pause() {
        if (running) {
            anchorMicros = nowMicros();
            running = false;
        }
    }

    boolean isRunning() {
        return running;
    }

    long nowMicros() {
        long now = Math.max(rawMicros(), lastReportedMicros);
        lastReportedMicros = now;
        return now;
    }

    /** Steers the clock towards {@code referenceMicros}, the position currently heard. */
    void syncTo(long referenceMicros) {
        if (!running) {
            return;
        }
        long difference = referenceMicros - rawMicros();
        if (difference > HARD_RESYNC_MICROS) {
            anchorMicros = referenceMicros;
            anchorNanos = nanoTime.getAsLong();
        } else {
            anchorMicros += Math.round(difference * SLEW_FACTOR);
        }
    }

    private long rawMicros() {
        if (!running) {
            return anchorMicros;
        }
        return anchorMicros + (nanoTime.getAsLong() - anchorNanos) / 1_000;
    }
}
