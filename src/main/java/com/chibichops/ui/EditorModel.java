package com.chibichops.ui;

import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.TimeRange;
import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.Waveform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;

import java.util.Optional;

/**
 * State shared by the controllers of the editor window.
 * <ul>
 *     <li>{@code video}: the opened video, {@code null} before one is opened.</li>
 *     <li>{@code trimStartMs}/{@code trimEndMs}: the selected segment, driven by the timeline.</li>
 *     <li>{@code waveform}: loudness of the video's audio, empty until it has been measured.</li>
 *     <li>{@code exportSettings}: the settings chosen in the export panel, {@code null} without video.</li>
 *     <li>{@code busy}: a long operation (probing, exporting) is running and editing is locked.</li>
 * </ul>
 */
public final class EditorModel {

    private final ObjectProperty<VideoInfo> video = new SimpleObjectProperty<>(this, "video");
    private final LongProperty trimStartMs = new SimpleLongProperty(this, "trimStartMs");
    private final LongProperty trimEndMs = new SimpleLongProperty(this, "trimEndMs");
    private final ObjectProperty<Waveform> waveform = new SimpleObjectProperty<>(this, "waveform", Waveform.empty());
    private final ObjectProperty<ExportSettings> exportSettings = new SimpleObjectProperty<>(this, "exportSettings");
    private final BooleanProperty busy = new SimpleBooleanProperty(this, "busy");

    public ObjectProperty<VideoInfo> videoProperty() {
        return video;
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

    public ObjectProperty<Waveform> waveformProperty() {
        return waveform;
    }

    public ObjectProperty<ExportSettings> exportSettingsProperty() {
        return exportSettings;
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

    /** The selected segment, if a video is open and the selection is valid. */
    public Optional<TimeRange> trimRange() {
        long start = trimStartMs.get();
        long end = trimEndMs.get();
        if (video.get() == null || start < 0 || end <= start) {
            return Optional.empty();
        }
        return Optional.of(new TimeRange(start, Math.min(end, video.get().durationMs())));
    }
}
