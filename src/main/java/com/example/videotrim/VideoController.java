package com.example.videotrim;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import java.io.File;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.Cursor;
import javafx.beans.binding.DoubleBinding;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.stage.Window;
import uk.co.caprica.vlcj.factory.MediaPlayerFactory;
import uk.co.caprica.vlcj.javafx.videosurface.ImageViewVideoSurface;
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter;
import uk.co.caprica.vlcj.player.base.State;
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

public class VideoController {
    private static final double TRIM_MIN_GAP = 0.01;

    // Removed: public MediaPlayer mediaPlayer;
    public String currentFilePath;
    private VideoTrim videoTrim;
    private int videoBitrate;
    private int motionData;

    // VLCj trim points (in milliseconds) replacing mediaPlayer.setStartTime/setStopTime
    public long trimStartMs = 0;
    public long trimStopMs  = 0;
    // Total duration of the loaded media in milliseconds
    public long totalDurationMs = 0;

    // Smooth progress interpolation: updated by VLCj timeChanged event
    private volatile long lastVlcTimeMs = 0;
    private volatile long lastVlcEventNano = 0;
    private volatile boolean vlcIsPlaying = false;

    public static final Logger LOGGER = Logger.getLogger(VideoController.class.getName());
    public boolean videoHasEnded;

    public void setVideoTrim(VideoTrim videoTrim) {
        this.videoTrim = videoTrim;
    }

    @FXML public Button playButton;
    @FXML public StackPane videoContainer;
    @FXML public BorderPane borderPane;

    public void updateCursorOnHover(MouseEvent event) {
        if (videoContainer == null) return;
        if (vlcjPlayer == null || currentFilePath == null) {
            videoContainer.setCursor(Cursor.HAND);
        } else {
            videoContainer.setCursor(Cursor.DEFAULT);
        }
    }

    public void play(){
        if (vlcjPlayer == null) return;

        if (vlcjPlayer.status().state() == State.PLAYING) {
            vlcjPlayer.controls().pause();
        }
        else if(vlcjPlayer.status().state() == State.PAUSED && videoHasEnded){
            videoHasEnded = false;
            vlcjPlayer.controls().setTime(trimStartMs);
            vlcjPlayer.controls().play();
        }
        else if(vlcjPlayer.status().state() == State.PAUSED){
            vlcjPlayer.controls().play();
        }
    }

    @FXML private ImageView vlcjContainer;
    MediaPlayerFactory factory = new MediaPlayerFactory();
    EmbeddedMediaPlayer vlcjPlayer = factory.mediaPlayers().newEmbeddedMediaPlayer();

    public void fileSelect(){
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select Video File");
        fileChooser.getExtensionFilters().add(new ExtensionFilter("Video Files", "*.mp4", "*.avi", "*.mkv", "*.mov", "*.flv", "*.wmv", "*.flac", "*.webm"));
        fileChooser.setInitialDirectory(new File(System.getProperty("user.home") + "\\Desktop"));

        File selectedFile = fileChooser.showOpenDialog(Window.getWindows().getFirst());

        if (selectedFile != null) {
            System.out.println("Selected file: " + selectedFile.getAbsolutePath());
            currentFilePath = selectedFile.getPath();

            getVideoBitrate(currentFilePath);
            setupControls();

            vlcjPlayer.videoSurface().set(new ImageViewVideoSurface(vlcjContainer));
            vlcjPlayer.media().play(currentFilePath);
            setupMediaViewBinding(vlcjContainer);

            // Wait briefly for VLC to parse duration, then finish setup
            new Thread(() -> {
                try { Thread.sleep(800); } catch (InterruptedException ignored) {}
                totalDurationMs = vlcjPlayer.media().info().duration();
                trimStartMs = 0;
                trimStopMs  = totalDurationMs;
                javafx.application.Platform.runLater(() -> {
                    setPoints();
                    setProgressBar();
                });

            }, "vlcj-init-thread").start();

        } else {
            System.out.println("File selection cancelled.");
        }
    }

    @FXML public ImageView imageSelectFile;
    @FXML public Button trimButton;

