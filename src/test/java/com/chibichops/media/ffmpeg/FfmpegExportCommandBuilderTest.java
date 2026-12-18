package com.chibichops.media.ffmpeg;

import com.chibichops.domain.Container;
import com.chibichops.domain.EncoderPreset;
import com.chibichops.domain.ExportRequest;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.QualityMode;
import com.chibichops.domain.QualitySetting;
import com.chibichops.domain.TestVideos;
import com.chibichops.domain.TimeRange;
import com.chibichops.domain.VideoEncoder;
import com.chibichops.domain.VideoInfo;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FfmpegExportCommandBuilderTest {

    private static final Path FFMPEG = Path.of("/usr/bin/ffmpeg");
    private static final Path SOURCE = Path.of("/videos/in.mp4").toAbsolutePath();
    private static final Path OUTPUT = Path.of("/videos/out.x").toAbsolutePath();
    private static final QualitySetting CRF_23 = new QualitySetting(QualityMode.CONSTANT_QUALITY, 23);
    private static final QualitySetting FIVE_MBPS = new QualitySetting(QualityMode.BITRATE, 5.25);

    private final FfmpegExportCommandBuilder builder = new FfmpegExportCommandBuilder(FFMPEG);

    @Test
    void streamCopyKeepsBothStreamsUntouched() {
        List<String> command = build(TestVideos.h264WithAac(SOURCE), VideoEncoder.COPY, CRF_23, Container.MKV);

        assertEquals(List.of(FFMPEG.toString(), "-hide_banner", "-nostdin", "-loglevel", "error", "-n",
                "-ss", "1.500", "-to", "9.250", "-i", SOURCE.toString(),
                "-map", "0:V:0", "-map", "0:a:0",
                "-c:v", "copy", "-c:a", "copy",
                "-avoid_negative_ts", "make_non_negative",
                "-progress", "pipe:1", "-nostats", OUTPUT.toString()), command);
    }

    @Test
    void libx265UsesCrfPresetAndAppleTag() {
        List<String> command = build(TestVideos.h264WithAac(SOURCE), VideoEncoder.LIBX265, CRF_23, Container.MP4);

        assertContainsSequence(command, "-c:v", "libx265", "-crf", "23", "-preset", "medium", "-tag:v", "hvc1");
        assertFalse(command.contains("-avoid_negative_ts"));
    }

    @Test
    void bitrateModeIsInKilobits() {
        List<String> command = build(TestVideos.h264WithAac(SOURCE), VideoEncoder.LIBX265, FIVE_MBPS, Container.MKV);

        assertContainsSequence(command, "-b:v", "5250k");
        assertFalse(command.contains("-tag:v"), "MKV needs no codec tag");
    }

    @Test
    void hevcGetsTheCodecTagEachContainerNeeds() {
        VideoInfo video = TestVideos.h264WithAac(SOURCE);
        assertContainsSequence(build(video, VideoEncoder.NVENC, CRF_23, Container.MOV), "-tag:v", "hvc1");
        assertContainsSequence(build(video, VideoEncoder.LIBX265, CRF_23, Container.AVI), "-tag:v", "HEVC");
        assertContainsSequence(build(video, VideoEncoder.QSV, CRF_23, Container.WMV), "-tag:v", "HEVC");
        assertFalse(build(video, VideoEncoder.LIBX265, CRF_23, Container.FLV).contains("-tag:v"));
        assertFalse(build(video, VideoEncoder.COPY, CRF_23, Container.MP4).contains("-tag:v"),
                "copied streams keep their own tag");
    }

    @Test
    void hardwareEncodersUseTheirOwnQualityOptionsAndNoPreset() {
        VideoInfo video = TestVideos.h264WithAac(SOURCE);

        List<String> nvenc = build(video, VideoEncoder.NVENC, CRF_23, Container.MP4);
        assertContainsSequence(nvenc, "-c:v", "hevc_nvenc", "-qp", "23");

        List<String> amf = build(video, VideoEncoder.AMF, CRF_23, Container.MP4);
        assertContainsSequence(amf, "-c:v", "hevc_amf", "-rc", "cqp", "-qp_i", "23", "-qp_p", "23");

        List<String> qsv = build(video, VideoEncoder.QSV, CRF_23, Container.MP4);
        assertContainsSequence(qsv, "-c:v", "hevc_qsv", "-global_quality", "23");

        for (List<String> command : List.of(nvenc, amf, qsv)) {
            assertFalse(command.contains("-preset"));
        }
    }

    @Test
    void webmAlwaysUsesVp9AndOpus() {
        List<String> command = build(TestVideos.h264WithAac(SOURCE), VideoEncoder.NVENC, FIVE_MBPS, Container.WEBM);

        assertContainsSequence(command, "-c:v", "libvpx-vp9", "-crf", "33", "-b:v", "0", "-row-mt", "1");
        assertContainsSequence(command, "-c:a", "libopus");
        assertFalse(command.contains("hevc_nvenc"));
    }

    @Test
    void incompatibleAudioIsTranscodedForTheContainer() {
        VideoInfo aac = TestVideos.h264WithAac(SOURCE);
        assertContainsSequence(build(aac, VideoEncoder.COPY, CRF_23, Container.AVI), "-c:a", "libmp3lame");
        assertContainsSequence(build(aac, VideoEncoder.COPY, CRF_23, Container.WMV), "-c:a", "wmav2");

        VideoInfo opus = TestVideos.withAudioCodec(SOURCE, "opus");
        assertContainsSequence(build(opus, VideoEncoder.COPY, CRF_23, Container.WEBM), "-c:a", "copy");
        assertContainsSequence(build(opus, VideoEncoder.COPY, CRF_23, Container.FLV), "-c:a", "aac");
    }

    @Test
    void videosWithoutAudioMapNoAudio() {
        List<String> command = build(TestVideos.withoutAudio(SOURCE), VideoEncoder.COPY, CRF_23, Container.MP4);

        assertFalse(command.contains("0:a:0"));
        assertFalse(command.contains("-c:a"));
    }

    @Test
    void progressGoesToStdoutAndOutputIsLast() {
        List<String> command = build(TestVideos.h264WithAac(SOURCE), VideoEncoder.COPY, CRF_23, Container.MP4);

        assertContainsSequence(command, "-progress", "pipe:1", "-nostats");
        assertEquals(OUTPUT.toString(), command.getLast());
        assertTrue(command.contains("-n"), "must never overwrite an existing file");
    }

    private List<String> build(VideoInfo video, VideoEncoder encoder, QualitySetting quality, Container container) {
        ExportSettings settings = new ExportSettings(encoder, EncoderPreset.DEFAULT, quality, container);
        return builder.build(new ExportRequest(video, new TimeRange(1500, 9250), settings, OUTPUT));
    }

    private static void assertContainsSequence(List<String> command, String... sequence) {
        assertTrue(Collections.indexOfSubList(command, List.of(sequence)) >= 0,
                () -> "Expected " + List.of(sequence) + " in " + command);
    }
}
