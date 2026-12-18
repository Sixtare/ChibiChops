package com.chibichops.player.ffmpeg;

import com.chibichops.domain.VideoInfo;
import com.chibichops.media.ffmpeg.ExternalTools;
import com.chibichops.media.ffmpeg.FfprobeVideoProber;
import com.chibichops.testing.FfmpegTestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the playback decoders against the installed FFmpeg.
 */
class DecoderIntegrationTest {

    private static final long TIMEOUT_NANOS = 20_000_000_000L;

    @TempDir
    static Path dir;
    private static ExternalTools tools;
    private static VideoInfo video;
    private static DecoderCommands commands;

    @BeforeAll
    static void createSample() throws Exception {
        tools = FfmpegTestSupport.requireTools();
        Path file = FfmpegTestSupport.generateSample(tools, dir.resolve("sample.mp4"), "320x240", 25, 2, true);
        video = new FfprobeVideoProber(tools.ffprobe()).probe(file);
        commands = new DecoderCommands(tools.ffmpeg());
    }

    @Test
    void decodesEveryFrameFromTheSeekPositionWithTimestamps() throws Exception {
        PreviewGeometry geometry = PreviewGeometry.forStream(video.video());
        FrameQueue queue = new FrameQueue(4, geometry.frameBytes());
        long start = 1_000_000;

        List<Long> timestamps = new ArrayList<>();
        try (VideoDecoder decoder = new VideoDecoder(commands.video(video.file(), start, geometry), queue, 7, start,
                geometry.frameRate())) {
            decoder.start();
            long deadline = System.nanoTime() + TIMEOUT_NANOS;
            while (!(decoder.isEndOfStream() && queue.peekReady() == null) && System.nanoTime() < deadline) {
                VideoFrame frame = queue.pollReady();
                if (frame == null) {
                    Thread.sleep(1);
                    continue;
                }
                assertEquals(7, frame.generation);
                assertEquals(255, frame.pixels[3] & 0xFF, "BGRA output is opaque");
                timestamps.add(frame.presentationMicros);
                queue.recycle(frame);
            }
            assertTrue(decoder.isEndOfStream());
            assertNull(decoder.failure());
        }

        assertEquals(25, timestamps.size(), "one second of 25 fps video");
        assertEquals(1_000_000, timestamps.getFirst());
        assertEquals(1_000_000 + 24 * 40_000, timestamps.getLast());
    }

    @Test
    void seekingToTheVeryEndIsNotAnError() throws Exception {
        PreviewGeometry geometry = PreviewGeometry.forStream(video.video());
        FrameQueue queue = new FrameQueue(2, geometry.frameBytes());
        long end = video.durationMs() * 1000 + 500_000;

        try (VideoDecoder decoder = new VideoDecoder(commands.video(video.file(), end, geometry), queue, 1, end,
                geometry.frameRate())) {
            decoder.start();
            awaitEndOfStream(decoder);
            assertNull(decoder.failure());
        }
    }

    @Test
    void unreadableFilesReportAFailure() throws Exception {
        Path broken = Files.write(dir.resolve("broken.mp4"), new byte[2048]);
        PreviewGeometry geometry = new PreviewGeometry(320, 240, 25);
        FrameQueue queue = new FrameQueue(2, geometry.frameBytes());

        try (VideoDecoder decoder = new VideoDecoder(commands.video(broken, 0, geometry), queue, 1, 0, 25)) {
            decoder.start();
            awaitEndOfStream(decoder);
            assertNotNull(decoder.failure());
        }
    }

    @Test
    void closingStopsTheDecoderEvenWhenItIsBlocked() throws Exception {
        PreviewGeometry geometry = PreviewGeometry.forStream(video.video());
        FrameQueue queue = new FrameQueue(1, geometry.frameBytes());
        VideoDecoder decoder = new VideoDecoder(commands.video(video.file(), 0, geometry), queue, 1, 0,
                geometry.frameRate());
        decoder.start();
        long deadline = System.nanoTime() + TIMEOUT_NANOS;
        while (queue.readyCount() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }

        decoder.close(); // The decoder is now blocked waiting for a free buffer.
        awaitEndOfStream(decoder);
        assertNull(decoder.failure(), "closing is not a failure");
    }

