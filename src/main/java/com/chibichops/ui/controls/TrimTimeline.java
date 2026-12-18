package com.chibichops.ui.controls;

import com.chibichops.domain.Waveform;
import com.chibichops.ui.TimeFormatter;
import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.ReadOnlyLongWrapper;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

import java.util.Objects;
import java.util.function.LongConsumer;

/**
 * Timeline of the editor: the audio waveform, the segment kept by the trim (highlighted), its two edges,
 * which can be dragged, and the playhead.
 * <ul>
 *     <li>Pressing elsewhere on the track seeks there; dragging moves the playhead and seeks again on
 *         release ({@link #setOnSeekRequested}).</li>
 *     <li>Hovering shows the time under the pointer.</li>
 *     <li>The edges keep a minimum gap between them; dragging one is reported through
 *         {@link #setOnTrimAdjustStarted} / {@link #setOnTrimAdjustFinished}.</li>
 * </ul>
 * All positions are in milliseconds. The control is disabled until {@link #reset} is called.
 * <p>
 * Style classes: {@code trim-timeline} (the track), {@code timeline-playhead}, {@code timeline-hover-line},
 * {@code timeline-hover-label}. The waveform and the selection are drawn with the colors below.
 */
public final class TrimTimeline extends Region {

    private static final Color ACCENT = Color.web("#ff2056");
    private static final Color SELECTION_FILL = Color.web("#ff2056", 0.09);
    private static final Color SELECTION_EDGE = Color.web("#ff2056", 0.5);
    private static final Color BAR_OUTSIDE = Color.web("#ffffff", 0.13);
    private static final Color GRIP_ACTIVE = Color.web("#ff6b8f");

    private static final long MAX_MIN_GAP_MS = 100;
    /** Room at both ends of the track, so the edges stay grabbable at the very start and end. */
    private static final double SIDE_PADDING = 8;
    private static final double GRAB_DISTANCE = 9;
    private static final double BAR_WIDTH = 3;
    private static final double BAR_GAP = 3;
    private static final double MIN_BAR_HEIGHT = 2;
    private static final double MAX_BAR_FRACTION = 0.74;
    private static final double GRIP_WIDTH = 6;
    private static final double GRIP_ACTIVE_WIDTH = 8;
    private static final double GRIP_HEIGHT_FRACTION = 0.36;
    private static final double MIN_GRIP_HEIGHT = 16;
    private static final double CORNER_RADIUS = 8;
    private static final double HOVER_LABEL_GAP = 6;
    private static final double PREF_WIDTH = 400;
    private static final double PREF_HEIGHT = 92;
    private static final double MIN_HEIGHT = 56;

    private enum Target { NONE, START, END, SEEK }

    private final Pane track = new Pane();
    private final Canvas canvas = new Canvas();
    private final Region playhead = new Region();
    private final Region hoverLine = new Region();
    private final Label hoverLabel = new Label();
    private final Rectangle trackClip = new Rectangle();
    private final ReadOnlyLongWrapper trimStart = new ReadOnlyLongWrapper(this, "trimStart");
    private final ReadOnlyLongWrapper trimEnd = new ReadOnlyLongWrapper(this, "trimEnd");

    private Waveform waveform = Waveform.empty();
    private long durationMs;
    private long minGapMs;
    private long playheadMs;
    /** What the pressed mouse button is dragging. */
    private Target dragging = Target.NONE;
    /** Edge under the pointer, highlighted. */
    private Target hovered = Target.NONE;
    /** Position the playhead is being dragged to, shown instead of the player's until the release. */
    private long scrubMs = -1;
    /** Position sought when the drag started. */
    private long pressSeekMs = -1;
    /** Distance from the pointer to the dragged edge when it was grabbed, so the edge does not jump. */
    private double grabOffset;

    private LongConsumer onSeekRequested = position -> { };
    private Runnable onTrimAdjustStarted = () -> { };
    private Runnable onTrimAdjustFinished = () -> { };

