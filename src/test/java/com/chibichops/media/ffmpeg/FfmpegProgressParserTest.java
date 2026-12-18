package com.chibichops.media.ffmpeg;

import org.junit.jupiter.api.Test;

import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FfmpegProgressParserTest {

    @Test
    void readsAllOutTimeVariants() {
        assertEquals(OptionalLong.of(1_500_000), FfmpegProgressParser.outTimeMicros("out_time_us=1500000"));
        assertEquals(OptionalLong.of(1_500_000), FfmpegProgressParser.outTimeMicros("out_time_ms=1500000"));
        assertEquals(OptionalLong.of(3_723_500_000L), FfmpegProgressParser.outTimeMicros("out_time=01:02:03.500000"));
    }

    @Test
    void ignoresOtherLinesAndUnknownValues() {
        assertEquals(OptionalLong.empty(), FfmpegProgressParser.outTimeMicros("frame=120"));
        assertEquals(OptionalLong.empty(), FfmpegProgressParser.outTimeMicros("out_time_us=N/A"));
        assertEquals(OptionalLong.empty(), FfmpegProgressParser.outTimeMicros("out_time=-00:00:00.023220"));
        assertEquals(OptionalLong.empty(), FfmpegProgressParser.outTimeMicros("out_time_us=-23220"));
        assertEquals(OptionalLong.empty(), FfmpegProgressParser.outTimeMicros("progress=end"));
        assertEquals(OptionalLong.empty(), FfmpegProgressParser.outTimeMicros("garbage"));
    }

    @Test
    void fractionIsClamped() {
        assertEquals(0.5, FfmpegProgressParser.fraction(500, 1000));
        assertEquals(1.0, FfmpegProgressParser.fraction(1500, 1000));
        assertEquals(0.0, FfmpegProgressParser.fraction(-5, 1000));
        assertEquals(0.0, FfmpegProgressParser.fraction(5, 0));
    }
}
