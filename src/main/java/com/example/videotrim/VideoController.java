package com.example.videotrim;

import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import java.io.File;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Pane;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.beans.binding.DoubleBinding;
import javafx.application.Platform;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.stage.Window;
import javafx.util.Duration;
import org.bytedeco.ffmpeg.global.avcodec;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.Frame;

import java.util.logging.Level;
import java.util.logging.Logger;

public class VideoController {
    public MediaPlayer mediaPlayer;
    private String currentFilePath;

    private static final Logger LOGGER = Logger.getLogger(VideoController.class.getName());
    private boolean videoHasEnded;

    @FXML private MediaView mediaView;
    @FXML private Button playButton;

    public void play(){
        if (mediaPlayer == null) return;
        System.out.println(mediaPlayer.getStatus());
        if (videoHasEnded) {
            mediaPlayer.seek(new Duration(mediaPlayer.getStartTime().toMillis()));
            videoHasEnded = false;
        }
        //Unpauses the video
        else if (mediaPlayer.getStatus() == MediaPlayer.Status.PAUSED || mediaPlayer.getStatus() == MediaPlayer.Status.READY){
            mediaPlayer.play();
        }
        //Pauses the video
        else if(mediaPlayer.getStatus() == MediaPlayer.Status.PLAYING){
            mediaPlayer.pause();
        }

    }

    private void playButtonIconHandler(){
        mediaPlayer.statusProperty().addListener((observableValue, oldValue, newValue) -> {

            System.out.printf(mediaPlayer.getStatus().toString());

            switch (mediaPlayer.getStatus()){
                case PLAYING:
                    playButton.setText("⏸");
                    break;
                case PAUSED:
                    playButton.setText("▶");
                    break;
                default:
                    playButton.setText("▶");
                    break;

        }
    });

    }

    public void fileSelect(){
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select Video File");
        fileChooser.getExtensionFilters().add(new ExtensionFilter("Video Files", "*.mp4"));
        fileChooser.setInitialDirectory(new File("C:\\Users\\Six\\Desktop"));

        File selectedFile = fileChooser.showOpenDialog(Window.getWindows().getFirst());

        if (selectedFile != null) {
            System.out.println("Selected file: " + selectedFile.getAbsolutePath());
            String filePath = selectedFile.getPath();

            setupControls(selectedFile);
            playVideo(filePath);
            setPoints();

        } else {
            System.out.println("File selection cancelled.");
        }

    }
    @FXML private Slider videoBitrateSlider;
    @FXML private Spinner<Double> videoBitrateSpinner;
    private void setupControls(File filePath) {
        if (mediaPlayer != null) mediaPlayer.dispose();

        startPoint.setValue(startPoint.getMin());
        endPoint.setValue(endPoint.getMax());

        videoHasEnded = false;

        try (FFmpegFrameGrabber grabber = new FFmpegFrameGrabber(filePath)){
            grabber.start();
            int videoBitrate = grabber.getVideoBitrate() / 10000000; // em Mbps
            double scale = Math.pow(10, 2);
            double originalBitrateRounded = Math.round(videoBitrate * scale) / scale;
            System.out.println("Bitrate" + videoBitrate);

            videoBitrateSlider.setMax(originalBitrateRounded);
            videoBitrateSlider.setValue(originalBitrateRounded);

            SpinnerValueFactory<Double> possibleValues =
                    new SpinnerValueFactory.DoubleSpinnerValueFactory(0, originalBitrateRounded, originalBitrateRounded);
            videoBitrateSpinner.setValueFactory(possibleValues);

            videoBitrateSpinner.valueProperty().addListener((obs, oldValue, newValue) -> {;
                videoBitrateSlider.setValue(newValue);
            });

            videoBitrateSlider.valueProperty().addListener((obs, oldValue, newValue) -> {;
                videoBitrateSpinner.getValueFactory().setValue((double) newValue);

                estimatedSizeCalculation();
            });
            grabber.stop();

        } catch (Exception e){
            LOGGER.log(Level.SEVERE, "Erro ao resetar controles", e);
        }

    }

    private void estimatedSizeCalculation(){
        double durationSec =  mediaPlayer.getTotalDuration().toMillis() / 1000.0;
        double totalBitrateBps = (videoBitrateSlider.getValue() * 10000000) + 48000;
        double fileSize = (totalBitrateBps * durationSec) / 8.0 / (1024 * 1024); // em MB
        estimatedSize.setText(String.format("%.2f MB", fileSize));
    }

