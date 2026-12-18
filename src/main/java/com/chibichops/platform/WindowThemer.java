package com.chibichops.platform;

import javafx.stage.Stage;

import java.util.Locale;

/**
 * Gives native window decorations (such as the title bar) the dark look of the application.
 */
@FunctionalInterface
public interface WindowThemer {

    /** Makes the decorations of {@code stage}, which must already be showing, dark. */
    void apply(Stage stage);

    /** The themer for the running operating system; does nothing where decorations cannot be changed. */
    static WindowThemer forCurrentPlatform() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        return windows ? new WindowsWindowThemer() : stage -> { };
    }
}
