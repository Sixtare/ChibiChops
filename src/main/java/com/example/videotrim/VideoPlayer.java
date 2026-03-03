package com.example.videotrim;

import java.util.logging.Logger;

/**
 * Legacy JavaFX MediaPlayer-based player — replaced by VLCj (EmbeddedMediaPlayer).
 * Kept as a stub to avoid breaking any remaining references.
 */
public class VideoPlayer {
    public static final Logger LOGGER = Logger.getLogger(VideoPlayer.class.getName());
    private final VideoController videoController;

    public VideoPlayer(VideoController videoController) {
        this.videoController = videoController;
    }

    /** @deprecated Use vlcjPlayer directly in VideoController instead. */
    @Deprecated
    public void playVideo(String path) {
        LOGGER.warning("VideoPlayer.playVideo() is deprecated. Use vlcjPlayer in VideoController.");
    }
}