    @Test
    void audioDecoderProducesPcmAtTheMediaPosition() throws Exception {
        var output = AudioOutput.open();
        if (output.isEmpty()) {
            return; // No sound device on this machine (CI): covered by the other tests.
        }
        try (AudioOutput audio = output.get()) {
            audio.resetTo(500_000);
            try (AudioDecoder decoder = new AudioDecoder(commands.audio(video.file(), 500_000), audio, 1)) {
                decoder.start();
                long deadline = System.nanoTime() + TIMEOUT_NANOS;
                while (audio.bufferedBytes() < 4096 && System.nanoTime() < deadline) {
                    Thread.sleep(1);
                }
                assertTrue(audio.bufferedBytes() >= 4096, "audio was buffered");
                assertEquals(500_000, audio.playedMicros(), "nothing played while stopped");
            }
        }
    }

    /**
     * The graphics card must give the same picture as the processor, in every orientation. Skipped where
     * there is no card that decodes through VA-API.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 90, 180, 270})
    void graphicsCardFramesMatchProcessorFrames(int rotation) throws Exception {
        assumeTrue(VideoAcceleration.detect() == VideoAcceleration.VAAPI, "no VA-API device");
        Path upright = FfmpegTestSupport.generateSample(tools, dir.resolve("hd" + rotation + ".mp4"),
                "640x360", 25, 1, false);
        Path file = rotation == 0 ? upright : withRotation(upright, dir.resolve("turned" + rotation + ".mp4"), rotation);
        VideoInfo source = new FfprobeVideoProber(tools.ffprobe()).probe(file);
        assertEquals(rotation, source.video().rotationDegrees());
        PreviewGeometry geometry = PreviewGeometry.forDisplay(source.video(), 320, 320);

        byte[] processor = firstFrame(commands.video(file, 0, geometry), geometry);
        byte[] card = firstFrame(commands.vaapiVideo(file, 0, geometry, source.video()), geometry);
        assumeTrue(card != null, "this graphics card cannot decode the sample");

        long difference = 0;
        for (int i = 0; i < card.length; i++) {
            if (i % 4 == 3) {
                assertEquals(255, card[i] & 0xFF, "BGRA output is opaque");
            }
            difference += Math.abs((card[i] & 0xFF) - (processor[i] & 0xFF));
        }
        assertTrue(difference / (double) card.length < 4, "mean difference " + difference / (double) card.length);
    }

    private static byte[] firstFrame(List<String> command, PreviewGeometry geometry) throws Exception {
        FrameQueue queue = new FrameQueue(2, geometry.frameBytes());
        try (VideoDecoder decoder = new VideoDecoder(command, queue, 1, 0, geometry.frameRate())) {
            decoder.start();
            long deadline = System.nanoTime() + TIMEOUT_NANOS;
            while (queue.peekReady() == null && !decoder.isEndOfStream() && System.nanoTime() < deadline) {
                Thread.sleep(1);
            }
            VideoFrame frame = queue.pollReady();
            return frame == null ? null : frame.pixels.clone();
        }
    }

    private static Path withRotation(Path source, Path target, int degrees) throws Exception {
        Process process = new ProcessBuilder(tools.ffmpeg().toString(), "-v", "error", "-y",
                "-display_rotation", String.valueOf(degrees), "-i", source.toString(), "-c", "copy",
                target.toString()).inheritIO().start();
        assumeTrue(process.waitFor() == 0, "rotating a sample needs FFmpeg 6 or newer");
        return target;
    }

    private static void awaitEndOfStream(VideoDecoder decoder) throws InterruptedException {
        long deadline = System.nanoTime() + TIMEOUT_NANOS;
        while (!decoder.isEndOfStream() && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        assertTrue(decoder.isEndOfStream(), "decoder did not stop in time");
    }
}
