package com.chibichops.domain;

import java.util.Objects;

/**
 * One video to export and the segment of it to keep.
 */
public record ExportJob(VideoInfo source, TimeRange range) {

    public ExportJob {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(range, "range");
    }
}
