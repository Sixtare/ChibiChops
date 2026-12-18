package com.chibichops.ui;

import com.chibichops.domain.ExportJob;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.OutputPathResolver;
import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.Waveform;
import com.chibichops.media.BatchExporter;
import com.chibichops.media.ExportException;
import com.chibichops.media.MediaException;
import com.chibichops.media.VideoExporter;
import com.chibichops.media.VideoProber;
import com.chibichops.media.WaveformReader;
import com.chibichops.player.PlayerListener;
import com.chibichops.player.VideoPlayer;
import com.chibichops.ui.controls.IconView;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Cursor;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.image.ImageView;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;

/**
 * Controller of {@code main-view.fxml}: the window layout, opening videos (file chooser or drag and
 * drop), measuring their waveform and exporting the queue.
 * <p>
 * Opening from the header or dropping on the video area replaces the queue; adding from the queue panel
 * appends to it.
 * <p>
 * The editor, queue and export panels have their own controllers, included from their own FXML files.
 */
public final class MainController {

    private static final System.Logger LOG = System.getLogger(MainController.class.getName());
    /** Waveform resolution: enough for one bar every few pixels on any screen. */
    private static final int WAVEFORM_SLICES = 2048;
    private static final double VIDEO_CORNER_RADIUS = 12;

    private final EditorModel model;
    private final VideoProber prober;
    private final WaveformReader waveformReader;
    private final BatchExporter batchExporter;
    private final VideoPlayer player;
    private final Executor background;
    private ExportOverlay exportOverlay;
    private Task<Waveform> waveformTask;
    private Task<Void> exportTask;
    private File lastDirectory;

    @FXML
    private Pane header;
    @FXML
    private Label fileNameLabel;
    @FXML
    private Button openButton;
    @FXML
    private StackPane videoContainer;
    @FXML
    private ImageView videoView;
    @FXML
    private Pane emptyState;
    @FXML
    private Pane renderOverlay;
    @FXML
    private IconView renderIcon;
    @FXML
    private Label renderTitleLabel;
    @FXML
    private Label renderPercentLabel;
    @FXML
    private ProgressBar renderProgressBar;
    @FXML
    private Label renderFileLabel;
    @FXML
    private Button cancelExportButton;
    @FXML
    private Parent playerControls;
    @FXML
    private PlayerControlsController playerControlsController;
    @FXML
    private Parent queuePanel;
    @FXML
    private QueuePanelController queuePanelController;
    @FXML
    private Parent exportPanel;
    @FXML
    private ExportPanelController exportPanelController;

    public MainController(EditorModel model,
                          VideoProber prober,
                          WaveformReader waveformReader,
                          VideoExporter exporter,
                          VideoPlayer player,
                          OutputPathResolver outputPathResolver,
                          Executor background) {
        this.model = Objects.requireNonNull(model, "model");
        this.prober = Objects.requireNonNull(prober, "prober");
        this.waveformReader = Objects.requireNonNull(waveformReader, "waveformReader");
        this.batchExporter = new BatchExporter(exporter, outputPathResolver);
        this.player = Objects.requireNonNull(player, "player");
        this.background = Objects.requireNonNull(background, "background");
    }

    @FXML
    private void initialize() {
        player.attachVideoSurface(videoView);
        player.addListener(new PlayerListener() {
            @Override
            public void onError(String message, String details) {
                // Player events come from the animation pulse, where modal dialogs are not allowed.
                Platform.runLater(() -> Dialogs.showError(window(), message, details));
            }
        });
        fitVideoToContainer();
        roundVideoCorners();
        exportOverlay = new ExportOverlay(renderOverlay, renderIcon, renderTitleLabel, renderPercentLabel,
                renderProgressBar, renderFileLabel, cancelExportButton);
        exportPanelController.setOnExportRequested(this::startExport);
        queuePanelController.setOnAddRequested(() -> openVideos(chooseVideoFiles("Add Videos"), false));
        queuePanelController.setOnFilesDropped(files -> openVideos(files, false));
        model.selectedProperty().addListener((obs, oldItem, item) -> readWaveform(item));

        emptyState.visibleProperty().bind(model.videoProperty().isNull());
        videoView.visibleProperty().bind(model.videoProperty().isNotNull());
        fileNameLabel.textProperty().bind(Bindings.createStringBinding(this::describeSelection,
                model.selectedProperty(), model.queue()));
        videoContainer.cursorProperty().bind(Bindings.when(model.videoProperty().isNull())
                .then(Cursor.HAND).otherwise(Cursor.DEFAULT));
        openButton.disableProperty().bind(model.busyProperty());
        playerControls.disableProperty().bind(model.busyProperty());
        queuePanel.disableProperty().bind(model.busyProperty());
        exportPanel.disableProperty().bind(model.busyProperty());

        VideoFiles.acceptDrops(videoContainer, () -> !model.isBusy(), files -> openVideos(files, true));
    }

