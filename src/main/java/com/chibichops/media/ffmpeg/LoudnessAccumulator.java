package com.chibichops.media.ffmpeg;

/**
 * Turns a stream of mono 16-bit samples into the RMS loudness of equal time slices, normalized so that
 * the loudest slice is 1.
 * <p>
 * The number of samples is only known approximately in advance (from the duration), so samples past the
 * expected count go to the last slice, and slices that receive none stay silent.
 */
final class LoudnessAccumulator {

    private final double[] sumOfSquares;
    private final long[] counts;
    private final long expectedSamples;
    private long received;

    /**
     * @param slices          number of slices, positive
     * @param expectedSamples samples expected over the whole duration, positive
     */
    LoudnessAccumulator(int slices, long expectedSamples) {
        if (slices <= 0 || expectedSamples <= 0) {
            throw new IllegalArgumentException("slices and expectedSamples must be positive");
        }
        this.sumOfSquares = new double[slices];
        this.counts = new long[slices];
        this.expectedSamples = expectedSamples;
    }

    /** Adds {@code length} bytes of signed 16-bit little-endian samples; {@code length} must be even. */
    void addLittleEndianPcm(byte[] buffer, int length) {
        for (int i = 0; i + 1 < length; i += 2) {
            int sample = (short) ((buffer[i] & 0xFF) | (buffer[i + 1] << 8));
            add(sample / 32768.0);
        }
    }

    void add(double sample) {
        int slice = (int) Math.min(sumOfSquares.length - 1, received * sumOfSquares.length / expectedSamples);
        sumOfSquares[slice] += sample * sample;
        counts[slice]++;
        received++;
    }

    /** RMS of each slice divided by the largest one; all zero for silence. */
    float[] normalizedLevels() {
        float[] levels = new float[sumOfSquares.length];
        double loudest = 0;
        for (int i = 0; i < levels.length; i++) {
            double rms = counts[i] == 0 ? 0 : Math.sqrt(sumOfSquares[i] / counts[i]);
            levels[i] = (float) rms;
            loudest = Math.max(loudest, rms);
        }
        if (loudest > 0) {
            for (int i = 0; i < levels.length; i++) {
                levels[i] = (float) Math.min(1, levels[i] / loudest);
            }
        }
        return levels;
    }
}
