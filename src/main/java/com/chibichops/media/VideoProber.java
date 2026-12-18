package com.chibichops.media;

import com.chibichops.domain.VideoInfo;

import java.nio.file.Path;

/**
 * Reads the technical properties of a video file.
 */
public interface VideoProber {

    /**
     * @throws ProbeException if the file cannot be read or has no video stream
     */
    VideoInfo probe(Path file) throws ProbeException;
}
