package com.example.videotrim;

import javafx.animation.AnimationTimer;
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
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.Cursor;
import javafx.beans.binding.DoubleBinding;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.stage.Window;
import javafx.util.Duration;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

public class VideoController {

    public MediaPlayer mediaPlayer;
    public String currentFilePath;
    private VideoTrim videoTrim;
    private int videoBitrate;
    private int motionData;

    public static final Logger LOGGER = Logger.getLogger(VideoController.class.getName());
    public boolean videoHasEnded;

    public void setVideoTrim(VideoTrim videoTrim) {
        this.videoTrim = videoTrim;
    }

    @FXML public MediaView mediaView;
    @FXML public Button playButton;
    @FXML public StackPane videoContainer;
    @FXML public BorderPane borderPane;

    public void updateCursorOnHover(MouseEvent event) {
        if (videoContainer == null) return;
        
        if (mediaPlayer == null) {
            videoContainer.setCursor(Cursor.HAND);
        } else {
            videoContainer.setCursor(Cursor.DEFAULT);
        }
    }
    
    public void play(){
        if (mediaPlayer == null) {
            return;
        }

        if (videoHasEnded) {
            mediaPlayer.seek(new Duration(mediaPlayer.getStartTime().toMillis()));
            videoHasEnded = false;
            playButton.setText("⏸");
        }
        //Unpauses the video
        else if (mediaPlayer.getStatus() == MediaPlayer.Status.PAUSED || mediaPlayer.getStatus() == MediaPlayer.Status.READY){
            mediaPlayer.play();
            playButton.setText("⏸");
        }
        //Pauses the video
        else if(mediaPlayer.getStatus() == MediaPlayer.Status.PLAYING){
            mediaPlayer.pause();
            playButton.setText("▶");
        }

    }

    public void fileSelect(){
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select Video File");
        fileChooser.getExtensionFilters().add(new ExtensionFilter("Video Files", "*.mp4"));
        fileChooser.setInitialDirectory(new File(System.getProperty("user.home") + "\\Desktop"));

        File selectedFile = fileChooser.showOpenDialog(Window.getWindows().getFirst());

        if (selectedFile != null) {
            System.out.println("Selected file: " + selectedFile.getAbsolutePath());
            String filePath = selectedFile.getPath();

            getVideoBitrate(filePath);
            setupControls();

            new VideoPlayer(this).playVideo(filePath);
            setPoints();
            getMotionData();

        } else {
            System.out.println("File selection cancelled.");
        }
    }

