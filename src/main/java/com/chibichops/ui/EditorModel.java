package com.chibichops.ui;

import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.TimeRange;
import com.chibichops.domain.VideoInfo;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * State shared by the controllers of the editor window.
 * <ul>
 *     <li>{@code queue}: the videos to export, each with its own trim.</li>
 *     <li>{@code selected}: the one being edited, {@code null} only when the queue is empty;
 *         {@code video} follows it.</li>
 *     <li>{@code trimStartMs}/{@code trimEndMs}: the segment of the selected video, driven by the
 *         timeline.</li>
 *     <li>{@code exportSettings}: the settings chosen in the export panel, {@code null} without videos.</li>
 *     <li>{@code outputFolder}: where exports are written, {@code null} for the folder of each source.</li>
 *     <li>{@code busy}: a long operation (probing, exporting) is running and editing is locked.</li>
 * </ul>
 */
public final class EditorModel {

    private final ObservableList<QueueItem> queue = FXCollections.observableArrayList();
    private final ObservableList<QueueItem> readOnlyQueue = FXCollections.unmodifiableObservableList(queue);
    private final ReadOnlyObjectWrapper<QueueItem> selected = new ReadOnlyObjectWrapper<>(this, "selected");
    private final ReadOnlyObjectWrapper<VideoInfo> video = new ReadOnlyObjectWrapper<>(this, "video");
    private final LongProperty trimStartMs = new SimpleLongProperty(this, "trimStartMs");
    private final LongProperty trimEndMs = new SimpleLongProperty(this, "trimEndMs");
    private final ObjectProperty<ExportSettings> exportSettings = new SimpleObjectProperty<>(this, "exportSettings");
    private final ObjectProperty<Path> outputFolder = new SimpleObjectProperty<>(this, "outputFolder");
    private final BooleanProperty busy = new SimpleBooleanProperty(this, "busy");

    public EditorModel() {
        // Registered first, so that the video is up to date for every other listener of the selection.
        selected.addListener((obs, oldItem, item) -> video.set(item == null ? null : item.video()));
    }

    public ObservableList<QueueItem> queue() {
        return readOnlyQueue;
    }

    public ReadOnlyObjectProperty<QueueItem> selectedProperty() {
        return selected.getReadOnlyProperty();
    }

    public Optional<QueueItem> selected() {
        return Optional.ofNullable(selected.get());
    }

    /** Selects an item of the queue; ignored for anything else. */
    public void select(QueueItem item) {
        if (queue.contains(item)) {
            selected.set(item);
        }
    }

    /** Replaces the queue with {@code videos} and selects the first one. Does nothing if empty. */
    public void replaceQueue(List<VideoInfo> videos) {
        if (videos.isEmpty()) {
            return;
        }
        List<QueueItem> items = videos.stream().distinct().map(QueueItem::new).toList();
        queue.setAll(items);
        selected.set(items.getFirst());
    }

    /** Appends the videos whose files are not already queued. */
    public void addToQueue(List<VideoInfo> videos) {
        List<QueueItem> added = new ArrayList<>();
        for (VideoInfo candidate : videos) {
            boolean queued = queue.stream().anyMatch(item -> item.video().file().equals(candidate.file()))
                    || added.stream().anyMatch(item -> item.video().file().equals(candidate.file()));
            if (!queued) {
                added.add(new QueueItem(candidate));
            }
        }
        queue.addAll(added);
        if (selected.get() == null && !queue.isEmpty()) {
            selected.set(queue.getFirst());
        }
    }

    /** Takes {@code item} out of the queue; if it was selected, its neighbor takes its place. */
    public void remove(QueueItem item) {
        int index = queue.indexOf(item);
        if (index < 0) {
            return;
        }
        if (selected.get() == item) {
            QueueItem neighbor = index + 1 < queue.size() ? queue.get(index + 1)
                    : index > 0 ? queue.get(index - 1) : null;
            selected.set(neighbor);
        }
        queue.remove(index);
    }

    /** Takes every video out of the queue. */
    public void clearQueue() {
        // Deselected first, so that nothing is still editing a video that is no longer queued.
        selected.set(null);
        queue.clear();
    }

    public ReadOnlyObjectProperty<VideoInfo> videoProperty() {
        return video.getReadOnlyProperty();
    }

    public Optional<VideoInfo> video() {
        return Optional.ofNullable(video.get());
    }

    public LongProperty trimStartMsProperty() {
        return trimStartMs;
    }

    public LongProperty trimEndMsProperty() {
        return trimEndMs;
    }

    public ObjectProperty<ExportSettings> exportSettingsProperty() {
        return exportSettings;
    }

    public ObjectProperty<Path> outputFolderProperty() {
        return outputFolder;
    }

    public BooleanProperty busyProperty() {
        return busy;
    }

    public boolean isBusy() {
        return busy.get();
    }

    public void setBusy(boolean value) {
        busy.set(value);
    }

    /** The segment of the selected video, if there is one and the selection is valid. */
    public Optional<TimeRange> trimRange() {
        long start = trimStartMs.get();
        long end = video.get() == null ? 0 : Math.min(trimEndMs.get(), video.get().durationMs());
        // While another video is being selected, the trim can briefly still be that of the previous one.
        if (video.get() == null || start < 0 || end <= start) {
            return Optional.empty();
        }
        return Optional.of(new TimeRange(start, end));
    }
}
