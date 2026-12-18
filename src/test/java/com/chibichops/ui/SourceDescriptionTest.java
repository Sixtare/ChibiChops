package com.chibichops.ui;

import com.chibichops.domain.TestVideos;
import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.VideoStreamInfo;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SourceDescriptionTest {

    private static final Path FILE = Path.of("clip.mp4");

    @Test
    void describesCodecSizeRateAndBitrate() {
        assertEquals("H264 · 1920×1080 · 30 fps · 8.1 Mbps", SourceDescription.describe(TestVideos.h264WithAac(FILE)));
    }

    @Test
    void showsDisplayedSizeAndMissingParts() {
        VideoInfo rotated = new VideoInfo(FILE, 1_000,
                new VideoStreamInfo("hevc", 1920, 1080, 29.97, 90, 1.0, OptionalLong.empty()),
                Optional.empty(), OptionalLong.empty());
        assertEquals("HEVC · 1080×1920 · 29.97 fps · no audio", SourceDescription.describe(rotated));
    }
}
