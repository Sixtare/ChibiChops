package com.chibichops.ui;

import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.VideoStreamInfo;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * Technical summary of a video for display, such as {@code H264 · 1920×1080 · 60 fps · 7.5 Mbps}.
 */
public final class SourceDescription {

    private SourceDescription() {
    }

    public static String describe(VideoInfo video) {
        DecimalFormat decimal = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
        VideoStreamInfo stream = video.video();
        StringJoiner parts = new StringJoiner(" · ");
        parts.add(stream.codec().toUpperCase(Locale.ROOT));
        parts.add(stream.displayWidth() + "×" + stream.displayHeight());
        parts.add(decimal.format(stream.frameRate()) + " fps");
        video.overallBitrate().ifPresent(bitsPerSecond ->
                parts.add(new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.ROOT))
                        .format(bitsPerSecond / 1_000_000.0) + " Mbps"));
        if (!video.hasAudio()) {
            parts.add("no audio");
        }
        return parts.toString();
    }
}
