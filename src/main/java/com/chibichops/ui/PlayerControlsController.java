package com.chibichops.ui;

import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.VideoInfo;
import com.chibichops.domain.Waveform;
import com.chibichops.player.TrimPlayback;
import com.chibichops.player.VideoPlayer;
import com.chibichops.ui.controls.Icon;
import com.chibichops.ui.controls.IconView;
import com.chibichops.ui.controls.SliderFill;
import com.chibichops.ui.controls.TrimTimeline;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;

import java.util.Objects;

/**
 * Controller of {@code player-controls.fxml}: play/pause, position, volume, the trim timeline and the
 * summary of the cut below it.
 * <p>
 * It edits the selected item of the queue: selecting one loads it in the player and restores its trim.
 */
public final class PlayerControlsController {

    private static final double VOLUME_SCROLL_STEP = 5;
    private static final String NO_VALUE = "—";

    private final EditorModel model;
    private final TrimPlayback playback;
    private final VideoPlayer player;
    private boolean muted;
    /** A newly selected item is being shown: the timeline changes are not edits of it. */
    private boolean restoring;

    @FXML
    private Button playButton;
    @FXML
    private IconView playIcon;
    @FXML
    private Label positionLabel;
    @FXML
    private Label durationLabel;
    @FXML
    private Button muteButton;
    @FXML
    private IconView volumeIcon;
    @FXML
    private Slider volumeSlider;
    @FXML
    private TrimTimeline timeline;
    @FXML
    private Label cutRangeLabel;
    @FXML
    private Label cutLengthLabel;
    @FXML
    private Label formatLabel;

    public PlayerControlsController(EditorModel model, TrimPlayback playback, VideoPlayer player) {
        this.model = Objects.requireNonNull(model, "model");
        this.playback = Objects.requireNonNull(playback, "playback");
        this.player = Objects.requireNonNull(player, "player");
    }

    @FXML
    private void initialize() {
        playback.playingProperty().addListener((obs, wasPlaying, isPlaying) -> showPlaying(isPlaying));
        playback.playheadProperty().addListener((obs, oldValue, position) -> {
            timeline.setPlayhead(position.longValue());
            showPosition(position.longValue());
        });

        model.trimStartMsProperty().bind(timeline.trimStartProperty());
        model.trimEndMsProperty().bind(timeline.trimEndProperty());
        timeline.trimStartProperty().addListener((obs, oldValue, start) -> onTrimChanged());
        timeline.trimEndProperty().addListener((obs, oldValue, end) -> onTrimChanged());
        timeline.setOnSeekRequested(playback::seek);
        timeline.setOnTrimAdjustStarted(playback::beginTrimAdjust);
        timeline.setOnTrimAdjustFinished(playback::endTrimAdjust);
        model.exportSettingsProperty().addListener((obs, oldSettings, settings) -> showFormat(settings));

        volumeSlider.valueProperty().addListener((obs, oldValue, volume) -> applyVolume());
        SliderFill.install(volumeSlider, "#e6e6e6");
        muteButton.setTooltip(new Tooltip("Mute"));
        playButton.setTooltip(new Tooltip("Play / Pause"));
        applyVolume();

        ChangeListener<Waveform> waveformListener = (obs, oldWaveform, waveform) -> timeline.setWaveform(waveform);
        model.selectedProperty().addListener((obs, oldItem, item) -> {
            if (oldItem != null) {
                oldItem.waveformProperty().removeListener(waveformListener);
            }
            showItem(item);
            if (item != null) {
                item.waveformProperty().addListener(waveformListener);
                timeline.setWaveform(item.waveformProperty().get());
            }
        });
        playButton.setDisable(true);
        showCutRange();
        showFormat(model.exportSettingsProperty().get());
    }

    private void showItem(QueueItem item) {
        restoring = true;
        try {
            if (item == null) {
                player.unload();
                playback.reset(0);
                timeline.clear();
                durationLabel.setText(TimeFormatter.formatTimecode(0));
            } else {
                VideoInfo video = item.video();
                long start = item.trimStartMsProperty().get();
                long end = item.trimEndMsProperty().get();
                // Loaded first: restoring the trim then moves this video to the start of its segment.
                player.load(video);
                playback.reset(video.durationMs());
                timeline.reset(video.durationMs());
                timeline.setTrimRange(start, end);
                durationLabel.setText(TimeFormatter.formatTimecode(video.durationMs()));
            }
        } finally {
            restoring = false;
        }
        playButton.setDisable(item == null);
        showPosition(playback.playheadProperty().get());
        onTrimChanged();
    }

    private void onTrimChanged() {
        if (model.video().isPresent()) {
            playback.setTrimRange(timeline.trimStartProperty().get(), timeline.trimEndProperty().get());
            if (!restoring) {
                model.selected().ifPresent(item -> {
                    item.trimStartMsProperty().set(timeline.trimStartProperty().get());
                    item.trimEndMsProperty().set(timeline.trimEndProperty().get());
                });
            }
        }
        showCutRange();
    }

    private void showPlaying(boolean isPlaying) {
        playIcon.setIcon(isPlaying ? Icon.PAUSE : Icon.PLAY);
    }

    private void showPosition(long positionMs) {
        positionLabel.setText(TimeFormatter.formatTimecode(positionMs));
    }

    private void showCutRange() {
        if (model.trimRange().isEmpty()) {
            cutRangeLabel.setText(NO_VALUE);
            cutLengthLabel.setText("");
            return;
        }
        long start = model.trimStartMsProperty().get();
        long end = model.trimEndMsProperty().get();
        cutRangeLabel.setText(TimeFormatter.format(start) + " — " + TimeFormatter.format(end));
        cutLengthLabel.setText("(" + TimeFormatter.format(end - start) + ")");
    }

    private void showFormat(ExportSettings settings) {
        formatLabel.setText("Format: " + (settings == null ? NO_VALUE : ExportSummary.describe(settings)));
    }

    @FXML
    private void onPlayPressed() {
        playback.togglePlay();
    }

    @FXML
    private void onMuteClicked() {
        muted = !muted;
        volumeIcon.setIcon(muted ? Icon.MUTED : Icon.VOLUME);
        muteButton.getTooltip().setText(muted ? "Unmute" : "Mute");
        player.setMuted(muted);
    }

    /** Raises or lowers the volume by one step, in the direction of a scroll of {@code deltaY}. */
    public void scrollVolume(double deltaY) {
        if (deltaY == 0) {
            return;
        }
        double step = deltaY > 0 ? VOLUME_SCROLL_STEP : -VOLUME_SCROLL_STEP;
        volumeSlider.setValue(Math.max(volumeSlider.getMin(), Math.min(volumeSlider.getMax(), volumeSlider.getValue() + step)));
    }

    private void applyVolume() {
        player.setVolume(volumeSlider.getValue() / volumeSlider.getMax());
    }
}
