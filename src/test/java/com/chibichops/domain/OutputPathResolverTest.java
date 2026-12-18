package com.chibichops.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OutputPathResolverTest {

    private final OutputPathResolver resolver = new OutputPathResolver();

    @Test
    void namesTheOutputAfterSourceRangeAndEncoder(@TempDir Path dir) {
        VideoInfo video = TestVideos.h264WithAac(dir.resolve("holiday.mp4"));
        ExportSettings settings = settings(VideoEncoder.LIBX265, Container.MKV);

        Path output = resolver.resolve(video, new TimeRange(1500, 9000), settings);

        assertEquals(dir.resolve("holiday-trimmed-1500-9000-libx265.mkv"), output);
    }

    @Test
    void webmIsNamedAfterTheVp9Encoder(@TempDir Path dir) {
        VideoInfo video = TestVideos.h264WithAac(dir.resolve("clip.mov"));
        Path output = resolver.resolve(video, new TimeRange(0, 1000), settings(VideoEncoder.COPY, Container.WEBM));
        assertEquals(dir.resolve("clip-trimmed-0-1000-libvpx-vp9.webm"), output);
    }

    @Test
    void neverReturnsAnExistingFile(@TempDir Path dir) throws IOException {
        VideoInfo video = TestVideos.h264WithAac(dir.resolve("clip.mp4"));
        ExportSettings settings = settings(VideoEncoder.COPY, Container.MP4);
        TimeRange range = new TimeRange(0, 1000);
        Files.createFile(dir.resolve("clip-trimmed-0-1000-copy.mp4"));
        Files.createFile(dir.resolve("clip-trimmed-0-1000-copy (1).mp4"));

        assertEquals(dir.resolve("clip-trimmed-0-1000-copy (2).mp4"), resolver.resolve(video, range, settings));
    }

    private static ExportSettings settings(VideoEncoder encoder, Container container) {
        return new ExportSettings(encoder, EncoderPreset.DEFAULT,
                new QualitySetting(QualityMode.CONSTANT_QUALITY, 23), container);
    }
}
