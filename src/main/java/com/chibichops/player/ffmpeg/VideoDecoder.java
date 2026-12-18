package com.chibichops.player.ffmpeg;

import com.chibichops.media.ffmpeg.ProcessOutputTail;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;

/**
 * Runs one FFmpeg video decoding process and feeds its frames into a {@link FrameQueue}.
 * <p>
 * One instance serves a single playback position: seeking closes it and starts a new one, with a new
 * generation number so that frames still in flight from the old one are recognized and dropped.
 */
final class VideoDecoder implements AutoCloseable {

    /**
     * Pipe reads are capped to this size. Larger reads make the JDK allocate a native buffer of the full
     * requested size on every call, which for multi-megabyte frames costs far more than the extra calls.
     */
    private static final int MAX_READ_CHUNK = 64 * 1024;

    private final List<String> command;
    private final FrameQueue queue;
    private final int generation;
    private final long startMicros;
    private final double frameDurationMicros;

    private volatile boolean closed;
    private volatile boolean endOfStream;
    private volatile boolean failed;
    private volatile String failure;
    private Process process;
    private Thread thread;
    private ProcessOutputTail errors;

    VideoDecoder(List<String> command, FrameQueue queue, int generation, long startMicros, double frameRate) {
        this.command = List.copyOf(command);
        this.queue = Objects.requireNonNull(queue, "queue");
        this.generation = generation;
        this.startMicros = startMicros;
        this.frameDurationMicros = 1_000_000.0 / frameRate;
    }

    void start() throws IOException {
        process = new ProcessBuilder(command).start();
        process.getOutputStream().close();
        errors = ProcessOutputTail.start(process.getErrorStream(), "video-decoder-stderr-" + generation);
        thread = new Thread(this::decodeLoop, "video-decoder-" + generation);
        thread.setDaemon(true);
        thread.start();
    }

    /** No more frames will be published (end of file, failure or close). */
    boolean isEndOfStream() {
        return endOfStream;
    }

    /** FFmpeg ended with an error, possibly after producing some frames. Meaningful at the end of stream. */
    boolean hasFailed() {
        return failed;
    }

    /** Error description if decoding failed before producing any frame; {@code null} otherwise. */
    String failure() {
        return failure;
    }

    private void decodeLoop() {
        long frameIndex = 0;
        VideoFrame frame = null;
        try (InputStream input = process.getInputStream()) {
            while (!closed) {
                frame = queue.takeFree();
                if (!readFully(input, frame.pixels, queue.frameBytes())) {
                    break;
                }
                frame.generation = generation;
                frame.presentationMicros = startMicros + Math.round(frameIndex * frameDurationMicros);
                queue.publish(frame);
                frame = null;
                frameIndex++;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            // Pipe closed: either the process was destroyed by close() or it crashed (reported below).
        } finally {
            if (frame != null) {
                queue.recycle(frame);
            }
            if (!closed) {
                checkExit(frameIndex);
            }
            endOfStream = true;
        }
    }

    private void checkExit(long frameCount) {
        try {
            int exitCode = process.waitFor();
            failed = exitCode != 0;
            // With some frames delivered, what there is gets shown. With none, a crash has to be reported,
            // unless it was simply a position at the very end of the file.
            if (failed && frameCount == 0) {
                errors.await(1000);
                String log = errors.text();
                failure = "FFmpeg could not decode the video (exit code " + exitCode + ")."
                        + (log.isEmpty() ? "" : System.lineSeparator() + log);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (!closed) {
                failed = true;
                failure = "Video decoding was interrupted.";
            }
        }
    }

    /** Reads exactly {@code length} bytes; {@code false} if the stream ended first. */
    private static boolean readFully(InputStream input, byte[] buffer, int length) throws IOException {
        int offset = 0;
        while (offset < length) {
            int read = input.read(buffer, offset, Math.min(MAX_READ_CHUNK, length - offset));
            if (read < 0) {
                return false;
            }
            offset += read;
        }
        return true;
    }

    @Override
    public void close() {
        closed = true;
        if (process != null) {
            process.destroyForcibly();
        }
        if (thread != null) {
            thread.interrupt();
        }
    }
}
