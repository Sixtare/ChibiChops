package com.chibichops.media;

import com.chibichops.domain.Container;
import com.chibichops.domain.EncoderPreset;
import com.chibichops.domain.ExportJob;
import com.chibichops.domain.ExportRequest;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.OutputPathResolver;
import com.chibichops.domain.QualityMode;
import com.chibichops.domain.QualitySetting;
import com.chibichops.domain.TestVideos;
import com.chibichops.domain.TimeRange;
import com.chibichops.domain.VideoEncoder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BatchExporterTest {

    @TempDir
    Path dir;

    private final List<ExportRequest> exported = new ArrayList<>();
    private final List<String> events = new ArrayList<>();

    private final BatchExporter.Listener recorder = new BatchExporter.Listener() {
        @Override
        public void onStarted(int index, Path output) {
            events.add("start " + index);
        }

        @Override
        public void onProgress(int index, double fraction) {
            events.add("progress " + index + " " + fraction);
        }

        @Override
        public void onSucceeded(int index, Path output) {
            events.add("done " + index);
        }

        @Override
        public void onFailed(int index, ExportException error) {
            events.add("failed " + index);
        }
    };

    private ExportJob job(String folder, String name) {
        return new ExportJob(TestVideos.h264WithAac(dir.resolve(folder).resolve(name)), new TimeRange(0, 10_000));
    }

    private static ExportSettings copyToMkv() {
        return new ExportSettings(VideoEncoder.COPY, EncoderPreset.DEFAULT,
                new QualitySetting(QualityMode.BITRATE, 8), Container.MKV);
    }

    /** Writes the output file, like the real exporter, unless the source is called "broken". */
    private BatchExporter batchExporter() {
        VideoExporter fake = (request, progress) -> {
            if (request.source().baseName().equals("broken")) {
                throw new ExportException("Broken.", "details");
            }
            exported.add(request);
            progress.onProgress(0.5);
            try {
                Files.createFile(request.output());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return new BatchExporter(fake, new OutputPathResolver());
    }

    @Test
    void aFailureDoesNotStopTheOtherVideos() throws Exception {
        batchExporter().export(List.of(job(".", "a.mp4"), job(".", "broken.mp4"), job(".", "c.mp4")),
                copyToMkv(), Optional.empty(), recorder);

        assertEquals(List.of("start 0", "progress 0 0.5", "done 0",
                "start 1", "failed 1",
                "start 2", "progress 2 0.5", "done 2"), events);
    }

    @Test
    void sameNamesInTheChosenFolderDoNotOverwriteEachOther() throws Exception {
        Path out = Files.createDirectory(dir.resolve("out"));

        batchExporter().export(List.of(job("first", "clip.mp4"), job("second", "clip.mp4")),
                copyToMkv(), Optional.of(out), recorder);

        assertEquals(List.of(out.resolve("clip-converted-copy.mkv"), out.resolve("clip-converted-copy (1).mkv")),
                exported.stream().map(ExportRequest::output).toList());
    }

    @Test
    void withoutAFolderEachOutputGoesNextToItsSource() throws Exception {
        Files.createDirectory(dir.resolve("first"));
        Files.createDirectory(dir.resolve("second"));

        batchExporter().export(List.of(job("first", "a.mp4"), job("second", "b.mp4")),
                copyToMkv(), Optional.empty(), recorder);

        assertEquals(List.of(dir.resolve("first/a-converted-copy.mkv"), dir.resolve("second/b-converted-copy.mkv")),
                exported.stream().map(ExportRequest::output).toList());
    }

    @Test
    void interruptionStopsTheBatch() {
        BatchExporter batch = new BatchExporter((request, progress) -> {
            exported.add(request);
            throw new InterruptedException();
        }, new OutputPathResolver());

        assertThrows(InterruptedException.class, () -> batch.export(
                List.of(job(".", "a.mp4"), job(".", "b.mp4")), copyToMkv(), Optional.empty(), recorder));
        assertEquals(1, exported.size());
    }
}
