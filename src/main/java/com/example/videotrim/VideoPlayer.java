package com.example.videotrim;

import java.io.File;
import java.util.logging.Level;
import java.util.logging.Logger;

import javafx.application.Platform;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;

public class VideoPlayer {
    public static final Logger LOGGER = Logger.getLogger(VideoPlayer.class.getName());
    private final VideoController videoController;

    public VideoPlayer(VideoController videoController) {
        this.videoController = videoController;
    }

    public void playVideo(String path){
        File file = new File(path);
        if(!file.exists()){
            System.out.println("Video file not found: " + path);
            return;
        }

        String source = file.toURI().toString();
        System.out.println("Loading media from: " + source);

        try{
            Media media = new Media(source);
            videoController.mediaPlayer = new MediaPlayer(media);
            videoController.mediaPlayer.setVolume(0.2);
            videoController.volume.setValue(20);
            videoController.videoHasEnded = false;
            videoController.currentFilePath = path;

            videoController.mediaPlayer.onEndOfMediaProperty().set(()->{
                videoController.videoHasEnded = true;
                videoController.playButton.setText("🔁");
            });

            if(videoController.mediaView != null){
                System.out.println("videoController.mediaView found. fitWidth=" + videoController.mediaView.getFitWidth() + ", fitHeight=" + videoController.mediaView.getFitHeight());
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
                System.out.println("videoController.mediaView is null — check if videoController.mediaView has fx:id in FXML");
            }

            media.setOnError(() -> {
                LOGGER.log(Level.SEVERE, "Error in Media", media.getError());
            });
            videoController.mediaPlayer.setOnError(() -> {
                LOGGER.log(Level.SEVERE, "Error in MediaPlayer", videoController.mediaPlayer.getError());
            });
            videoController.mediaPlayer.setOnReady(() -> {
                System.out.println("MediaPlayer ready — duration: " + media.getDuration());
                System.out.println("Video width=" + media.getWidth() + ", height=" + media.getHeight());
                System.out.println("Metadata: " + media.getMetadata());

                Platform.runLater(videoController::setProgressBar);
            });
            //mediaPlayer.setAutoPlay(true);

            //videoController.playButtonIconHandler();

        } catch (MediaException me){
            LOGGER.log(Level.SEVERE, "Failed to create Media", me);
        } catch (Exception e){
            LOGGER.log(Level.SEVERE, "Unexpected error while loading video", e);
        }
    }
}
