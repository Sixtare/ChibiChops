package com.chibichops.domain;

import java.util.Objects;
import java.util.OptionalLong;

/**
 * Technical description of the main audio stream of a file.
 *
 * @param codec   codec name as reported by FFprobe (e.g. {@code aac})
 * @param bitrate stream bitrate in bits per second, when known
 */
public record AudioStreamInfo(String codec, OptionalLong bitrate) {

    public AudioStreamInfo {
        Objects.requireNonNull(codec, "codec");
        Objects.requireNonNull(bitrate, "bitrate");
    }
}
