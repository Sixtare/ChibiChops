package com.chibichops;

import com.chibichops.domain.OutputPathResolver;
import com.chibichops.domain.SizeEstimator;
import com.chibichops.media.VideoExporter;
import com.chibichops.media.VideoProber;
import com.chibichops.media.ffmpeg.ExternalTools;
import com.chibichops.media.ffmpeg.FfmpegVideoExporter;
import com.chibichops.media.ffmpeg.FfmpegWaveformReader;
import com.chibichops.media.ffmpeg.FfprobeVideoProber;
import com.chibichops.media.ffmpeg.ToolNotFoundException;
import com.chibichops.platform.WindowThemer;
import com.chibichops.player.TrimPlayback;
import com.chibichops.player.VideoPlayer;
import com.chibichops.player.ffmpeg.FfmpegVideoPlayer;
import com.chibichops.ui.AppIcon;
import com.chibichops.ui.Dialogs;
import com.chibichops.ui.EditorModel;
import com.chibichops.ui.ExportPanelController;
import com.chibichops.ui.MainController;
import com.chibichops.ui.PlayerControlsController;
import com.chibichops.ui.QueuePanelController;
import com.chibichops.ui.Theme;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * The JavaFX application: builds the object graph and opens the main window.
 * <p>
 * This is the only place where concrete implementations are chosen; everything else depends on
 * interfaces, received through constructors.
 */
public final class ChibiChopsApp extends Application {

    private static final String TITLE = "ChibiChops";
    private static final String MAIN_VIEW = "/com/chibichops/ui/main-view.fxml";
    private static final double INITIAL_SCREEN_FRACTION = 0.8;
    private static final double MIN_WIDTH = 900;
    private static final double MIN_HEIGHT = 560;

    private ExecutorService background;
    private VideoPlayer player;

    @Override
    public void start(Stage stage) throws IOException {
        Theme.loadFonts();
        ExternalTools tools;
        try {
            tools = ExternalTools.locate();
        } catch (ToolNotFoundException e) {
            Dialogs.showError(null, "ChibiChops needs FFmpeg to work.",
                    "Not found: " + String.join(", ", e.missingTools()) + "\n\n"
                            + "Install FFmpeg and make sure ffmpeg and ffprobe are in your PATH,\n"
                            + "or point to them with the CHIBICHOPS_FFMPEG / CHIBICHOPS_FFPROBE environment variables.");
            Platform.exit();
            return;
        }

        background = Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task, "chibichops-worker");
            thread.setDaemon(true);
            return thread;
        });
        player = new FfmpegVideoPlayer(tools.ffmpeg());
        TrimPlayback playback = new TrimPlayback(player);
        EditorModel model = new EditorModel();
        VideoProber prober = new FfprobeVideoProber(tools.ffprobe());
        VideoExporter exporter = new FfmpegVideoExporter(tools.ffmpeg());

        Map<Class<?>, Supplier<Object>> controllers = Map.of(
                MainController.class, () -> new MainController(model, prober,
                        new FfmpegWaveformReader(tools.ffmpeg()), exporter, player, new OutputPathResolver(), background),
                PlayerControlsController.class, () -> new PlayerControlsController(model, playback, player),
                QueuePanelController.class, () -> new QueuePanelController(model),
                ExportPanelController.class, () -> new ExportPanelController(model, new SizeEstimator()));

        FXMLLoader loader = new FXMLLoader(ChibiChopsApp.class.getResource(MAIN_VIEW));
        loader.setControllerFactory(type -> {
            Supplier<Object> factory = controllers.get(type);
            if (factory == null) {
                throw new IllegalStateException("No controller registered for " + type.getName());
            }
            return factory.get();
        });
        Parent root = loader.load();

        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        stage.setTitle(TITLE);
        stage.getIcons().setAll(AppIcon.images());
        Scene scene = new Scene(root);
        Theme.apply(scene);
        stage.setScene(scene);
        stage.setWidth(screen.getWidth() * INITIAL_SCREEN_FRACTION);
        stage.setHeight(screen.getHeight() * INITIAL_SCREEN_FRACTION);
        stage.setMinWidth(MIN_WIDTH);
        stage.setMinHeight(MIN_HEIGHT);
        stage.show();

        WindowThemer.forCurrentPlatform().apply(stage);
    }

    @Override
    public void stop() throws InterruptedException {
        if (player != null) {
            player.close();
        }
        if (background != null) {
            // Interrupting a running export makes it stop FFmpeg and delete the incomplete file.
            background.shutdownNow();
            background.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
