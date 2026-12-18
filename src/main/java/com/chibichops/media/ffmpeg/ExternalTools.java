package com.chibichops.media.ffmpeg;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Locations of the FFmpeg command-line tools.
 * <p>
 * Each tool is looked up, in order, in the system property {@code chibichops.<tool>}, the environment
 * variable {@code CHIBICHOPS_<TOOL>}, the folder of the tools shipped with the app (system property
 * {@value #BUNDLED_PROPERTY}, set by the packages that include them) and the directories of {@code PATH}.
 *
 * @param ffmpeg  the {@code ffmpeg} executable
 * @param ffprobe the {@code ffprobe} executable
 */
public record ExternalTools(Path ffmpeg, Path ffprobe) {

    static final String BUNDLED_PROPERTY = "chibichops.bundledTools";

    public ExternalTools {
        Objects.requireNonNull(ffmpeg, "ffmpeg");
        Objects.requireNonNull(ffprobe, "ffprobe");
    }

    public static ExternalTools locate() throws ToolNotFoundException {
        List<String> missing = new ArrayList<>();
        Optional<Path> ffmpeg = find("ffmpeg");
        Optional<Path> ffprobe = find("ffprobe");
        if (ffmpeg.isEmpty()) {
            missing.add("ffmpeg");
        }
        if (ffprobe.isEmpty()) {
            missing.add("ffprobe");
        }
        if (!missing.isEmpty()) {
            throw new ToolNotFoundException(missing);
        }
        return new ExternalTools(ffmpeg.get(), ffprobe.get());
    }

    static Optional<Path> find(String tool) {
        String override = System.getProperty("chibichops." + tool);
        if (override == null || override.isBlank()) {
            override = System.getenv("CHIBICHOPS_" + tool.toUpperCase(Locale.ROOT));
        }
        if (override != null && !override.isBlank()) {
            return toPath(override.strip()).filter(ExternalTools::isExecutable);
        }
        return searchPath(tool, System.getProperty(BUNDLED_PROPERTY))
                .or(() -> searchPath(tool, System.getenv("PATH")));
    }

    static Optional<Path> searchPath(String tool, String pathVariable) {
        if (pathVariable == null) {
            return Optional.empty();
        }
        List<String> fileNames = isWindows() ? List.of(tool + ".exe", tool) : List.of(tool);
        for (String directory : pathVariable.split(File.pathSeparator)) {
            if (directory.isBlank()) {
                continue;
            }
            for (String fileName : fileNames) {
                Optional<Path> candidate = toPath(directory.strip()).map(dir -> dir.resolve(fileName));
                if (candidate.isPresent() && isExecutable(candidate.get())) {
                    return candidate;
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<Path> toPath(String value) {
        try {
            return Optional.of(Path.of(value));
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
    }

    private static boolean isExecutable(Path path) {
        return Files.isRegularFile(path) && Files.isExecutable(path);
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }
}
