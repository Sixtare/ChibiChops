package com.chibichops.media.ffmpeg;

import com.chibichops.domain.Container;
import com.chibichops.domain.EncoderPreset;
import com.chibichops.domain.ExportRequest;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.OutputPathResolver;
import com.chibichops.domain.QualityMode;
import com.chibichops.domain.QualitySetting;
import com.chibichops.domain.TimeRange;
import com.chibichops.domain.VideoEncoder;
import com.chibichops.domain.VideoInfo;
import com.chibichops.media.ExportException;
import com.chibichops.media.ProbeException;
import com.chibichops.testing.FfmpegTestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Probes and exports real files with the installed FFmpeg, through every container.
 */
class FfmpegIntegrationTest {

    private static final TimeRange RANGE = new TimeRange(500, 2500);

    @TempDir
    static Path dir;
    private static ExternalTools tools;
    private static VideoInfo source;

    @BeforeAll
    static void createSample() throws Exception {
        tools = FfmpegTestSupport.requireTools();
        Path file = FfmpegTestSupport.generateSample(tools, dir.resolve("sample.mp4"), "640x360", 30, 3, true);
        source = new FfprobeVideoProber(tools.ffprobe()).probe(file);
    }

    @Test
    void probesTheGeneratedSample() {
        assertEquals(3000, source.durationMs(), 50);
        assertEquals("h264", source.video().codec());
        assertEquals(640, source.video().width());
        assertEquals(360, source.video().height());
        assertEquals(30.0, source.video().frameRate(), 0.01);
        assertEquals("aac", source.audio().orElseThrow().codec());
        assertTrue(source.video().bitrate().isPresent());
    }

    @Test
    void probeRejectsNonVideoFiles() throws IOException {
        Path text = Files.writeString(dir.resolve("notes.mp4"), "not a video");
        FfprobeVideoProber prober = new FfprobeVideoProber(tools.ffprobe());

        assertThrows(ProbeException.class, () -> prober.probe(text));
        assertThrows(ProbeException.class, () -> prober.probe(dir.resolve("missing.mp4")));
    }

    static Stream<Arguments> exports() {
        QualitySetting crf = new QualitySetting(QualityMode.CONSTANT_QUALITY, 28);
        QualitySetting bitrate = new QualitySetting(QualityMode.BITRATE, 1.5);
        List<Arguments> cases = new ArrayList<>();
        for (Container container : Container.values()) {
            String expectedAudio = switch (container) {
                case AVI -> "mp3";
                case WMV -> "wmav2";
                case WEBM -> "opus";
                default -> "aac";
            };
            String reencodedVideo = container == Container.WEBM ? "vp9" : "hevc";
            String copiedVideo = container == Container.WEBM ? "vp9" : "h264";
            cases.add(Arguments.of(VideoEncoder.COPY, crf, container, copiedVideo, expectedAudio));
            cases.add(Arguments.of(VideoEncoder.LIBX265, crf, container, reencodedVideo, expectedAudio));
            cases.add(Arguments.of(VideoEncoder.LIBX265, bitrate, container, reencodedVideo, expectedAudio));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @MethodSource("exports")
    void exportsTheRangeIntoEveryContainer(VideoEncoder encoder, QualitySetting quality, Container container,
                                           String expectedVideoCodec, String expectedAudioCodec) throws Exception {
        // FFmpeg 4 cannot write H.265 into FLV, and cannot read it back from the WMV it writes.
        assumeFalse(encoder == VideoEncoder.LIBX265 && (container == Container.FLV || container == Container.WMV)
                && FfmpegTestSupport.majorVersion(tools) < 6, "needs a newer FFmpeg");
        ExportSettings settings = new ExportSettings(encoder, EncoderPreset.ULTRAFAST, quality, container);
        Path output = new OutputPathResolver().resolve(source, RANGE, settings, Optional.empty());
        List<Double> progress = new ArrayList<>();

        new FfmpegVideoExporter(tools.ffmpeg()).export(new ExportRequest(source, RANGE, settings, output), progress::add);

        VideoInfo result = new FfprobeVideoProber(tools.ffprobe()).probe(output);
        assertEquals(expectedVideoCodec, result.video().codec());
        assertEquals(expectedAudioCodec, result.audio().orElseThrow().codec());
        // Stream copy starts at the keyframe before the cut, up to half a second earlier here.
        long tolerance = settings.copiesVideo() ? 600 : 150;
        assertEquals(RANGE.durationMs(), result.durationMs(), tolerance);
        assertFalse(progress.isEmpty());
        assertEquals(1.0, progress.getLast());
        for (int i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= 0 && progress.get(i) <= 1);
        }
    }

    @Test
    void failedExportLeavesNoPartialFile() throws IOException {
        Path broken = Files.write(dir.resolve("broken.mp4"), new byte[4096]);
        VideoInfo fake = new VideoInfo(broken, source.durationMs(), source.video(), source.audio(), source.overallBitrate());
        ExportSettings settings = new ExportSettings(VideoEncoder.LIBX265, EncoderPreset.ULTRAFAST,
                new QualitySetting(QualityMode.CONSTANT_QUALITY, 28), Container.MP4);
        Path output = dir.resolve("broken-out.mp4");

        ExportException error = assertThrows(ExportException.class, () ->
                new FfmpegVideoExporter(tools.ffmpeg()).export(new ExportRequest(fake, RANGE, settings, output), p -> { }));

        assertFalse(Files.exists(output));
        assertFalse(error.details().isBlank(), "the FFmpeg error log is kept for the user");
    }

    @Test
    void neverOverwritesAnExistingFile() throws IOException {
        Path existing = Files.writeString(dir.resolve("existing.mkv"), "precious");
        ExportSettings settings = new ExportSettings(VideoEncoder.COPY, EncoderPreset.DEFAULT,
                new QualitySetting(QualityMode.BITRATE, 1), Container.MKV);

        assertThrows(ExportException.class, () ->
                new FfmpegVideoExporter(tools.ffmpeg()).export(new ExportRequest(source, RANGE, settings, existing), p -> { }));

        assertEquals("precious", Files.readString(existing));
    }
}
