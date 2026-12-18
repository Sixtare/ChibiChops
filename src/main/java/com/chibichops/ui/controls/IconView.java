package com.chibichops.ui.controls;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.layout.Region;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;

/**
 * Shows an {@link Icon} in a square of {@link #sizeProperty() size} pixels. Usable from FXML:
 * {@code <IconView icon="PLAY" size="16"/>}.
 * <p>
 * Colors come from CSS: the shape has the style class {@code icon-shape}, plus {@code filled} or
 * {@code outline}.
 */
public final class IconView extends Region {

    private static final double DEFAULT_SIZE = 16;

    private final SVGPath shape = new SVGPath();
    private final Scale scale = new Scale(1, 1, 0, 0);
    private final ObjectProperty<Icon> icon = new SimpleObjectProperty<>(this, "icon");
    private final DoubleProperty size = new SimpleDoubleProperty(this, "size", DEFAULT_SIZE);

    public IconView() {
        getStyleClass().add("icon-view");
        shape.getStyleClass().add("icon-shape");
        // Unmanaged and never relocated: the path keeps its place on the icon's grid, margins included.
        shape.setManaged(false);
        shape.getTransforms().add(scale);
        getChildren().add(shape);
        setMouseTransparent(true);

        icon.addListener((obs, oldIcon, newIcon) -> updateShape());
        size.addListener((obs, oldSize, newSize) -> {
            updateScale();
            requestLayout();
        });
        updateScale();
    }

    public IconView(Icon icon, double size) {
        this();
        setSize(size);
        setIcon(icon);
    }

    public ObjectProperty<Icon> iconProperty() {
        return icon;
    }

    public Icon getIcon() {
        return icon.get();
    }

    public void setIcon(Icon value) {
        icon.set(value);
    }

    public DoubleProperty sizeProperty() {
        return size;
    }

    public double getSize() {
        return size.get();
    }

    public void setSize(double value) {
        size.set(value);
    }

    private void updateShape() {
        Icon current = icon.get();
        shape.setContent(current == null ? "" : current.path());
        shape.getStyleClass().removeAll("filled", "outline");
        if (current != null) {
            shape.getStyleClass().add(current.isFilled() ? "filled" : "outline");
        }
    }

    private void updateScale() {
        double factor = getSize() / Icon.GRID;
        scale.setX(factor);
        scale.setY(factor);
    }

    @Override
    protected double computePrefWidth(double height) {
        return getSize();
    }

    @Override
    protected double computePrefHeight(double width) {
        return getSize();
    }

    @Override
    protected double computeMinWidth(double height) {
        return getSize();
    }

    @Override
    protected double computeMinHeight(double width) {
        return getSize();
    }

    @Override
    protected double computeMaxWidth(double height) {
        return getSize();
    }

    @Override
    protected double computeMaxHeight(double width) {
        return getSize();
    }
}