    @FXML private ProgressBar progressBar;
    @FXML private Slider progressSlider;
    public ChangeListener<Duration> progressListener;
    public boolean isProgressListenerAttached = false;
    private void setProgressBar(){
        progressSlider.setMouseTransparent(true);

        if (mediaPlayer == null) {
            progressBar.setProgress(0);
        }else
            progressBar.setProgress(1);

        if (progressBar.lookup(".bar") != null) {
            progressBarColor();
        }

        progressListener = (obs, oldTime, newTime) -> {
            double progress = newTime.toMillis() / mediaPlayer.getMedia().durationProperty().get().toMillis();
            progressSlider.setValue(progress * 100);
        };

        mediaPlayer.currentTimeProperty().addListener(progressListener);
        isProgressListenerAttached = true;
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
    public void setPoints(){
        if (mediaPlayer == null) return;

        startPoint.valueProperty().addListener(((observableValue, oldValue, newValue) ->{
            estimatedSizeCalculation();
            progressBarColor();

            float totalMillis = (float) mediaPlayer.getMedia().durationProperty().getValue().toMillis();
            Duration startDuration = new Duration((totalMillis * (startPoint.getValue() / 100)));
            mediaPlayer.setStartTime(startDuration);

            if (startPoint.getValue() >= progressSlider.getValue()) {
                progressSlider.setValue(startPoint.getValue());

                if (!isProgressListenerAttached) return;
                mediaPlayer.currentTimeProperty().removeListener(progressListener);
                isProgressListenerAttached = false;
                System.out.println("Removed listener");
            }

            startPoint.setOnMouseReleased(ev -> {

                if (isProgressListenerAttached) return;
                mediaPlayer.currentTimeProperty().addListener(progressListener);
                mediaPlayer.seek(new Duration(startDuration.toMillis() + 100));
                isProgressListenerAttached = true;
                System.out.println("Attached again");
            });

        }));
        endPoint.valueProperty().addListener(((observableValue, oldValue, newValue) ->{
            estimatedSizeCalculation();
            progressBarColor();
            
            float totalMillis = (float) mediaPlayer.getMedia().durationProperty().getValue().toMillis();
            Duration endDuration = new Duration((totalMillis * (endPoint.getValue() / 100)));
            mediaPlayer.setStopTime(endDuration);

            if (endPoint.getValue() <= (progressSlider.getValue())) {
                progressSlider.setValue(endPoint.getValue());

                if (!isProgressListenerAttached) return;
                mediaPlayer.currentTimeProperty().removeListener(progressListener);
                isProgressListenerAttached = false;
                System.out.println("Removed listener");
            }

            endPoint.setOnMouseReleased(ev -> {

                if (isProgressListenerAttached) return;
                mediaPlayer.currentTimeProperty().addListener(progressListener);
                mediaPlayer.seek(new Duration(endDuration.toMillis() + 100));
                isProgressListenerAttached = true;
                System.out.println("Attached again");
            });
        }));

    }

    @FXML Label estimatedSize;
    public void trimVideo(){
        if (currentFilePath == null || currentFilePath.isEmpty()){
            LOGGER.warning("Nenhum vídeo carregado para trimar.");
            return;
        }
        if (mediaPlayer == null) {
            LOGGER.warning("MediaPlayer não inicializado.");
            return;
        }

        long startMs = (long) mediaPlayer.getStartTime().toMillis();

        Duration stopDuration = mediaPlayer.getStopTime();
        long stopMs;
        if (stopDuration == null || stopDuration.isUnknown() || stopDuration.toMillis() <= 0) {
            if (mediaPlayer.getMedia() != null && mediaPlayer.getMedia().getDuration() != null) {
                stopMs = (long) mediaPlayer.getMedia().getDuration().toMillis();
            } else {
                LOGGER.warning("Stop time desconhecido e duração da mídia indisponível.");
                return;
            }
        } else {
            stopMs = (long) stopDuration.toMillis();
        }

        if (stopMs <= startMs) {
            LOGGER.warning("Stop time é menor ou igual ao start time. Nada a cortar.");
            return;
        }

        File inFile = new File(currentFilePath);
        if (!inFile.exists()){
            LOGGER.warning("Arquivo de entrada não existe: " + currentFilePath);
            return;
        }

        String parent = inFile.getParent();
        String name = inFile.getName();
        String baseName = name;
        int dot = name.lastIndexOf('.');
        if (dot > 0) baseName = name.substring(0, dot);
        String outName = baseName + "-trimmed-" + startMs + "-" + stopMs + ".mp4";
        String outPath = (parent != null ? parent + File.separator : "") + outName;

        LOGGER.info("Iniciando trim: " + currentFilePath + " -> " + outPath + " (" + startMs + " ms -> " + stopMs + " ms)");

        // Executa o processo de trimming em uma thread de fundo para não bloquear a UI
        new Thread(() -> {
            try (FFmpegFrameGrabber grabber = new FFmpegFrameGrabber(currentFilePath)) {
                grabber.start();
                grabber.setTimestamp(startMs * 1000);

                int imageWidth = grabber.getImageWidth();
                int imageHeight = grabber.getImageHeight();
                double frameRate = grabber.getFrameRate() > 0 ? grabber.getFrameRate() : 30.0;
                int audioChannels = grabber.getAudioChannels();
                int sampleRate = grabber.getSampleRate();

                int videoBitrateUser = (int) (videoBitrateSlider.getValue() * 10000000);
                int videoBitrate = videoBitrateUser > 0 ? videoBitrateUser : grabber.getVideoBitrate();
                System.out.println("Bitrate do vídeo user: "+ videoBitrateUser);
                System.out.println("Bitrate do vídeo final: "+ videoBitrate);

                try(FFmpegFrameRecorder recorder = new FFmpegFrameRecorder(outPath, imageWidth, imageHeight, audioChannels)) {
                    recorder.setFormat("mp4");
                    recorder.setVideoCodec(avcodec.AV_CODEC_ID_H264);
                    recorder.setPixelFormat(avutil.AV_PIX_FMT_YUV420P);
                    recorder.setVideoCodecName("libx265");
                    recorder.setVideoBitrate(videoBitrate);
                    recorder.setVideoOption("crf", "23");
                    recorder.setVideoOption("preset", "medium");
                    recorder.setVideoOption("maxrate", String.valueOf(videoBitrate));
                    recorder.setVideoOption("bufsize", String.valueOf(videoBitrate * 2));

                    if (audioChannels > 0) recorder.setAudioCodecName("aac");
                    recorder.setFrameRate(frameRate);
                    if (sampleRate > 0) recorder.setSampleRate(sampleRate);
                    recorder.setAudioChannels(audioChannels);
                    recorder.start();

                    long endTs = stopMs * 1000;
                    Frame frame;
                    while (true) {
                        frame = grabber.grab();
                        if (frame == null) break;
                        long ts = grabber.getTimestamp();
                        if (ts > endTs) break;
                        recorder.record(frame);
                    }

                    LOGGER.info("Trim completo, arquivo gerado: " + outPath);
                }
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Falha ao cortar vídeo", ex);
            }
        }, "trim-thread").start();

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

    @FXML private Slider volume;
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

    public void playVideo(String path){
        File file = new File(path);
        if(!file.exists()){
            System.out.println("Arquivo de vídeo não encontrado: " + path);
            return;
        }

        String source = file.toURI().toString();
        System.out.println("Carregando mídia de: " + source);

        try{
            Media media = new Media(source);
            mediaPlayer = new MediaPlayer(media);
            mediaPlayer.setVolume(0.2);
            volume.setValue(20);
            videoHasEnded = false;
            currentFilePath = path;

            mediaPlayer.onEndOfMediaProperty().set(()->{
                videoHasEnded = true;
                System.out.println("Video ended");
            });

            if(mediaView != null){
                System.out.println("mediaView encontrado. fitWidth=" + mediaView.getFitWidth() + ", fitHeight=" + mediaView.getFitHeight());
                mediaView.setPreserveRatio(true);
                mediaView.setSmooth(true);
                mediaView.setVisible(true);

                Platform.runLater(() -> {
                    if (mediaView.getScene() != null && mediaView.getScene().getWindow() != null) {
                        setupMediaViewBinding();
                    } else {
                        mediaView.sceneProperty().addListener((obs, oldScene, newScene) -> {
                            if (newScene != null && newScene.getWindow() != null) {
                                setupMediaViewBinding();
                            }
                        });
                    }
                });

                mediaView.setMediaPlayer(mediaPlayer);
            } else {
                System.out.println("mediaView é nulo — verifique se o MediaView tem fx:id no FXML");
            }

            media.setOnError(() -> {
                LOGGER.log(Level.SEVERE, "Erro no Media", media.getError());
            });
            mediaPlayer.setOnError(() -> {
                LOGGER.log(Level.SEVERE, "Erro no MediaPlayer", mediaPlayer.getError());
            });
            mediaPlayer.setOnReady(() -> {
                System.out.println("MediaPlayer pronto — duração: " + media.getDuration());
                System.out.println("Video width=" + media.getWidth() + ", height=" + media.getHeight());
                System.out.println("Metadados: " + media.getMetadata());

                Platform.runLater(this::setProgressBar);
            });
            //mediaPlayer.setAutoPlay(true);

            playButtonIconHandler();

        } catch (MediaException me){
            LOGGER.log(Level.SEVERE, "Falha ao criar Media", me);
        } catch (Exception e){
            LOGGER.log(Level.SEVERE, "Erro inesperado ao carregar o vídeo", e);
        }
    }

    private void setupMediaViewBinding() {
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

    private void progressBarColor(){
        double trimPercentLeft = startPoint.getValue();
        double trimPercentRight = endPoint.getValue();

        progressBar.lookup(".bar").setStyle(
                "-fx-background-color: linear-gradient(to right, " +
                        "#cccccc 0%, " +
                        "#cccccc " + trimPercentLeft + "%, " +      // Cinza termina no startPoint
                        "#0096C9 " + trimPercentLeft + "%, " +      // Azul começa no startPoint (mudança brusca)
                        "#0096C9 " + trimPercentRight + "%, " +      // Azul termina no endPoint
                        "#cccccc " + trimPercentRight + "%, " +      // Cinza começa no endPoint (mudança brusca)
                        "#cccccc 100%)"
        );
    }
}
