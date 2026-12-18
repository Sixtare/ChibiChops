package com.chibichops.player.ffmpeg;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.util.Optional;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

/**
 * The sound card, through the JDK's Java Sound API. One line is opened per video and reused across seeks.
 * <p>
 * Its playback position is the master clock of the player: {@link #playedMicros()} is what the user is
 * hearing right now.
 * <p>
 * Thread-safety: {@link #write} runs on the audio decoder thread, everything else on the JavaFX thread.
 * Writes and {@link #resetTo} are serialized by a lock and writes never block inside it, so once
 * {@code resetTo} returns no sample from before the reset can reach the line.
 */
final class AudioOutput implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(AudioOutput.class.getName());

    static final AudioFormat FORMAT = new AudioFormat(
            DecoderCommands.AUDIO_SAMPLE_RATE, 16, DecoderCommands.AUDIO_CHANNELS, true, false);
    private static final int BYTES_PER_FRAME = FORMAT.getFrameSize();
    /** Device buffer: large enough to ride out scheduling hiccups, small enough for snappy volume changes. */
    private static final int BUFFER_MILLIS = 150;
    private static final long WRITE_RETRY_NANOS = 2_000_000;

    private final SourceDataLine line;
    private final Object lock = new Object();
    private long basePosition;
    private long baseMicros;
    private volatile float gain = 1f;

    private AudioOutput(SourceDataLine line) {
        this.line = line;
    }

    /** Opens the default output device; empty if there is none usable (the video then plays silently). */
    static Optional<AudioOutput> open() {
        try {
            SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT);
            int bufferBytes = (int) (FORMAT.getFrameRate() * BUFFER_MILLIS / 1000) * BYTES_PER_FRAME;
            line.open(FORMAT, bufferBytes);
            return Optional.of(new AudioOutput(line));
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            LOG.log(System.Logger.Level.WARNING, "No audio output available, playing without sound", e);
            return Optional.empty();
        }
    }

    /** Discards everything buffered and declares that the next sample written is at {@code micros}. */
    void resetTo(long micros) {
        synchronized (lock) {
            line.stop();
            line.flush();
            // Flushing advances the position by the discarded frames, so the base is taken afterwards.
            basePosition = line.getLongFramePosition();
            baseMicros = micros;
        }
    }

    void start() {
        line.start();
    }

    void pause() {
        line.stop();
    }

    /** Position currently heard, in media time. */
    long playedMicros() {
        long frames = line.getLongFramePosition() - basePosition;
        return baseMicros + Math.round(frames * 1_000_000.0 / FORMAT.getFrameRate());
    }

    /** Whether any sample written since the last reset has been played yet. */
    boolean hasStartedPlaying() {
        return line.getLongFramePosition() > basePosition;
    }

    int bufferedBytes() {
        return line.getBufferSize() - line.available();
    }

    /** @param gain from 0 (silent) to 1 (original level) */
    void setGain(double gain) {
        this.gain = (float) Math.max(0, Math.min(1, gain));
    }

    float gain() {
        return gain;
    }

    /**
     * Writes all of {@code data[0, length)}, waiting for room in the device buffer as needed.
     *
     * @param cancelled checked under the lock before each chunk; when it returns {@code true} the rest of
     *                  the data is dropped
     * @return {@code false} if cancelled
     */
    boolean write(byte[] data, int length, BooleanSupplier cancelled) throws InterruptedException {
        int offset = 0;
        while (offset < length) {
            synchronized (lock) {
                if (cancelled.getAsBoolean()) {
                    return false;
                }
                int available = line.available();
                int room = available - available % BYTES_PER_FRAME;
                int chunk = Math.min(room, length - offset);
                if (chunk > 0) {
                    offset += line.write(data, offset, chunk);
                }
            }
            if (offset < length) {
                LockSupport.parkNanos(WRITE_RETRY_NANOS);
                if (Thread.interrupted()) {
                    throw new InterruptedException();
                }
            }
        }
        return true;
    }

    @Override
    public void close() {
        synchronized (lock) {
            line.stop();
            line.flush();
            line.close();
        }
    }
}
