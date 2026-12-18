package com.chibichops.domain;

import java.util.Collection;
import java.util.Comparator;

/**
 * Allowed values of a quality setting.
 *
 * @param min          lowest allowed value
 * @param max          highest allowed value
 * @param defaultValue value selected when the range is (re)applied
 * @param step         increment between meaningful values
 */
public record QualityRange(double min, double max, double defaultValue, double step) {

    static final double MIN_BITRATE_MBPS = 1.0;
    static final double FALLBACK_MAX_BITRATE_MBPS = 100.0;
    static final double BITRATE_STEP_MBPS = 0.1;
    static final double MIN_CONSTANT_QUALITY = 18;
    static final double MAX_CONSTANT_QUALITY = 28;
    static final double DEFAULT_CONSTANT_QUALITY = 23;

    public QualityRange {
        if (min > max || defaultValue < min || defaultValue > max || step <= 0) {
            throw new IllegalArgumentException(
                    "Invalid range: min=" + min + " max=" + max + " default=" + defaultValue + " step=" + step);
        }
    }

    /** The range of {@code mode} for re-encoding {@code video}. */
    public static QualityRange of(QualityMode mode, VideoInfo video) {
        return switch (mode) {
            case BITRATE -> bitrateFor(video);
            case CONSTANT_QUALITY -> constantQuality();
        };
    }

    /**
     * The range of {@code mode} when one setting applies to all of {@code videos}: bitrates go up to the
     * highest source bitrate, and each export is then {@link ExportSettings#fittedTo fitted} to its source.
     */
    public static QualityRange of(QualityMode mode, Collection<VideoInfo> videos) {
        return videos.stream()
                .map(video -> of(mode, video))
                .max(Comparator.comparingDouble(QualityRange::max))
                .orElseThrow(() -> new IllegalArgumentException("videos must not be empty"));
    }

    /**
     * Bitrate range in Mbps: from 1 up to the source video bitrate (there is no point in exceeding it),
     * starting at the source bitrate.
     */
    public static QualityRange bitrateFor(VideoInfo video) {
        double max = video.estimatedVideoBitrate().isPresent()
                ? video.estimatedVideoBitrate().getAsLong() / 1_000_000.0
                : FALLBACK_MAX_BITRATE_MBPS;
        max = Math.max(MIN_BITRATE_MBPS, max);
        return new QualityRange(MIN_BITRATE_MBPS, max, max, BITRATE_STEP_MBPS);
    }

    /** CRF/QP range: 18 (near lossless) to 28 (small files), starting at 23. */
    public static QualityRange constantQuality() {
        return new QualityRange(MIN_CONSTANT_QUALITY, MAX_CONSTANT_QUALITY, DEFAULT_CONSTANT_QUALITY, 1);
    }

    public double clamp(double value) {
        return Math.max(min, Math.min(max, value));
    }

    /** Rounds {@code value} to the nearest step (counted from {@link #min}) and clamps it. */
    public double snap(double value) {
        double steps = Math.round((value - min) / step);
        return clamp(min + steps * step);
    }
}
