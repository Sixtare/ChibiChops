package com.chibichops.media.ffmpeg;

import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.Waveform;
import com.chibichops.media.WaveformException;
import com.chibichops.media.WaveformReader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * {@link WaveformReader} that decodes the first audio stream with {@code ffmpeg} to low-rate mono PCM.
 * <p>
 * Decoding audio only is fast: about an hour of audio per second.
 */
public final class FfmpegWaveformReader implements WaveformReader {

    /** Plenty for loudness: the waveform has at most a few thousand slices. */
    static final int SAMPLE_RATE = 8_000;
    private static final int READ_CHUNK_BYTES = 64 * 1024;

    private final Path ffmpeg;

    public FfmpegWaveformReader(Path ffmpeg) {
        this.ffmpeg = Objects.requireNonNull(ffmpeg, "ffmpeg");
    }

    List<String> command(Path file) {
        return List.of(ffmpeg.toString(), "-hide_banner", "-nostdin", "-loglevel", "error",
                "-i", file.toString(), "-map", "0:a:0", "-vn", "-sn", "-dn",
                "-ac", "1", "-ar", String.valueOf(SAMPLE_RATE), "-f", "s16le", "pipe:1");
    }

    @Override
    public Waveform read(VideoInfo video, int slices) throws WaveformException, InterruptedException {
        if (slices <= 0) {
            throw new IllegalArgumentException("slices must be positive: " + slices);
        }
        if (!video.hasAudio() || video.durationMs() <= 0) {
            return Waveform.empty();
        }
        Process process;
        try {
            process = new ProcessBuilder(command(video.file())).start();
        } catch (IOException e) {
            throw new WaveformException("Could not run FFmpeg to read the audio.", e.getMessage(), e);
        }
        try {
            process.getOutputStream().close();
            ProcessOutputTail errors = ProcessOutputTail.start(process.getErrorStream(), "ffmpeg-waveform-stderr");
            long expectedSamples = Math.max(1, video.durationMs() * SAMPLE_RATE / 1000);
            LoudnessAccumulator loudness = new LoudnessAccumulator(slices, expectedSamples);
            long bytes = readSamples(process.getInputStream(), loudness);

            int exitCode = process.waitFor();
            errors.await(1000);
            if (exitCode != 0 && bytes == 0) {
                throw new WaveformException("The audio could not be read.", errors.text());
            }
            return Waveform.of(loudness.normalizedLevels());
        } catch (IOException e) {
            throw new WaveformException("Could not read the audio from FFmpeg.", String.valueOf(e.getMessage()), e);
        } finally {
            process.destroyForcibly();
        }
    }

    /** Feeds all of {@code pcm} to {@code loudness}; returns the number of bytes read. */
    private static long readSamples(InputStream pcm, LoudnessAccumulator loudness)
            throws IOException, InterruptedException {
        byte[] buffer = new byte[READ_CHUNK_BYTES];
        int pending = 0; // An odd byte left from the previous read: half a sample.
        long total = 0;
        try (pcm) {
            int read;
            while ((read = pcm.read(buffer, pending, buffer.length - pending)) >= 0) {
                if (Thread.interrupted()) {
                    throw new InterruptedException("Waveform reading interrupted");
                }
                total += read;
                int available = pending + read;
                int whole = available & ~1;
                loudness.addLittleEndianPcm(buffer, whole);
                pending = available - whole;
                if (pending == 1) {
                    buffer[0] = buffer[whole];
                }
            }
        }
        return total;
    }
}
