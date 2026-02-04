package com.example.videotrim;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.awt.*;
import java.io.IOException;

public class VideoTrim extends Application {
    @Override
    public void start(Stage stage) throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(VideoTrim.class.getResource("video-trim.fxml"));

        Scene scene = new Scene(fxmlLoader.load());
        stage.setTitle("Video Trim Application");
        Image icon = new Image("/img/safabelha.png");
        stage.getIcons().add(icon);

        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        Rectangle screenRect = ge.getMaximumWindowBounds();
        int usableWidth = (int) screenRect.getWidth();
        int usableHeight = (int) screenRect.getHeight();
        stage.setWidth(usableWidth * 0.8);
        stage.setHeight(usableHeight);

        stage.setScene(scene);
        stage.show();

        // Aplica o tema do Windows (claro/escuro) na barra de título
        // Deve ser chamado APÓS stage.show() para o handle da janela existir
        WindowsThemeHelper.applySystemTheme(stage);
    }

}
