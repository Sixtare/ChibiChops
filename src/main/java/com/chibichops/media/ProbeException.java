package com.chibichops.media;

/**
 * A video file could not be analyzed.
 */
public class ProbeException extends MediaException {

    private static final long serialVersionUID = 1L;

    public ProbeException(String message, String details) {
        super(message, details);
    }

    public ProbeException(String message, String details, Throwable cause) {
        super(message, details, cause);
    }
}
