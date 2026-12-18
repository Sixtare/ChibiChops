package com.chibichops.player.ffmpeg;

/**
 * A reusable buffer holding one decoded BGRA frame.
 */
final class VideoFrame {

    final byte[] pixels;
    /** Decoding session that produced the content, to discard frames left over from before a seek. */
    int generation;
    long presentationMicros;

    VideoFrame(int frameBytes) {
        this.pixels = new byte[frameBytes];
    }
}