    @FXML
    public void initialize() {
        imageSelectFile.fitWidthProperty().bind(videoContainer.widthProperty());
        imageSelectFile.fitHeightProperty().bind(videoContainer.heightProperty());

        progressSlider.setSnapToTicks(false);
        progressSlider.setBlockIncrement(0.01);
        progressSlider.setMajorTickUnit(0.01);
        progressSlider.setMinorTickCount(0);

        // Feed interpolation fields from VLCj events (fires on VLC internal thread, not FX thread)
        vlcjPlayer.events().addMediaPlayerEventListener(new MediaPlayerEventAdapter() {
            @Override
            public void timeChanged(uk.co.caprica.vlcj.player.base.MediaPlayer mediaPlayer, long newTime) {
                lastVlcTimeMs    = newTime;
                lastVlcEventNano = System.nanoTime();
            }
            @Override
            public void playing(uk.co.caprica.vlcj.player.base.MediaPlayer mediaPlayer) {
                vlcIsPlaying     = true;
                lastVlcEventNano = System.nanoTime();
                Platform.runLater(() -> playButton.setText("⏸"));
            }
            @Override
            public void paused(uk.co.caprica.vlcj.player.base.MediaPlayer mediaPlayer) {
                vlcIsPlaying  = false;
                lastVlcTimeMs = mediaPlayer.status().time();
                Platform.runLater(() -> playButton.setText("▶"));
            }
            @Override
            public void stopped(uk.co.caprica.vlcj.player.base.MediaPlayer mediaPlayer) {
                vlcIsPlaying = false;
            }
            @Override
            public void finished(uk.co.caprica.vlcj.player.base.MediaPlayer mediaPlayer) {
                vlcIsPlaying = false;
            }
        });
    }

    private void setupControls() {
        // Stop any currently playing media
        if (currentFilePath != null) vlcjPlayer.controls().stop();

        imageSelectFile.setVisible(false);

        startPoint.setValue(startPoint.getMin());
        endPoint.setValue(endPoint.getMax());

        setupQualitySettings();

        videoHasEnded = false;
        playButton.setText("▶");

        playButton.setDisable(false);
        startPoint.setDisable(false);
        endPoint.setDisable(false);
        presetComboBox.setDisable(false);
        encoderComboBox.setDisable(false);
        trimButton.setDisable(false);
        progressSlider.setDisable(false);

        progressSlider.setValue(0);

        setupVideoBitrateControls();
    }


    @FXML public Slider videoBitrateSlider;
    @FXML public Spinner<Double> videoBitrateSpinner;

    private boolean isBitrateUpdating = false;
    private ChangeListener<Double> spinnerBitrateListener;
    private ChangeListener<Number> sliderBitrateListener;

    private void setupVideoBitrateControls(){
        if (spinnerBitrateListener != null)
            videoBitrateSpinner.valueProperty().removeListener(spinnerBitrateListener);
        if (sliderBitrateListener != null)
            videoBitrateSlider.valueProperty().removeListener(sliderBitrateListener);

        spinnerBitrateListener = (obs, oldVal, newVal) -> {
            if (isBitrateUpdating || newVal == null) return;
            isBitrateUpdating = true;
            double sliderPos = ((newVal - valueFactory.getMin()) / (valueFactory.getMax() - valueFactory.getMin())) * videoBitrateSlider.getMax();
            videoBitrateSlider.setValue(sliderPos);
            isBitrateUpdating = false;
        };

        sliderBitrateListener = (obs, oldVal, newVal) -> {
            if (isBitrateUpdating) return;
            isBitrateUpdating = true;
            double range = valueFactory.getMax() - valueFactory.getMin();
            double spinnerVal = valueFactory.getMin() + (newVal.doubleValue() / videoBitrateSlider.getMax()) * range;
            videoBitrateSpinner.getValueFactory().setValue(spinnerVal);
            isBitrateUpdating = false;
            estimatedSizeCalculation();
        };

        videoBitrateSpinner.valueProperty().addListener(spinnerBitrateListener);
        videoBitrateSlider.valueProperty().addListener(sliderBitrateListener);

        // Sync slider to current spinner value immediately
        double sliderPos = ((videoBitrateSpinner.getValue() - valueFactory.getMin()) / (valueFactory.getMax() - valueFactory.getMin())) * videoBitrateSlider.getMax();
        videoBitrateSlider.setValue(sliderPos);
    }

