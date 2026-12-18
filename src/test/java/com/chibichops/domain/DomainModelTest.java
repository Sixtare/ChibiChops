package com.chibichops.domain;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomainModelTest {

    private static final Path FILE = Path.of("/videos/My Clip.final.MP4");

    @Test
    void timeRangeRejectsEmptyOrNegativeRanges() {
        assertThrows(IllegalArgumentException.class, () -> new TimeRange(-1, 10));
        assertThrows(IllegalArgumentException.class, () -> new TimeRange(10, 10));
        assertThrows(IllegalArgumentException.class, () -> new TimeRange(10, 5));
        assertEquals(1500, new TimeRange(500, 2000).durationMs());
        assertEquals(1.5, new TimeRange(500, 2000).durationSeconds());
    }

    @Test
    void rotationIsNormalizedAndSwapsDisplaySize() {
        VideoStreamInfo portrait = new VideoStreamInfo("h264", 1920, 1080, 30, -90, 1.0, OptionalLong.empty());
        assertEquals(270, portrait.rotationDegrees());
        assertTrue(portrait.isRotatedSideways());
        assertEquals(1080, portrait.displayWidth());
        assertEquals(1920, portrait.displayHeight());

        VideoStreamInfo upsideDown = new VideoStreamInfo("h264", 1920, 1080, 30, 180, 1.0, OptionalLong.empty());
        assertFalse(upsideDown.isRotatedSideways());
        assertEquals(1920, upsideDown.displayWidth());
    }

    @Test
    void anamorphicPixelsWidenTheDisplay() {
        VideoStreamInfo dvd = new VideoStreamInfo("mpeg2video", 720, 480, 29.97, 0, 32.0 / 27.0, OptionalLong.empty());
        assertEquals(853, dvd.displayWidth());
        assertEquals(480, dvd.displayHeight());
    }

    @Test
    void videoInfoDerivesNamesFromTheFile() {
        VideoInfo video = TestVideos.h264WithAac(FILE);
        assertEquals("mp4", video.fileExtension());
        assertEquals("My Clip.final", video.baseName());

        VideoInfo noExtension = TestVideos.h264WithAac(Path.of("/videos/clip"));
        assertEquals("", noExtension.fileExtension());
        assertEquals("clip", noExtension.baseName());
    }

    @Test
    void videoBitrateFallsBackToOverallMinusAudio() {
        VideoInfo known = TestVideos.h264WithAac(FILE);
        assertEquals(8_000_000, known.estimatedVideoBitrate().getAsLong());

        VideoInfo mkvLike = new VideoInfo(FILE, 1000,
                new VideoStreamInfo("hevc", 1280, 720, 30, 0, 1.0, OptionalLong.empty()),
                Optional.of(new AudioStreamInfo("opus", OptionalLong.of(100_000))),
                OptionalLong.of(2_000_000));
        assertEquals(1_900_000, mkvLike.estimatedVideoBitrate().getAsLong());

        assertTrue(TestVideos.withoutBitrates(FILE).estimatedVideoBitrate().isEmpty());
    }

    @Test
    void containersKnowWhichAudioCanBeCopied() {
        assertTrue(Container.MP4.canCopyAudio("AAC"));
        assertFalse(Container.AVI.canCopyAudio("aac"));
        assertTrue(Container.MKV.canCopyAudio("anything"));
        assertFalse(Container.WEBM.canCopyAudio("aac"));
        assertTrue(Container.WEBM.requiresVp9Video());
        assertEquals(Optional.of(Container.MOV), Container.fromExtension("MOV"));
        assertEquals(Optional.empty(), Container.fromExtension("m4v"));
        assertEquals(Optional.empty(), Container.fromExtension(null));
    }

    @Test
    void exportSettingsResolveTheEffectiveEncoder() {
        QualitySetting quality = new QualitySetting(QualityMode.CONSTANT_QUALITY, 23);
        ExportSettings copyToMkv = new ExportSettings(VideoEncoder.COPY, EncoderPreset.DEFAULT, quality, Container.MKV);
        assertTrue(copyToMkv.copiesVideo());
        assertEquals("copy", copyToMkv.effectiveVideoEncoder());

        ExportSettings copyToWebm = new ExportSettings(VideoEncoder.COPY, EncoderPreset.DEFAULT, quality, Container.WEBM);
        assertFalse(copyToWebm.copiesVideo());
        assertEquals("libvpx-vp9", copyToWebm.effectiveVideoEncoder());
    }

    @Test
    void qualitySettingConvertsUnits() {
        assertEquals(7_480, new QualitySetting(QualityMode.BITRATE, 7.48).bitrateKbps());
        assertEquals(24, new QualitySetting(QualityMode.CONSTANT_QUALITY, 23.6).constantQuality());
        assertThrows(IllegalArgumentException.class, () -> new QualitySetting(QualityMode.BITRATE, 0));
    }

    @Test
    void exportRequestRefusesToOverwriteTheSourceOrExceedItsDuration() {
        VideoInfo video = TestVideos.h264WithAac(FILE);
        ExportSettings settings = new ExportSettings(VideoEncoder.COPY, EncoderPreset.DEFAULT,
                new QualitySetting(QualityMode.BITRATE, 5), Container.MP4);
        assertThrows(IllegalArgumentException.class,
                () -> new ExportRequest(video, new TimeRange(0, 1000), settings, FILE));
        assertThrows(IllegalArgumentException.class,
                () -> new ExportRequest(video, new TimeRange(0, 10_001), settings, Path.of("/videos/out.mp4")));
    }
}
