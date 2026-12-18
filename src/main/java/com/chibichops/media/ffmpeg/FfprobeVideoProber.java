package com.chibichops.media.ffmpeg;

import com.chibichops.domain.VideoInfo;
import com.chibichops.media.ProbeException;
import com.chibichops.media.VideoProber;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * {@link VideoProber} backed by the {@code ffprobe} command-line tool.
 */
public final class FfprobeVideoProber implements VideoProber {

    private static final long TIMEOUT_SECONDS = 30;
    private static final String ENTRIES = String.join(":",
            "stream=index,codec_type,codec_name,width,height,avg_frame_rate,r_frame_rate,"
                    + "sample_aspect_ratio,bit_rate,duration,color_space",
            "stream_disposition=attached_pic",
            // The whole list: FFmpeg 4 has no narrower name for it that FFmpeg also accepts today.
            "stream_side_data_list",
            "format=duration,bit_rate");

    private final Path ffprobe;

    public FfprobeVideoProber(Path ffprobe) {
        this.ffprobe = Objects.requireNonNull(ffprobe, "ffprobe");
    }

    @Override
    public VideoInfo probe(Path file) throws ProbeException {
        if (!Files.isRegularFile(file)) {
            throw new ProbeException("File not found: " + file, "");
        }
        List<String> command = List.of(
                ffprobe.toString(), "-v", "error", "-show_entries", ENTRIES, "-of", "flat", file.toString());

        Process process;
        try {
            process = new ProcessBuilder(command).start();
        } catch (IOException e) {
            throw new ProbeException("Could not run ffprobe.", e.getMessage(), e);
        }
        try {
            process.getOutputStream().close();
            ProcessOutputTail errors = ProcessOutputTail.start(process.getErrorStream(), "ffprobe-stderr");
            CompletableFuture<String> output = CompletableFuture.supplyAsync(() -> readAll(process.getInputStream()));

            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new ProbeException("ffprobe did not answer in " + TIMEOUT_SECONDS + " seconds.", "");
            }
            String stdout = output.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            errors.await(1000);
            if (process.exitValue() != 0) {
                throw new ProbeException("The file could not be read as a video.", errors.text());
            }
            return FfprobeFlatParser.parse(file, stdout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProbeException("Video analysis was interrupted.", "", e);
        } catch (ExecutionException | TimeoutException | IOException e) {
            throw new ProbeException("Could not read the output of ffprobe.", String.valueOf(e.getMessage()), e);
        } finally {
            process.destroyForcibly();
        }
    }

    private static String readAll(InputStream stream) {
        try (stream) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read ffprobe output", e);
        }
    }
}
