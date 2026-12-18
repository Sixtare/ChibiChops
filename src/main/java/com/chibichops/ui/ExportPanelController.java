package com.chibichops.ui;

import com.chibichops.domain.Container;
import com.chibichops.domain.EncoderPreset;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.QualityMode;
import com.chibichops.domain.QualityRange;
import com.chibichops.domain.QualitySetting;
import com.chibichops.domain.SizeEstimator;
import com.chibichops.domain.VideoEncoder;
import com.chibichops.domain.VideoInfo;
import com.chibichops.ui.controls.SliderFill;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.util.StringConverter;

import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Controller of {@code export-panel.fxml}: the source details, the output format, encoder, preset and
 * quality, the size estimate and the render button.
 * <p>
 * The chosen settings are published to {@link EditorModel#exportSettingsProperty()}.
 */
public final class ExportPanelController {

    private static final String UNKNOWN_SIZE = "-- MB";
    private static final String NO_VIDEO = "No video loaded";
    private static final String BITRATE_UNIT = "Mbps";
    private static final double SNAP_TOLERANCE = 1e-9;
    private static final String PRESET_TOOLTIP = """
            Encoding preset for libx265.
            Faster presets have lower compression efficiency,
            while slower presets have better compression but take more time to encode.
            This setting is ignored for hardware encoders.""";
    private static final String WEBM_TOOLTIP = "WebM is always encoded with VP9 at constant quality.";

    private final EditorModel model;
    private final SizeEstimator sizeEstimator;
    private Consumer<ExportSettings> onExportRequested = settings -> { };

    private QualityMode qualityMode = QualityMode.BITRATE;
    private QualityRange qualityRange;
    private SpinnerValueFactory.DoubleSpinnerValueFactory qualityValues;
    private boolean syncingQualityControls;

    @FXML
    private Label sourceNameLabel;
    @FXML
    private Label sourceDetailsLabel;
    @FXML
    private ComboBox<Container> targetFormatComboBox;
    @FXML
    private ComboBox<VideoEncoder> encoderComboBox;
    @FXML
    private ComboBox<EncoderPreset> presetComboBox;
    @FXML
    private ToggleGroup qualityModeGroup;
    @FXML
    private ToggleButton bitrateModeButton;
    @FXML
    private ToggleButton constantQualityModeButton;
    @FXML
    private Slider qualitySlider;
    @FXML
    private Spinner<Double> qualitySpinner;
    @FXML
    private Label qualityUnitLabel;
    @FXML
    private Label estimatedSizeLabel;
    @FXML
    private Button exportButton;
    @FXML
    private Label lastExportLabel;

    public ExportPanelController(EditorModel model, SizeEstimator sizeEstimator) {
        this.model = Objects.requireNonNull(model, "model");
        this.sizeEstimator = Objects.requireNonNull(sizeEstimator, "sizeEstimator");
    }

    /** Called with the chosen settings when the user asks for an export. */
    public void setOnExportRequested(Consumer<ExportSettings> handler) {
        onExportRequested = Objects.requireNonNull(handler, "handler");
    }

    @FXML
    private void initialize() {
        setUpEncoderChoice();
        setUpPresetChoice();
        targetFormatComboBox.setItems(FXCollections.observableArrayList(Container.values()));
        targetFormatComboBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Container container) {
                return container == null ? "" : container.name();
            }

            @Override
            public Container fromString(String text) {
                throw new UnsupportedOperationException("The format list is not editable");
            }
        });
        setUpQualityControls();

        encoderComboBox.valueProperty().addListener((obs, oldValue, newValue) -> refresh());
        targetFormatComboBox.valueProperty().addListener((obs, oldValue, newValue) -> refresh());
        model.trimStartMsProperty().addListener((obs, oldValue, newValue) -> updateEstimatedSize());
        model.trimEndMsProperty().addListener((obs, oldValue, newValue) -> updateEstimatedSize());
        model.videoProperty().addListener((obs, oldVideo, newVideo) -> onVideoChanged(newVideo));
        onVideoChanged(model.videoProperty().get());
    }

    private void setUpEncoderChoice() {
        encoderComboBox.setItems(FXCollections.observableArrayList(VideoEncoder.values()));
        encoderComboBox.setCellFactory(list -> new EncoderCell());
        encoderComboBox.setButtonCell(new EncoderCell());
        encoderComboBox.setValue(VideoEncoder.COPY);
        encoderComboBox.valueProperty().addListener((obs, oldValue, encoder) ->
                encoderComboBox.setTooltip(encoder == null ? null : new Tooltip(encoder.description())));
        encoderComboBox.setTooltip(new Tooltip(VideoEncoder.COPY.description()));
    }

    private void setUpPresetChoice() {
        presetComboBox.setItems(FXCollections.observableArrayList(EncoderPreset.values()));
        presetComboBox.setValue(EncoderPreset.DEFAULT);
        presetComboBox.setTooltip(new Tooltip(PRESET_TOOLTIP));
    }

    private void setUpQualityControls() {
        SliderFill.install(qualitySlider, "#ff2056");
        bitrateModeButton.setUserData(QualityMode.BITRATE);
        constantQualityModeButton.setUserData(QualityMode.CONSTANT_QUALITY);
        qualityModeGroup.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
            if (newToggle == null) {
                oldToggle.setSelected(true); // One mode is always selected.
                return;
            }
            onQualityModeChanged((QualityMode) newToggle.getUserData());
        });
        qualitySpinner.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                qualitySpinner.commitValue();
            }
        });
        qualitySlider.valueProperty().addListener((obs, oldValue, value) -> {
            if (syncingQualityControls || qualityValues == null) {
                return;
            }
            syncingQualityControls = true;
            qualityValues.setValue(qualityRange.snap(value.doubleValue()));
            syncingQualityControls = false;
            updateEstimatedSize();
        });
    }

    private void onVideoChanged(VideoInfo video) {
        hideLastExport();
        if (video != null) {
            sourceNameLabel.setText(video.file().getFileName().toString());
            sourceDetailsLabel.setText(SourceDescription.describe(video));
            targetFormatComboBox.setValue(Container.fromExtension(video.fileExtension()).orElse(Container.MP4));
            applyQualityRange();
        } else {
            sourceNameLabel.setText(NO_VIDEO);
            sourceDetailsLabel.setText("—");
        }
        sourceNameLabel.setTooltip(video == null ? null : new Tooltip(video.file().toString()));
        refresh();
    }

    private void onQualityModeChanged(QualityMode mode) {
        if (mode == qualityMode) {
            return;
        }
        qualityMode = mode;
        applyQualityRange();
        refresh();
    }

    /** Shows where the last export was written, until another video is opened. */
    public void showLastExport(Path output) {
        lastExportLabel.setText("Saved as " + output.getFileName());
        lastExportLabel.setTooltip(new Tooltip(output.toString()));
        lastExportLabel.setVisible(true);
        lastExportLabel.setManaged(true);
    }

    private void hideLastExport() {
        lastExportLabel.setVisible(false);
        lastExportLabel.setManaged(false);
    }

    @FXML
    private void onExportPressed() {
        if (model.video().isPresent() && model.trimRange().isPresent()) {
            onExportRequested.accept(currentSettings());
        }
    }

    /** The settings currently selected. */
    private ExportSettings currentSettings() {
        return new ExportSettings(
                encoderComboBox.getValue(),
                presetComboBox.getValue(),
                new QualitySetting(qualityMode, qualitySpinner.getValue()),
                targetFormatComboBox.getValue());
    }

    /** Installs the range of the current quality mode, for the current video. */
    private void applyQualityRange() {
        VideoInfo video = model.video().orElse(null);
        if (video == null) {
            return;
        }
        qualityRange = QualityRange.of(qualityMode, video);
        syncingQualityControls = true;
        qualityValues = new SpinnerValueFactory.DoubleSpinnerValueFactory(
                qualityRange.min(), qualityRange.max(), qualityRange.defaultValue(), qualityRange.step());
        qualityValues.setConverter(new LenientDecimalConverter(qualityValues));
        qualityValues.valueProperty().addListener((obs, oldValue, value) -> onSpinnerValueChanged(value));
        qualitySpinner.setValueFactory(qualityValues);
        qualitySlider.setMin(qualityRange.min());
        qualitySlider.setMax(qualityRange.max());
        qualitySlider.setValue(qualityRange.defaultValue());
        syncingQualityControls = false;
    }

    private void onSpinnerValueChanged(Double value) {
        if (syncingQualityControls || value == null) {
            return;
        }
        double snapped = qualityRange.snap(value);
        if (Math.abs(snapped - value) > SNAP_TOLERANCE) {
            qualityValues.setValue(snapped); // Re-enters with the snapped value.
            return;
        }
        syncingQualityControls = true;
        qualitySlider.setValue(value);
        syncingQualityControls = false;
        updateEstimatedSize();
    }

    /** Updates labels, enabled states and the estimate after any choice changed. */
    private void refresh() {
        boolean loaded = model.video().isPresent();
        Container container = targetFormatComboBox.getValue();
        VideoEncoder encoder = encoderComboBox.getValue();
        boolean forcedVp9 = container != null && container.requiresVp9Video();
        boolean qualityApplies = loaded && !forcedVp9 && encoder != null && !encoder.isCopy();

        if (encoder != null) {
            constantQualityModeButton.setText(encoder.constantQualityName());
        }
        qualityUnitLabel.setText(qualityMode == QualityMode.BITRATE ? BITRATE_UNIT : "");

        encoderComboBox.setDisable(!loaded || forcedVp9);
        presetComboBox.setDisable(!loaded || forcedVp9 || encoder == null || !encoder.supportsPreset());
        bitrateModeButton.setDisable(!qualityApplies);
        constantQualityModeButton.setDisable(!qualityApplies);
        qualitySpinner.setDisable(!qualityApplies);
        qualitySlider.setDisable(!qualityApplies);
        qualityUnitLabel.setDisable(!qualityApplies);
        targetFormatComboBox.setDisable(!loaded);
        targetFormatComboBox.setTooltip(forcedVp9 ? new Tooltip(WEBM_TOOLTIP) : null);
        exportButton.setDisable(!loaded);

        updateEstimatedSize();
    }

    /** Publishes the current settings and updates the size estimate. */
    private void updateEstimatedSize() {
        VideoInfo video = model.video().orElse(null);
        boolean complete = video != null && qualitySpinner.getValue() != null
                && encoderComboBox.getValue() != null && targetFormatComboBox.getValue() != null;
        ExportSettings settings = complete ? currentSettings() : null;
        if (!Objects.equals(settings, model.exportSettingsProperty().get())) {
            model.exportSettingsProperty().set(settings);
        }
        if (settings == null || model.trimRange().isEmpty()) {
            estimatedSizeLabel.setText(UNKNOWN_SIZE);
            return;
        }
        OptionalLong bytes = sizeEstimator.estimateBytes(video, model.trimRange().get(), settings);
        estimatedSizeLabel.setText(bytes.isPresent()
                ? String.format("%.2f MB", bytes.getAsLong() / (1024.0 * 1024.0))
                : UNKNOWN_SIZE);
    }

    /** Shows the encoder name in the list, with its description as tooltip. */
    private static final class EncoderCell extends ListCell<VideoEncoder> {
        @Override
        protected void updateItem(VideoEncoder encoder, boolean empty) {
            super.updateItem(encoder, empty);
            if (empty || encoder == null) {
                setText(null);
                setTooltip(null);
            } else {
                setText(encoder.displayName());
                setTooltip(new Tooltip(encoder.description()));
            }
        }
    }

    /**
     * Shows up to two decimals and accepts both {@code 8.5} and {@code 8,5}; text that is not a number keeps
     * the current value instead of failing.
     */
    private static final class LenientDecimalConverter extends StringConverter<Double> {

        private final DecimalFormat format = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
        private final SpinnerValueFactory<Double> values;

        LenientDecimalConverter(SpinnerValueFactory<Double> values) {
            this.values = values;
        }

        @Override
        public String toString(Double value) {
            return value == null ? "" : format.format(value);
        }

        @Override
        public Double fromString(String text) {
            try {
                return Double.parseDouble(text.strip().replace(',', '.'));
            } catch (NumberFormatException | NullPointerException e) {
                return values.getValue();
            }
        }
    }
}
