package com.chibichops.ui;

import com.chibichops.domain.TimeRange;
import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.Waveform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

import java.util.Objects;

/**
 * A video in the queue: the segment chosen for it and how its export is going.
 * <p>
 * Items are compared by identity.
 */
public final class QueueItem {

    public enum Status { READY, RUNNING, DONE, FAILED }

    private final VideoInfo video;
    private final LongProperty trimStartMs = new SimpleLongProperty(this, "trimStartMs");
    private final LongProperty trimEndMs = new SimpleLongProperty(this, "trimEndMs");
    private final ObjectProperty<Waveform> waveform = new SimpleObjectProperty<>(this, "waveform", Waveform.empty());
    private final ObjectProperty<Status> status = new SimpleObjectProperty<>(this, "status", Status.READY);
    private final DoubleProperty progress = new SimpleDoubleProperty(this, "progress");
    private final StringProperty message = new SimpleStringProperty(this, "message", "");

    /** A queued video, with all of it selected. */
    public QueueItem(VideoInfo video) {
        this.video = Objects.requireNonNull(video, "video");
        trimEndMs.set(video.durationMs());
    }

    public VideoInfo video() {
        return video;
    }

    public LongProperty trimStartMsProperty() {
        return trimStartMs;
    }

    public LongProperty trimEndMsProperty() {
        return trimEndMs;
    }

    /** Loudness of the audio; empty until measured. */
    public ObjectProperty<Waveform> waveformProperty() {
        return waveform;
    }

    public ObjectProperty<Status> statusProperty() {
        return status;
    }

    /** Completed part of the running export, from 0 to 1. */
    public DoubleProperty progressProperty() {
        return progress;
    }

    /** Where the video was saved, or why it failed. */
    public StringProperty messageProperty() {
        return message;
    }

    /** The segment to export. */
    public TimeRange range() {
        return new TimeRange(trimStartMs.get(), trimEndMs.get());
    }

    public boolean isTrimmed() {
        return trimStartMs.get() > 0 || trimEndMs.get() < video.durationMs();
    }

    void setStatus(Status newStatus, String newMessage) {
        message.set(newMessage);
        status.set(newStatus);
    }
}
