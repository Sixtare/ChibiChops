package com.chibichops.media;

/**
 * A media operation failed. The message is meant for the user; {@link #details()} holds technical output
 * (such as the tool's error log) that may help diagnose the problem.
 */
public class MediaException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String details;

    public MediaException(String message, String details) {
        super(message);
        this.details = details == null ? "" : details;
    }

    public MediaException(String message, String details, Throwable cause) {
        super(message, cause);
        this.details = details == null ? "" : details;
    }

    public String details() {
        return details;
    }
}
