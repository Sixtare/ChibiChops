package com.chibichops.domain;

import java.util.Arrays;

/**
 * The loudness of a video's audio over time: {@link #levels()} splits the whole duration into equal
 * slices, each with a level from 0 (silence) to 1 (the loudest slice of the file).
 */
public final class Waveform {

    private static final Waveform EMPTY = new Waveform(new float[0]);

    private final float[] levels;

    private Waveform(float[] levels) {
        this.levels = levels;
    }

    /** @param levels one level per slice, each in [0, 1]; copied */
    public static Waveform of(float[] levels) {
        float[] copy = levels.clone();
        for (float level : copy) {
            if (!(level >= 0 && level <= 1)) {
                throw new IllegalArgumentException("levels must be in [0, 1]: " + level);
            }
        }
        return new Waveform(copy);
    }

    /** A waveform without slices: the video has no audio, or it could not be read. */
    public static Waveform empty() {
        return EMPTY;
    }

    public boolean isEmpty() {
        return levels.length == 0;
    }

    public int size() {
        return levels.length;
    }

    public float level(int slice) {
        return levels[slice];
    }

    /**
     * The loudest level between two fractions of the duration, {@code 0 <= from < to <= 1}; zero when
     * the waveform is empty.
     */
    public float peak(double from, double to) {
        if (levels.length == 0) {
            return 0;
        }
        int first = (int) Math.min(levels.length - 1, Math.floor(Math.max(0, from) * levels.length));
        int last = (int) Math.min(levels.length, Math.max(first + 1, Math.ceil(Math.min(1, to) * levels.length)));
        float peak = 0;
        for (int i = first; i < last; i++) {
            peak = Math.max(peak, levels[i]);
        }
        return peak;
    }

    public float[] levels() {
        return levels.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Waveform waveform && Arrays.equals(levels, waveform.levels);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(levels);
    }

    @Override
    public String toString() {
        return "Waveform[" + levels.length + " slices]";
    }
}
