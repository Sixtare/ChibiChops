package com.example.videotrim;

import javafx.util.Duration;
import org.bytedeco.ffmpeg.global.avcodec;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.Frame;

import java.io.File;
import java.util.logging.Level;
import java.util.logging.Logger;

public class VideoTrimmer {
    public static final Logger LOGGER = Logger.getLogger(VideoTrimmer.class.getName());
    private final VideoController videoController;

    public VideoTrimmer(VideoController videoController) {
        this.videoController = videoController;
    }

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
        int dot = name.lastIndexOf('.');
        if (dot > 0) baseName = name.substring(0, dot);
        String outName = baseName + "-trimmed-" + startMs + "-" + stopMs + ".mp4";
        String outPath = (parent != null ? parent + File.separator : "") + outName;

        LOGGER.info("Iniciando trim: " + videoController.currentFilePath + " -> " + outPath + " (" + startMs + " ms -> " + stopMs + " ms)");

        // Executa o processo de trimming em uma thread de fundo para não bloquear a UI
        new Thread(() -> {
            try (FFmpegFrameGrabber grabber = new FFmpegFrameGrabber(videoController.currentFilePath)) {
                grabber.start();
                grabber.setTimestamp(startMs * 1000);

                int imageWidth = grabber.getImageWidth();
                int imageHeight = grabber.getImageHeight();
                double frameRate = grabber.getFrameRate() > 0 ? grabber.getFrameRate() : 30.0;
                int audioChannels = grabber.getAudioChannels();
                int sampleRate = grabber.getSampleRate();

                int videoBitrateUser = (int) (videoController.videoBitrateSlider.getValue() * 10000000);
                int videoBitrate = videoBitrateUser > 0 ? videoBitrateUser : grabber.getVideoBitrate();
                System.out.println("Bitrate do vídeo user: " + videoBitrateUser);
                System.out.println("Bitrate do vídeo final: " + videoBitrate);

                try (FFmpegFrameRecorder recorder = new FFmpegFrameRecorder(outPath, imageWidth, imageHeight, audioChannels)) {
                    recorder.setFormat("mp4");
                    recorder.setVideoCodec(avcodec.AV_CODEC_ID_H264);
                    recorder.setPixelFormat(avutil.AV_PIX_FMT_YUV420P);
                    recorder.setVideoCodecName("libx265");
                    recorder.setVideoBitrate(videoBitrate);
                    recorder.setVideoOption("crf", "23");
                    recorder.setVideoOption("preset", "medium");
                    recorder.setVideoOption("maxrate", String.valueOf(videoBitrate));
                    recorder.setVideoOption("bufsize", String.valueOf(videoBitrate * 2));

                    if (audioChannels > 0) recorder.setAudioCodecName("aac");
                    recorder.setFrameRate(frameRate);
                    if (sampleRate > 0) recorder.setSampleRate(sampleRate);
                    recorder.setAudioChannels(audioChannels);
                    recorder.start();

                    long endTs = stopMs * 1000;
                    Frame frame;
                    while (true) {
                        frame = grabber.grab();
                        if (frame == null) break;
                        long ts = grabber.getTimestamp();
                        if (ts > endTs) break;
                        recorder.record(frame);
                    }

                    LOGGER.info("Trim completo, arquivo gerado: " + outPath);
                }
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Falha ao cortar vídeo", ex);
            }
        }, "trim-thread").start();
    }
}

