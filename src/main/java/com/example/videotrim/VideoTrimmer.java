package com.example.videotrim;

import javafx.application.Platform;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

public class VideoTrimmer {
    public static final Logger LOGGER = Logger.getLogger(VideoTrimmer.class.getName());
    private final VideoController videoController;
    private final VideoTrim videoTrim;
    private boolean reencode;
    private String outPath;

    public VideoTrimmer(VideoController videoController, VideoTrim videoTrim) {
        this.videoController = videoController;
        this.videoTrim = videoTrim;
    }

    public void trimVideo() {

        if (videoController.currentFilePath == null || videoController.currentFilePath.isEmpty()) {
            LOGGER.warning("Nenhum vídeo carregado para trimar.");
            return;
        }
        if (videoController.totalDurationMs <= 0) {
            LOGGER.warning("Duração do vídeo indisponível.");
            return;
        }

        long startMs = videoController.trimStartMs;
        long stopMs  = videoController.trimStopMs > 0 ? videoController.trimStopMs : videoController.totalDurationMs;

        if (stopMs <= startMs) {
            LOGGER.warning("Stop time é menor ou igual ao start time. Nada a cortar.");
            return;
        }

        File inFile = new File(videoController.currentFilePath);
        if (!inFile.exists()) {
            LOGGER.warning("Arquivo de entrada não existe: " + videoController.currentFilePath);
            return;
        }

        String parent = inFile.getParent();
        String name = inFile.getName();
        String baseName = name;
        String encoderName = videoController.encoderComboBox.getValue();

        String currentFormat = videoController.currentFormatComboBox.getValue();
        String targetFormat = videoController.targetFormatComboBox.getValue();
        String formatName = targetFormat.equals(currentFormat) ? currentFormat : targetFormat;
        int dot = name.lastIndexOf('.');
        if (dot > 0) baseName = name.substring(0, dot);
        String outName = baseName + "-trimmed-" + startMs + "-" + stopMs + "-" + encoderName + "." + formatName.toLowerCase();
        outPath = (parent != null ? parent + File.separator : "") + outName;

        LOGGER.info("Iniciando trim: " + videoController.currentFilePath + " -> " + outPath + " (" + startMs + " ms -> " + stopMs + " ms)");

        videoController.borderPane.setDisable(true);

        new Thread(() -> {
            try{
                splitFfmpeg(inFile.getPath(), outPath, startMs / 1000.0, stopMs / 1000.0);
            } catch (IOException e) {
                System.out.println("Erro ao cortar");
                deleteOutputFile();
            }
        }, "split-thread").start();

    }
    public void splitFfmpeg(String inputPath, String outputPath,
                                            double startTime, double endTime) throws IOException {
        String startFormat = String.format(Locale.US, "%.3f", startTime);
        String endFormat = String.format(Locale.US, "%.3f", endTime);

        String targetFormat = videoController.targetFormatComboBox.getValue().toLowerCase();
        boolean isWebm = targetFormat.equals("webm");
        String audioCodec = isWebm ? "libopus" : "copy";
        String[] encoderSettings = getSettings();
        String encoder = isWebm ? "libvpx-vp9" : encoderSettings[0];
        String qualitySettings = encoderSettings[1];
        String userVideoBitrate = encoderSettings[2];
        String userPreset = videoController.presetComboBox.getValue().toLowerCase();

        System.out.println(encoder);
        List<String> command = new ArrayList<>();
        command.add("ffmpeg");
        command.add("-ss");
        command.add(startFormat);
        command.add("-to");
        command.add(endFormat);
        command.add("-i");
        command.add(inputPath);
        if (reencode || isWebm) {
            command.add("-c:v");
            command.add(encoder);
            if (isWebm) {
                // libvpx-vp9: use CRF + b:v 0 for variable quality mode
                command.add("-crf");
                command.add("33");
                command.add("-b:v");
                command.add("0");
            } else {
                // qualitySettings/bitrate, vtag and preset only for non-webm encoders
                command.add(qualitySettings);
                command.add(userVideoBitrate);
                command.add("-vtag");
                command.add("hvc1");
                command.add("-preset");
                command.add(userPreset);
            }
            command.add("-c:a");
            command.add(audioCodec);
        } else {
            command.add("-c");
            command.add("copy");
            command.add("-avoid_negative_ts");
            command.add("1");
        }
        command.add(outputPath);

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);

        Process process = pb.start();

