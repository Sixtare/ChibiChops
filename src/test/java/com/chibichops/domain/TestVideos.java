package com.chibichops.domain;

import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Builders of {@link VideoInfo} for tests.
 */
public final class TestVideos {

    private TestVideos() {
    }

    /** A 10 s 1080p30 H.264 video at 8 Mbps with 128 kbps AAC audio, 8.128 Mbps overall. */
    public static VideoInfo h264WithAac(Path file) {
        return new VideoInfo(file, 10_000,
                new VideoStreamInfo("h264", 1920, 1080, 30, 0, 1.0, OptionalLong.of(8_000_000)),
                Optional.of(new AudioStreamInfo("aac", OptionalLong.of(128_000))),
                OptionalLong.of(8_128_000));
    }

    public static VideoInfo withAudioCodec(Path file, String audioCodec) {
        VideoInfo base = h264WithAac(file);
        return new VideoInfo(file, base.durationMs(), base.video(),
                Optional.of(new AudioStreamInfo(audioCodec, OptionalLong.empty())), base.overallBitrate());
    }

    public static VideoInfo withoutAudio(Path file) {
        VideoInfo base = h264WithAac(file);
        return new VideoInfo(file, base.durationMs(), base.video(), Optional.empty(), base.overallBitrate());
    }

    public static VideoInfo withoutBitrates(Path file) {
        VideoInfo base = h264WithAac(file);
        return new VideoInfo(file, base.durationMs(),
                new VideoStreamInfo("hevc", 1920, 1080, 30, 0, 1.0, OptionalLong.empty()),
                Optional.of(new AudioStreamInfo("opus", OptionalLong.empty())),
                OptionalLong.empty());
    }

    public static VideoStreamInfo stream(int width, int height, double frameRate) {
        return new VideoStreamInfo("h264", width, height, frameRate, 0, 1.0, OptionalLong.empty());
    }
}