    /** The selected file name, with its position when there are several. */
    private String describeSelection() {
        return model.selected().map(item -> {
            String name = item.video().file().getFileName().toString();
            int size = model.queue().size();
            return size > 1 ? (model.queue().indexOf(item) + 1) + "/" + size + " · " + name : name;
        }).orElse("");
    }

    /**
     * Makes the video fill the video area, keeping its aspect ratio. The area has an explicit minimum size
     * (in the FXML): computed from the fitted video, it would never let the window shrink again.
     */
    private void fitVideoToContainer() {
        videoView.fitWidthProperty().bind(Bindings.createDoubleBinding(
                () -> Math.max(0, videoContainer.getWidth() - videoContainer.snappedLeftInset()
                        - videoContainer.snappedRightInset()),
                videoContainer.widthProperty(), videoContainer.paddingProperty()));
        videoView.fitHeightProperty().bind(Bindings.createDoubleBinding(
                () -> Math.max(0, videoContainer.getHeight() - videoContainer.snappedTopInset()
                        - videoContainer.snappedBottomInset()),
                videoContainer.heightProperty(), videoContainer.paddingProperty()));
    }

    private void roundVideoCorners() {
        Rectangle clip = new Rectangle();
        clip.setArcWidth(VIDEO_CORNER_RADIUS * 2);
        clip.setArcHeight(VIDEO_CORNER_RADIUS * 2);
        clip.widthProperty().bind(videoContainer.widthProperty());
        clip.heightProperty().bind(videoContainer.heightProperty());
        videoContainer.setClip(clip);
    }

    // ----- Opening videos -----

    @FXML
    private void onOpenVideo() {
        openVideos(chooseVideoFiles("Open Videos"), true);
    }

    @FXML
    private void onVideoAreaClicked() {
        if (model.video().isEmpty() && !model.isBusy()) {
            onOpenVideo();
        }
    }

    /** Scrolling over the sidebar is for its lists only: it must not reach the volume. */
    @FXML
    private void onSidebarScroll(ScrollEvent event) {
        event.consume();
    }

    /** Scrolling anywhere else in the window changes the volume. */
    @FXML
    private void onScroll(ScrollEvent event) {
        if (model.video().isPresent() && !model.isBusy()) {
            playerControlsController.scrollVolume(event.getDeltaY());
        }
    }

    private List<Path> chooseVideoFiles(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(VideoFiles.chooserFilter());
        chooser.setInitialDirectory(initialDirectory());

        List<File> selected = chooser.showOpenMultipleDialog(window());
        return selected == null ? List.of() : selected.stream().map(File::toPath).toList();
    }

    private File initialDirectory() {
        if (lastDirectory != null && lastDirectory.isDirectory()) {
            return lastDirectory;
        }
        Path home = Path.of(System.getProperty("user.home"));
        Path desktop = home.resolve("Desktop");
        return (Files.isDirectory(desktop) ? desktop : home).toFile();
    }

    /** What could be read from a set of files, and what could not. */
    private record Probed(List<VideoInfo> videos, List<String> failures) {
    }

    /** Analyzes {@code files} and puts the readable ones in the queue, replacing it or appending. */
    private void openVideos(List<Path> files, boolean replace) {
        if (files.isEmpty() || model.isBusy()) {
            return;
        }
        Path parent = files.getFirst().toAbsolutePath().getParent();
        if (parent != null) {
            lastDirectory = parent.toFile();
        }
        model.setBusy(true);
        Task<Probed> probe = new Task<>() {
            @Override
            protected Probed call() {
                List<VideoInfo> videos = new ArrayList<>();
                List<String> failures = new ArrayList<>();
                for (Path file : files) {
                    try {
                        videos.add(prober.probe(file));
                    } catch (MediaException e) {
                        LOG.log(System.Logger.Level.WARNING, "Could not open " + file, e);
                        failures.add(describeFailure(file, e));
                    }
                }
                return new Probed(videos, failures);
            }
        };
        probe.setOnSucceeded(event -> {
            model.setBusy(false);
            Probed result = probe.getValue();
            result.videos().forEach(video -> LOG.log(System.Logger.Level.INFO, "Opened {0}", video));
            if (replace) {
                model.replaceQueue(result.videos());
            } else {
                model.addToQueue(result.videos());
            }
            if (!result.failures().isEmpty()) {
                String message = files.size() == 1 ? "Could not open the video."
                        : "Could not open " + result.failures().size() + " of " + files.size() + " files.";
                Dialogs.showError(window(), message, String.join("\n\n", result.failures()));
            }
        });
        probe.setOnFailed(event -> {
            model.setBusy(false);
            showFailure("Could not open the videos.", probe.getException());
        });
        background.execute(probe);
    }

    private static String describeFailure(Path file, MediaException error) {
        String details = error.details().isBlank() ? "" : "\n" + error.details();
        return file.getFileName() + ": " + error.getMessage() + details;
    }