        System.out.println("FFmpeg command: " + String.join(" ", command));

        double usableProgressArea = 0.76; // 76% of progress bar for encoding phase;

        // Read output to prevent blocking
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                System.out.println(line);
                if (line.contains("time=")) {
                    int idx = line.indexOf("time=");
                    if (idx != -1) {

                        String timeValue = line.substring(idx + 5).split("\\s+")[0];
                        if (timeValue.equals("N/A")) continue;
                        try {
                            double totalSeconds;
                            String[] parts = timeValue.split(":");
                            if (parts.length == 3) {
                                // hh:mm:ss.ms format
                                int hours   = Integer.parseInt(parts[0]);
                                int minutes = Integer.parseInt(parts[1]);
                                double secs = Double.parseDouble(parts[2]);
                                totalSeconds = hours * 3600 + minutes * 60 + secs;
                            } else {
                                // plain seconds format
                                totalSeconds = Double.parseDouble(timeValue);
                            }
                            double clipDuration = (videoController.trimStopMs / 1000.0) - (videoController.trimStartMs / 1000.0);
                            double radialProgress = totalSeconds * usableProgressArea / clipDuration; // 76% of progress bar for encoding phase
                            Platform.runLater(() -> videoController.encodingProgressIndicator.setProgress(radialProgress));
                        } catch (NumberFormatException ex) {
                            System.err.println("Could not parse time value: " + timeValue);
                        }
                    }
                }
            }
            Platform.runLater( () -> videoController.encodingProgressIndicator.setProgress(usableProgressArea));
            Thread.sleep(1000);
            Platform.runLater(() -> {
                videoController.borderPane.setDisable(false);
                videoController.encodingProgressIndicator.setVisible(false);
                videoController.encodingImage.setVisible(false);
                videoController.vlcjContainer.setVisible(true);
            });
        }catch (Exception e){
            System.err.println("Erro ao ler saída do FFmpeg: " + e.getMessage());
        }

        try{
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                deleteOutputFile();
                throw new RuntimeException("FFmpeg process failed with exit code: " + exitCode);
            }
        } catch(InterruptedException e){
            Thread.currentThread().interrupt();
            throw new RuntimeException("Process was interrupted", e);
        }
    }

    private void deleteOutputFile() {
        if (outPath != null) {
            try {
                Files.delete(new File(outPath).toPath());
                LOGGER.info("Arquivo de saída deletado: " + outPath);
            } catch (IOException e) {
                LOGGER.warning("Erro ao deletar arquivo de saída: " + e.getMessage());
            }
        }
    }

    public String[] getSettings(){
        String encoderBoxValue = videoController.encoderComboBox.getValue();
        reencode = !encoderBoxValue.equals("Original (copy)");
        String labelCurrentQualitySettings = videoController.labelQualitySettings.getText();

        String encoder;
        String qualitySettings;
        double userVideoBitrate = videoController.videoBitrateSpinner.getValue();
        switch (encoderBoxValue) {
            case "H.265 (libx265)":
                encoder = "libx265";
                qualitySettings = (labelCurrentQualitySettings.equals("Bitrate (Mbps):")) ? "-b:v" : "-crf";
                break;
            case "NVENC (hevc_nvenc)":
                encoder = "hevc_nvenc";
                qualitySettings = (labelCurrentQualitySettings.equals("Bitrate (Mbps):")) ? "-b:v" : "-qp";
                break;
            case "AMF (hevc_amf)":
                encoder = "hevc_amf";
                qualitySettings = (labelCurrentQualitySettings.equals("Bitrate (Mbps):")) ? "-b:v" : "-qp";
                break;
            case "QSV (hevc_qsv)":
                encoder = "hevc_qsv";
                qualitySettings = (labelCurrentQualitySettings.equals("Bitrate (Mbps):")) ? "-b:v" : "-global_quality";
                break;
            default:
                encoder = "copy";
                qualitySettings = "-avoid_negative_ts";
                break;
        }

        String finalUserVideoBitrate;

        if (labelCurrentQualitySettings.equals("Bitrate (Mbps):")) {
            int bitrateKbps = (int) Math.round(userVideoBitrate * 1000.0);
            finalUserVideoBitrate = bitrateKbps + "k";
        }else {
            finalUserVideoBitrate = String.valueOf(userVideoBitrate);
        }

        return new String[]{encoder, qualitySettings, finalUserVideoBitrate};
    }

}

