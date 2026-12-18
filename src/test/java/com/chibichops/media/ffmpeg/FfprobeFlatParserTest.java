package com.chibichops.media.ffmpeg;

import com.chibichops.domain.VideoInfo;
import com.chibichops.media.ProbeException;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FfprobeFlatParserTest {

    private static final Path FILE = Path.of("/videos/clip.mp4");

    /** Real output of FFprobe for a rotated phone-style MP4. */
    private static final String ROTATED_MP4 = """
            streams.stream.0.index=0
            streams.stream.0.codec_name="h264"
            streams.stream.0.codec_type="video"
            streams.stream.0.width=1920
            streams.stream.0.height=1080
            streams.stream.0.sample_aspect_ratio="1:1"
            streams.stream.0.r_frame_rate="60/1"
            streams.stream.0.avg_frame_rate="60/1"
            streams.stream.0.bit_rate="7482839"
            streams.stream.0.disposition.attached_pic=0
            streams.stream.0.side_data_list.side_data.0.rotation=90
            streams.stream.1.index=1
            streams.stream.1.codec_name="aac"
            streams.stream.1.codec_type="audio"
            streams.stream.1.r_frame_rate="0/0"
            streams.stream.1.avg_frame_rate="0/0"
            streams.stream.1.bit_rate="68545"
            streams.stream.1.disposition.attached_pic=0
            format.duration="5.033333"
            format.bit_rate="7566343"
            """;

    @Test
    void parsesStreamsAndFormat() throws ProbeException {
        VideoInfo info = FfprobeFlatParser.parse(FILE, ROTATED_MP4);

        assertEquals(5033, info.durationMs());
        assertEquals("h264", info.video().codec());
        assertEquals(1920, info.video().width());
        assertEquals(1080, info.video().height());
        assertEquals(60.0, info.video().frameRate());
        assertEquals(90, info.video().rotationDegrees());
        assertEquals(7_482_839, info.video().bitrate().getAsLong());
        assertEquals("aac", info.audio().orElseThrow().codec());
        assertEquals(68_545, info.audioBitrate().getAsLong());
        assertEquals(7_566_343, info.overallBitrate().getAsLong());
    }

    @Test
    void handlesMissingBitratesAndNtscRates() throws ProbeException {
        String mkv = """
                streams.stream.0.index=0
                streams.stream.0.codec_name="hevc"
                streams.stream.0.codec_type="video"
                streams.stream.0.width=1280
                streams.stream.0.height=720
                streams.stream.0.sample_aspect_ratio="N/A"
                streams.stream.0.avg_frame_rate="30000/1001"
                streams.stream.0.bit_rate="N/A"
                streams.stream.1.index=1
                streams.stream.1.codec_name="opus"
                streams.stream.1.codec_type="audio"
                streams.stream.1.bit_rate="N/A"
                format.duration="10.008000"
                format.bit_rate="1899677"
                """;
        VideoInfo info = FfprobeFlatParser.parse(FILE, mkv);

        assertEquals(10_008, info.durationMs());
        assertEquals(29.97, info.video().frameRate(), 0.001);
        assertEquals(1.0, info.video().sampleAspectRatio());
        assertTrue(info.video().bitrate().isEmpty());
        assertTrue(info.audioBitrate().isEmpty());
        assertEquals(1_899_677, info.estimatedVideoBitrate().getAsLong());
    }

    @Test
    void skipsCoverArtAndFallsBackToRealFrameRate() throws ProbeException {
        String withCover = """
                streams.stream.0.codec_name="mjpeg"
                streams.stream.0.codec_type="video"
                streams.stream.0.width=600
                streams.stream.0.height=600
                streams.stream.0.disposition.attached_pic=1
                streams.stream.1.codec_name="vp9"
                streams.stream.1.codec_type="video"
                streams.stream.1.width=640
                streams.stream.1.height=360
                streams.stream.1.avg_frame_rate="0/0"
                streams.stream.1.r_frame_rate="25/1"
                streams.stream.1.disposition.attached_pic=0
                format.duration="8.000000"
                """;
        VideoInfo info = FfprobeFlatParser.parse(FILE, withCover);

        assertEquals("vp9", info.video().codec());
        assertEquals(25.0, info.video().frameRate());
        assertFalse(info.hasAudio());
        assertEquals(Optional.empty(), info.audio());
    }

    @Test
    void rejectsFilesWithoutVideoOrDuration() {
        String audioOnly = """
                streams.stream.0.codec_name="mp3"
                streams.stream.0.codec_type="audio"
                format.duration="3.0"
                """;
        assertThrows(ProbeException.class, () -> FfprobeFlatParser.parse(FILE, audioOnly));

        String noDuration = """
                streams.stream.0.codec_name="h264"
                streams.stream.0.codec_type="video"
                streams.stream.0.width=640
                streams.stream.0.height=480
                format.duration="N/A"
                """;
        assertThrows(ProbeException.class, () -> FfprobeFlatParser.parse(FILE, noDuration));
    }

    @Test
    void parsesRatios() {
        assertEquals(Optional.of(2.0), FfprobeFlatParser.parseRatio("4:2"));
        assertEquals(Optional.of(24.0), FfprobeFlatParser.parseRatio("24"));
        assertEquals(Optional.empty(), FfprobeFlatParser.parseRatio("0/0"));
        assertEquals(Optional.empty(), FfprobeFlatParser.parseRatio("N/A"));
        assertEquals(Optional.empty(), FfprobeFlatParser.parseRatio(null));
    }
    @Test
    void onlyADeclaredColorSpaceIsKept() throws Exception {
        String stream = """
                streams.stream.0.codec_type="video"
                streams.stream.0.width=1920
                streams.stream.0.height=1080
                format.duration="1.000000"
                """;

        assertEquals("bt709", colorSpaceOf(stream + "streams.stream.0.color_space=\"bt709\"").orElseThrow());
        assertTrue(colorSpaceOf(stream + "streams.stream.0.color_space=\"unknown\"").isEmpty());
        assertTrue(colorSpaceOf(stream).isEmpty());
    }

    private static Optional<String> colorSpaceOf(String output) throws Exception {
        return FfprobeFlatParser.parse(Path.of("a.mp4"), output).video().colorSpace();
    }
}
