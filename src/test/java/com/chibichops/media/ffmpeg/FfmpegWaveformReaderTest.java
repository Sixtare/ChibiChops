package com.chibichops.media.ffmpeg;

import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.Waveform;
import com.chibichops.media.WaveformException;
import com.chibichops.testing.FfmpegTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the real FFmpeg; skipped when it is not installed. */
class FfmpegWaveformReaderTest {

    @TempDir
    Path folder;

    @Test
    void measuresWhereTheAudioIsLoud() throws Exception {
        ExternalTools tools = FfmpegTestSupport.requireTools();
        // 2 s of silence, then 2 s of tone.
        Path file = folder.resolve("half-silent.mp4");
        Process process = new ProcessBuilder(List.of(tools.ffmpeg().toString(),
                "-hide_banner", "-loglevel", "error", "-nostdin", "-y",
                "-f", "lavfi", "-i", "testsrc2=size=320x240:rate=25",
                "-f", "lavfi", "-i", "aevalsrc='if(lt(t,2),0,0.5*sin(2*PI*440*t))':s=48000",
                "-t", "4", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", file.toString()))
                .inheritIO().start();
        assertTrue(process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0, "sample generation failed");
        VideoInfo video = new FfprobeVideoProber(tools.ffprobe()).probe(file);

        Waveform waveform = new FfmpegWaveformReader(tools.ffmpeg()).read(video, 8);

        assertEquals(8, waveform.size());
        // Leave a slice of margin around the switch: the audio codec smears its edges.
        for (int slice = 0; slice < 3; slice++) {
            assertTrue(waveform.level(slice) < 0.05, "slice " + slice + " should be silent: " + waveform.level(slice));
        }
        for (int slice = 5; slice < 8; slice++) {
            assertTrue(waveform.level(slice) > 0.8, "slice " + slice + " should be loud: " + waveform.level(slice));
        }
    }

    @Test
    void videoWithoutAudioHasAnEmptyWaveform() throws Exception {
        ExternalTools tools = FfmpegTestSupport.requireTools();
        Path file = FfmpegTestSupport.generateSample(tools, folder.resolve("silent.mp4"), "320x240", 25, 1, false);
        VideoInfo video = new FfprobeVideoProber(tools.ffprobe()).probe(file);

        assertTrue(new FfmpegWaveformReader(tools.ffmpeg()).read(video, 100).isEmpty());
    }

    @Test
    void unreadableAudioIsReported() throws Exception {
        ExternalTools tools = FfmpegTestSupport.requireTools();
        Path file = FfmpegTestSupport.generateSample(tools, folder.resolve("gone.mp4"), "320x240", 25, 1, true);
        VideoInfo video = new FfprobeVideoProber(tools.ffprobe()).probe(file);
        java.nio.file.Files.delete(file);

        assertThrows(WaveformException.class, () -> new FfmpegWaveformReader(tools.ffmpeg()).read(video, 10));
    }
}
