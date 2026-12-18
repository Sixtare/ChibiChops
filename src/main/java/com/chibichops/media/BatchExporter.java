package com.chibichops.media;

import com.chibichops.domain.ExportJob;
import com.chibichops.domain.ExportRequest;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.OutputPathResolver;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Exports several videos one after the other with the same settings. A video that fails does not stop
 * the others.
 * <p>
 * One at a time on purpose: FFmpeg's encoders already use every core, and hardware encoders limit the
 * number of simultaneous sessions.
 */
public final class BatchExporter {

    /** Follows a batch. Called on the thread running it; {@code index} is the position of the job. */
    public interface Listener {

        void onStarted(int index, Path output);

        /** @param fraction completed part of this job, from 0 to 1 */
        void onProgress(int index, double fraction);

        void onSucceeded(int index, Path output);

        void onFailed(int index, ExportException error);
    }

    private final VideoExporter exporter;
    private final OutputPathResolver outputPathResolver;

    public BatchExporter(VideoExporter exporter, OutputPathResolver outputPathResolver) {
        this.exporter = Objects.requireNonNull(exporter, "exporter");
        this.outputPathResolver = Objects.requireNonNull(outputPathResolver, "outputPathResolver");
    }

    /**
     * Blocks until every job has succeeded or failed.
     *
     * @param folder where to write the outputs; empty to write each one next to its source
     * @throws InterruptedException if the calling thread is interrupted; the running export is aborted,
     *                              the remaining ones are not started and finished files are kept
     */
    public void export(List<ExportJob> jobs, ExportSettings settings, Optional<Path> folder, Listener listener)
            throws InterruptedException {
        for (int i = 0; i < jobs.size(); i++) {
            if (Thread.interrupted()) {
                throw new InterruptedException("Batch cancelled");
            }
            int index = i;
            ExportJob job = jobs.get(i);
            try {
                ExportSettings fitted = settings.fittedTo(job.source());
                // Resolved just before running, so that it also avoids the files written by earlier jobs.
                Path output = outputPathResolver.resolve(job.source(), job.range(), fitted, folder);
                ExportRequest request = new ExportRequest(job.source(), job.range(), fitted, output);
                listener.onStarted(index, request.output());
                exporter.export(request, fraction -> listener.onProgress(index, fraction));
                listener.onSucceeded(index, request.output());
            } catch (ExportException e) {
                listener.onFailed(index, e);
            } catch (RuntimeException e) {
                listener.onFailed(index, new ExportException("The export failed.", String.valueOf(e), e));
            }
        }
    }
}
