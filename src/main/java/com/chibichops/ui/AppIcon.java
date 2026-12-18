package com.chibichops.ui;

import com.chibichops.ui.controls.Icon;
import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.transform.Scale;
import javafx.scene.transform.Translate;

import java.util.List;

/**
 * The window icon, drawn at startup from the same scissors as the header, in the sizes window managers
 * pick from.
 */
public final class AppIcon {

    private static final List<Integer> SIZES = List.of(16, 24, 32, 48, 64, 128, 256);
    private static final double ICON_FRACTION = 0.62;
    private static final double CORNER_FRACTION = 0.22;

    private AppIcon() {
    }

    /** Must be called on the JavaFX application thread. */
    public static List<Image> images() {
        return SIZES.stream().map(AppIcon::render).toList();
    }

    private static Image render(int size) {
        double corner = size * CORNER_FRACTION * 2;
        Rectangle background = new Rectangle(size, size, Theme.CARD);
        background.setArcWidth(corner);
        background.setArcHeight(corner);
        background.setStroke(Theme.BORDER);
        background.setStrokeWidth(Math.max(1, size / 64.0));

        SVGPath scissors = new SVGPath();
        scissors.setContent(Icon.SCISSORS.path());
        scissors.setFill(Color.TRANSPARENT);
        scissors.setStroke(Theme.ACCENT);
        scissors.setStrokeWidth(2.2);
        scissors.setStrokeLineCap(StrokeLineCap.ROUND);
        scissors.setStrokeLineJoin(StrokeLineJoin.ROUND);
        double factor = size * ICON_FRACTION / Icon.GRID;
        double offset = size * (1 - ICON_FRACTION) / 2;
        scissors.getTransforms().addAll(new Translate(offset, offset), new Scale(factor, factor, 0, 0));

        Group icon = new Group(background, scissors);
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        parameters.setViewport(new Rectangle2D(0, 0, size, size));
        return icon.snapshot(parameters, null);
    }
}
