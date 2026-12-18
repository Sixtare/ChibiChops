package com.chibichops.domain;

import java.util.OptionalLong;

/**
 * Rough prediction of the size of an export, shown to the user before encoding.
 * <ul>
 *     <li>Stream copy: the source bitrate over the kept duration.</li>
 *     <li>Bitrate mode: the requested video bitrate plus the source audio bitrate.</li>
 *     <li>Constant quality: a heuristic based on the source bitrate, smaller for higher CRF/QP.</li>
 *     <li>VP9 (WebM): unknown, its output depends too much on the content.</li>
 * </ul>
 */
public final class SizeEstimator {

    /** Typical HEVC size relative to the source at the lowest CRF of the range. */
    static final double CONSTANT_QUALITY_BASE_RATIO = 0.3;
    /** Size reduction for each CRF/QP step above the minimum of the range. */
    static final double CONSTANT_QUALITY_STEP_REDUCTION = 0.08;
    static final double MIN_CONSTANT_QUALITY_FACTOR = 0.05;

    public OptionalLong estimateBytes(VideoInfo source, TimeRange range, ExportSettings settings) {
        if (settings.container().requiresVp9Video()) {
            return OptionalLong.empty();
        }
        OptionalLong bitsPerSecond = settings.copiesVideo()
                ? copyBitrate(source)
                : reencodeBitrate(source, settings.quality());
        if (bitsPerSecond.isEmpty()) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(Math.round(bitsPerSecond.getAsLong() * range.durationSeconds() / 8.0));
    }

    private static OptionalLong copyBitrate(VideoInfo source) {
        if (source.overallBitrate().isPresent()) {
            return source.overallBitrate();
        }
        OptionalLong video = source.estimatedVideoBitrate();
        return video.isPresent()
                ? OptionalLong.of(video.getAsLong() + source.audioBitrate().orElse(0))
                : OptionalLong.empty();
    }

    private static OptionalLong reencodeBitrate(VideoInfo source, QualitySetting quality) {
        long audio = source.audioBitrate().orElse(0);
        return switch (quality.mode()) {
            case BITRATE -> OptionalLong.of(quality.bitrateKbps() * 1000 + audio);
            case CONSTANT_QUALITY -> {
                OptionalLong sourceVideo = source.estimatedVideoBitrate();
                if (sourceVideo.isEmpty()) {
                    yield OptionalLong.empty();
                }
                double steps = quality.value() - QualityRange.constantQuality().min();
                double factor = Math.max(MIN_CONSTANT_QUALITY_FACTOR, 1 - steps * CONSTANT_QUALITY_STEP_REDUCTION);
                long video = Math.round(sourceVideo.getAsLong() * CONSTANT_QUALITY_BASE_RATIO * factor);
                yield OptionalLong.of(video + audio);
            }
        };
    }
}
