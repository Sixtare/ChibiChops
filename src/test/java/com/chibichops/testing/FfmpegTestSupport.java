package com.chibichops.testing;

import com.chibichops.media.ffmpeg.ExternalTools;
import com.chibichops.media.ffmpeg.ToolNotFoundException;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Helpers for tests that run the real FFmpeg. They are skipped when FFmpeg is not installed.
 */
public final class FfmpegTestSupport {

    private FfmpegTestSupport() {
    }

    /** The installed tools; skips the calling test if there are none. */
    public static ExternalTools requireTools() {
        try {
            return ExternalTools.locate();
        } catch (ToolNotFoundException e) {
            assumeTrue(false, "FFmpeg is not installed: " + e.getMessage());
            throw new AssertionError("unreachable");
        }
    }

    /**
     * Generates a test pattern video with a sine tone.
     *
     * @param size      for example {@code 640x360}
     * @param fps       frame rate
     * @param seconds   duration
     * @param withAudio whether to add an AAC audio track
     */
    /** The major version of FFmpeg; builds that do not say are taken to be recent. */
    public static int majorVersion(ExternalTools tools) throws IOException {
        Process process = new ProcessBuilder(tools.ffmpeg().toString(), "-version").start();
        String banner = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Matcher version = Pattern.compile("^ffmpeg version n?(\\d+)\\.").matcher(banner);
        return version.find() ? Integer.parseInt(version.group(1)) : Integer.MAX_VALUE;
    }

    public static Path generateSample(ExternalTools tools, Path file, String size, int fps, double seconds,
                                      boolean withAudio) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of(tools.ffmpeg().toString(),
                "-hide_banner", "-loglevel", "error", "-nostdin", "-y",
                "-f", "lavfi", "-i", "testsrc2=size=" + size + ":rate=" + fps));
        if (withAudio) {
            command.addAll(List.of("-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000"));
        }
        command.addAll(List.of("-t", String.valueOf(seconds),
                "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-g", String.valueOf(fps / 2)));
        if (withAudio) {
            command.addAll(List.of("-c:a", "aac"));
        }
        command.add(file.toString());

        Process process = new ProcessBuilder(command).inheritIO().start();
        if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0) {
            process.destroyForcibly();
            throw new IOException("Could not generate sample video " + file);
        }
        return file;
    }
}
