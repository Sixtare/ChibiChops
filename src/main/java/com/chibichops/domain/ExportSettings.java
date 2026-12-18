package com.chibichops.domain;

import java.util.Objects;

/**
 * The user's choices for an export.
 */
public record ExportSettings(VideoEncoder encoder,
                             EncoderPreset preset,
                             QualitySetting quality,
                             Container container) {

    /** FFmpeg name of the VP9 encoder, forced by containers that require it. */
    public static final String VP9_ENCODER = "libvpx-vp9";

    public ExportSettings {
        Objects.requireNonNull(encoder, "encoder");
        Objects.requireNonNull(preset, "preset");
        Objects.requireNonNull(quality, "quality");
        Objects.requireNonNull(container, "container");
    }

    /**
     * These settings applied to {@code source}: a target bitrate above the source's is lowered to it,
     * since it would only make the file larger. Used when one choice applies to several videos.
     */
    public ExportSettings fittedTo(VideoInfo source) {
        if (quality.mode() != QualityMode.BITRATE) {
            return this;
        }
        double max = QualityRange.bitrateFor(source).max();
        return quality.value() <= max
                ? this
                : new ExportSettings(encoder, preset, new QualitySetting(QualityMode.BITRATE, max), container);
    }

    /** Whether the video stream is copied untouched instead of being re-encoded. */
    public boolean copiesVideo() {
        return encoder.isCopy() && !container.requiresVp9Video();
    }

    /** FFmpeg name of the video encoder that will actually run ({@code copy} when stream-copying). */
    public String effectiveVideoEncoder() {
        return container.requiresVp9Video() ? VP9_ENCODER : encoder.ffmpegName();
    }
}