    /** Measures the audio of {@code item} in the background, once; the timeline shows it when done. */
    private void readWaveform(QueueItem item) {
        if (waveformTask != null) {
            waveformTask.cancel(true);
            waveformTask = null;
        }
        if (item == null || !item.waveformProperty().get().isEmpty()) {
            return;
        }
        Task<Waveform> task = new Task<>() {
            @Override
            protected Waveform call() throws Exception {
                return waveformReader.read(item.video(), WAVEFORM_SLICES);
            }
        };
        task.setOnSucceeded(event -> item.waveformProperty().set(task.getValue()));
        // Not worth bothering the user: the timeline works without it.
        task.setOnFailed(event -> LOG.log(System.Logger.Level.WARNING, "Waveform unavailable", task.getException()));
        waveformTask = task;
        background.execute(task);
    }

    // ----- Exporting -----

    private void startExport(ExportSettings settings) {
        List<QueueItem> items = List.copyOf(model.queue());
        if (items.isEmpty()) {
            return;
        }
        Optional<Path> folder = Optional.ofNullable(model.outputFolderProperty().get());
        if (folder.isPresent() && !Files.isDirectory(folder.get())) {
            Dialogs.showError(window(), "The output folder does not exist.", folder.get().toString());
            return;
        }
        List<ExportJob> jobs = items.stream().map(item -> new ExportJob(item.video(), item.range())).toList();
        items.forEach(item -> item.setStatus(QueueItem.Status.READY, ""));

        List<Path> saved = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                batchExporter.export(jobs, settings, folder, new BatchExporter.Listener() {
                    @Override
                    public void onStarted(int index, Path output) {
                        onUiThread(() -> {
                            items.get(index).progressProperty().set(0);
                            items.get(index).setStatus(QueueItem.Status.RUNNING, "");
                            exportOverlay.showJob(index, output);
                        });
                    }

                    @Override
                    public void onProgress(int index, double fraction) {
                        onUiThread(() -> {
                            items.get(index).progressProperty().set(fraction);
                            exportOverlay.setProgress(fraction);
                        });
                    }

                    @Override
                    public void onSucceeded(int index, Path output) {
                        onUiThread(() -> {
                            LOG.log(System.Logger.Level.INFO, "Exported {0}", output);
                            saved.add(output);
                            items.get(index).setStatus(QueueItem.Status.DONE, "Saved as " + output);
                        });
                    }

                    @Override
                    public void onFailed(int index, ExportException error) {
                        onUiThread(() -> {
                            QueueItem item = items.get(index);
                            LOG.log(System.Logger.Level.ERROR, "Export failed: " + item.video().file(), error);
                            failures.add(describeFailure(item.video().file(), error));
                            item.setStatus(QueueItem.Status.FAILED, error.getMessage());
                        });
                    }
                });
                return null;
            }

            /** Events still queued when the export is cancelled are dropped. */
            private void onUiThread(Runnable update) {
                Platform.runLater(() -> {
                    if (!isCancelled()) {
                        update.run();
                    }
                });
            }
        };
        task.setOnSucceeded(event -> finishExport(items.size(), saved, failures));
        task.setOnCancelled(event -> {
            items.stream()
                    .filter(item -> item.statusProperty().get() == QueueItem.Status.RUNNING)
                    .forEach(item -> item.setStatus(QueueItem.Status.READY, ""));
            exportOverlay.hide();
            model.setBusy(false);
        });
        task.setOnFailed(event -> {
            exportOverlay.hide();
            model.setBusy(false);
            showFailure("The export failed.", task.getException());
        });

        exportTask = task;
        player.pause();
        model.setBusy(true);
        exportOverlay.show(items.size());
        background.execute(task);
    }

    private void finishExport(int total, List<Path> saved, List<String> failures) {
        if (!saved.isEmpty()) {
            exportPanelController.showLastExport(saved);
        }
        Runnable reportFailures = () -> {
            model.setBusy(false);
            if (!failures.isEmpty()) {
                String message = total == 1 ? "The export failed."
                        : failures.size() + " of " + total + " exports failed.";
                Dialogs.showError(window(), message, String.join("\n\n", failures));
            }
        };
        if (saved.isEmpty()) {
            exportOverlay.hide();
            reportFailures.run();
        } else {
            // Deferred: a modal dialog cannot be opened from an animation's event handler.
            exportOverlay.complete(() -> Platform.runLater(reportFailures));
        }
    }

    @FXML
    private void onCancelExport() {
        if (exportTask != null) {
            exportTask.cancel(true);
        }
    }

    private void showFailure(String fallbackMessage, Throwable error) {
        LOG.log(System.Logger.Level.ERROR, fallbackMessage, error);
        if (error instanceof MediaException mediaError) {
            Dialogs.showError(window(), mediaError.getMessage(), mediaError.details());
        } else {
            Dialogs.showError(window(), fallbackMessage, String.valueOf(error));
        }
    }

    private Window window() {
        return videoContainer.getScene() == null ? null : videoContainer.getScene().getWindow();
    }
}
