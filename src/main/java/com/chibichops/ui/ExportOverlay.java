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
 * The progress shown over the video while exporting: which video of how many, the overall percentage and
 * bar, the output file name and a cancel button.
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
    private final Node cancelButton;
    private FadeTransition fading;
    private int total = 1;
    private int current;

    ExportOverlay(Node root, IconView icon, Label title, Label percent, ProgressBar bar, Label fileName,
                  Node cancelButton) {
        this.root = root;
        this.icon = icon;
        this.title = title;
        this.percent = percent;
        this.bar = bar;
        this.fileName = fileName;
        this.cancelButton = cancelButton;
    }

    /** Opens the overlay for an export of {@code videos} videos. */
    void show(int videos) {
        total = Math.max(1, videos);
        root.getStyleClass().remove(DONE_STYLE_CLASS);
        icon.setIcon(Icon.SCISSORS);
        cancelButton.setVisible(true);
        showJob(0, null);
        root.setOpacity(0);
        root.setVisible(true);
        fade(1, null);
    }

    /** @param index position of the video now being exported; {@code output} may be {@code null} */
    void showJob(int index, Path output) {
        current = index;
        title.setText(total > 1 ? "RENDERING " + (index + 1) + " / " + total : "RENDERING");
        fileName.setText(output == null ? "" : output.getFileName().toString());
        setProgress(0);
    }

    /** @param fraction progress of the current video, from 0 to 1; the whole export is what is shown */
    void setProgress(double fraction) {
        double overall = (current + Math.max(0, Math.min(1, fraction))) / total;
        bar.setProgress(overall);
        percent.setText(String.format(Locale.ROOT, "%d%%", (int) Math.floor(overall * 100)));
    }

    /** Shows the export as done for a moment, then hides the overlay and runs {@code afterwards}. */
    void complete(Runnable afterwards) {
        current = total - 1;
        setProgress(1);
        icon.setIcon(Icon.CHECK);
        title.setText("DONE");
        cancelButton.setVisible(false);
        root.getStyleClass().add(DONE_STYLE_CLASS);
        PauseTransition pause = new PauseTransition(DONE_DISPLAY_TIME);
        pause.setOnFinished(event -> {
            hide();
            afterwards.run();
        });
        pause.play();
    }

    void hide() {
        fade(0, () -> root.setVisible(false));
    }

    private void fade(double to, Runnable afterwards) {
        if (fading != null) {
            // A fade out still running would hide an overlay that was just reopened.
            fading.stop();
        }
        fading = new FadeTransition(FADE_TIME, root);
        fading.setToValue(to);
        if (afterwards != null) {
            fading.setOnFinished(event -> afterwards.run());
        }
        fading.play();
    }
}
