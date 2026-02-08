package com.example.videotrim;

import javafx.application.Platform;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import java.io.File;
import java.util.logging.Level;
import java.util.logging.Logger;

public class VideoPlayer {
    public static final Logger LOGGER = Logger.getLogger(VideoPlayer.class.getName());
    private final VideoController videoController;

    public VideoPlayer(VideoController videoController) {
        this.videoController = videoController;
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
            videoController.mediaPlayer = new MediaPlayer(media);
            videoController.mediaPlayer.setVolume(0.2);
            videoController.volume.setValue(20);
            videoController.videoHasEnded = false;
            videoController.currentFilePath = path;

            videoController.mediaPlayer.onEndOfMediaProperty().set(()->{
                videoController.videoHasEnded = true;
                System.out.println("Video ended");
            });

            if(videoController.mediaView != null){
                System.out.println("videoController.mediaView encontrado. fitWidth=" + videoController.mediaView.getFitWidth() + ", fitHeight=" + videoController.mediaView.getFitHeight());
                videoController.mediaView.setPreserveRatio(true);
                videoController.mediaView.setSmooth(true);
                videoController.mediaView.setVisible(true);

                Platform.runLater(() -> {
                    if (videoController.mediaView.getScene() != null && videoController.mediaView.getScene().getWindow() != null) {
                        videoController.setupMediaViewBinding();
                    } else {
                        videoController.mediaView.sceneProperty().addListener((obs, oldScene, newScene) -> {
                            if (newScene != null && newScene.getWindow() != null) {
                                videoController.setupMediaViewBinding();
                            }
                        });
                    }
                });

                videoController.mediaView.setMediaPlayer(videoController.mediaPlayer);
            } else {
                System.out.println("videoController.mediaView é nulo — verifique se o videoController.mediaView tem fx:id no FXML");
            }

            media.setOnError(() -> {
                LOGGER.log(Level.SEVERE, "Erro no Media", media.getError());
            });
            videoController.mediaPlayer.setOnError(() -> {
                LOGGER.log(Level.SEVERE, "Erro no MediaPlayer", videoController.mediaPlayer.getError());
            });
            videoController.mediaPlayer.setOnReady(() -> {
                System.out.println("MediaPlayer pronto — duração: " + media.getDuration());
                System.out.println("Video width=" + media.getWidth() + ", height=" + media.getHeight());
                System.out.println("Metadados: " + media.getMetadata());

                Platform.runLater(videoController::setProgressBar);
            });
            //mediaPlayer.setAutoPlay(true);

            videoController.playButtonIconHandler();

        } catch (MediaException me){
            LOGGER.log(Level.SEVERE, "Falha ao criar Media", me);
        } catch (Exception e){
            LOGGER.log(Level.SEVERE, "Erro inesperado ao carregar o vídeo", e);
        }
    }
}