    private SpinnerValueFactory.DoubleSpinnerValueFactory valueFactory;
    private void setupQualitySettings(){
        String currentQualitySettings = labelQualitySettings.getText();
        double[] currentQualityValues = getSpinnerValues(currentQualitySettings);
        assert currentQualityValues != null;

        enum SpinnerType {
            MIN, MAX, START, DELTA
        }

        valueFactory = new SpinnerValueFactory.DoubleSpinnerValueFactory(
                currentQualityValues[SpinnerType.MIN.ordinal()],    // 0
                currentQualityValues[SpinnerType.MAX.ordinal()],    // 1
                currentQualityValues[SpinnerType.START.ordinal()],  // 2
                currentQualityValues[SpinnerType.DELTA.ordinal()]   // 3
        );

        videoBitrateSpinner.setValueFactory(valueFactory);
    }

    private double[] getSpinnerValues(String currentQualitySettings){
        double minValue, maxValue, startValue, deltaValue;

        switch (currentQualitySettings){
            case "Bitrate (Mbps):":
                minValue = 1.0;
                maxValue = (videoBitrate > 0) ? videoBitrate / 1000000.0 : 100.0; // fallback to 100 Mbps if bitrate unknown
                if (maxValue < minValue) maxValue = minValue;
                startValue = maxValue;
                deltaValue = 0.1;
                return new double[]{minValue, maxValue, startValue, deltaValue};
            case "CRF:":
                minValue = 18.0;
                maxValue = 28.0;
                startValue = 23.0;
                deltaValue = 1.0;
                return new double[]{minValue, maxValue, startValue, deltaValue};
            default:
                return null;
        }
    }

