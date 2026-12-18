package com.chibichops.ui;

import com.chibichops.domain.Container;
import com.chibichops.domain.EncoderPreset;
import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.QualityMode;
import com.chibichops.domain.QualitySetting;
import com.chibichops.domain.VideoEncoder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExportSummaryTest {

    private static ExportSettings settings(VideoEncoder encoder, QualityMode mode, double value, Container container) {
        return new ExportSettings(encoder, EncoderPreset.DEFAULT, new QualitySetting(mode, value), container);
    }

    @Test
    void describesFormatAndVideoTreatment() {
        assertEquals("MP4 (Lossless)",
                ExportSummary.describe(settings(VideoEncoder.COPY, QualityMode.BITRATE, 8, Container.MP4)));
        assertEquals("WEBM (VP9)",
                ExportSummary.describe(settings(VideoEncoder.LIBX265, QualityMode.BITRATE, 8, Container.WEBM)));
        assertEquals("MKV (H.265 · CRF 23)",
                ExportSummary.describe(settings(VideoEncoder.LIBX265, QualityMode.CONSTANT_QUALITY, 23, Container.MKV)));
        assertEquals("MOV (H.265 NVENC · 8.5 Mbps)",
                ExportSummary.describe(settings(VideoEncoder.NVENC, QualityMode.BITRATE, 8.5, Container.MOV)));
        assertEquals("MP4 (H.265 QSV · Quality 20)",
                ExportSummary.describe(settings(VideoEncoder.QSV, QualityMode.CONSTANT_QUALITY, 20, Container.MP4)));
    }
}