    public TrimTimeline() {
        getStyleClass().add("trim-timeline-box");
        track.getStyleClass().add("trim-timeline");
        playhead.getStyleClass().add("timeline-playhead");
        hoverLine.getStyleClass().add("timeline-hover-line");
        hoverLabel.getStyleClass().add("timeline-hover-label");

        for (Node node : new Node[]{canvas, hoverLine, playhead}) {
            node.setManaged(false);
            node.setMouseTransparent(true);
        }
        track.getChildren().addAll(canvas, hoverLine, playhead);
        trackClip.setArcWidth(CORNER_RADIUS * 2);
        trackClip.setArcHeight(CORNER_RADIUS * 2);
        track.setClip(trackClip);

        // Floats above the track without taking part in the layout.
        hoverLabel.setManaged(false);
        hoverLabel.setMouseTransparent(true);
        getChildren().addAll(track, hoverLabel);

        track.addEventHandler(MouseEvent.MOUSE_MOVED, this::onMouseMoved);
        track.addEventHandler(MouseEvent.MOUSE_EXITED, event -> onMouseExited());
        track.addEventHandler(MouseEvent.MOUSE_PRESSED, this::onMousePressed);
        track.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::onMouseDragged);
        track.addEventHandler(MouseEvent.MOUSE_RELEASED, this::onMouseReleased);

