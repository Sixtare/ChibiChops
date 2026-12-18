package com.chibichops.media;

import com.chibichops.domain.ExportRequest;

/**
 * Writes a trimmed and/or converted copy of a video.
 */
public interface VideoExporter {

    /**
     * Runs the export, blocking until it ends. On failure or interruption no partial output is left behind.
     *
     * @param request  what to export
     * @param progress receives the completed fraction, from 0 to 1, on the calling thread
     * @throws ExportException      if the export fails
     * @throws InterruptedException if the calling thread is interrupted; the export is aborted
     */
    void export(ExportRequest request, ExportProgressListener progress) throws ExportException, InterruptedException;
}
