package com.chibichops.player;

/**
 * Receives {@link VideoPlayer} events, on the JavaFX application thread.
 */
public interface PlayerListener {

    /** A new frame is displayed; {@code positionMs} is its timestamp. */
    default void onPositionChanged(long positionMs) {
    }

    default void onPlayingChanged(boolean playing) {
    }

    /** Playback reached the end of the file. */
    default void onFinished() {
    }

    /** Playback failed; {@code details} holds technical output that may help diagnose it. */
    default void onError(String message, String details) {
    }
}
