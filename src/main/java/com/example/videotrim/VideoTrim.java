package com.example.videotrim;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.awt.*;
import java.io.IOException;

public class VideoTrim extends Application {
    public Stage encoderStage;
    public VideoTrimmer videoTrimmer;

    @Override
    public void start(Stage stage) throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(VideoTrim.class.getResource("video-trim.fxml"));

        Scene scene = new Scene(fxmlLoader.load());

        // Pass VideoTrim instance to controller
        VideoController controller = fxmlLoader.getController();
        controller.setVideoTrim(this);

        // Create VideoTrimmer and set as controller for encoding.fxml
        videoTrimmer = new VideoTrimmer(controller, this);

        stage.setTitle("ChibiChops");
        Image icon = new Image("img/ewajis_icon_zoomed_256.png");
        stage.getIcons().add(icon);

        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        Rectangle screenRect = ge.getMaximumWindowBounds();
        int usableWidth = (int) screenRect.getWidth();
        int usableHeight = (int) screenRect.getHeight();
        stage.setWidth(usableWidth * 0.8);
        stage.setHeight(usableHeight * 0.8);
        stage.setScene(scene);
        stage.show();

        WindowsThemeHelper.applySystemTheme(stage);

        controller.setupEncoderChoiceBox();
        controller.setupPresetChoiceBox();

    }

}
