package com.example.videotrim;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.ProgressBar;
import javafx.util.Duration;
import org.bytedeco.ffmpeg.global.avcodec;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.Frame;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

public class VideoTrimmer {
    public static final Logger LOGGER = Logger.getLogger(VideoTrimmer.class.getName());
    private final VideoController videoController;
    private final VideoTrim videoTrim;
    private boolean reencode;

    public VideoTrimmer(VideoController videoController, VideoTrim videoTrim) {
        this.videoController = videoController;
        this.videoTrim = videoTrim;
    }
    @FXML private ProgressBar encodingProgress;
    public void trimVideo() {

        if (videoController.currentFilePath == null || videoController.currentFilePath.isEmpty()) {
            LOGGER.warning("Nenhum vídeo carregado para trimar.");
            return;
        }
        if (videoController.mediaPlayer == null) {
            LOGGER.warning("MediaPlayer não inicializado.");
            return;
        }

        long startMs = (long) videoController.mediaPlayer.getStartTime().toMillis();

        Duration stopDuration = videoController.mediaPlayer.getStopTime();
        long stopMs;
        if (stopDuration == null || stopDuration.isUnknown() || stopDuration.toMillis() <= 0) {
            if (videoController.mediaPlayer.getMedia() != null && videoController.mediaPlayer.getMedia().getDuration() != null) {
                stopMs = (long) videoController.mediaPlayer.getMedia().getDuration().toMillis();
            } else {
                LOGGER.warning("Stop time desconhecido e duração da mídia indisponível.");
                return;
            }
        } else {
            stopMs = (long) stopDuration.toMillis();
        }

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
        int dot = name.lastIndexOf('.');
        if (dot > 0) baseName = name.substring(0, dot);
        String outName = baseName + "-trimmed-" + startMs + "-" + stopMs + "-" + encoderName + ".mp4";
        String outPath = (parent != null ? parent + File.separator : "") + outName;

        LOGGER.info("Iniciando trim: " + videoController.currentFilePath + " -> " + outPath + " (" + startMs + " ms -> " + stopMs + " ms)");

        //todo fix this shit
        double videoBitrateUser = videoController.videoBitrateSlider.getValue() * 10000000;
        double videoBitrateMax = videoController.videoBitrateSlider.getMax() * 10000000;

        new Thread(() -> {
            try{
                splitFfmpeg(inFile.getPath(), outPath, startMs / 1000.0, stopMs / 1000.0);
            } catch (IOException e) {
                System.out.println("Erro ao cortar");
            }
        }, "split-thread").start();


        //videoTrim.encoderStage.show();

    }
    public void splitFfmpeg(String inputPath, String outputPath,
                                            double startTime, double endTime) throws IOException {
        String startFormat = String.format("%02d:%02d", (int)startTime / 60, (int)startTime % 60);
        String endFormat = String.format("%02d:%02d", (int)endTime / 60, (int)endTime % 60);

        String[] encoderSettings = getSettings();
        String encoder = encoderSettings[0];
        String qualitySettings = encoderSettings[1];

        System.out.println(encoder);

        List<String> command = new ArrayList<>();
        command.add("ffmpeg");
        command.add("-ss");
        command.add(startFormat);
        command.add("-to");
        command.add(endFormat);
        command.add("-i");
        command.add(inputPath);
        if (reencode) {
            command.add("-c:v");
            command.add(encoder);
            command.add(qualitySettings);
            command.add("23");
            command.add("-vtag");
            command.add("hvc1");
            command.add("-c:a");
            command.add("copy");
        }else {
            command.add("-c");
            command.add("copy");
            command.add("-avoid_negative_ts");
            command.add("1");
        }

        command.add(outputPath);

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);

        Process process = pb.start();

