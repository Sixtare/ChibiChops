package com.chibichops.domain;

import java.util.Objects;

/**
 * A quality value together with its meaning.
 *
 * @param mode  how {@code value} is interpreted
 * @param value megabits per second for {@link QualityMode#BITRATE}, CRF/QP otherwise
 */
public record QualitySetting(QualityMode mode, double value) {

    public QualitySetting {
        Objects.requireNonNull(mode, "mode");
        if (!(value > 0) || Double.isInfinite(value)) {
            throw new IllegalArgumentException("Quality value must be positive: " + value);
        }
    }

    /** Bitrate in kilobits per second; only meaningful in {@link QualityMode#BITRATE}. */
    public long bitrateKbps() {
        return Math.round(value * 1000.0);
    }

    /** Integer CRF/QP value; only meaningful in {@link QualityMode#CONSTANT_QUALITY}. */
    public int constantQuality() {
        return (int) Math.round(value);
    }
}
