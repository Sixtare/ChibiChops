package com.chibichops.ui;

import com.chibichops.ui.controls.Icon;
import com.chibichops.ui.controls.IconView;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.util.Duration;

import java.nio.file.Path;
import java.util.Locale;

/**
 * The progress shown over the video while exporting: percentage, bar and output file name.
 */
final class ExportOverlay {

    private static final String DONE_STYLE_CLASS = "done";
    private static final Duration FADE_TIME = Duration.millis(160);
    private static final Duration DONE_DISPLAY_TIME = Duration.seconds(1.2);

    private final Node root;
    private final IconView icon;
    private final Label title;
    private final Label percent;
    private final ProgressBar bar;
    private final Label fileName;

    ExportOverlay(Node root, IconView icon, Label title, Label percent, ProgressBar bar, Label fileName) {
        this.root = root;
        this.icon = icon;
        this.title = title;
        this.percent = percent;
        this.bar = bar;
        this.fileName = fileName;
    }

    void show(Path output) {
        root.getStyleClass().remove(DONE_STYLE_CLASS);
        icon.setIcon(Icon.SCISSORS);
        title.setText("RENDERING");
        fileName.setText(output.getFileName().toString());
        setProgress(0);
        root.setOpacity(0);
        root.setVisible(true);
        fade(1).play();
    }

    /** @param fraction export progress, from 0 to 1 */
    void setProgress(double fraction) {
        double clamped = Math.max(0, Math.min(1, fraction));
        bar.setProgress(clamped);
        percent.setText(String.format(Locale.ROOT, "%d%%", (int) Math.floor(clamped * 100)));
    }

    /** Shows the export as done for a moment, then hides the overlay and runs {@code afterwards}. */
    void complete(Runnable afterwards) {
        setProgress(1);
        icon.setIcon(Icon.CHECK);
        title.setText("DONE");
        root.getStyleClass().add(DONE_STYLE_CLASS);
        PauseTransition pause = new PauseTransition(DONE_DISPLAY_TIME);
        pause.setOnFinished(event -> {
            hide();
            afterwards.run();
        });
        pause.play();
    }

    void hide() {
        FadeTransition fade = fade(0);
        fade.setOnFinished(event -> root.setVisible(false));
        fade.play();
    }

    private FadeTransition fade(double to) {
        FadeTransition fade = new FadeTransition(FADE_TIME, root);
        fade.setToValue(to);
        return fade;
    }
}
