package com.chibichops.ui.controls;

import javafx.scene.Node;
import javafx.scene.control.Slider;

import java.util.Locale;

/**
 * Colors the part of a horizontal slider's track before the thumb, which JavaFX sliders do not do.
 */
public final class SliderFill {

    private static final String EMPTY_COLOR = "#2a2a2a";

    private SliderFill() {
    }

    /** Keeps the track of {@code slider} filled with {@code color} (a CSS color) up to its value. */
    public static void install(Slider slider, String color) {
        Runnable update = () -> {
            Node track = slider.lookup(".track");
            if (track == null) {
                return;
            }
            double range = slider.getMax() - slider.getMin();
            double percent = range > 0 ? 100 * (slider.getValue() - slider.getMin()) / range : 0;
            track.setStyle(String.format(Locale.ROOT,
                    "-fx-background-color: linear-gradient(to right, %1$s 0%%, %1$s %3$.3f%%, %2$s %3$.3f%%, %2$s 100%%);",
                    color, EMPTY_COLOR, percent));
        };
        slider.skinProperty().addListener((obs, oldSkin, newSkin) -> update.run());
        slider.valueProperty().addListener((obs, oldValue, newValue) -> update.run());
        slider.minProperty().addListener((obs, oldValue, newValue) -> update.run());
        slider.maxProperty().addListener((obs, oldValue, newValue) -> update.run());
        update.run();
    }
}
