package com.chibichops.domain;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Technical description of the main video stream of a file.
 *
 * @param codec             codec name as reported by FFprobe (e.g. {@code h264})
 * @param width             coded width in pixels
 * @param height            coded height in pixels
 * @param frameRate         average frames per second
 * @param rotationDegrees   display rotation, normalized to {@code [0, 360)}
 * @param sampleAspectRatio pixel aspect ratio ({@code 1.0} for square pixels)
 * @param bitrate           stream bitrate in bits per second, when known
 * @param colorSpace        YUV matrix the file declares (e.g. {@code bt709}), when it declares one
 */
public record VideoStreamInfo(String codec,
                              int width,
                              int height,
                              double frameRate,
                              int rotationDegrees,
                              double sampleAspectRatio,
                              OptionalLong bitrate,
                              Optional<String> colorSpace) {

    public VideoStreamInfo {
        Objects.requireNonNull(codec, "codec");
        Objects.requireNonNull(bitrate, "bitrate");
        Objects.requireNonNull(colorSpace, "colorSpace");
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid video size: " + width + "x" + height);
        }
        if (!(frameRate > 0) || Double.isInfinite(frameRate)) {
            throw new IllegalArgumentException("Invalid frame rate: " + frameRate);
        }
        if (!(sampleAspectRatio > 0) || Double.isInfinite(sampleAspectRatio)) {
            throw new IllegalArgumentException("Invalid sample aspect ratio: " + sampleAspectRatio);
        }
        rotationDegrees = Math.floorMod(rotationDegrees, 360);
    }

    /** A stream that declares no colour space. */
    public VideoStreamInfo(String codec, int width, int height, double frameRate, int rotationDegrees,
                           double sampleAspectRatio, OptionalLong bitrate) {
        this(codec, width, height, frameRate, rotationDegrees, sampleAspectRatio, bitrate, Optional.empty());
    }

    /** Whether the picture is displayed rotated by a quarter turn (portrait phone videos, for example). */
    public boolean isRotatedSideways() {
        return rotationDegrees == 90 || rotationDegrees == 270;
    }

    /** Width of the picture as it should be displayed, after pixel aspect ratio and rotation. */
    public int displayWidth() {
        return isRotatedSideways() ? height : squarePixelWidth();
    }

    /** Height of the picture as it should be displayed, after pixel aspect ratio and rotation. */
    public int displayHeight() {
        return isRotatedSideways() ? squarePixelWidth() : height;
    }

    private int squarePixelWidth() {
        return Math.max(1, (int) Math.round(width * sampleAspectRatio));
    }
}
