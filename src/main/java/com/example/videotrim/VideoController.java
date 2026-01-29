package com.example.videotrim;

import javafx.fxml.FXML;
import java.io.File;
import javafx.scene.control.Button;
import javafx.scene.control.ProgressBar;
import javafx.scene.input.MouseEvent;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.control.Slider;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.application.Platform;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.stage.Window;
import javafx.util.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;

public class VideoController {
    private MediaPlayer mediaPlayer;

    private static final Logger LOGGER = Logger.getLogger(VideoController.class.getName());
    private boolean videoHasEnded;

    @FXML
    private MediaView mediaView;

    @FXML
    private Button playButton;

    public void play(){
        if(mediaPlayer == null){;
            return;
        }
        else if (videoHasEnded) {
            mediaPlayer.seek(new Duration(mediaPlayer.getStartTime().toMillis()));
            videoHasEnded = false;
        }
        //Unpauses the video
        else if (mediaPlayer.getStatus() == MediaPlayer.Status.PAUSED) {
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
            playVideo(filePath);

        } else {
            System.out.println("File selection cancelled.");
        }

    }

    @FXML
    private ProgressBar progressBar;
    private void setProgressBar(){
        // Proteções contra NPE e unbind anterior
        if (progressBar == null) return;
        if (mediaPlayer == null) {
            progressBar.setProgress(0);
            return;
        }

        if (progressBar.progressProperty().isBound()) {
            progressBar.progressProperty().unbind();
        }

        DoubleBinding progressBinding = Bindings.createDoubleBinding(() -> {
            Duration total = mediaPlayer.getMedia().durationProperty().getValue();
            Duration current = mediaPlayer.getCurrentTime();

            if (total == null || total.isUnknown() || total.toMillis() <= 0) return 0.0;
            if (current == null || current.isUnknown()) return 0.0;

            return current.toMillis() / total.toMillis();
        }, mediaPlayer.currentTimeProperty(), mediaPlayer.totalDurationProperty());

        progressBar.progressProperty().bind(progressBinding);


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
            float totalMillis = (float) mediaPlayer.getMedia().durationProperty().getValue().toMillis();
            Duration startDuration = new Duration((totalMillis * (startPoint.getValue() / 100)));

            mediaPlayer.setStartTime(startDuration);
            mediaPlayer.seek(mediaPlayer.getStartTime());

            System.out.println("Changed start time ");
            System.out.println("Start time " + (float) mediaPlayer.getStartTime().toMillis());
            System.out.println("Total duration " + mediaPlayer.getTotalDuration().toMillis());
            System.out.println("Total true value " + mediaPlayer.getMedia().durationProperty().getValue());
        }));
        endPoint.valueProperty().addListener(((observableValue, oldValue, newValue) ->{
            float totalMillis = (float) mediaPlayer.getMedia().durationProperty().getValue().toMillis();
            Duration endDuration = new Duration((totalMillis * (endPoint.getValue() / 100)));

            mediaPlayer.setStopTime(endDuration);
        }));

    }


    @FXML
    private Slider volume;
    public void setVolume(){
        if (mediaPlayer == null) return;
        mediaPlayer.setVolume((volume.getValue() / 100));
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

            mediaPlayer.onEndOfMediaProperty().set(()->{
                videoHasEnded = true;
                System.out.println("Video ended");
            });

            if(mediaView != null){
                System.out.println("mediaView encontrado. fitWidth=" + mediaView.getFitWidth() + ", fitHeight=" + mediaView.getFitHeight());
                mediaView.setPreserveRatio(true);
                mediaView.setSmooth(true);
                mediaView.setVisible(true);
                if(mediaView.getFitWidth() <= 0) mediaView.setFitWidth(1000);
                if(mediaView.getFitHeight() <= 0) mediaView.setFitHeight(500);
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
            mediaPlayer.setAutoPlay(true);

            playButtonIconHandler();

        } catch (MediaException me){
            LOGGER.log(Level.SEVERE, "Falha ao criar Media", me);
        } catch (Exception e){
            LOGGER.log(Level.SEVERE, "Erro inesperado ao carregar o vídeo", e);
        }
    }
}
