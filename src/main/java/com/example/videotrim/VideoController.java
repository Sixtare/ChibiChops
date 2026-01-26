package com.example.videotrim;

import javafx.fxml.FXML;

import javafx.scene.control.ProgressBar;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.control.Slider;
import java.io.File;

public class VideoController {
    // Mantém referência para evitar coleta de lixo do MediaPlayer
    private MediaPlayer mediaPlayer;

    // Referência ao MediaView definido no FXML — necessário para mostrar o vídeo
    @FXML
    private MediaView mediaView;

    public void play(){
        //Plays videos if not loaded yet
        if(mediaPlayer == null){
            playVideo();
        //Plays if the video is paused
        } else if(mediaPlayer.getOnPaused() == null){
            mediaPlayer.play();
        }
    }

    public void pause(){
        if (mediaPlayer != null) {
            mediaPlayer.pause();
            System.out.println(mediaPlayer.getTotalDuration());
        }
    }

    @FXML
    private ProgressBar progressBar;
    public void setProgressBar(){
        if(mediaPlayer != null){
            //progressBar.progressProperty().bind(mediaPlayer.totalDurationProperty());
        }
    }

    @FXML
    private Slider volume;
    public void setVolume(){
        mediaPlayer.setVolume((volume.getValue() / 100));
    }

    public void playVideo(){
        // Use um caminho de arquivo convertido para URI; Media espera um URI (file:/...)
        String path = "C:\\Users\\Six\\Desktop\\Menes\\abecedariop.mp4";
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
                System.out.println("Erro no Media: " + media.getError());
                if(media.getError() != null) media.getError().printStackTrace();
            });
            mediaPlayer.setOnError(() -> {
                System.out.println("Erro no MediaPlayer: " + mediaPlayer.getError());
                if(mediaPlayer.getError() != null) mediaPlayer.getError().printStackTrace();
            });
            mediaPlayer.setOnReady(() -> {
                System.out.println("MediaPlayer pronto — duração: " + media.getDuration());
                System.out.println("Video width=" + media.getWidth() + ", height=" + media.getHeight());
                System.out.println("Metadados: " + media.getMetadata());
            });
            mediaPlayer.setAutoPlay(true);
            setProgressBar();
        } catch (MediaException me){
            System.out.println("Falha ao criar Media: " + me.getMessage());
            me.printStackTrace();
        } catch (Exception e){
            System.out.println("Erro inesperado ao carregar o vídeo: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
