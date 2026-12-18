package com.chibichops.ui;

import javafx.scene.control.Alert;
import javafx.scene.control.TextArea;
import javafx.stage.Window;

/**
 * Standard message dialogs.
 */
public final class Dialogs {

    private Dialogs() {
    }

    /**
     * Shows an error and waits for the user to close it.
     *
     * @param owner   window the dialog belongs to, or {@code null}
     * @param message what went wrong, for the user
     * @param details technical output, shown in an expandable area when not blank
     */
    public static void showError(Window owner, String message, String details) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(owner);
        alert.setTitle("ChibiChops");
        alert.setHeaderText(message);
        alert.setContentText(null);
        alert.setGraphic(null);
        Theme.apply(alert.getDialogPane());
        if (details != null && !details.isBlank()) {
            TextArea area = new TextArea(details);
            area.setEditable(false);
            area.setWrapText(true);
            area.setPrefRowCount(10);
            alert.getDialogPane().setExpandableContent(area);
        }
        alert.showAndWait();
    }
}
