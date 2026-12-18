package com.chibichops.media.ffmpeg;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExternalToolsTest {

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void findsTheFirstExecutableInPath(@TempDir Path dir) throws IOException {
        Path empty = Files.createDirectory(dir.resolve("empty"));
        Path bin = Files.createDirectory(dir.resolve("bin"));
        Path tool = Files.createFile(bin.resolve("ffmpeg"));
        assertEquals(Optional.empty(), ExternalTools.searchPath("ffmpeg", empty + File.pathSeparator + bin));

        assertEquals(true, tool.toFile().setExecutable(true));
        String path = empty + File.pathSeparator + File.pathSeparator + bin;
        assertEquals(Optional.of(tool), ExternalTools.searchPath("ffmpeg", path));
    }

    @Test
    void missingPathFindsNothing() {
        assertEquals(Optional.empty(), ExternalTools.searchPath("ffmpeg", null));
        assertEquals(Optional.empty(), ExternalTools.searchPath("definitely-not-a-tool-xyz", "/nonexistent"));
    }
}
