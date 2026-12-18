package com.chibichops.player.ffmpeg;

import javafx.scene.image.ImageView;
import javafx.scene.image.PixelBuffer;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * Shows frames in an {@link ImageView} through a {@link PixelBuffer}: the image shares a native buffer
 * with the renderer, so a new frame costs one memory copy and one texture upload, with no conversion.
 * <p>
 * FFmpeg produces BGRA with opaque alpha, which is byte-identical to the premultiplied BGRA format that
 * JavaFX renders natively.
 */
final class VideoSurface {

    private final ImageView view;
    private ByteBuffer buffer;
    private PixelBuffer<ByteBuffer> pixelBuffer;

    VideoSurface(ImageView view) {
        this.view = Objects.requireNonNull(view, "view");
    }

    /**
     * Displays {@code pixels}, a full frame of {@code width} x {@code height}. A change of size takes effect
     * together with its first frame, so the picture never blanks. Call on the FX thread.
     */
    void render(int width, int height, byte[] pixels) {
        if (pixelBuffer == null || pixelBuffer.getWidth() != width || pixelBuffer.getHeight() != height) {
            buffer = ByteBuffer.allocateDirect(width * height * PreviewGeometry.BYTES_PER_PIXEL);
            buffer.put(0, pixels, 0, buffer.capacity());
            pixelBuffer = new PixelBuffer<>(width, height, buffer, PixelFormat.getByteBgraPreInstance());
            view.setImage(new WritableImage(pixelBuffer));
            return;
        }
        pixelBuffer.updateBuffer(updated -> {
            // Absolute put: the renderer reads from the buffer position, which must stay at 0.
            buffer.put(0, pixels, 0, buffer.capacity());
            return null; // The whole frame changed.
        });
    }

    void clear() {
        view.setImage(null);
        pixelBuffer = null;
        buffer = null;
    }
}