    public void captureFrame() {
        if (mediaPlayer == null || currentFilePath == null) {
            System.out.println("No video loaded.");
            return;
        }

        double currentTimeSeconds = mediaPlayer.getCurrentTime().toSeconds();
        File inputFile = new File(currentFilePath);
        String parent = inputFile.getParent();
        String inputFileName = inputFile.getName();

        // Remove file extension
        int dotIndex = inputFileName.lastIndexOf('.');
        String inputFileNameSanitized = (dotIndex > 0) ? inputFileName.substring(0, dotIndex) : inputFileName;
        
        int hours = (int) (currentTimeSeconds / 3600);
        int minutes = (int) ((currentTimeSeconds % 3600) / 60);
        int seconds = (int) (currentTimeSeconds % 60);
        int milliseconds = (int) ((currentTimeSeconds % 1) * 1000);
        
        // Format: OriginalFileName-hh.mm.ss.msmsms.jpg
        String timestamp = String.format("%02d.%02d.%02d.%03d", hours, minutes, seconds, milliseconds);
        String outputFileName = inputFileNameSanitized + "-" + timestamp + ".jpg";
        String outputPath;

        if (parent != null) 
            outputPath = parent + File.separator + outputFileName;
        else
            outputPath = outputFileName;
        
        new Thread(() -> {
            try {
                List<String> command = new ArrayList<>();
                command.add("ffmpeg");
                command.add("-nostdin");
                command.add("-ss");
                command.add(String.valueOf(currentTimeSeconds));
                command.add("-i");
                command.add(currentFilePath);
                command.add("-frames:v");
                command.add("1");
                command.add("-q:v");
                command.add("2");
                command.add(outputPath);
                
                ProcessBuilder pb = new ProcessBuilder(command);
                pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
                pb.redirectError(ProcessBuilder.Redirect.DISCARD);
                Process process = pb.start();
                
                if (process.waitFor() == 0) {
                    System.out.println("Frame captured: " + outputPath);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, "capture-frame-thread").start();
    }


    @FXML public ImageView imageSelectFile;
    @FXML public Button trimButton;
    @FXML public Button captureFrameButton;


    @FXML
    public void initialize() {
        // Bind the select-file image to the video container size so it never overflows
        imageSelectFile.fitWidthProperty().bind(videoContainer.widthProperty());
        imageSelectFile.fitHeightProperty().bind(videoContainer.heightProperty());

        // Ensure progressSlider moves smoothly (no snapping)
        progressSlider.setSnapToTicks(false);
        progressSlider.setBlockIncrement(0.01);
        progressSlider.setMajorTickUnit(0.01);
        progressSlider.setMinorTickCount(0);
    }

    private void setupControls() {
        if (mediaPlayer != null) mediaPlayer.dispose();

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
        captureFrameButton.setDisable(false);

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
                maxValue = videoBitrate / 1000000.0;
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
            motionData = Integer.parseInt(result.get().trim());
        }, "motion-data-thread").start();


    }

    private void estimatedSizeCalculation(){
        if (currentFilePath == null) return;

        double estimatedSizeMB;
        double durationSec = mediaPlayer.getTotalDuration().toSeconds();
        if (labelQualitySettings.getText().equals("Bitrate (Mbps):")){
            estimatedSizeMB = (videoBitrateSpinner.getValue() * 1000000 * durationSec) / 8 / 1024 / 1024;
        }else {
            double reductionFactor;
            if (motionData == 0) {
                reductionFactor = 0.3; // Stable footage
            } else if (motionData == 1) {
                reductionFactor = 0.6; // Moderate editing
            } else {
                reductionFactor = 0.8; // Heavy editing
            }
            double crfCompressionRate = 8; // Approximate compression rate from CRF 18 to 28
            double crfCompression = 1 - (videoBitrateSpinner.getValue() - valueFactory.getMin()) * crfCompressionRate / 100;

            estimatedSizeMB = (((videoBitrate * durationSec) / 8 / 1024 / 1024) * reductionFactor) * crfCompression;
        }

        javafx.application.Platform.runLater(() ->
            estimatedSize.setText(String.format("%.2f MB", estimatedSizeMB))
        );

    }

    @FXML private ProgressBar progressBar;
    @FXML private Slider progressSlider;

    public ChangeListener<Duration> progressListener;
    public boolean isProgressListenerAttached = false;

    private AnimationTimer progressAnimationTimer;

    public void setProgressBar(){
        progressSlider.setMouseTransparent(true);

        if (mediaPlayer == null) {
            progressBar.setProgress(0);
        } else {
            progressBar.setProgress(1);
        }

        if (progressBar.lookup(".bar") != null) {
            progressBarColor();
        }

        // Stop any previous timer
        if (progressAnimationTimer != null) {
            progressAnimationTimer.stop();
        }

        progressAnimationTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (mediaPlayer == null) return;
                if (mediaPlayer.getMedia() == null) return;
                Duration total = mediaPlayer.getMedia().durationProperty().get();
                if (total == null || total.isUnknown() || total.isIndefinite()) return;
                double totalMillis = total.toMillis();
                if (totalMillis <= 0) return;
                double currentMillis = mediaPlayer.getCurrentTime().toMillis();
                double progress = currentMillis / totalMillis;
                progressSlider.setValue(progress * 100);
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
        if (mediaPlayer == null) return;
        if (progressBar == null) return;

        double dx = e.getX();
        double dwidth = progressBar.getWidth();
        double progression = (dx / dwidth);
        int milliseconds = (int) (progression * mediaPlayer.getMedia().durationProperty().getValue().toMillis());
        Duration duration = new Duration(milliseconds);
        mediaPlayer.seek(duration);
    }

    @FXML private Slider startPoint;
    @FXML private Slider endPoint;
    public void addPointsListeners(Slider currentPoint){
        currentPoint.valueProperty().addListener(((observableValue, oldValue, newValue) ->{
            estimatedSizeCalculation();
            progressBarColor();

            float totalMillis = (float) mediaPlayer.getMedia().durationProperty().getValue().toMillis();
            Duration currentPointDuration = new Duration((totalMillis * (currentPoint.getValue() / 100)));

            if (currentPoint == startPoint) {
                mediaPlayer.setStartTime(currentPointDuration);

                if (currentPoint.getValue() >= progressSlider.getValue()) {
                    progressSlider.setValue(currentPoint.getValue());

                    if (!isProgressListenerAttached) return;
                    stopProgressTimer();
                    System.out.println("Removed listener");
                }
            }
            else if (currentPoint == endPoint) {
                mediaPlayer.setStopTime(currentPointDuration);

                if (currentPoint.getValue() <= progressSlider.getValue()) {
                    progressSlider.setValue(currentPoint.getValue());

                    if (!isProgressListenerAttached) return;
                    stopProgressTimer();
                    System.out.println("Removed listener");
                }
            }
        }));
    }

    public void setPoints(){
        if (mediaPlayer == null) return;

        addPointsListeners(startPoint);
        startPoint.setOnMouseReleased(ev -> {
            if (!isProgressListenerAttached)
                setPointsBehaviour(startPoint);
        });

        addPointsListeners(endPoint);
        endPoint.setOnMouseReleased(ev -> {
            if (endPoint.getValue() >= progressSlider.getValue()) {
                if (videoHasEnded){
                    setPointsBehaviour(endPoint);
                }
            }
        });
    }

    private void setPointsBehaviour(Slider currentPoint){
        float totalMillis = (float) mediaPlayer.getMedia().durationProperty().getValue().toMillis();
        Duration startDuration = new Duration((totalMillis * (startPoint.getValue() / 100)));
        double seekTime = ((progressSlider.getValue() * totalMillis) / 100);

        if (currentPoint == startPoint) {
            if (currentPoint.getValue() >= progressSlider.getValue()) {
                mediaPlayer.seek(new Duration(startDuration.toMillis()));
            }else{
                mediaPlayer.seek(new Duration(seekTime));
                mediaPlayer.play();
            }
        }
        else if (currentPoint == endPoint) {
            mediaPlayer.seek(new Duration(seekTime));
            videoHasEnded = false;
            playButton.setText("⏸");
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
        if (mediaPlayer == null) return;
        mediaPlayer.setMute(!mediaPlayer.isMute());

        if (e.getSource() instanceof Label clickedLabel) {
            if (mediaPlayer.isMute()) {
                clickedLabel.setText("🔇");
            } else {
                clickedLabel.setText("🔊");
            }
        }
    }

    @FXML public Slider volume;
    public void setVolume(){
        if (mediaPlayer == null) return;
        mediaPlayer.setVolume((volume.getValue() / 100));
    }

    public void scrollSetVolume(ScrollEvent e){
        if (mediaPlayer == null) return;

        double delta = e.getDeltaY();
        double currentVolume = mediaPlayer.getVolume() * 100;
        double newVolume = currentVolume + (delta > 0 ? 5 : -5);
        newVolume = Math.max(0, Math.min(100, newVolume));

        mediaPlayer.setVolume(newVolume / 100);
        volume.setValue(newVolume);
    }

    Label timeOnHover = new Label();
    public void hoverShowDuration(MouseEvent e){
        if (mediaPlayer == null) return;

        timeOnHover.setStyle("-fx-background-color: rgba(0, 0, 0, 0.8); -fx-text-fill: white;" +
                "-fx-animated: fadeIn 0.2s ease-in-out; -fx-padding: 5px; -fx-border-radius: 5px; -fx-background-radius: 5px;");

        if (e.getSource() instanceof ProgressBar bar){
            Pane stackPane = (Pane) bar.getParent();

            if (!stackPane.getChildren().contains(timeOnHover))
                stackPane.getChildren().add(timeOnHover);

            double dx = e.getX();
            double dwidth = progressBar.getWidth();
            double progression = (dx / dwidth);
            int milliseconds = (int) (progression * mediaPlayer.getMedia().durationProperty().getValue().toMillis());
            int seconds = milliseconds / 1000;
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

    public void setupMediaViewBinding() {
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
            if (newValue.equals("Original (copy)")){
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
