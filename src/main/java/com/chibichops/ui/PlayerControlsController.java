package com.chibichops.ui;

import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.VideoInfo;
import com.chibichops.player.TrimPlayback;
import com.chibichops.player.VideoPlayer;
import com.chibichops.ui.controls.Icon;
import com.chibichops.ui.controls.IconView;
import com.chibichops.ui.controls.SliderFill;
import com.chibichops.ui.controls.TrimTimeline;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;

import java.util.Objects;

/**
 * Controller of {@code player-controls.fxml}: play/pause, position, volume, the trim timeline and the
 * summary of the cut below it.
 */
public final class PlayerControlsController {

    private static final double VOLUME_SCROLL_STEP = 5;
    private static final String NO_VALUE = "—";

    private final EditorModel model;
    private final TrimPlayback playback;
    private final VideoPlayer player;
    private boolean muted;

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
        model.waveformProperty().addListener((obs, oldWaveform, waveform) -> timeline.setWaveform(waveform));
        model.exportSettingsProperty().addListener((obs, oldSettings, settings) -> showFormat(settings));

        volumeSlider.valueProperty().addListener((obs, oldValue, volume) -> applyVolume());
        SliderFill.install(volumeSlider, "#e6e6e6");
        muteButton.setTooltip(new Tooltip("Mute"));
        playButton.setTooltip(new Tooltip("Play / Pause"));
        applyVolume();

        model.videoProperty().addListener((obs, oldVideo, newVideo) -> onVideoChanged(newVideo));
        onVideoChanged(model.videoProperty().get());
        showFormat(model.exportSettingsProperty().get());
    }

    private void onVideoChanged(VideoInfo video) {
        playButton.setDisable(video == null);
        showPlaying(false);
        if (video != null) {
            playback.reset(video.durationMs());
            timeline.reset(video.durationMs());
            durationLabel.setText(TimeFormatter.formatTimecode(video.durationMs()));
        }
        showPosition(0);
        onTrimChanged();
    }

    private void onTrimChanged() {
        if (model.video().isPresent()) {
            playback.setTrimRange(timeline.trimStartProperty().get(), timeline.trimEndProperty().get());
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
