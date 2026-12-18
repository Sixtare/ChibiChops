package com.chibichops.media.ffmpeg;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Drains a process output stream on a background thread, keeping only its last lines.
 * <p>
 * A child process blocks once the pipe buffer of an unread stream fills up, so every stream of a process
 * must be consumed; this class does it for streams whose content only matters for error messages.
 */
public final class ProcessOutputTail {

    private static final int DEFAULT_MAX_LINES = 30;

    private final Deque<String> lines = new ArrayDeque<>();
    private final int maxLines;
    private final Thread thread;

    private ProcessOutputTail(InputStream stream, String threadName, int maxLines) {
        this.maxLines = maxLines;
        this.thread = new Thread(() -> drain(stream), threadName);
        this.thread.setDaemon(true);
    }

    /** Starts draining {@code stream}. */
    public static ProcessOutputTail start(InputStream stream, String threadName) {
        ProcessOutputTail tail = new ProcessOutputTail(stream, threadName, DEFAULT_MAX_LINES);
        tail.thread.start();
        return tail;
    }

    private void drain(InputStream stream) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                synchronized (lines) {
                    if (lines.size() == maxLines) {
                        lines.removeFirst();
                    }
                    lines.addLast(line.strip());
                }
            }
        } catch (IOException ignored) {
            // The process was destroyed: nothing more to read.
        }
    }

    /**
     * Waits up to {@code timeoutMillis} for the stream to end, so that {@link #text()} is complete.
     */
    public void await(long timeoutMillis) throws InterruptedException {
        thread.join(timeoutMillis);
    }

    /** The lines read so far, separated by line breaks. */
    public String text() {
        synchronized (lines) {
            return String.join(System.lineSeparator(), lines);
        }
    }
}
