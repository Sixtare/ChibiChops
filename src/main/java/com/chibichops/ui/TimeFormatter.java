package com.chibichops.ui;

import java.util.Locale;

/**
 * Formats media positions for display. Negative values are shown as zero.
 */
public final class TimeFormatter {

    private TimeFormatter() {
    }

    /** {@code mm:ss}, or {@code h:mm:ss} from one hour on. */
    public static String format(long millis) {
        long totalSeconds = Math.max(0, millis) / 1000;
        long hours = totalSeconds / 3600;
        long minutes = totalSeconds % 3600 / 60;
        long seconds = totalSeconds % 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    /** {@link #format} followed by hundredths of a second: {@code mm:ss.cc}. */
    public static String formatPrecise(long millis) {
        return format(millis) + String.format(Locale.ROOT, ".%02d", Math.max(0, millis) % 1000 / 10);
    }

    /** Fixed-width timecode with hours and hundredths: {@code hh:mm:ss.cc}. */
    public static String formatTimecode(long millis) {
        long clamped = Math.max(0, millis);
        long totalSeconds = clamped / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%02d",
                totalSeconds / 3600, totalSeconds % 3600 / 60, totalSeconds % 60, clamped % 1000 / 10);
    }
}
