package com.chibichops.ui;

import com.chibichops.domain.ExportRequest;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.OutputPathResolver;
import com.chibichops.domain.TimeRange;
import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.Waveform;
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
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Cursor;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.image.ImageView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.TransferMode;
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
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;

/**
 * Controller of {@code main-view.fxml}: the window layout, opening videos (file chooser or drag and
 * drop), measuring their waveform and running exports.
 * <p>
 * The editor panel and the export panel have their own controllers, included from their own FXML files.
 */
public final class MainController {

    private static final System.Logger LOG = System.getLogger(MainController.class.getName());
    private static final List<String> VIDEO_EXTENSIONS = List.of("mp4", "avi", "mkv", "mov", "flv", "wmv", "webm");
    /** Waveform resolution: enough for one bar every few pixels on any screen. */
    private static final int WAVEFORM_SLICES = 2048;
    private static final double VIDEO_CORNER_RADIUS = 12;
    private static final PseudoClass DROP_TARGET = PseudoClass.getPseudoClass("drop-target");

    private final EditorModel model;
    private final VideoProber prober;
    private final WaveformReader waveformReader;
    private final VideoExporter exporter;
    private final VideoPlayer player;
    private final OutputPathResolver outputPathResolver;
    private final Executor background;
    private ExportOverlay exportOverlay;
    private Task<Waveform> waveformTask;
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
    private Parent playerControls;
    @FXML
    private PlayerControlsController playerControlsController;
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
        this.exporter = Objects.requireNonNull(exporter, "exporter");
        this.player = Objects.requireNonNull(player, "player");
        this.outputPathResolver = Objects.requireNonNull(outputPathResolver, "outputPathResolver");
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
                renderProgressBar, renderFileLabel);
        exportPanelController.setOnExportRequested(this::startExport);

        emptyState.visibleProperty().bind(model.videoProperty().isNull());
        videoView.visibleProperty().bind(model.videoProperty().isNotNull());
        fileNameLabel.textProperty().bind(Bindings.createStringBinding(
                () -> model.video().map(video -> video.file().getFileName().toString()).orElse(""),
                model.videoProperty()));
        videoContainer.cursorProperty().bind(Bindings.when(model.videoProperty().isNull())
                .then(Cursor.HAND).otherwise(Cursor.DEFAULT));
        openButton.disableProperty().bind(model.busyProperty());
        playerControls.disableProperty().bind(model.busyProperty());
        exportPanel.disableProperty().bind(model.busyProperty());

        videoContainer.setOnDragOver(this::onDragOver);
        videoContainer.setOnDragExited(event -> videoContainer.pseudoClassStateChanged(DROP_TARGET, false));
        videoContainer.setOnDragDropped(this::onDragDropped);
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
        chooseVideoFile().ifPresent(this::openVideo);
    }

    @FXML
    private void onVideoAreaClicked() {
        if (model.video().isEmpty() && !model.isBusy()) {
            onOpenVideo();
        }
    }

    @FXML
    private void onScroll(ScrollEvent event) {
        if (model.video().isPresent() && !model.isBusy()) {
            playerControlsController.scrollVolume(event.getDeltaY());
        }
    }

    private void onDragOver(DragEvent event) {
        if (!model.isBusy() && droppedVideo(event.getDragboard()).isPresent()) {
            event.acceptTransferModes(TransferMode.COPY);
            videoContainer.pseudoClassStateChanged(DROP_TARGET, true);
        }
        event.consume();
    }

    private void onDragDropped(DragEvent event) {
        Optional<Path> video = model.isBusy() ? Optional.empty() : droppedVideo(event.getDragboard());
        video.ifPresent(this::openVideo);
        event.setDropCompleted(video.isPresent());
        videoContainer.pseudoClassStateChanged(DROP_TARGET, false);
        event.consume();
    }

    /** The first dropped file with a supported extension. */
    private static Optional<Path> droppedVideo(Dragboard dragboard) {
        if (!dragboard.hasFiles()) {
            return Optional.empty();
        }
        return dragboard.getFiles().stream()
                .filter(File::isFile)
                .filter(file -> VIDEO_EXTENSIONS.contains(extensionOf(file.getName())))
                .map(File::toPath)
                .findFirst();
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private Optional<Path> chooseVideoFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select Video File");
        List<String> patterns = new ArrayList<>();
        for (String extension : VIDEO_EXTENSIONS) {
            // File choosers are case-sensitive on Linux.
            patterns.add("*." + extension);
            patterns.add("*." + extension.toUpperCase(Locale.ROOT));
        }
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Video Files", patterns));
        chooser.setInitialDirectory(initialDirectory());

        File selected = chooser.showOpenDialog(window());
        return Optional.ofNullable(selected).map(File::toPath);
    }

    private File initialDirectory() {
        if (lastDirectory != null && lastDirectory.isDirectory()) {
            return lastDirectory;
        }
        Path home = Path.of(System.getProperty("user.home"));
        Path desktop = home.resolve("Desktop");
        return (Files.isDirectory(desktop) ? desktop : home).toFile();
    }

    private void openVideo(Path file) {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            lastDirectory = parent.toFile();
        }
        model.setBusy(true);
        Task<VideoInfo> probe = new Task<>() {
            @Override
            protected VideoInfo call() throws Exception {
                return prober.probe(file);
            }
        };
        probe.setOnSucceeded(event -> {
            model.setBusy(false);
            VideoInfo video = probe.getValue();
            LOG.log(System.Logger.Level.INFO, "Opened {0}", video);
            readWaveform(video);
            model.videoProperty().set(video);
            player.load(video);
        });
        probe.setOnFailed(event -> {
            model.setBusy(false);
            showFailure("Could not open the video.", probe.getException());
        });
        background.execute(probe);
    }

    /** Measures the audio of {@code video} in the background; the timeline shows it when done. */
    private void readWaveform(VideoInfo video) {
        if (waveformTask != null) {
            waveformTask.cancel(true);
        }
        model.waveformProperty().set(Waveform.empty());
        Task<Waveform> task = new Task<>() {
            @Override
            protected Waveform call() throws Exception {
                return waveformReader.read(video, WAVEFORM_SLICES);
            }
        };
        task.setOnSucceeded(event -> {
            if (model.video().filter(video::equals).isPresent()) {
                model.waveformProperty().set(task.getValue());
            }
        });
        // Not worth bothering the user: the timeline works without it.
        task.setOnFailed(event -> LOG.log(System.Logger.Level.WARNING, "Waveform unavailable", task.getException()));
        waveformTask = task;
        background.execute(task);
    }

    // ----- Exporting -----

    private void startExport(ExportSettings settings) {
        Optional<VideoInfo> video = model.video();
        Optional<TimeRange> range = model.trimRange();
        if (video.isEmpty() || range.isEmpty()) {
            return;
        }
        Path output = outputPathResolver.resolve(video.get(), range.get(), settings);
        ExportRequest request = new ExportRequest(video.get(), range.get(), settings, output);

        Task<Void> export = new Task<>() {
            @Override
            protected Void call() throws Exception {
                exporter.export(request, fraction -> updateProgress(fraction, 1.0));
                return null;
            }
        };
        export.progressProperty().addListener((obs, oldValue, progress) -> {
            if (progress.doubleValue() >= 0) {
                exportOverlay.setProgress(progress.doubleValue());
            }
        });
        export.setOnSucceeded(event -> {
            LOG.log(System.Logger.Level.INFO, "Exported {0}", output);
            exportPanelController.showLastExport(output);
            exportOverlay.complete(() -> model.setBusy(false));
        });
        export.setOnFailed(event -> {
            exportOverlay.hide();
            model.setBusy(false);
            showFailure("The export failed.", export.getException());
        });

        player.pause();
        model.setBusy(true);
        exportOverlay.show(output);
        background.execute(export);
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
