package com.chibichops.domain;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SizeEstimatorTest {

    private static final Path FILE = Path.of("/videos/clip.mp4");
    private static final TimeRange FOUR_SECONDS = new TimeRange(1000, 5000);

    private final SizeEstimator estimator = new SizeEstimator();
    private final VideoInfo video = TestVideos.h264WithAac(FILE);

    @Test
    void copyUsesTheOverallSourceBitrate() {
        long bytes = estimate(video, VideoEncoder.COPY, new QualitySetting(QualityMode.BITRATE, 5), Container.MKV);
        assertEquals(8_128_000L * 4 / 8, bytes);
    }

    @Test
    void bitrateModeUsesTheChosenVideoBitratePlusSourceAudio() {
        long bytes = estimate(video, VideoEncoder.LIBX265, new QualitySetting(QualityMode.BITRATE, 2.5), Container.MP4);
        assertEquals((2_500_000L + 128_000L) * 4 / 8, bytes);
    }

    @Test
    void constantQualityShrinksAsTheValueGrows() {
        long crf18 = estimate(video, VideoEncoder.LIBX265, new QualitySetting(QualityMode.CONSTANT_QUALITY, 18), Container.MP4);
        long crf23 = estimate(video, VideoEncoder.LIBX265, new QualitySetting(QualityMode.CONSTANT_QUALITY, 23), Container.MP4);
        long crf28 = estimate(video, VideoEncoder.LIBX265, new QualitySetting(QualityMode.CONSTANT_QUALITY, 28), Container.MP4);

        assertEquals(Math.round((8_000_000 * 0.3 + 128_000) * 4 / 8.0), crf18);
        assertTrue(crf18 > crf23 && crf23 > crf28 && crf28 > 0);
    }

    @Test
    void unknownWhenItCannotBePredicted() {
        QualitySetting crf = new QualitySetting(QualityMode.CONSTANT_QUALITY, 23);
        assertTrue(estimator.estimateBytes(video, FOUR_SECONDS, settings(VideoEncoder.LIBX265, crf, Container.WEBM)).isEmpty());
        VideoInfo noBitrates = TestVideos.withoutBitrates(FILE);
        assertTrue(estimator.estimateBytes(noBitrates, FOUR_SECONDS, settings(VideoEncoder.COPY, crf, Container.MP4)).isEmpty());
        assertTrue(estimator.estimateBytes(noBitrates, FOUR_SECONDS, settings(VideoEncoder.NVENC, crf, Container.MP4)).isEmpty());
    }

    private long estimate(VideoInfo source, VideoEncoder encoder, QualitySetting quality, Container container) {
        return estimator.estimateBytes(source, FOUR_SECONDS, settings(encoder, quality, container)).orElseThrow();
    }

    private static ExportSettings settings(VideoEncoder encoder, QualitySetting quality, Container container) {
        return new ExportSettings(encoder, EncoderPreset.DEFAULT, quality, container);
    }
}
