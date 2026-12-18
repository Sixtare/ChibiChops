package com.chibichops.media;

/**
 * The audio of a video could not be measured.
 */
public class WaveformException extends MediaException {

    private static final long serialVersionUID = 1L;

    public WaveformException(String message, String details) {
        super(message, details);
    }

    public WaveformException(String message, String details, Throwable cause) {
        super(message, details, cause);
    }
}
