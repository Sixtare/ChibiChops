package com.chibichops.player.ffmpeg;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** How the preview is decoded. */
enum VideoAcceleration {

    /** On the processor. Plays everything FFmpeg can read. */
    NONE,
    /**
     * On the graphics card, through VA-API (Linux). Not every file can be decoded this way, so the player
     * falls back to {@link #NONE} for those that fail.
     */
    VAAPI;

    /** System property that turns hardware decoding off when set to {@code false}. */
    static final String PROPERTY = "chibichops.hwdecode";

    static VideoAcceleration detect() {
        boolean disabled = "false".equalsIgnoreCase(System.getProperty(PROPERTY));
        if (disabled || !System.getProperty("os.name", "").startsWith("Linux")) {
            return NONE;
        }
        try (DirectoryStream<Path> devices = Files.newDirectoryStream(Path.of("/dev/dri"), "renderD*")) {
            return devices.iterator().hasNext() ? VAAPI : NONE;
        } catch (IOException e) {
            return NONE;
        }
    }
}
