package com.chibichops.player.ffmpeg;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fixed pool of frame buffers circulating between the decoder thread and the JavaFX thread.
 * <p>
 * Buffers are allocated once and reused, so playback creates no garbage per frame (no GC pauses). The
 * allocation happens as the decoder first needs each one: a pool can be tens of megabytes, too much to
 * allocate at once on the JavaFX thread without missing a frame. The decoder takes a free buffer, fills it and publishes it; the renderer takes published buffers in order
 * and recycles them. When every buffer is waiting to be shown, the decoder blocks, which in turn blocks
 * FFmpeg on its pipe: decoding never runs further ahead than the pool.
 */
final class FrameQueue {

    private final BlockingQueue<VideoFrame> free;
    private final BlockingQueue<VideoFrame> ready;
    private final int frameBytes;
    private final AtomicInteger unallocated;

    FrameQueue(int capacity, int frameBytes) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive: " + capacity);
        }
        this.frameBytes = frameBytes;
        this.free = new ArrayBlockingQueue<>(capacity);
        this.ready = new ArrayBlockingQueue<>(capacity);
        this.unallocated = new AtomicInteger(capacity);
    }

    /** How many buffers fit in {@code memoryBudgetBytes}, between {@code min} and {@code max}. */
    static int capacityFor(int frameBytes, long memoryBudgetBytes, int min, int max) {
        long fitting = memoryBudgetBytes / frameBytes;
        return (int) Math.max(min, Math.min(max, fitting));
    }

    int frameBytes() {
        return frameBytes;
    }

    /** Decoder side: waits for a buffer to fill. */
    VideoFrame takeFree() throws InterruptedException {
        VideoFrame frame = free.poll();
        if (frame != null) {
            return frame;
        }
        if (unallocated.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
            return new VideoFrame(frameBytes);
        }
        return free.take();
    }

    /** Decoder side: hands a filled buffer to the renderer. */
    void publish(VideoFrame frame) {
        ready.add(frame);
    }

    /** Renderer side: the next frame to show, without removing it; {@code null} if none. */
    VideoFrame peekReady() {
        return ready.peek();
    }

    /** Renderer side: removes the next frame to show; {@code null} if none. */
    VideoFrame pollReady() {
        return ready.poll();
    }

    int readyCount() {
        return ready.size();
    }

    /** Returns a buffer to the pool, from either side. */
    void recycle(VideoFrame frame) {
        free.add(frame);
    }

    /** Recycles every published frame (used when seeking). */
    void recycleAllReady() {
        VideoFrame frame;
        while ((frame = ready.poll()) != null) {
            free.add(frame);
        }
    }
}
