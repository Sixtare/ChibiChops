package com.chibichops.media.ffmpeg;

import com.chibichops.domain.AudioStreamInfo;
import com.chibichops.domain.Container;
import com.chibichops.domain.ExportRequest;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.QualitySetting;
import com.chibichops.domain.VideoEncoder;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Translates an {@link ExportRequest} into an FFmpeg command line.
 * <p>
 * Only the main video stream and the first audio stream are kept, so that subtitle, data and cover-art
 * streams can never make a conversion fail. Progress is written to standard output ({@code -progress
 * pipe:1}) and only errors to standard error.
 */
final class FfmpegExportCommandBuilder {

    /** Constant quality used for VP9 (WebM) exports; with {@code -b:v 0} it selects pure CRF mode. */
    static final int VP9_CRF = 33;

    private final Path ffmpeg;

    FfmpegExportCommandBuilder(Path ffmpeg) {
        this.ffmpeg = Objects.requireNonNull(ffmpeg, "ffmpeg");
    }

    List<String> build(ExportRequest request) {
        ExportSettings settings = request.settings();
        List<String> command = new ArrayList<>(List.of(
                ffmpeg.toString(), "-hide_banner", "-nostdin", "-loglevel", "error", "-n",
                "-ss", seconds(request.range().startMs()),
                "-to", seconds(request.range().endMs()),
                "-i", request.source().file().toString(),
                "-map", "0:V:0"));
        request.source().audio().ifPresent(audio -> command.addAll(List.of("-map", "0:a:0")));

        addVideoOptions(command, settings);
        request.source().audio().ifPresent(audio -> addAudioOptions(command, settings.container(), audio));
        if (settings.copiesVideo()) {
            command.addAll(List.of("-avoid_negative_ts", "make_non_negative"));
        }

        command.addAll(List.of("-progress", "pipe:1", "-nostats", request.output().toString()));
        return command;
    }

    private static void addVideoOptions(List<String> command, ExportSettings settings) {
        if (settings.container().requiresVp9Video()) {
            command.addAll(List.of("-c:v", ExportSettings.VP9_ENCODER,
                    "-crf", String.valueOf(VP9_CRF), "-b:v", "0", "-row-mt", "1"));
            return;
        }
        VideoEncoder encoder = settings.encoder();
        command.addAll(List.of("-c:v", encoder.ffmpegName()));
        if (encoder.isCopy()) {
            return;
        }
        command.addAll(qualityOptions(encoder, settings.quality()));
        if (encoder.supportsPreset()) {
            command.addAll(List.of("-preset", settings.preset().ffmpegName()));
        }
        settings.container().hevcCodecTag().ifPresent(tag -> command.addAll(List.of("-tag:v", tag)));
    }

    private static List<String> qualityOptions(VideoEncoder encoder, QualitySetting quality) {
        return switch (quality.mode()) {
            case BITRATE -> List.of("-b:v", quality.bitrateKbps() + "k");
            case CONSTANT_QUALITY -> {
                String value = String.valueOf(quality.constantQuality());
                yield switch (encoder) {
                    case LIBX265 -> List.of("-crf", value);
                    case NVENC -> List.of("-qp", value);
                    case AMF -> List.of("-rc", "cqp", "-qp_i", value, "-qp_p", value);
                    case QSV -> List.of("-global_quality", value);
                    case COPY -> throw new IllegalArgumentException("Stream copy has no quality setting");
                };
            }
        };
    }

    private static void addAudioOptions(List<String> command, Container container, AudioStreamInfo audio) {
        String audioEncoder = container.canCopyAudio(audio.codec()) ? "copy" : container.fallbackAudioEncoder();
        command.addAll(List.of("-c:a", audioEncoder));
    }

    private static String seconds(long millis) {
        return String.format(Locale.ROOT, "%.3f", millis / 1000.0);
    }
}
