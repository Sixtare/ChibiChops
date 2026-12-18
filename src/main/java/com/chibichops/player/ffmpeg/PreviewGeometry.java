package com.chibichops.player.ffmpeg;

import com.chibichops.domain.VideoStreamInfo;

/**
 * Size and rate at which a video is decoded for the preview.
 * <p>
 * Frames travel from FFmpeg as raw BGRA, so the preview is bounded to keep that stream (and the texture
 * uploads) well within what any machine handles in real time: at most 1920x1080 (or 1080x1920), at most
 * 60 frames per second, and at most {@link #MAX_PIXELS_PER_SECOND}. Exports always use the original
 * resolution; this only affects what is shown on screen.
 *
 * @param width     frame width in pixels
 * @param height    frame height in pixels
 * @param frameRate frames per second
 */
record PreviewGeometry(int width, int height, double frameRate) {

    static final int BYTES_PER_PIXEL = 4;
    static final int MAX_LONG_SIDE = 1920;
    static final int MAX_SHORT_SIDE = 1080;
    static final double MAX_FRAME_RATE = 60;
    /** 1080p at 60 fps: about 500 MB/s of raw pixels. */
    static final double MAX_PIXELS_PER_SECOND = 1920.0 * 1080.0 * 60.0;

    PreviewGeometry {
        if (width <= 0 || height <= 0 || !(frameRate > 0)) {
            throw new IllegalArgumentException("Invalid geometry " + width + "x" + height + " @ " + frameRate);
        }
    }

    static PreviewGeometry forStream(VideoStreamInfo stream) {
        double frameRate = Math.min(stream.frameRate(), MAX_FRAME_RATE);
        double width = stream.displayWidth();
        double height = stream.displayHeight();

        double longSide = Math.max(width, height);
        double shortSide = Math.min(width, height);
        double scale = Math.min(1.0, Math.min(MAX_LONG_SIDE / longSide, MAX_SHORT_SIDE / shortSide));
        double pixelRate = width * height * frameRate;
        scale = Math.min(scale, Math.sqrt(MAX_PIXELS_PER_SECOND / pixelRate));

        return new PreviewGeometry(even(width * scale), even(height * scale), frameRate);
    }

    int frameBytes() {
        return width * height * BYTES_PER_PIXEL;
    }

    /** Duration of one frame in microseconds. */
    double frameDurationMicros() {
        return 1_000_000.0 / frameRate;
    }

    private static int even(double value) {
        int rounded = (int) Math.round(value);
        return Math.max(2, rounded - (rounded % 2));
    }
}
