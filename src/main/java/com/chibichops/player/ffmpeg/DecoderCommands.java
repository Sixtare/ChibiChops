package com.chibichops.player.ffmpeg;

import com.chibichops.domain.VideoStreamInfo;

import java.nio.file.Path;
import java.util.ArrayList;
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
        String filters = fps(geometry) + String.format(Locale.ROOT, ",scale=%d:%d:flags=bilinear",
                geometry.width(), geometry.height());
        return rawVideo(List.of(), file, startMicros, filters);
    }

    /** Whether {@link #vaapiVideo} can describe the display of {@code source}: only quarter turns. */
    static boolean supportsVaapi(VideoStreamInfo source) {
        return source.rotationDegrees() % 90 == 0;
    }

    /**
     * The same frames as {@link #video}, decoded, scaled and converted to BGRA by the graphics card; a
     * rotated video is then turned on the processor. Fails without producing any frame if the card cannot
     * decode the file.
     */
    List<String> vaapiVideo(Path file, long startMicros, PreviewGeometry geometry, VideoStreamInfo source) {
        List<String> input = new ArrayList<>(List.of("-hwaccel", "vaapi", "-hwaccel_output_format", "vaapi"));
        StringBuilder filters = new StringBuilder(fps(geometry));
        if (source.colorSpace().isEmpty()) {
            // Undeclared: FFmpeg's software conversion assumes BT.601, a graphics card may assume BT.709.
            filters.append(",setparams=colorspace=smpte170m");
        }
        boolean sideways = source.isRotatedSideways();
        // Without out_range the RGB of a limited range video keeps that range and looks washed out.
        filters.append(String.format(Locale.ROOT, ",scale_vaapi=w=%d:h=%d:format=bgra:out_range=full",
                sideways ? geometry.height() : geometry.width(),
                sideways ? geometry.width() : geometry.height()));
        filters.append(",hwdownload,format=bgra");
        String turn = switch (source.rotationDegrees()) {
            case 90 -> "transpose=cclock";
            case 180 -> "hflip,vflip";
            case 270 -> "transpose=clock";
            default -> null;
        };
        if (turn != null) {
            // Turned here rather than by the card, whose rotation gives wrong pictures at some sizes.
            input.add("-noautorotate");
            filters.append(',').append(turn);
        }
        return rawVideo(input, file, startMicros, filters.toString());
    }

    private List<String> rawVideo(List<String> inputOptions, Path file, long startMicros, String filters) {
        List<String> command = new ArrayList<>(List.of(
                ffmpeg.toString(), "-hide_banner", "-nostdin", "-loglevel", "error"));
        command.addAll(inputOptions);
        command.addAll(List.of("-ss", seconds(startMicros), "-i", file.toString(),
                "-map", "0:V:0", "-an", "-sn", "-dn",
                "-vf", filters, "-pix_fmt", "bgra", "-f", "rawvideo", "pipe:1"));
        return command;
    }

    private static String fps(PreviewGeometry geometry) {
        return String.format(Locale.ROOT, "fps=%.6f", geometry.frameRate());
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
