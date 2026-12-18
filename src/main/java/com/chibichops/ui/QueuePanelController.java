package com.chibichops.ui;

import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.Pane;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Controller of {@code queue-panel.fxml}: the list of queued videos, where one is selected for editing,
 * videos are added (button or drag and drop) and removed (one or all), and the details of the selected one.
 */
public final class QueuePanelController {

    private static final double ROW_HEIGHT = 46;
    private static final int VISIBLE_ROWS = 4;
    private static final String CAPTION = "VIDEOS";

    private final EditorModel model;
    private Runnable onAddRequested = () -> { };
    private Consumer<List<Path>> onFilesDropped = files -> { };

    @FXML
    private Pane root;
    @FXML
    private Label queueCaptionLabel;
    @FXML
    private Button addButton;
    @FXML
    private Button clearButton;
    @FXML
    private Label emptyQueueLabel;
    @FXML
    private ListView<QueueItem> queueList;
    @FXML
    private Label sourceDetailsLabel;

    public QueuePanelController(EditorModel model) {
        this.model = Objects.requireNonNull(model, "model");
    }

    /** Called when the user asks to choose more videos. */
    public void setOnAddRequested(Runnable handler) {
        onAddRequested = Objects.requireNonNull(handler, "handler");
    }

    /** Called with the video files dropped on the panel. */
    public void setOnFilesDropped(Consumer<List<Path>> handler) {
        onFilesDropped = Objects.requireNonNull(handler, "handler");
    }

    @FXML
    private void initialize() {
        queueList.setItems(model.queue());
        queueList.setFixedCellSize(ROW_HEIGHT);
        queueList.setCellFactory(list -> new QueueCell(model::remove));
        queueList.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, item) -> {
            if (item != null) {
                model.select(item);
            }
        });
        queueList.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.DELETE || event.getCode() == KeyCode.BACK_SPACE) {
                model.selected().ifPresent(model::remove);
            }
        });
        model.selectedProperty().addListener((obs, oldItem, item) -> showSelected(item));
        model.queue().addListener((ListChangeListener<QueueItem>) change -> {
            showSize();
            // The list moves its own selection when rows change; keep it on the edited video.
            model.selected().ifPresent(queueList.getSelectionModel()::select);
        });
        addButton.setTooltip(new Tooltip("Add videos to the list"));
        clearButton.setTooltip(new Tooltip("Remove all videos from the list (the files are not deleted)"));
        VideoFiles.acceptDrops(root, () -> !model.isBusy(), files -> onFilesDropped.accept(files));
        showSize();
        showSelected(null);
    }

    @FXML
    private void onAddVideos() {
        onAddRequested.run();
    }

    @FXML
    private void onClearVideos() {
        model.clearQueue();
    }

    private void showSize() {
        int size = model.queue().size();
        queueCaptionLabel.setText(size > 1 ? CAPTION + " · " + size : CAPTION);
        show(emptyQueueLabel, size == 0);
        show(clearButton, size > 0);
        show(queueList, size > 0);
        // Grows with the list, up to a few rows; then scrolls.
        double height = Math.min(size, VISIBLE_ROWS) * ROW_HEIGHT + 2;
        queueList.setMinHeight(height);
        queueList.setPrefHeight(height);
    }

    private void showSelected(QueueItem item) {
        if (item == null) {
            queueList.getSelectionModel().clearSelection();
        } else {
            queueList.getSelectionModel().select(item);
            queueList.scrollTo(Math.max(0, model.queue().indexOf(item) - VISIBLE_ROWS + 1));
        }
        sourceDetailsLabel.setText(item == null ? "" : SourceDescription.describe(item.video()));
        show(sourceDetailsLabel, item != null);
    }

    private static void show(Node node, boolean shown) {
        node.setVisible(shown);
        node.setManaged(shown);
    }
}
