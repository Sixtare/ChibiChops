package com.chibichops.media.ffmpeg;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoudnessAccumulatorTest {

    @Test
    void measuresRmsPerSliceNormalizedToTheLoudest() {
        LoudnessAccumulator loudness = new LoudnessAccumulator(2, 4);
        loudness.add(0.25);
        loudness.add(-0.25);
        loudness.add(0.5);
        loudness.add(-0.5);
        assertArrayEquals(new float[]{0.5f, 1f}, loudness.normalizedLevels());
    }

    @Test
    void extraSamplesGoToTheLastSliceAndMissingOnesLeaveSilence() {
        LoudnessAccumulator longer = new LoudnessAccumulator(2, 2);
        longer.add(0.1);
        longer.add(0.5);
        longer.add(0.5);
        longer.add(0.5);
        assertArrayEquals(new float[]{0.2f, 1f}, longer.normalizedLevels(), 1e-6f);

        LoudnessAccumulator shorter = new LoudnessAccumulator(4, 8);
        shorter.add(0.3);
        shorter.add(0.3);
        assertArrayEquals(new float[]{1f, 0f, 0f, 0f}, shorter.normalizedLevels());
    }

    @Test
    void silenceStaysAtZero() {
        LoudnessAccumulator loudness = new LoudnessAccumulator(3, 3);
        loudness.add(0);
        loudness.add(0);
        loudness.add(0);
        assertArrayEquals(new float[]{0f, 0f, 0f}, loudness.normalizedLevels());
    }

    @Test
    void decodesSignedLittleEndianSamples() {
        LoudnessAccumulator loudness = new LoudnessAccumulator(2, 2);
        // -32768 (0x8000) then 16384 (0x4000): full scale and half scale.
        byte[] pcm = {0x00, (byte) 0x80, 0x00, 0x40};
        loudness.addLittleEndianPcm(pcm, pcm.length);
        float[] levels = loudness.normalizedLevels();
        assertEquals(1f, levels[0]);
        assertEquals(0.5f, levels[1], 1e-6f);
    }

    @Test
    void rejectsEmptySizes() {
        assertThrows(IllegalArgumentException.class, () -> new LoudnessAccumulator(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new LoudnessAccumulator(10, 0));
    }
}
