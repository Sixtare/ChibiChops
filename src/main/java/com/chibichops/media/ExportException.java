package com.chibichops.media;

/**
 * An export did not complete.
 */
public class ExportException extends MediaException {

    private static final long serialVersionUID = 1L;

    public ExportException(String message, String details) {
        super(message, details);
    }

    public ExportException(String message, String details, Throwable cause) {
        super(message, details, cause);
    }
}