    private void getVideoBitrate(String filePath) {
        List<String> command = new ArrayList<>();
        command.add("ffprobe");
        command.add("-v");
        command.add("error");
        command.add("-select_streams");
        command.add("v:0");
        command.add("-show_entries");
        command.add("stream=bit_rate");
        command.add("-of");
        command.add("default=noprint_wrappers=1:nokey=1");
        command.add(filePath);

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        try{
            Process process = pb.start();
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(process.getInputStream()))) {

                    String line = reader.readLine();
                    if (line != null && !line.isEmpty()) {
                        try {
                            videoBitrate = Integer.parseInt(line.trim());
                            System.out.println("Video bitrate: " + videoBitrate + " bps");
                        } catch (NumberFormatException e) {
                            System.out.println("Could not parse bitrate: " + line);
                        }
                    }
                }
        }catch (IOException e) {
            System.out.println("Error executing ffprobe: " + e.getMessage());
        }
    }

    private void getMotionData(){
        //ffmpeg -i input.mp4 -vf "select='gt(scene,0.4)',showinfo" -f null - 2>&1 | findstr "pts_time:" | find /c ":"
        String command = "ffmpeg -i \"" + currentFilePath + "\" -vf \"select='gt(scene,0.4)',showinfo\" -f null - 2>&1 | findstr \"pts_time:\" | find /c \":\"";

        AtomicReference<String> result = new AtomicReference<>("");
        new Thread(() -> {
        try{

            ProcessBuilder pb = new ProcessBuilder("cmd", "/c", command);
            Process process = pb.start();
            result.set(new String(process.getInputStream().readAllBytes()));
        }catch (IOException e) {
            System.out.println("Error executing ffmpeg for scene change detection: " + e.getMessage());
        }
            String raw = result.get() == null ? "" : result.get().trim();
            if (raw.isEmpty()) {
                motionData = 1;
                return;
            }
            try {
                motionData = Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                System.out.println("Could not parse motion data: " + raw);
                motionData = 1;
            }
        }, "motion-data-thread").start();


    }

    private void estimatedSizeCalculation(){
        if (currentFilePath == null || totalDurationMs <= 0) return;

        double estimatedSizeMB;
        double totalDurationSec = totalDurationMs / 1000.0;

        double startDurationSec = Math.max(0.0, (startPoint.getValue() / 100.0) * totalDurationSec);
        double endDurationSec = Math.max(startDurationSec, (endPoint.getValue() / 100.0) * totalDurationSec);
        double durationSec = Math.max(0.001, endDurationSec - startDurationSec);

        if (labelQualitySettings.getText().equals("Bitrate (Mbps):")){
            estimatedSizeMB = (videoBitrateSpinner.getValue() * 1000000 * durationSec) / 8 / 1024 / 1024;
        } else {
            double reductionFactor;
            if (motionData == 0) {
                reductionFactor = 0.3;
            } else if (motionData == 1) {
                reductionFactor = 0.6;
            } else {
                reductionFactor = 0.8;
            }
            double crfCompressionRate = 8;
            double crfCompression = 1 - (videoBitrateSpinner.getValue() - valueFactory.getMin()) * crfCompressionRate / 100;
            estimatedSizeMB = (((videoBitrate * durationSec) / 8 / 1024 / 1024) * reductionFactor) * crfCompression;
        }

        javafx.application.Platform.runLater(() ->
            estimatedSize.setText(String.format("%.2f MB", estimatedSizeMB))
        );
    }

    @FXML private ProgressBar progressBar;
    @FXML private Slider progressSlider;

    public boolean isProgressListenerAttached = false;
    private AnimationTimer progressAnimationTimer;

    public void setProgressBar(){
        progressSlider.setMouseTransparent(true);

        if (currentFilePath == null) {
            progressBar.setProgress(0);
        } else {
            progressBar.setProgress(1);
        }

        if (progressBar.lookup(".bar") != null) {
            progressBarColor();
        }

        if (progressAnimationTimer != null) {
            progressAnimationTimer.stop();
        }

        progressAnimationTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (totalDurationMs <= 0) return;

                long displayMs;
                if (vlcIsPlaying && lastVlcEventNano > 0) {
                    // Interpolate: add wall-clock elapsed time since the last VLCj event
                    long elapsedMs = (now - lastVlcEventNano) / 1_000_000L;
                    displayMs = Math.min(lastVlcTimeMs + elapsedMs, totalDurationMs);
                } else {
                    displayMs = lastVlcTimeMs;
                }

                double progress = (double) displayMs / totalDurationMs;
                double newSliderValue = progress * 100;

                // Clamp to trim range
                newSliderValue = Math.max(startPoint.getValue(), Math.min(endPoint.getValue(), newSliderValue));

                // Pause at end-point (replaces the old recursive ChangeListener)
                if (newSliderValue >= endPoint.getValue() && vlcIsPlaying) {
                    vlcjPlayer.controls().pause();
                    videoHasEnded = true;
                }

                progressSlider.setValue(newSliderValue);
            }
        };
        progressAnimationTimer.start();
        isProgressListenerAttached = true;
    }

    public void stopProgressTimer() {
        if (progressAnimationTimer != null) {
            progressAnimationTimer.stop();
            progressAnimationTimer = null;
        }
        isProgressListenerAttached = false;
    }

    public void seekProgress(MouseEvent e){
        if (currentFilePath == null || progressBar == null) return;

        double dx = e.getX();
        double dwidth = progressBar.getWidth();
        double progression = dx / dwidth;
        long seekMs = (long) (progression * totalDurationMs);

        // Clamp to trim range
        seekMs = Math.max(trimStartMs, Math.min(trimStopMs, seekMs));

        lastVlcTimeMs    = seekMs;
        lastVlcEventNano = System.nanoTime();

        vlcjPlayer.controls().setTime(seekMs);

        // Also clamp the slider immediately so it doesn't visually jump outside trim bounds
        double clampedSlider = Math.max(startPoint.getValue(), Math.min(endPoint.getValue(), (double) seekMs / totalDurationMs * 100));
        progressSlider.setValue(clampedSlider);
    }

    @FXML private Slider startPoint;
    @FXML private Slider endPoint;
    private ChangeListener<Number> startPointListener;
    private ChangeListener<Number> endPointListener;

    public void addPointsListeners(Slider currentPoint){
        ChangeListener<Number> listener = (observableValue, oldValue, newValue) -> {
            double value = newValue.doubleValue();
            if (currentPoint == startPoint) {
                double maxStart = endPoint.getValue() - TRIM_MIN_GAP;
                if (value > maxStart) {
                    currentPoint.setValue(Math.max(currentPoint.getMin(), maxStart));
                    return;
                }
            } else if (currentPoint == endPoint) {
                double minEnd = startPoint.getValue() + TRIM_MIN_GAP;
                if (value < minEnd) {
                    currentPoint.setValue(Math.min(currentPoint.getMax(), minEnd));
                    return;
                }
            }

            estimatedSizeCalculation();
            progressBarColor();

            if (totalDurationMs <= 0) return;

            if (currentPoint == startPoint) {
                trimStartMs = (long) ((startPoint.getValue() / 100.0) * totalDurationMs);

                if (currentPoint.getValue() >= progressSlider.getValue()) {
                    progressSlider.setValue(currentPoint.getValue());
                    if (!isProgressListenerAttached) return;
                    stopProgressTimer();
                    System.out.println("Removed listener");
                }
            } else if (currentPoint == endPoint) {
                trimStopMs = (long) ((endPoint.getValue() / 100.0) * totalDurationMs);

                if (currentPoint.getValue() <= progressSlider.getValue()) {
                    progressSlider.setValue(currentPoint.getValue());
                    if (!isProgressListenerAttached) return;
                    stopProgressTimer();
                    System.out.println("Removed listener");
                }
            }
        };

        currentPoint.valueProperty().addListener(listener);
        if (currentPoint == startPoint) {
            startPointListener = listener;
        } else if (currentPoint == endPoint) {
            endPointListener = listener;
        }
    }

    public void setPoints(){
        if (currentFilePath == null) return;

        if (startPointListener != null) {
            startPoint.valueProperty().removeListener(startPointListener);
            startPointListener = null;
        }
        if (endPointListener != null) {
            endPoint.valueProperty().removeListener(endPointListener);
            endPointListener = null;
        }

        addPointsListeners(startPoint);
        startPoint.setOnMouseReleased(ev -> {
            if (!isProgressListenerAttached)
                setPointsBehaviour(startPoint);
        });

        addPointsListeners(endPoint);
        endPoint.setOnMouseReleased(ev -> {
            if (!isProgressListenerAttached) {
                setPointsBehaviour(endPoint);
            }else{
                vlcjPlayer.controls().play();
            }
        });
    }

    private void setPointsBehaviour(Slider currentPoint){
        if (totalDurationMs <= 0) return;
        long startSeekMs = (long) ((startPoint.getValue() / 100.0) * totalDurationMs);
        long endSeekMs = (long) ((endPoint.getValue() / 100.0) * totalDurationMs);
        long currentSeekMs = (long) ((progressSlider.getValue() / 100.0) * totalDurationMs);

        if (currentPoint == startPoint) {
            if (currentPoint.getValue() >= progressSlider.getValue()) {
                vlcjPlayer.controls().setTime(startSeekMs);
            } else {
                vlcjPlayer.controls().setTime(currentSeekMs);
                vlcjPlayer.controls().play();
            }
        } else if (currentPoint == endPoint) {
            if(currentPoint.getValue() <= progressSlider.getValue()) {
                vlcjPlayer.controls().setTime(endSeekMs);
                vlcjPlayer.controls().pause();
            }else if(videoHasEnded){
                vlcjPlayer.controls().play();
                videoHasEnded = false;
            }
        }

        if (isProgressListenerAttached) return;
        setProgressBar();
        System.out.println("Attached again");
    }

    @FXML Label estimatedSize;
    public void trimVideo(){
        videoTrim.videoTrimmer.trimVideo();
    }

    public void muteVideo(MouseEvent e){
        if (currentFilePath == null) return;
        vlcjPlayer.audio().mute();

        if (e.getSource() instanceof Label clickedLabel) {
            if (vlcjPlayer.audio().isMute()) {
                clickedLabel.setText("🔇");
            } else {
                clickedLabel.setText("🔊");
            }
        }
    }

    @FXML public Slider volume;
    public void setVolume(){
        if (currentFilePath == null) return;
        // VLCj volume is 0-200 (100 = normal)
        vlcjPlayer.audio().setVolume((int) volume.getValue());
    }

    public void scrollSetVolume(ScrollEvent e){
        if (currentFilePath == null) return;

        double delta = e.getDeltaY();
        int currentVolume = vlcjPlayer.audio().volume(); // 0-200
        int newVolume = (int) Math.max(0, Math.min(200, currentVolume + (delta > 0 ? 5 : -5)));
        vlcjPlayer.audio().setVolume(newVolume);
        volume.setValue(newVolume);
    }

    Label timeOnHover = new Label();
    public void hoverShowDuration(MouseEvent e){
        if (currentFilePath == null || totalDurationMs <= 0) return;

        timeOnHover.setStyle("-fx-background-color: rgba(0, 0, 0, 0.8); -fx-text-fill: white;" +
                "-fx-animated: fadeIn 0.2s ease-in-out; -fx-padding: 5px; -fx-border-radius: 5px; -fx-background-radius: 5px;");

        if (e.getSource() instanceof ProgressBar bar){
            Pane stackPane = (Pane) bar.getParent();

            if (!stackPane.getChildren().contains(timeOnHover))
                stackPane.getChildren().add(timeOnHover);

            double dx = e.getX();
            double dwidth = progressBar.getWidth();
            double progression = dx / dwidth;
            long milliseconds = (long) (progression * totalDurationMs);
            int seconds = (int) (milliseconds / 1000);
            timeOnHover.setText(String.format("%02d:%02d", seconds / 60, seconds % 60));

            timeOnHover.setTranslateX(e.getX() - bar.getWidth() / 2);
            timeOnHover.setTranslateY(progressBar.getTranslateY() - 25);
            timeOnHover.toFront();

            bar.setOnMouseExited(ev -> stackPane.getChildren().remove(timeOnHover));
        }
    }

    @FXML private Button buttonQualitySettings;
    @FXML public Label labelQualitySettings;
    public void changeQualitySettings(){
        String currentQualitySettings = labelQualitySettings.getText();
        labelQualitySettings.setText(getNextQualitySetting(currentQualitySettings));
        setupQualitySettings();
        setupVideoBitrateControls();
        estimatedSizeCalculation();
    }

    private String getNextQualitySetting(String current){
        switch (current){
           case "Bitrate (Mbps):":
               return "CRF:";
           case "CRF:":
               return "Bitrate (Mbps):";
            default:
                return "";
        }
    }

    public void setupMediaViewBinding(ImageView mediaView) {
        if (mediaView == null || mediaView.getScene() == null) return;

        if (mediaView.fitWidthProperty().isBound()) {
            mediaView.fitWidthProperty().unbind();
        }
        if (mediaView.fitHeightProperty().isBound()) {
            mediaView.fitHeightProperty().unbind();
        }

        DoubleBinding availableWidth = mediaView.getScene().getWindow().widthProperty().subtract(220); // Sidebar + margens
        DoubleBinding availableHeight = mediaView.getScene().getWindow().heightProperty().subtract(160); // Controles + margens

        mediaView.fitWidthProperty().bind(availableWidth);
        mediaView.fitHeightProperty().bind(availableHeight);

        System.out.println("MediaView binding configurado - Width: " + availableWidth.get() + ", Height: " + availableHeight.get());
    }

    public void testing(){
        //ffmpeg -i input.mp4 -vf "select='gt(scene,0.4)',showinfo" -f null - 2>&1 | findstr "pts_time:" | find /c ":"
        String command = "ffmpeg -i \"" + currentFilePath + "\" -vf \"select='gt(scene,0.4)',showinfo\" -f null - 2>&1 | findstr \"pts_time:\" | find /c \":\"";

        String result = "";
        ProcessBuilder pb = new ProcessBuilder("cmd", "/c", command);

        try{
            Process process = pb.start();
            result = new String(process.getInputStream().readAllBytes());
        }catch (IOException e) {
            System.out.println("Error executing ffmpeg for scene change detection: " + e.getMessage());
        }

        System.out.println(result);
    }

    @FXML public ComboBox<String> encoderComboBox;
    private ChangeListener<String> encoderChangeListener;
    public void setupEncoderChoiceBox(){
        if (encoderChangeListener != null) return;

        encoderChangeListener = (observable, oldValue, newValue) -> {
            if ("Original (copy)".equals(newValue)){
                buttonQualitySettings.setDisable(true);
                videoBitrateSpinner.setDisable(true);
                videoBitrateSlider.setDisable(true);
            }else{
                buttonQualitySettings.setDisable(false);
                videoBitrateSpinner.setDisable(false);
                videoBitrateSlider.setDisable(false);
            }
        };

        encoderComboBox.valueProperty().addListener(encoderChangeListener);

        ObservableList<String> items = FXCollections.observableArrayList(
                "Original (copy)",
                "H.265 (libx265)",
                "NVENC (hevc_nvenc)",
                "AMF (hevc_amf)",
                "QSV (hevc_qsv)"
        );
        encoderComboBox.setItems(items);
        encoderComboBox.getSelectionModel().selectFirst();

        // Cell factory para a lista dropdown
        encoderComboBox.setCellFactory(listView -> new ListCell<String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    setText(item);
                    setTooltip(new Tooltip(getTooltipText(item))); // Cria nova tooltip para cada célula
                }
            }
        });
        encoderComboBox.setButtonCell(new ListCell<String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    setText(item);
                    encoderComboBox.setTooltip(new Tooltip(getTooltipText(item))); // Tooltip para o item selecionado
                }
            }
        });
    }

    private String getTooltipText(String item) {
        switch (item) {
            case "Original (copy)":
                return "Copies the stream without re-encoding. Fastest, maintains original quality.";
            case "H.265 (libx265)":
                return "Software H.265/HEVC codec. High compression, slow encoding, works on any PC.";
            case "NVENC (hevc_nvenc)":
                return "NVIDIA hardware encoder. Fast, lower compression, requires NVIDIA GTX 900+ graphics card.";
            case "AMF (hevc_amf)":
                return "AMD hardware encoder. Fast, lower compression, requires AMD Radeon RX 400+ graphics card.";
            case "QSV (hevc_qsv)":
                return "Intel Quick Sync hardware encoder. Fast, lower compression, requires Intel CPU with iGPU.";
            default:
                return "";
        }
    }
    @FXML public ComboBox<String> presetComboBox;
    public void setupPresetChoiceBox(){
        ObservableList<String> items = FXCollections.observableArrayList(
                "Ultrafast",
                "Superfast",
                "Veryfast",
                "Faster",
                "Fast",
                "Medium",
                "Slow",
                "Slower",
                "Veryslow"
        );
        presetComboBox.setItems(items);
        presetComboBox.getSelectionModel().select("Medium");
        presetComboBox.setTooltip(new Tooltip("Encoding preset for libx265." +
                "Faster presets have lower compression efficiency, \n" +
                "while slower presets have better compression but take more time to encode. \n" +
                "This setting is ignored for hardware encoders."));
    }

    private void progressBarColor(){
        double trimPercentLeft = startPoint.getValue();
        double trimPercentRight = endPoint.getValue();

        progressBar.lookup(".bar").setStyle(
                "-fx-background-color: linear-gradient(to right, " +
                        "#FFCAD8 0%, " +
                        "#FFCAD8 " + trimPercentLeft + "%, " +
                        "#FF4D79 " + trimPercentLeft + "%, " +
                        "#FF4D79 " + trimPercentRight + "%, " +
                        "#FFCAD8 " + trimPercentRight + "%, " +
                        "#FFCAD8 100%)"
        );
    }
}
