package com.chibichops.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Output file formats supported by the exporter, with the rules each one imposes on the streams.
 */
public enum Container {

    MP4("mp4", Set.of("aac", "mp3", "ac3", "eac3", "alac", "flac", "opus"), "aac", "hvc1", false),
    MKV("mkv", null, "aac", null, false),
    AVI("avi", Set.of("mp3", "ac3", "pcm_s16le"), "libmp3lame", "HEVC", false),
    MOV("mov", Set.of("aac", "mp3", "ac3", "eac3", "alac", "pcm_s16le"), "aac", "hvc1", false),
    FLV("flv", Set.of("aac", "mp3"), "aac", null, false),
    WMV("wmv", Set.of("wmav2"), "wmav2", "HEVC", false),
    WEBM("webm", Set.of("opus", "vorbis"), "libopus", null, true);

    private final String extension;
    /** Audio codecs that can be stream-copied into this container; {@code null} means any codec. */
    private final Set<String> copyableAudioCodecs;
    private final String fallbackAudioEncoder;
    /** Codec tag (FourCC) for HEVC video; {@code null} when the muxer's default is right. */
    private final String hevcCodecTag;
    private final boolean requiresVp9Video;

    Container(String extension,
              Set<String> copyableAudioCodecs,
              String fallbackAudioEncoder,
              String hevcCodecTag,
              boolean requiresVp9Video) {
        this.extension = extension;
        this.copyableAudioCodecs = copyableAudioCodecs;
        this.fallbackAudioEncoder = fallbackAudioEncoder;
        this.hevcCodecTag = hevcCodecTag;
        this.requiresVp9Video = requiresVp9Video;
    }

    public String extension() {
        return extension;
    }

    /** Whether an audio stream in {@code codec} can be copied as-is into this container. */
    public boolean canCopyAudio(String codec) {
        return copyableAudioCodecs == null || copyableAudioCodecs.contains(codec.toLowerCase(Locale.ROOT));
    }

    /** FFmpeg encoder used for the audio when the source codec cannot be copied. */
    public String fallbackAudioEncoder() {
        return fallbackAudioEncoder;
    }

    /**
     * Codec tag to give HEVC video: {@code hvc1} in MP4/MOV (required by Apple players) and {@code HEVC} in
     * AVI/WMV (without it those muxers write a stream that no player, FFmpeg included, can identify).
     */
    public Optional<String> hevcCodecTag() {
        return Optional.ofNullable(hevcCodecTag);
    }

    /** Whether this container is always exported with VP9 video, whatever encoder is selected. */
    public boolean requiresVp9Video() {
        return requiresVp9Video;
    }

    public static Optional<Container> fromExtension(String extension) {
        String normalized = extension == null ? "" : extension.toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(c -> c.extension.equals(normalized)).findFirst();
    }

    @Override
    public String toString() {
        return extension;
    }
}
