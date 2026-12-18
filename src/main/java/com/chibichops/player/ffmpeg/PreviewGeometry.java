package com.chibichops.player.ffmpeg;

import com.chibichops.domain.VideoStreamInfo;

/**
 * Size and rate at which a video is decoded for the preview.
 * <p>
 * Frames travel from FFmpeg as raw BGRA, so the preview is no larger than the area it is shown in, and is
 * bounded to keep that stream (and the texture uploads) well within what any machine handles in real time:
 * at most 1920x1080 (or 1080x1920), at most 60 frames per second, and at most
 * {@link #MAX_PIXELS_PER_SECOND}. Exports always use the original resolution; this only affects what is
 * shown on screen.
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
    /** The long side follows the display area in steps, so that small resizes change nothing. */
    static final int SIZE_STEP = 64;
    /** A tiny window does not make the preview smaller than this. */
    static final int MIN_LONG_SIDE = 320;

    PreviewGeometry {
        if (width <= 0 || height <= 0 || !(frameRate > 0)) {
            throw new IllegalArgumentException("Invalid geometry " + width + "x" + height + " @ " + frameRate);
        }
    }

    /** The largest preview of {@code stream}. */
    static PreviewGeometry forStream(VideoStreamInfo stream) {
        return forDisplay(stream, 0, 0);
    }

    /**
     * The preview for a picture fitted into an area of the given size, in screen pixels. A size of zero or
     * less means that it is not known yet.
     */
    static PreviewGeometry forDisplay(VideoStreamInfo stream, double areaWidth, double areaHeight) {
        double frameRate = Math.min(stream.frameRate(), MAX_FRAME_RATE);
        double width = stream.displayWidth();
        double height = stream.displayHeight();

        double longSide = Math.max(width, height);
        double shortSide = Math.min(width, height);
        double scale = Math.min(1.0, Math.min(MAX_LONG_SIDE / longSide, MAX_SHORT_SIDE / shortSide));
        double pixelRate = width * height * frameRate;
        scale = Math.min(scale, Math.sqrt(MAX_PIXELS_PER_SECOND / pixelRate));
        if (areaWidth > 0 && areaHeight > 0) {
            double shownLongSide = longSide * Math.min(areaWidth / width, areaHeight / height);
            double stepped = Math.ceil(shownLongSide / SIZE_STEP - 1e-6) * SIZE_STEP;
            scale = Math.min(scale, Math.max(MIN_LONG_SIDE, stepped) / longSide);
        }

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
