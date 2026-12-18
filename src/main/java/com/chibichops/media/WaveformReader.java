package com.chibichops.media;

import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.Waveform;

/**
 * Measures the loudness of a video's audio over its whole duration.
 */
public interface WaveformReader {

    /**
     * @param slices number of equal time slices to measure
     * @return the waveform, {@link Waveform#empty() empty} if the video has no audio
     * @throws WaveformException    if the audio cannot be read
     * @throws InterruptedException if the calling thread is interrupted; the reading is then abandoned
     */
    Waveform read(VideoInfo video, int slices) throws WaveformException, InterruptedException;
}
