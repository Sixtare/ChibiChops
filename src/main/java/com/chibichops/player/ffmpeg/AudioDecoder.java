package com.chibichops.player.ffmpeg;

import com.chibichops.media.ffmpeg.ProcessOutputTail;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;

/**
 * Runs one FFmpeg audio decoding process and streams its PCM samples into an {@link AudioOutput}.
 * <p>
 * Like {@link VideoDecoder}, an instance serves a single playback position.
 */
final class AudioDecoder implements AutoCloseable {

    /** About 21 ms of audio: small chunks keep the volume responsive and the device buffer full. */
    private static final int CHUNK_BYTES = 1024 * AudioOutput.FORMAT.getFrameSize();

    private final List<String> command;
    private final AudioOutput output;
    private final int generation;

    private volatile boolean closed;
    private volatile boolean endOfStream;
    private Process process;
    private Thread thread;

    AudioDecoder(List<String> command, AudioOutput output, int generation) {
        this.command = List.copyOf(command);
        this.output = Objects.requireNonNull(output, "output");
        this.generation = generation;
    }

    void start() throws IOException {
        process = new ProcessBuilder(command).start();
        process.getOutputStream().close();
        ProcessOutputTail.start(process.getErrorStream(), "audio-decoder-stderr-" + generation);
        thread = new Thread(this::decodeLoop, "audio-decoder-" + generation);
        thread.setDaemon(true);
        thread.start();
    }

    /** No more samples will be written (end of file, failure or close). */
    boolean isEndOfStream() {
        return endOfStream;
    }

    private void decodeLoop() {
        byte[] chunk = new byte[CHUNK_BYTES];
        try (InputStream input = process.getInputStream()) {
            while (!closed) {
                int length = input.readNBytes(chunk, 0, chunk.length);
                // Keep whole sample frames only; a trailing partial frame can only happen at the very end.
                length -= length % AudioOutput.FORMAT.getFrameSize();
                if (length <= 0) {
                    break;
                }
                PcmVolume.apply(chunk, length, output.gain());
                if (!output.write(chunk, length, () -> closed)) {
                    break;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            // Pipe closed by close(), or the process failed: the video then plays on without sound.
        } finally {
            endOfStream = true;
        }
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