        hideHover();
        playhead.setVisible(false);
        setDisable(true);
    }

    /** Prepares the timeline for a video of {@code duration} ms, selecting all of it, without waveform. */
    public void reset(long duration) {
        if (duration <= 0) {
            throw new IllegalArgumentException("duration must be positive: " + duration);
        }
        durationMs = duration;
        minGapMs = Math.min(MAX_MIN_GAP_MS, Math.max(1, duration / 10));
        waveform = Waveform.empty();
        dragging = Target.NONE;
        scrubMs = -1;
        pressSeekMs = -1;
        playheadMs = 0;
        trimStart.set(0);
        trimEnd.set(duration);
        setDisable(false);
        playhead.setVisible(true);
        redraw();
        positionPlayhead();
    }

    /** Selects a segment, adjusted to the video duration and the minimum gap. */
    public void setTrimRange(long startMs, long endMs) {
        if (durationMs <= 0) {
            return;
        }
        long end = Math.max(minGapMs, Math.min(durationMs, endMs));
        long start = Math.max(0, Math.min(end - minGapMs, startMs));
        // Widen first, so that the start is never past the end on the way.
        trimStart.set(0);
        trimEnd.set(end);
        trimStart.set(start);
        redraw();
    }

    /** Back to the state without video: empty and disabled. */
    public void clear() {
        durationMs = 0;
        waveform = Waveform.empty();
        dragging = Target.NONE;
        hovered = Target.NONE;
        scrubMs = -1;
        playheadMs = 0;
        trimStart.set(0);
        trimEnd.set(0);
        playhead.setVisible(false);
        hideHover();
        setDisable(true);
        redraw();
    }

    /** Shows the loudness of the audio; {@link Waveform#empty()} shows a flat line. */
    public void setWaveform(Waveform newWaveform) {
        waveform = Objects.requireNonNull(newWaveform, "newWaveform");
        redraw();
    }

    public ReadOnlyLongProperty trimStartProperty() {
        return trimStart.getReadOnlyProperty();
    }

    public ReadOnlyLongProperty trimEndProperty() {
        return trimEnd.getReadOnlyProperty();
    }

    public void setPlayhead(long positionMs) {
        playheadMs = positionMs;
        if (scrubMs < 0) {
            positionPlayhead();
        }
    }

    public void setOnSeekRequested(LongConsumer handler) {
        onSeekRequested = Objects.requireNonNull(handler, "handler");
    }

    public void setOnTrimAdjustStarted(Runnable handler) {
        onTrimAdjustStarted = Objects.requireNonNull(handler, "handler");
    }

    public void setOnTrimAdjustFinished(Runnable handler) {
        onTrimAdjustFinished = Objects.requireNonNull(handler, "handler");
    }

    // ----- Layout -----

    @Override
    protected double computePrefWidth(double height) {
        return snappedLeftInset() + PREF_WIDTH + snappedRightInset();
    }

    @Override
    protected double computePrefHeight(double width) {
        return snappedTopInset() + PREF_HEIGHT + snappedBottomInset();
    }

    @Override
    protected double computeMinHeight(double width) {
        return snappedTopInset() + MIN_HEIGHT + snappedBottomInset();
    }

    @Override
    protected void layoutChildren() {
        double x = snappedLeftInset();
        double y = snappedTopInset();
        double width = Math.max(0, getWidth() - x - snappedRightInset());
        double height = Math.max(0, getHeight() - y - snappedBottomInset());
        track.resizeRelocate(x, y, width, height);
        trackClip.setWidth(width);
        trackClip.setHeight(height);
        playhead.resize(playhead.prefWidth(-1), height);
        hoverLine.resize(hoverLine.prefWidth(-1), height);
        if (canvas.getWidth() != width || canvas.getHeight() != height) {
            canvas.setWidth(width);
            canvas.setHeight(height);
            redraw();
        }
        positionPlayhead();
    }

    // ----- Drawing -----

    private void redraw() {
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        GraphicsContext graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, width, height);
        if (durationMs <= 0 || width <= 2 * SIDE_PADDING || height <= 0) {
            return;
        }
        double startX = xOf(trimStart.get());
        double endX = xOf(trimEnd.get());

        graphics.setFill(SELECTION_FILL);
        graphics.fillRect(startX, 0, endX - startX, height);
        drawBars(graphics, width, height, startX, endX);

        graphics.setFill(SELECTION_EDGE);
        graphics.fillRect(Math.round(startX) - 0.5, 0, 1, height);
        graphics.fillRect(Math.round(endX) - 0.5, 0, 1, height);
        drawGrip(graphics, startX, height, isActive(Target.START));
        drawGrip(graphics, endX, height, isActive(Target.END));
    }

    /** One bar per few pixels, as tall as the loudest audio in its slice of time. */
    private void drawBars(GraphicsContext graphics, double width, double height, double startX, double endX) {
        double usable = width - 2 * SIDE_PADDING;
        double pitch = BAR_WIDTH + BAR_GAP;
        int bars = (int) Math.max(1, Math.floor((usable + BAR_GAP) / pitch));
        double firstX = SIDE_PADDING + (usable - (bars * pitch - BAR_GAP)) / 2;
        for (int i = 0; i < bars; i++) {
            double barX = firstX + i * pitch;
            float level = waveform.peak((double) i / bars, (double) (i + 1) / bars);
            double barHeight = Math.max(MIN_BAR_HEIGHT, level * height * MAX_BAR_FRACTION);
            double center = barX + BAR_WIDTH / 2;
            graphics.setFill(center >= startX && center <= endX ? ACCENT : BAR_OUTSIDE);
            graphics.fillRoundRect(barX, (height - barHeight) / 2, BAR_WIDTH, barHeight, BAR_WIDTH, BAR_WIDTH);
        }
    }

    private static void drawGrip(GraphicsContext graphics, double x, double height, boolean active) {
        double gripWidth = active ? GRIP_ACTIVE_WIDTH : GRIP_WIDTH;
        double gripHeight = Math.max(MIN_GRIP_HEIGHT, height * GRIP_HEIGHT_FRACTION);
        graphics.setFill(active ? GRIP_ACTIVE : ACCENT);
        graphics.fillRoundRect(x - gripWidth / 2, (height - gripHeight) / 2, gripWidth, gripHeight, gripWidth, gripWidth);
    }

    private boolean isActive(Target edge) {
        return dragging == edge || (dragging == Target.NONE && hovered == edge);
    }

    private void positionPlayhead() {
        if (durationMs <= 0) {
            return;
        }
        long shown = scrubMs >= 0 ? scrubMs : playheadMs;
        playhead.relocate(Math.round(xOf(shown) - playhead.getWidth() / 2), 0);
    }

    // ----- Mouse -----

    private void onMouseMoved(MouseEvent event) {
        if (durationMs <= 0) {
            return;
        }
        setHovered(edgeAt(event.getX()));
        showHover(event.getX(), positionAt(event.getX()));
    }

    private void onMouseExited() {
        if (dragging == Target.NONE) {
            setHovered(Target.NONE);
            hideHover();
        }
    }

    private void onMousePressed(MouseEvent event) {
        if (durationMs <= 0 || event.getButton() != MouseButton.PRIMARY) {
            return;
        }
        Target edge = edgeAt(event.getX());
        if (edge != Target.NONE) {
            dragging = edge;
            grabOffset = event.getX() - xOf(edge == Target.START ? trimStart.get() : trimEnd.get());
            onTrimAdjustStarted.run();
            moveEdge(edge, event.getX());
        } else {
            dragging = Target.SEEK;
            scrubTo(event.getX());
            pressSeekMs = scrubMs;
            onSeekRequested.accept(scrubMs);
            redraw();
        }
    }

    private void onMouseDragged(MouseEvent event) {
        switch (dragging) {
            case START, END -> moveEdge(dragging, event.getX());
            case SEEK -> scrubTo(event.getX());
            case NONE -> { }
        }
    }

    private void onMouseReleased(MouseEvent event) {
        Target released = dragging;
        dragging = Target.NONE;
        switch (released) {
            case START, END -> onTrimAdjustFinished.run();
            case SEEK -> {
                long target = scrubMs;
                scrubMs = -1;
                if (target != pressSeekMs) {
                    // Seeking on every drag event would restart decoding dozens of times per second.
                    playheadMs = target;
                    onSeekRequested.accept(target);
                }
                positionPlayhead();
            }
            case NONE -> { }
        }
        boolean inside = track.contains(event.getX(), event.getY());
        setHovered(inside ? edgeAt(event.getX()) : Target.NONE);
        if (inside) {
            showHover(event.getX(), positionAt(event.getX()));
        } else {
            hideHover();
        }
        redraw();
    }

    private void moveEdge(Target edge, double pointerX) {
        long position = positionAt(pointerX - grabOffset);
        if (edge == Target.START) {
            trimStart.set(Math.max(0, Math.min(position, trimEnd.get() - minGapMs)));
            showHover(xOf(trimStart.get()), trimStart.get());
        } else {
            trimEnd.set(Math.min(durationMs, Math.max(position, trimStart.get() + minGapMs)));
            showHover(xOf(trimEnd.get()), trimEnd.get());
        }
        redraw();
    }

    private void scrubTo(double x) {
        scrubMs = Math.max(trimStart.get(), Math.min(trimEnd.get(), positionAt(x)));
        showHover(xOf(scrubMs), scrubMs);
        positionPlayhead();
    }

    /** The trim edge within grabbing distance of {@code x}, the nearer one if both are. */
    private Target edgeAt(double x) {
        double startX = xOf(trimStart.get());
        double toStart = Math.abs(x - startX);
        double toEnd = Math.abs(x - xOf(trimEnd.get()));
        if (Math.min(toStart, toEnd) > GRAB_DISTANCE) {
            return Target.NONE;
        }
        if (toStart == toEnd) {
            // Edges drawn on top of each other: the side of the pointer decides, so both stay reachable.
            return x < startX ? Target.START : Target.END;
        }
        return toStart < toEnd ? Target.START : Target.END;
    }

    private void setHovered(Target edge) {
        if (hovered != edge) {
            hovered = edge;
            track.setCursor(edge == Target.NONE ? Cursor.DEFAULT : Cursor.H_RESIZE);
            redraw();
        }
    }

    /** Shows {@code positionMs} above the track at {@code x}, in track coordinates. */
    private void showHover(double x, long positionMs) {
        hoverLabel.setText(TimeFormatter.formatPrecise(positionMs));
        hoverLabel.applyCss();
        hoverLabel.autosize();
        double labelWidth = hoverLabel.getWidth();
        double labelX = Math.max(0, Math.min(getWidth() - labelWidth, track.getLayoutX() + x - labelWidth / 2));
        double labelY = track.getLayoutY() - hoverLabel.getHeight() - HOVER_LABEL_GAP;
        hoverLabel.relocate(Math.round(labelX), Math.round(labelY));
        hoverLabel.setVisible(true);
        hoverLine.relocate(Math.round(x - hoverLine.getWidth() / 2), 0);
        hoverLine.setVisible(dragging == Target.NONE || dragging == Target.SEEK);
    }

    private void hideHover() {
        hoverLabel.setVisible(false);
        hoverLine.setVisible(false);
    }

    // ----- Coordinates -----

    private double xOf(long positionMs) {
        double usable = Math.max(0, canvas.getWidth() - 2 * SIDE_PADDING);
        return SIDE_PADDING + usable * positionMs / durationMs;
    }

    private long positionAt(double x) {
        double usable = canvas.getWidth() - 2 * SIDE_PADDING;
        double fraction = usable > 0 ? Math.max(0, Math.min(1, (x - SIDE_PADDING) / usable)) : 0;
        return Math.round(fraction * durationMs);
    }
}
