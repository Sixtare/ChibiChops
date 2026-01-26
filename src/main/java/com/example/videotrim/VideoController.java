package com.example.videotrim;

import javafx.fxml.FXML;

import javafx.scene.control.ProgressBar;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.control.Slider;
import java.io.File;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.application.Platform;
import javafx.util.Duration;

import java.util.logging.Level;
import java.util.logging.Logger;

public class VideoController {
    // Mantém referência para evitar coleta de lixo do MediaPlayer
    private MediaPlayer mediaPlayer;

    private static final Logger LOGGER = Logger.getLogger(VideoController.class.getName());

    // Referência ao MediaView definido no FXML — necessário para mostrar o vídeo
    @FXML
    private MediaView mediaView;

    public void play(){
        //Plays videos if not loaded yet
        if(mediaPlayer == null){;
            playVideo();
        }

        //Pauses the video
        else if(mediaPlayer.getOnPaused() == null){
            mediaPlayer.play();
        }

    }

    public void pause(){
        if (mediaPlayer != null) {
            mediaPlayer.pause();
        }
    }

    @FXML
    private ProgressBar progressBar;
    public void setProgressBar(){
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
            Duration total = mediaPlayer.getTotalDuration();
            javafx.util.Duration current = mediaPlayer.getCurrentTime();
            if (total == null || total.isUnknown() || total.toMillis() <= 0) return 0.0;
            if (current == null || current.isUnknown()) return 0.0;
            return current.toMillis() / total.toMillis();
        }, mediaPlayer.currentTimeProperty(), mediaPlayer.totalDurationProperty());

        progressBar.progressProperty().bind(progressBinding);
    }

    @FXML
    private Slider volume;
    public void setVolume(){
        mediaPlayer.setVolume((volume.getValue() / 100));
    }

    public void playVideo(){
        // Use um caminho de arquivo convertido para URI; Media espera um URI (file:/...)
        String path = "C:\\Users\\Six\\Desktop\\Menes\\fag fag fag fag.mp4";
        File file = new File(path);
        if(!file.exists()){
            System.out.println("Arquivo de vídeo não encontrado: " + path);
            return;
        }

        String source = file.toURI().toString();
        System.out.println("Carregando mídia de: " + source);

        try{
            Media media = new Media(source);
            // Cria o player e não deixa que seja coletado
            mediaPlayer = new MediaPlayer(media);
            mediaPlayer.setVolume(0.2);
            volume.setValue(20);
            // Liga o MediaPlayer ao MediaView para renderizar o vídeo
            if(mediaView != null){
                System.out.println("mediaView encontrado. fitWidth=" + mediaView.getFitWidth() + ", fitHeight=" + mediaView.getFitHeight());
                // Forçar algumas propriedades que garantem exibição adequada
                mediaView.setPreserveRatio(true);
                mediaView.setSmooth(true);
                mediaView.setVisible(true);
                if(mediaView.getFitWidth() <= 0) mediaView.setFitWidth(1000);
                if(mediaView.getFitHeight() <= 0) mediaView.setFitHeight(500);
                mediaView.setMediaPlayer(mediaPlayer);
            } else {
                System.out.println("mediaView é nulo — verifique se o MediaView tem fx:id no FXML");
            }

            // Listeners para diagnosticar problemas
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

                // Quando o media estiver pronto, configure progress bar
                Platform.runLater(this::setProgressBar);
            });
            mediaPlayer.setAutoPlay(true);

        } catch (MediaException me){
            LOGGER.log(Level.SEVERE, "Falha ao criar Media", me);
        } catch (Exception e){
            LOGGER.log(Level.SEVERE, "Erro inesperado ao carregar o vídeo", e);
        }
    }
}
