package com.chibichops.media.ffmpeg;

import com.chibichops.domain.AudioStreamInfo;
import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.VideoStreamInfo;
import com.chibichops.media.ProbeException;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.TreeMap;

/**
 * Parses the {@code -of flat} output of FFprobe into a {@link VideoInfo}.
 * <p>
 * The flat format prints one {@code section.subsection.key=value} pair per line, for example
 * {@code streams.stream.0.codec_name="h264"} or {@code format.duration="5.033333"}.
 */
final class FfprobeFlatParser {

    private static final String STREAM_PREFIX = "streams.stream.";
    private static final String FORMAT_PREFIX = "format.";
    private static final String ROTATION_KEY_PREFIX = "side_data_list.side_data.";
    private static final double DEFAULT_FRAME_RATE = 30.0;
    private static final double MAX_SANE_FRAME_RATE = 1000.0;

    private FfprobeFlatParser() {
    }

    static VideoInfo parse(Path file, String output) throws ProbeException {
        Map<Integer, Map<String, String>> streams = new TreeMap<>();
        Map<String, String> format = new HashMap<>();
        readEntries(output, streams, format);

        Map<String, String> video = streams.values().stream()
                .filter(s -> "video".equals(s.get("codec_type")))
                .filter(s -> !"1".equals(s.get("disposition.attached_pic")))
                .findFirst()
                .orElseThrow(() -> new ProbeException("The file has no video stream.", output));

        Optional<AudioStreamInfo> audio = streams.values().stream()
                .filter(s -> "audio".equals(s.get("codec_type")))
                .findFirst()
                .map(s -> new AudioStreamInfo(s.getOrDefault("codec_name", "unknown"), parseLong(s.get("bit_rate"))));

        OptionalDouble durationSeconds = parseDouble(format.get("duration"));
        if (durationSeconds.isEmpty()) {
            durationSeconds = parseDouble(video.get("duration"));
        }
        long durationMs = durationSeconds.isPresent() ? Math.round(durationSeconds.getAsDouble() * 1000) : 0;
        if (durationMs <= 0) {
            throw new ProbeException("Could not determine the duration of the video.", output);
        }

        int width = (int) parseLong(video.get("width")).orElse(0);
        int height = (int) parseLong(video.get("height")).orElse(0);
        if (width <= 0 || height <= 0) {
            throw new ProbeException("Could not determine the resolution of the video.", output);
        }

        VideoStreamInfo videoStream = new VideoStreamInfo(
                video.getOrDefault("codec_name", "unknown"),
                width,
                height,
                frameRate(video),
                rotation(video),
                parseRatio(video.get("sample_aspect_ratio")).orElse(1.0),
                parseLong(video.get("bit_rate")),
                Optional.ofNullable(video.get("color_space")).filter(space -> !"unknown".equals(space)));

        return new VideoInfo(file, durationMs, videoStream, audio, parseLong(format.get("bit_rate")));
    }

    private static void readEntries(String output,
                                    Map<Integer, Map<String, String>> streams,
                                    Map<String, String> format) {
        for (String line : output.split("\\R")) {
            int equals = line.indexOf('=');
            if (equals <= 0) {
                continue;
            }
            String key = line.substring(0, equals).strip();
            String value = unquote(line.substring(equals + 1).strip());
            if (key.startsWith(STREAM_PREFIX)) {
                String rest = key.substring(STREAM_PREFIX.length());
                int dot = rest.indexOf('.');
                if (dot <= 0) {
                    continue;
                }
                try {
                    int index = Integer.parseInt(rest.substring(0, dot));
                    streams.computeIfAbsent(index, i -> new HashMap<>()).put(rest.substring(dot + 1), value);
                } catch (NumberFormatException ignored) {
                    // Not a stream entry.
                }
            } else if (key.startsWith(FORMAT_PREFIX)) {
                format.put(key.substring(FORMAT_PREFIX.length()), value);
            }
        }
    }

    private static double frameRate(Map<String, String> video) {
        for (String key : new String[]{"avg_frame_rate", "r_frame_rate"}) {
            Optional<Double> rate = parseRatio(video.get(key));
            if (rate.isPresent() && rate.get() <= MAX_SANE_FRAME_RATE) {
                return rate.get();
            }
        }
        return DEFAULT_FRAME_RATE;
    }

    private static int rotation(Map<String, String> video) {
        return video.entrySet().stream()
                .filter(e -> e.getKey().startsWith(ROTATION_KEY_PREFIX) && e.getKey().endsWith(".rotation"))
                .map(e -> parseDouble(e.getValue()))
                .filter(OptionalDouble::isPresent)
                .mapToInt(d -> (int) Math.round(d.getAsDouble()))
                .findFirst()
                .orElse(0);
    }

    /** Parses {@code "30000/1001"} or {@code "16:9"}; empty for unknown or zero values such as {@code "0/0"}. */
    static Optional<Double> parseRatio(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String[] parts = value.split("[/:]");
        try {
            double ratio = parts.length == 2
                    ? Double.parseDouble(parts[0]) / Double.parseDouble(parts[1])
                    : Double.parseDouble(value);
            return ratio > 0 && Double.isFinite(ratio) ? Optional.of(ratio) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static OptionalLong parseLong(String value) {
        if (value == null) {
            return OptionalLong.empty();
        }
        try {
            long parsed = Long.parseLong(value);
            return parsed > 0 ? OptionalLong.of(parsed) : OptionalLong.empty();
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    private static OptionalDouble parseDouble(String value) {
        if (value == null) {
            return OptionalDouble.empty();
        }
        try {
            double parsed = Double.parseDouble(value);
            return Double.isFinite(parsed) ? OptionalDouble.of(parsed) : OptionalDouble.empty();
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return value;
    }
}
