package com.chibichops.player;

import com.chibichops.domain.VideoInfo;
import javafx.scene.image.ImageView;

/**
 * Plays a video with sound into an {@link ImageView}.
 * <p>
 * Implementations are confined to the JavaFX application thread: every method must be called on it, and
 * every {@link PlayerListener} callback is delivered on it.
 */
public interface VideoPlayer extends AutoCloseable {

    /** Sets the node that displays the picture. Must be called before {@link #load}. */
    void attachVideoSurface(ImageView view);

    /** Opens {@code video}, replacing the current one, and starts playing it from the beginning. */
    void load(VideoInfo video);

    /** Stops playback and closes the current video, if any. */
    void unload();

    void play();

    void pause();

    boolean isPlaying();

    /** Moves to {@code positionMs}, keeping the playing/paused state. */
    void seek(long positionMs);

    /** @param volume from 0 (silent) to 1 (original level) */
    void setVolume(double volume);

    void setMuted(boolean muted);

    void addListener(PlayerListener listener);

    /** Stops playback and releases every resource. The player cannot be used afterwards. */
    @Override
    void close();
}
