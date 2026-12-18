package com.chibichops.domain;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Everything the application knows about an opened video file.
 *
 * @param file           absolute path of the file
 * @param durationMs     total duration in milliseconds, always positive
 * @param video          the main video stream
 * @param audio          the main audio stream, if the file has one
 * @param overallBitrate bitrate of the whole file (all streams) in bits per second, when known
 */
public record VideoInfo(Path file,
                        long durationMs,
                        VideoStreamInfo video,
                        Optional<AudioStreamInfo> audio,
                        OptionalLong overallBitrate) {

    public VideoInfo {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(video, "video");
        Objects.requireNonNull(audio, "audio");
        Objects.requireNonNull(overallBitrate, "overallBitrate");
        if (durationMs <= 0) {
            throw new IllegalArgumentException("durationMs must be positive: " + durationMs);
        }
        file = file.toAbsolutePath();
    }

    public boolean hasAudio() {
        return audio.isPresent();
    }

    /** File extension in lower case, without the dot; empty when the file has none. */
    public String fileExtension() {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** File name without its extension. */
    public String baseName() {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? name : name.substring(0, dot);
    }

    /**
     * Best available estimate of the video stream bitrate. Some containers (MKV, WebM) do not store
     * per-stream bitrates, in which case it is derived from the overall bitrate.
     */
    public OptionalLong estimatedVideoBitrate() {
        if (video.bitrate().isPresent()) {
            return video.bitrate();
        }
        if (overallBitrate.isEmpty()) {
            return OptionalLong.empty();
        }
        long derived = overallBitrate.getAsLong() - audioBitrate().orElse(0);
        return derived > 0 ? OptionalLong.of(derived) : overallBitrate;
    }

    /** Bitrate of the audio stream, when there is one and it is known. */
    public OptionalLong audioBitrate() {
        return audio.map(AudioStreamInfo::bitrate).orElse(OptionalLong.empty());
    }
}
