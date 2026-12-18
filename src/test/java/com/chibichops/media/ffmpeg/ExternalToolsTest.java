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

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void findsTheBundledToolsUnlessAnotherIsNamed(@TempDir Path dir) throws IOException {
        // A made-up name, so that nothing installed or configured on the machine can be found instead.
        Path tool = Files.createFile(dir.resolve("chibi-test-tool"));
        assertEquals(true, tool.toFile().setExecutable(true));
        Path other = Files.createFile(dir.resolve("other"));
        assertEquals(true, other.toFile().setExecutable(true));
        String previous = System.getProperty(ExternalTools.BUNDLED_PROPERTY);
        try {
            System.setProperty(ExternalTools.BUNDLED_PROPERTY, dir.toString());
            assertEquals(Optional.of(tool), ExternalTools.find("chibi-test-tool"));

            System.setProperty("chibichops.chibi-test-tool", other.toString());
            assertEquals(Optional.of(other), ExternalTools.find("chibi-test-tool"));
        } finally {
            System.clearProperty("chibichops.chibi-test-tool");
            if (previous == null) {
                System.clearProperty(ExternalTools.BUNDLED_PROPERTY);
            } else {
                System.setProperty(ExternalTools.BUNDLED_PROPERTY, previous);
            }
        }
    }
}
