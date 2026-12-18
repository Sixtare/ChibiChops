package com.chibichops.ui;

import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.List;
import java.util.Objects;

/**
 * The look of the application: the bundled fonts and the stylesheet.
 * <p>
 * The colors are defined in {@code app.css}; the few needed in code, for drawing, are repeated here.
 */
public final class Theme {

    public static final Color BACKGROUND = Color.web("#191919");
    public static final Color CARD = Color.web("#161616");
    public static final Color BORDER = Color.web("#262626");
    public static final Color ACCENT = Color.web("#ff2056");

    private static final System.Logger LOG = System.getLogger(Theme.class.getName());
    private static final String STYLESHEET = "/com/chibichops/styles/app.css";
    private static final String FONT_FOLDER = "/com/chibichops/fonts/";
    private static final List<String> FONTS = List.of(
            "Inter-Regular.ttf", "Inter-Medium.ttf", "Inter-SemiBold.ttf", "Inter-Bold.ttf",
            "JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf");

    private Theme() {
    }

    /** Registers the bundled fonts; call once, before the first scene is styled. */
    public static void loadFonts() {
        for (String font : FONTS) {
            try (InputStream data = Theme.class.getResourceAsStream(FONT_FOLDER + font)) {
                if (data == null || Font.loadFont(data, 12) == null) {
                    LOG.log(System.Logger.Level.WARNING, "Font {0} could not be loaded", font);
                }
            } catch (IOException e) {
                LOG.log(System.Logger.Level.WARNING, "Font " + font + " could not be loaded", e);
            }
        }
    }

    public static void apply(Scene scene) {
        scene.getStylesheets().add(stylesheet());
        scene.setFill(BACKGROUND);
    }

    public static void apply(DialogPane dialog) {
        dialog.getStylesheets().add(stylesheet());
    }

    private static String stylesheet() {
        URL url = Objects.requireNonNull(Theme.class.getResource(STYLESHEET), STYLESHEET);
        return url.toExternalForm();
    }
}
