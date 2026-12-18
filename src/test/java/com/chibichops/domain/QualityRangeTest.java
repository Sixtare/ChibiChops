package com.chibichops.domain;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class QualityRangeTest {

    private static final Path FILE = Path.of("/videos/clip.mp4");

    @Test
    void bitrateGoesFromOneMbpsToTheSourceBitrate() {
        QualityRange range = QualityRange.of(QualityMode.BITRATE, TestVideos.h264WithAac(FILE));
        assertEquals(1.0, range.min());
        assertEquals(8.0, range.max());
        assertEquals(8.0, range.defaultValue());
        assertEquals(0.1, range.step());
    }

    @Test
    void bitrateFallsBackTo100MbpsWhenUnknown() {
        QualityRange range = QualityRange.bitrateFor(TestVideos.withoutBitrates(FILE));
        assertEquals(100.0, range.max());
    }

    @Test
    void lowBitrateSourcesStillGetAValidRange() {
        VideoInfo tiny = new VideoInfo(FILE, 1000,
                new VideoStreamInfo("h264", 320, 240, 15, 0, 1.0, OptionalLong.of(300_000)),
                Optional.empty(), OptionalLong.empty());
        QualityRange range = QualityRange.bitrateFor(tiny);
        assertEquals(1.0, range.min());
        assertEquals(1.0, range.max());
    }

    @Test
    void constantQualityIs18To28StartingAt23() {
        QualityRange range = QualityRange.of(QualityMode.CONSTANT_QUALITY, TestVideos.h264WithAac(FILE));
        assertEquals(new QualityRange(18, 28, 23, 1), range);
    }

    @Test
    void snapRoundsToStepsAndClamps() {
        QualityRange crf = QualityRange.constantQuality();
        assertEquals(24, crf.snap(23.6));
        assertEquals(18, crf.snap(3));
        assertEquals(28, crf.snap(99));

        QualityRange bitrate = new QualityRange(1, 7.48, 7.48, 0.1);
        assertEquals(7.48, bitrate.snap(7.48), 1e-9);
        assertEquals(4.3, bitrate.snap(4.26), 1e-9);
    }

    @Test
    void rejectsInconsistentRanges() {
        assertThrows(IllegalArgumentException.class, () -> new QualityRange(5, 1, 3, 1));
        assertThrows(IllegalArgumentException.class, () -> new QualityRange(1, 5, 6, 1));
        assertThrows(IllegalArgumentException.class, () -> new QualityRange(1, 5, 3, 0));
    }
}
