package com.chibichops.player.ffmpeg;

import com.chibichops.domain.TestVideos;
import com.chibichops.domain.VideoStreamInfo;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerComponentsTest {

    @Test
    void previewIsNoLargerThanTheAreaItIsShownIn() {
        VideoStreamInfo fullHd = TestVideos.stream(1920, 1080, 60);
        // The long side goes up to the next step of 64, the other one follows.
        assertEquals(new PreviewGeometry(640, 360, 60), PreviewGeometry.forDisplay(fullHd, 600, 400));
        assertEquals(new PreviewGeometry(960, 540, 60), PreviewGeometry.forDisplay(fullHd, 960, 540));
        assertEquals(PreviewGeometry.forDisplay(fullHd, 930, 600), PreviewGeometry.forDisplay(fullHd, 950, 600),
                "a small resize changes nothing");
    }

    @Test
    void previewSizeHasLimitsOnBothSides() {
        VideoStreamInfo fullHd = TestVideos.stream(1920, 1080, 60);
        assertEquals(new PreviewGeometry(320, 180, 60), PreviewGeometry.forDisplay(fullHd, 50, 50));
        assertEquals(new PreviewGeometry(1920, 1080, 60), PreviewGeometry.forDisplay(fullHd, 3840, 2160));
        assertEquals(new PreviewGeometry(1920, 1080, 60), PreviewGeometry.forDisplay(fullHd, 0, 0), "not laid out");
        // Never larger than the source.
        assertEquals(new PreviewGeometry(160, 90, 30),
                PreviewGeometry.forDisplay(TestVideos.stream(160, 90, 30), 800, 600));
    }

    @Test
    void graphicsCardCommandTurnsAndTagsTheFrames() {
        DecoderCommands commands = new DecoderCommands(Path.of("ffmpeg"));
        PreviewGeometry geometry = new PreviewGeometry(360, 640, 30);
        VideoStreamInfo phone = new VideoStreamInfo("h264", 1920, 1080, 30, 90, 1.0, OptionalLong.empty());
        VideoStreamInfo tagged = new VideoStreamInfo("h264", 1920, 1080, 30, 0, 1.0, OptionalLong.empty(),
                Optional.of("bt709"));

        List<String> turned = commands.vaapiVideo(Path.of("a.mp4"), 0, geometry, phone);
        assertTrue(turned.indexOf("-noautorotate") < turned.indexOf("-i"));
        // The card scales the picture as stored, lying on its side, and it is turned afterwards.
        assertEquals("fps=30.000000,setparams=colorspace=smpte170m,"
                        + "scale_vaapi=w=640:h=360:format=bgra:out_range=full,hwdownload,format=bgra,transpose=cclock",
                turned.get(turned.indexOf("-vf") + 1));

        List<String> declared = commands.vaapiVideo(Path.of("a.mp4"), 0, geometry, tagged);
        assertFalse(declared.contains("-noautorotate"));
        assertFalse(declared.get(declared.indexOf("-vf") + 1).contains("setparams"), "the file's matrix is used");

        assertFalse(DecoderCommands.supportsVaapi(
                new VideoStreamInfo("h264", 1920, 1080, 30, 45, 1.0, OptionalLong.empty())));
    }

    @Test
    void previewKeepsSmallVideosAsTheyAre() {
        PreviewGeometry geometry = PreviewGeometry.forStream(TestVideos.stream(1280, 720, 30));
        assertEquals(new PreviewGeometry(1280, 720, 30), geometry);
        assertEquals(1280 * 720 * 4, geometry.frameBytes());
    }

    @Test
    void previewOf1080p60IsFullResolution() {
        assertEquals(new PreviewGeometry(1920, 1080, 60), PreviewGeometry.forStream(TestVideos.stream(1920, 1080, 60)));
    }

    @Test
    void previewOf4kIsDownscaledTo1080p() {
        assertEquals(new PreviewGeometry(1920, 1080, 30), PreviewGeometry.forStream(TestVideos.stream(3840, 2160, 30)));
    }

    @Test
    void previewCapsTheFrameRateAndThePixelRate() {
        PreviewGeometry highFps = PreviewGeometry.forStream(TestVideos.stream(1280, 720, 240));
        assertEquals(60, highFps.frameRate());

        PreviewGeometry ultrawide = PreviewGeometry.forStream(TestVideos.stream(5120, 1440, 60));
        assertTrue(ultrawide.width() <= 1920 && ultrawide.height() <= 1080);
        assertTrue((double) ultrawide.width() * ultrawide.height() * ultrawide.frameRate()
                <= PreviewGeometry.MAX_PIXELS_PER_SECOND);
        assertEquals(0, ultrawide.width() % 2);
        assertEquals(0, ultrawide.height() % 2);
    }

    @Test
    void previewOfPortraitVideoIsUpright() {
        VideoStreamInfo phone = new VideoStreamInfo("h264", 1920, 1080, 30, 90, 1.0, OptionalLong.empty());
        assertEquals(new PreviewGeometry(1080, 1920, 30), PreviewGeometry.forStream(phone));
    }

    @Test
    void decoderCommandsSeekAndOutputRawStreams() {
        DecoderCommands commands = new DecoderCommands(Path.of("ffmpeg"));
        Path file = Path.of("/videos/a b.mkv");

        List<String> video = commands.video(file, 1_500_000, new PreviewGeometry(640, 360, 29.97));
        assertEquals(List.of("ffmpeg", "-hide_banner", "-nostdin", "-loglevel", "error",
                "-ss", "1.500000", "-i", file.toString(), "-map", "0:V:0", "-an", "-sn", "-dn",
                "-vf", "fps=29.970000,scale=640:360:flags=bilinear", "-pix_fmt", "bgra", "-f", "rawvideo", "pipe:1"),
                video);

        List<String> audio = commands.audio(file, 0);
        assertEquals(List.of("ffmpeg", "-hide_banner", "-nostdin", "-loglevel", "error",
                "-ss", "0.000000", "-i", file.toString(), "-map", "0:a:0", "-vn", "-sn", "-dn",
                "-ac", "2", "-ar", "48000", "-f", "s16le", "pipe:1"), audio);
    }

    @Test
    void pcmVolumeScalesSignedLittleEndianSamples() {
        byte[] samples = {(byte) 0x00, (byte) 0x40, (byte) 0x00, (byte) 0xC0}; // +16384, -16384
        PcmVolume.apply(samples, samples.length, 0.5f);
        assertEquals(8192, (short) ((samples[0] & 0xFF) | (samples[1] << 8)));
        assertEquals(-8192, (short) ((samples[2] & 0xFF) | (samples[3] << 8)));

        byte[] untouched = {1, 2, 3, 4};
        PcmVolume.apply(untouched, 4, 1f);
        assertEquals(List.of((byte) 1, (byte) 2, (byte) 3, (byte) 4),
                List.of(untouched[0], untouched[1], untouched[2], untouched[3]));

        byte[] muted = {1, 2, 3, 4};
        PcmVolume.apply(muted, 4, 0f);
        assertEquals(List.of((byte) 0, (byte) 0, (byte) 0, (byte) 0), List.of(muted[0], muted[1], muted[2], muted[3]));
    }

    @Test
    void frameQueueRecyclesAFixedSetOfBuffers() throws InterruptedException {
        FrameQueue queue = new FrameQueue(2, 16);
        VideoFrame first = queue.takeFree();
        VideoFrame second = queue.takeFree();
        queue.publish(first);
        queue.publish(second);

        assertSame(first, queue.peekReady());
        assertSame(first, queue.pollReady());
        assertEquals(1, queue.readyCount());

        queue.recycle(first);
        queue.recycleAllReady();
        assertNull(queue.pollReady());
        assertTrue(queue.takeFree() != null && queue.takeFree() != null, "both buffers are free again");
    }

    @Test
    void frameQueueCapacityFollowsTheMemoryBudget() {
        int frame1080p = 1920 * 1080 * 4;
        assertEquals(16, FrameQueue.capacityFor(frame1080p, 128L * 1024 * 1024, 4, 16));
        assertEquals(8, FrameQueue.capacityFor(frame1080p, 64L * 1024 * 1024, 4, 16));
        assertEquals(16, FrameQueue.capacityFor(640 * 360 * 4, 128L * 1024 * 1024, 4, 16));
        assertEquals(4, FrameQueue.capacityFor(frame1080p, 1024, 4, 16));
    }
}
