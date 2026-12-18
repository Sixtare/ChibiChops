package com.chibichops.domain;

import java.nio.file.Path;
import java.util.Objects;

/**
 * A fully specified export job.
 *
 * @param source   the video being exported
 * @param range    the segment to keep
 * @param settings encoding choices
 * @param output   file to create; must not be the source file
 */
public record ExportRequest(VideoInfo source, TimeRange range, ExportSettings settings, Path output) {

    public ExportRequest {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(output, "output");
        output = output.toAbsolutePath();
        if (output.equals(source.file())) {
            throw new IllegalArgumentException("The output file must not overwrite the source file");
        }
        if (range.endMs() > source.durationMs()) {
            throw new IllegalArgumentException(
                    "Range end (" + range.endMs() + " ms) is past the video end (" + source.durationMs() + " ms)");
        }
    }
}
