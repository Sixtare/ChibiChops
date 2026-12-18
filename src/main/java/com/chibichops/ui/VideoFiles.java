package com.chibichops.ui;

import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Which files the application opens, and the ways to pick them: file chooser and drag and drop.
 */
final class VideoFiles {

    private static final List<String> EXTENSIONS = List.of("mp4", "avi", "mkv", "mov", "flv", "wmv", "webm");
    private static final PseudoClass DROP_TARGET = PseudoClass.getPseudoClass("drop-target");

    private VideoFiles() {
    }

    static FileChooser.ExtensionFilter chooserFilter() {
        List<String> patterns = new ArrayList<>();
        for (String extension : EXTENSIONS) {
            // File choosers are case-sensitive on Linux.
            patterns.add("*." + extension);
            patterns.add("*." + extension.toUpperCase(Locale.ROOT));
        }
        return new FileChooser.ExtensionFilter("Video Files", patterns);
    }

    /**
     * Makes {@code node} accept dropped video files while {@code enabled} says so. It gets the CSS
     * pseudo-class {@code drop-target} while such files are over it.
     */
    static void acceptDrops(Node node, BooleanSupplier enabled, Consumer<List<Path>> onDropped) {
        node.setOnDragOver(event -> {
            if (enabled.getAsBoolean() && !droppedVideos(event.getDragboard()).isEmpty()) {
                event.acceptTransferModes(TransferMode.COPY);
                node.pseudoClassStateChanged(DROP_TARGET, true);
            }
            event.consume();
        });
        node.setOnDragExited(event -> node.pseudoClassStateChanged(DROP_TARGET, false));
        node.setOnDragDropped(event -> {
            List<Path> videos = enabled.getAsBoolean() ? droppedVideos(event.getDragboard()) : List.of();
            event.setDropCompleted(!videos.isEmpty());
            node.pseudoClassStateChanged(DROP_TARGET, false);
            event.consume();
            if (!videos.isEmpty()) {
                onDropped.accept(videos);
            }
        });
    }

    /** The dropped files with a supported extension, by name. */
    private static List<Path> droppedVideos(Dragboard dragboard) {
        if (!dragboard.hasFiles()) {
            return List.of();
        }
        return dragboard.getFiles().stream()
                .filter(File::isFile)
                .filter(file -> EXTENSIONS.contains(extensionOf(file.getName())))
                .map(File::toPath)
                .sorted()
                .toList();
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
