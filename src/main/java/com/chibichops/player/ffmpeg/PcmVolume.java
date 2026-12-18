package com.chibichops.player.ffmpeg;

import java.util.Arrays;

/**
 * Software volume for signed 16-bit little-endian PCM. Done in software because Java Sound gain controls
 * are not available on every platform and device.
 */
final class PcmVolume {

    private PcmVolume() {
    }

    /** Scales the samples in {@code data[0, length)} by {@code gain}, which must be in {@code [0, 1]}. */
    static void apply(byte[] data, int length, float gain) {
        if (gain >= 1f) {
            return;
        }
        if (gain <= 0f) {
            Arrays.fill(data, 0, length, (byte) 0);
            return;
        }
        for (int i = 0; i + 1 < length; i += 2) {
            int sample = (short) ((data[i] & 0xFF) | (data[i + 1] << 8));
            int scaled = Math.round(sample * gain);
            data[i] = (byte) scaled;
            data[i + 1] = (byte) (scaled >> 8);
        }
    }
}