        // Read output to prevent blocking
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                System.out.println(line);
            }
        }

        try{
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new RuntimeException("FFmpeg process failed with exit code: " + exitCode);
            }
        } catch(InterruptedException e){
            Thread.currentThread().interrupt();
            throw new RuntimeException("Process was interrupted", e);
        }
    }

    public String[] getSettings(){
        String encoderBoxValue = videoController.encoderComboBox.getValue();
        reencode = !encoderBoxValue.equals("Original (copy)");

        String encoder;
        String qualitySettings;
        switch (encoderBoxValue) {
            case "H.265 (libx265)":
                encoder = "libx265";
                qualitySettings = "-crf";
                break;
            case "NVENC (hevc_nvenc)":
                encoder = "hevc_nvenc";
                qualitySettings = "-qp";
                break;
            case "AMF (hevc_amf)":
                encoder = "hevc_amf";
                qualitySettings = "-qp";
                break;
            case "QSV (hevc_qsv)":
                encoder = "hevc_qsv";
                qualitySettings = "-global_quality";
                break;
            default:
                encoder = "copy";
                qualitySettings = "-avoid_negative_ts";
                break;
        }
        return new String[]{encoder, qualitySettings};
    }

    public void oldVideoTrim(String inputPath, String outputPath,
                             double startTime, double endTime) {
        new Thread(() -> {
            try (FFmpegFrameGrabber grabber = new FFmpegFrameGrabber(videoController.currentFilePath)) {
                grabber.start();
                grabber.setTimestamp((long)startTime * 1000);

                int imageWidth = grabber.getImageWidth();
                int imageHeight = grabber.getImageHeight();
                double frameRate = grabber.getFrameRate() > 0 ? grabber.getFrameRate() : 30.0;
                int audioChannels = grabber.getAudioChannels();
                int sampleRate = grabber.getSampleRate();
                int videoBitrate =  grabber.getVideoBitrate();

//                System.out.println("Bitrate do user:" + videoBitrateUser);
//                System.out.println("Bitrate máximo do slider: " + videoBitrateMax);
//                System.out.println("Bitrate do vídeo final: " + videoBitrate);

                System.out.printf("Start time: %.2f s, Stop time: %.2f s%n", startTime / 1000.0, endTime / 1000.0);

                try (FFmpegFrameRecorder recorder = new FFmpegFrameRecorder(outputPath, imageWidth, imageHeight, audioChannels)) {
                    recorder.setFormat("mp4");
                    recorder.setVideoCodec(avcodec.AV_CODEC_ID_H264);
                    recorder.setPixelFormat(avutil.AV_PIX_FMT_YUV420P);
                    recorder.setVideoCodecName("libx264");
                    recorder.setVideoBitrate(videoBitrate);
                    recorder.setVideoOption("preset", "medium");

                    if (audioChannels > 0) recorder.setAudioCodecName("aac");
                    recorder.setFrameRate(frameRate);
                    if (sampleRate > 0) recorder.setSampleRate(sampleRate);
                    recorder.setAudioChannels(audioChannels);
                    recorder.start();

                    long startTs = (long)startTime * 1000;
                    long endTs = (long)endTime * 1000;
                    long totalDuration = endTs - startTs;

                    // Reset progress bar to 0
                    Platform.runLater(() -> {
                        if (encodingProgress != null) {
                            encodingProgress.setProgress(0);
                        }
                    });

                    Frame frame;
                    int frameCount = 0;
                    while (true) {
                        frame = grabber.grab();
                        if (frame == null) break;
                        long ts = grabber.getTimestamp();
                        if (ts > endTs) break;
                        recorder.record(frame);

                        frameCount++;
                        // Update progress every 10 frames to avoid too many UI updates
                        if (frameCount % 10 == 0) {
                            long currentProgress = ts - startTs;
                            double progress = Math.min(1.0, (double) currentProgress / totalDuration);
                            Platform.runLater(() -> {
                                if (encodingProgress != null) {
                                    encodingProgress.setProgress(progress);
                                }
                            });
                        }
                    }

                    // Set to 100% when complete
                    Platform.runLater(() -> {
                        if (encodingProgress != null) {
                            encodingProgress.setProgress(1.0);
                        }
                    });

                    LOGGER.info("Trim completo, arquivo gerado: " + outputPath);

                    // Fecha a janela de progresso na thread do JavaFX
                    Platform.runLater(() -> {
                        videoTrim.encoderStage.close();
                    });
                }
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Falha ao cortar vídeo", ex);
                // Fecha a janela mesmo em caso de erro
                Platform.runLater(() -> {
                    videoTrim.encoderStage.close();
                });
            }
        }, "trim-thread").start();
    }
}

