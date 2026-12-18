package com.chibichops.media.ffmpeg;

import java.util.OptionalLong;

/**
 * Reads the {@code key=value} lines that FFmpeg writes with {@code -progress}.
 */
final class FfmpegProgressParser {

    private FfmpegProgressParser() {
    }

    /**
     * Extracts the output position, in microseconds, from a progress line.
     * <p>
     * Recognizes {@code out_time_us=1500000}, {@code out_time_ms=1500000} (also microseconds, despite its
     * name) and {@code out_time=00:00:01.500000}. Other lines, {@code N/A} and negative values give empty.
     */
    static OptionalLong outTimeMicros(String line) {
        int equals = line.indexOf('=');
        if (equals <= 0) {
            return OptionalLong.empty();
        }
        String key = line.substring(0, equals).strip();
        String value = line.substring(equals + 1).strip();
        try {
            long micros = switch (key) {
                case "out_time_us", "out_time_ms" -> Long.parseLong(value);
                case "out_time" -> parseClock(value);
                default -> -1;
            };
            return micros >= 0 ? OptionalLong.of(micros) : OptionalLong.empty();
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    /** Fraction of {@code totalMicros} reached at {@code positionMicros}, clamped to {@code [0, 1]}. */
    static double fraction(long positionMicros, long totalMicros) {
        if (totalMicros <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(1, (double) positionMicros / totalMicros));
    }

    private static long parseClock(String value) {
        if (value.startsWith("-")) {
            return -1;
        }
        String[] parts = value.split(":");
        if (parts.length != 3) {
            throw new NumberFormatException("Not a HH:MM:SS clock: " + value);
        }
        long hours = Long.parseLong(parts[0]);
        long minutes = Long.parseLong(parts[1]);
        double seconds = Double.parseDouble(parts[2]);
        return Math.round(((hours * 60 + minutes) * 60 + seconds) * 1_000_000);
    }
}
