package com.chibichops.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaveformTest {

    @Test
    void peakIsTheLoudestSliceOverlappingTheRange() {
        Waveform waveform = Waveform.of(new float[]{0.1f, 0.9f, 0.3f, 0.5f});
        assertEquals(0.9f, waveform.peak(0, 1));
        assertEquals(0.1f, waveform.peak(0, 0.25));
        assertEquals(0.5f, waveform.peak(0.5, 1));
        // A range inside one slice still reads that slice.
        assertEquals(0.3f, waveform.peak(0.55, 0.6));
        // Out-of-range fractions are clamped.
        assertEquals(0.5f, waveform.peak(0.99, 1.5));
        assertEquals(0.9f, waveform.peak(-1, 0.5));
    }

    @Test
    void emptyWaveformIsSilent() {
        assertTrue(Waveform.empty().isEmpty());
        assertEquals(0, Waveform.empty().peak(0, 1));
    }

    @Test
    void levelsAreCopiedBothWays() {
        float[] levels = {0.2f, 0.4f};
        Waveform waveform = Waveform.of(levels);
        levels[0] = 1;
        waveform.levels()[1] = 1;
        assertArrayEquals(new float[]{0.2f, 0.4f}, waveform.levels());
        assertEquals(Waveform.of(new float[]{0.2f, 0.4f}), waveform);
    }

    @Test
    void rejectsLevelsOutsideZeroToOne() {
        assertThrows(IllegalArgumentException.class, () -> Waveform.of(new float[]{1.5f}));
        assertThrows(IllegalArgumentException.class, () -> Waveform.of(new float[]{-0.1f}));
        assertThrows(IllegalArgumentException.class, () -> Waveform.of(new float[]{Float.NaN}));
    }
}
