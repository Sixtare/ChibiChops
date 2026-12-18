package com.chibichops.ui;

import com.chibichops.domain.Container;
import com.chibichops.domain.EncoderPreset;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.QualityMode;
import com.chibichops.domain.QualityRange;
import com.chibichops.domain.QualitySetting;
import com.chibichops.domain.SizeEstimator;
import com.chibichops.domain.TimeRange;
import com.chibichops.domain.VideoEncoder;
import com.chibichops.domain.VideoInfo;
import com.chibichops.ui.controls.SliderFill;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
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
import javafx.scene.layout.Pane;
import javafx.stage.DirectoryChooser;
import javafx.util.StringConverter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Controller of {@code export-panel.fxml}: the output format, encoder, preset, quality and folder, the
 * size estimate and the render button.
 * <p>
 * One choice applies to every queued video; selecting another one keeps it. The settings are published to
 * {@link EditorModel#exportSettingsProperty()} and the folder to {@link EditorModel#outputFolderProperty()}.
 */
public final class ExportPanelController {

    private static final String UNKNOWN_SIZE = "-- MB";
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
    /** The queue as of its last change, to tell a new set of videos from an edit of the current one. */
    private List<QueueItem> knownQueue = List.of();
    private Path chosenFolder;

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
    private ToggleGroup destinationGroup;
    @FXML
    private ToggleButton sourceFolderButton;
    @FXML
    private ToggleButton customFolderButton;
    @FXML
    private Pane outputFolderRow;
    @FXML
    private Label outputFolderLabel;
    @FXML
    private Label estimateCaptionLabel;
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
        setUpDestinationChoice();

        encoderComboBox.valueProperty().addListener((obs, oldValue, newValue) -> refresh());
        targetFormatComboBox.valueProperty().addListener((obs, oldValue, newValue) -> refresh());
        model.trimStartMsProperty().addListener((obs, oldValue, newValue) -> updateEstimatedSize());
        model.trimEndMsProperty().addListener((obs, oldValue, newValue) -> updateEstimatedSize());
        model.selectedProperty().addListener((obs, oldItem, item) -> updateEstimatedSize());
        model.queue().addListener((ListChangeListener<QueueItem>) change -> onQueueChanged());
        onQueueChanged();
    }

    private void setUpDestinationChoice() {
        destinationGroup.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
            if (newToggle == null) {
                oldToggle.setSelected(true); // One destination is always selected.
                return;
            }
            if (newToggle == customFolderButton && chosenFolder == null) {
                chooseOutputFolder();
                if (chosenFolder == null) {
                    sourceFolderButton.setSelected(true);
                    return;
                }
            }
            showDestination();
        });
        showDestination();
    }

    @FXML
    private void onChangeOutputFolder() {
        chooseOutputFolder();
        showDestination();
    }

    private void chooseOutputFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Output Folder");
        if (chosenFolder != null && Files.isDirectory(chosenFolder)) {
            chooser.setInitialDirectory(chosenFolder.toFile());
        }
        var selected = chooser.showDialog(exportButton.getScene().getWindow());
        if (selected != null) {
            chosenFolder = selected.toPath();
        }
    }

    private void showDestination() {
        boolean custom = customFolderButton.isSelected() && chosenFolder != null;
        model.outputFolderProperty().set(custom ? chosenFolder : null);
        outputFolderRow.setVisible(custom);
        outputFolderRow.setManaged(custom);
        if (custom) {
            outputFolderLabel.setText(chosenFolder.toString());
            outputFolderLabel.setTooltip(new Tooltip(chosenFolder.toString()));
        }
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

    private void onQueueChanged() {
        List<QueueItem> queue = List.copyOf(model.queue());
        boolean fresh = queue.stream().noneMatch(knownQueue::contains);
        knownQueue = queue;
        hideLastExport();
        if (!queue.isEmpty()) {
            if (fresh) {
                VideoInfo first = queue.getFirst().video();
                targetFormatComboBox.setValue(Container.fromExtension(first.fileExtension()).orElse(Container.MP4));
            }
            applyQualityRange(!fresh);
        }
        refresh();
    }

    private void onQualityModeChanged(QualityMode mode) {
        if (mode == qualityMode) {
            return;
        }
        qualityMode = mode;
        applyQualityRange(false);
        refresh();
    }

    /** Shows what the last export wrote, until the list of videos changes. */
    public void showLastExport(List<Path> outputs) {
        Path first = outputs.getFirst();
        lastExportLabel.setText(outputs.size() == 1
                ? "Saved as " + first.getFileName()
                : outputs.size() + " videos saved");
        lastExportLabel.setTooltip(new Tooltip(String.join("\n", outputs.stream().map(Path::toString).toList())));
        lastExportLabel.setVisible(true);
        lastExportLabel.setManaged(true);
    }

    private void hideLastExport() {
        lastExportLabel.setVisible(false);
        lastExportLabel.setManaged(false);
    }

    @FXML
    private void onExportPressed() {
        if (!model.queue().isEmpty() && qualitySpinner.getValue() != null) {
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

    /**
     * Installs the range of the current quality mode, for the queued videos.
     *
     * @param keepValue keeps the chosen value, within the new range, unless it was the default
     */
    private void applyQualityRange(boolean keepValue) {
        if (model.queue().isEmpty()) {
            return;
        }
        QualityRange previous = qualityRange;
        Double chosen = qualitySpinner.getValue();
        qualityRange = QualityRange.of(qualityMode, model.queue().stream().map(QueueItem::video).toList());
        double value = keepValue && previous != null && chosen != null && chosen != previous.defaultValue()
                ? qualityRange.clamp(chosen)
                : qualityRange.defaultValue();
        syncingQualityControls = true;
        qualityValues = new SpinnerValueFactory.DoubleSpinnerValueFactory(
                qualityRange.min(), qualityRange.max(), value, qualityRange.step());
        qualityValues.setConverter(new LenientDecimalConverter(qualityValues));
        qualityValues.valueProperty().addListener((obs, oldValue, newValue) -> onSpinnerValueChanged(newValue));
        qualitySpinner.setValueFactory(qualityValues);
        qualitySlider.setMin(qualityRange.min());
        qualitySlider.setMax(qualityRange.max());
        qualitySlider.setValue(value);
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
        int videos = model.queue().size();
        boolean loaded = videos > 0;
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
        exportButton.setText(videos > 1 ? "Convert " + videos + " videos" : "Render & Convert");
        estimateCaptionLabel.setText(videos > 1 ? "Estimated total" : "Estimated size");

        updateEstimatedSize();
    }

    /** Publishes the current settings and updates the size estimate. */
    private void updateEstimatedSize() {
        boolean complete = !model.queue().isEmpty() && qualitySpinner.getValue() != null
                && encoderComboBox.getValue() != null && targetFormatComboBox.getValue() != null;
        ExportSettings settings = complete ? currentSettings() : null;
        if (!Objects.equals(settings, model.exportSettingsProperty().get())) {
            model.exportSettingsProperty().set(settings);
        }
        OptionalLong bytes = settings == null ? OptionalLong.empty() : estimateTotalBytes(settings);
        estimatedSizeLabel.setText(bytes.isPresent()
                ? String.format("%.2f MB", bytes.getAsLong() / (1024.0 * 1024.0))
                : UNKNOWN_SIZE);
    }

    /** The sum over the queue; unknown if any video is. */
    private OptionalLong estimateTotalBytes(ExportSettings settings) {
        long total = 0;
        for (QueueItem item : model.queue()) {
            // The timeline is ahead of the item while the trim of the selected one is being changed.
            boolean selected = model.selected().filter(item::equals).isPresent();
            TimeRange range = selected ? model.trimRange().orElse(item.range()) : item.range();
            OptionalLong bytes = sizeEstimator.estimateBytes(item.video(), range, settings.fittedTo(item.video()));
            if (bytes.isEmpty()) {
                return OptionalLong.empty();
            }
            total += bytes.getAsLong();
        }
        return OptionalLong.of(total);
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
