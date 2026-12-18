package com.chibichops.domain;

import java.util.Locale;

/**
 * Speed/compression trade-off of the software encoder: faster presets compress less.
 */
public enum EncoderPreset {
    ULTRAFAST, SUPERFAST, VERYFAST, FASTER, FAST, MEDIUM, SLOW, SLOWER, VERYSLOW;

    public static final EncoderPreset DEFAULT = MEDIUM;

    /** Name of the preset on the FFmpeg command line. */
    public String ffmpegName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String displayName() {
        String lower = ffmpegName();
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    @Override
    public String toString() {
        return displayName();
    }
}
