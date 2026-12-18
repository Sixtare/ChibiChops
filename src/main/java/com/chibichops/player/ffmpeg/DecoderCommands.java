package com.chibichops.player.ffmpeg;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * FFmpeg command lines that decode a video for playback, starting at a given position.
 * <p>
 * Video and audio are decoded by two separate processes so that each one streams through its own pipe.
 * Both use accurate input seeking, so the first video frame and the first audio sample are at the
 * requested position.
 */
final class DecoderCommands {

    static final int AUDIO_SAMPLE_RATE = 48_000;
    static final int AUDIO_CHANNELS = 2;

    private final Path ffmpeg;

    DecoderCommands(Path ffmpeg) {
        this.ffmpeg = Objects.requireNonNull(ffmpeg, "ffmpeg");
    }

    /**
     * Raw BGRA frames of {@code geometry}, at a constant {@code geometry.frameRate()}: frame {@code n} is
     * displayed at {@code startMicros + n / frameRate}. Rotation metadata is applied by FFmpeg.
     */
    List<String> video(Path file, long startMicros, PreviewGeometry geometry) {
        String filters = String.format(Locale.ROOT, "fps=%.6f,scale=%d:%d:flags=bilinear",
                geometry.frameRate(), geometry.width(), geometry.height());
        return List.of(ffmpeg.toString(), "-hide_banner", "-nostdin", "-loglevel", "error",
                "-ss", seconds(startMicros), "-i", file.toString(),
                "-map", "0:V:0", "-an", "-sn", "-dn",
                "-vf", filters, "-pix_fmt", "bgra", "-f", "rawvideo", "pipe:1");
    }

    /** Interleaved signed 16-bit little-endian stereo PCM at {@link #AUDIO_SAMPLE_RATE}. */
    List<String> audio(Path file, long startMicros) {
        return List.of(ffmpeg.toString(), "-hide_banner", "-nostdin", "-loglevel", "error",
                "-ss", seconds(startMicros), "-i", file.toString(),
                "-map", "0:a:0", "-vn", "-sn", "-dn",
                "-ac", String.valueOf(AUDIO_CHANNELS), "-ar", String.valueOf(AUDIO_SAMPLE_RATE),
                "-f", "s16le", "pipe:1");
    }

    private static String seconds(long micros) {
        return String.format(Locale.ROOT, "%.6f", micros / 1_000_000.0);
    }
}
