package com.chibichops.ui;

import javafx.scene.image.Image;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;

/**
 * The window icon, the scissors of the header, in the sizes window managers pick from.
 * <p>
 * The images are files rendered from {@code packaging/icon/chibichops.svg}. They have to be: on Linux
 * JavaFX silently ignores window icons that are drawn at runtime with a scene snapshot.
 */
public final class AppIcon {

    private static final List<Integer> SIZES = List.of(16, 32, 48, 64, 128, 256);
    private static final String RESOURCE = "/com/chibichops/icons/chibichops-%d.png";

    private AppIcon() {
    }

    public static List<Image> images() {
        return SIZES.stream().map(AppIcon::load).toList();
    }

    private static Image load(int size) {
        String name = String.format(RESOURCE, size);
        try (InputStream data = Objects.requireNonNull(AppIcon.class.getResourceAsStream(name), name)) {
            return new Image(data);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
