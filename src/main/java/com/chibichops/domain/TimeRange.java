package com.chibichops.domain;

/**
 * A non-empty segment of a video, in milliseconds.
 *
 * @param startMs inclusive start, never negative
 * @param endMs   exclusive end, always greater than {@code startMs}
 */
public record TimeRange(long startMs, long endMs) {

    public TimeRange {
        if (startMs < 0) {
            throw new IllegalArgumentException("startMs must not be negative: " + startMs);
        }
        if (endMs <= startMs) {
            throw new IllegalArgumentException("endMs (" + endMs + ") must be greater than startMs (" + startMs + ")");
        }
    }

    public long durationMs() {
        return endMs - startMs;
    }

    public double durationSeconds() {
        return durationMs() / 1000.0;
    }
}
