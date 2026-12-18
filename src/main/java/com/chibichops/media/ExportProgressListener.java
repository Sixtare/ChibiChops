package com.chibichops.media;

/**
 * Receives the progress of an export.
 */
@FunctionalInterface
public interface ExportProgressListener {

    /**
     * @param fraction completed fraction, from 0 to 1
     */
    void onProgress(double fraction);
}
