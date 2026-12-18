package com.chibichops.ui;

import com.chibichops.ui.controls.Icon;
import com.chibichops.ui.controls.IconView;
import javafx.beans.binding.Bindings;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * A row of the queue: file name, length and cut, export status and a remove button.
 */
final class QueueCell extends ListCell<QueueItem> {

    private static final PseudoClass RUNNING = PseudoClass.getPseudoClass("running");
    private static final PseudoClass DONE = PseudoClass.getPseudoClass("done");
    private static final PseudoClass FAILED = PseudoClass.getPseudoClass("failed");

    private final Label name = new Label();
    private final Label details = new Label();
    private final Label status = new Label();
    private final Button remove = new Button();
    private final HBox row;

    QueueCell(Consumer<QueueItem> onRemove) {
        name.getStyleClass().add("queue-name");
        name.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        details.getStyleClass().add("queue-details");
        status.getStyleClass().add("queue-status");
        status.setMinWidth(Label.USE_PREF_SIZE);
        remove.getStyleClass().add("icon-button");
        remove.setGraphic(new IconView(Icon.CLOSE, 12));
        remove.setFocusTraversable(false);
        remove.setOnAction(event -> onRemove.accept(getItem()));

        VBox text = new VBox(2, name, details);
        text.setAlignment(Pos.CENTER_LEFT);
        // Lets long names be shortened instead of widening the row.
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        row = new HBox(8, text, status, remove);
        row.getStyleClass().add("queue-row");
        setPrefWidth(0);
    }

    @Override
    protected void updateItem(QueueItem item, boolean empty) {
        super.updateItem(item, empty);
        details.textProperty().unbind();
        status.textProperty().unbind();
        if (empty || item == null) {
            setGraphic(null);
            setTooltip(null);
            showState(null);
            return;
        }
        name.setText(item.video().file().getFileName().toString());
        details.textProperty().bind(Bindings.createStringBinding(() -> describeCut(item),
                item.trimStartMsProperty(), item.trimEndMsProperty()));
        status.textProperty().bind(Bindings.createStringBinding(() -> {
            showState(item);
            return describeStatus(item);
        }, item.statusProperty(), item.progressProperty()));
        setTooltip(tooltipFor(item));
        setGraphic(row);
    }

    /** Colors the row by status and keeps the tooltip with the latest message. */
    private void showState(QueueItem item) {
        QueueItem.Status current = item == null ? null : item.statusProperty().get();
        pseudoClassStateChanged(RUNNING, current == QueueItem.Status.RUNNING);
        pseudoClassStateChanged(DONE, current == QueueItem.Status.DONE);
        pseudoClassStateChanged(FAILED, current == QueueItem.Status.FAILED);
        if (item != null) {
            setTooltip(tooltipFor(item));
        }
    }

    private static Tooltip tooltipFor(QueueItem item) {
        String message = item.messageProperty().get();
        return new Tooltip(message.isEmpty() ? item.video().file().toString() : message);
    }

    private static String describeCut(QueueItem item) {
        if (!item.isTrimmed()) {
            return TimeFormatter.format(item.video().durationMs());
        }
        return "cut " + TimeFormatter.format(item.trimStartMsProperty().get())
                + " — " + TimeFormatter.format(item.trimEndMsProperty().get());
    }

    private static String describeStatus(QueueItem item) {
        return switch (item.statusProperty().get()) {
            case READY -> "";
            case RUNNING -> String.format(Locale.ROOT, "%d%%", (int) (item.progressProperty().get() * 100));
            case DONE -> "Done";
            case FAILED -> "Failed";
        };
    }
}
