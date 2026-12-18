package com.chibichops.media.ffmpeg;

import com.chibichops.domain.ExportRequest;
import com.chibichops.media.ExportException;
import com.chibichops.media.ExportProgressListener;
import com.chibichops.media.VideoExporter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

/**
 * {@link VideoExporter} backed by the {@code ffmpeg} command-line tool.
 */
public final class FfmpegVideoExporter implements VideoExporter {

    private static final System.Logger LOG = System.getLogger(FfmpegVideoExporter.class.getName());

    private final FfmpegExportCommandBuilder commandBuilder;

    public FfmpegVideoExporter(Path ffmpeg) {
        this.commandBuilder = new FfmpegExportCommandBuilder(Objects.requireNonNull(ffmpeg, "ffmpeg"));
    }

    @Override
    public void export(ExportRequest request, ExportProgressListener progress)
            throws ExportException, InterruptedException {
        Path output = request.output();
        // Checked first so that the cleanup below can only ever delete a file this export created.
        if (Files.exists(output)) {
            throw new ExportException("The output file already exists: " + output, "");
        }
        List<String> command = commandBuilder.build(request);
        LOG.log(System.Logger.Level.INFO, "Running: {0}", String.join(" ", command));

        Process process;
        try {
            process = new ProcessBuilder(command).start();
        } catch (IOException e) {
            throw new ExportException("Could not run ffmpeg.", e.getMessage(), e);
        }

        boolean succeeded = false;
        try {
            process.getOutputStream().close();
            ProcessOutputTail errors = ProcessOutputTail.start(process.getErrorStream(), "ffmpeg-export-stderr");
            readProgress(process, request.range().durationMs() * 1000, progress);

            int exitCode = process.waitFor();
            errors.await(1000);
            if (exitCode != 0) {
                throw new ExportException("FFmpeg failed to export the video (exit code " + exitCode + ").",
                        errors.text());
            }
            progress.onProgress(1.0);
            succeeded = true;
        } catch (IOException e) {
            throw new ExportException("Lost contact with ffmpeg while exporting.", e.getMessage(), e);
        } finally {
            if (!succeeded) {
                abort(process, output);
            }
        }
    }

    private static void readProgress(Process process, long totalMicros, ExportProgressListener progress)
            throws IOException, InterruptedException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (Thread.interrupted()) {
                    throw new InterruptedException("Export cancelled");
                }
                OptionalLong micros = FfmpegProgressParser.outTimeMicros(line);
                if (micros.isPresent()) {
                    progress.onProgress(FfmpegProgressParser.fraction(micros.getAsLong(), totalMicros));
                }
            }
        }
    }

    private static void abort(Process process, Path output) {
        process.destroyForcibly();
        try {
            process.waitFor(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            if (Files.deleteIfExists(output)) {
                LOG.log(System.Logger.Level.INFO, "Deleted incomplete output {0}", output);
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not delete incomplete output " + output, e);
        }
    }
}
