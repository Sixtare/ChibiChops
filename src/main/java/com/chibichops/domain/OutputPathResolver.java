package com.chibichops.domain;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Chooses where an export is written: next to the source, named after the source, the range and the
 * encoder, and never on top of an existing file.
 * <p>
 * Example: {@code holiday.mp4} trimmed from 1500 to 9000 ms with libx265 to MKV gives
 * {@code holiday-trimmed-1500-9000-libx265.mkv}, or {@code holiday-trimmed-1500-9000-libx265 (1).mkv}
 * if that file already exists.
 */
public final class OutputPathResolver {

    public Path resolve(VideoInfo source, TimeRange range, ExportSettings settings) {
        Path directory = source.file().getParent();
        String stem = source.baseName()
                + "-trimmed-" + range.startMs() + "-" + range.endMs()
                + "-" + settings.effectiveVideoEncoder();
        String extension = "." + settings.container().extension();

        Path candidate = directory.resolve(stem + extension);
        for (int copy = 1; Files.exists(candidate); copy++) {
            candidate = directory.resolve(stem + " (" + copy + ")" + extension);
        }
        return candidate;
    }
}
