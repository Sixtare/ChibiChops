package com.chibichops.ui;

import com.chibichops.domain.ExportSettings;
import com.chibichops.domain.QualityMode;
import com.chibichops.domain.QualitySetting;
import com.chibichops.domain.VideoEncoder;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * One-line description of export settings, such as {@code MP4 (Lossless)} or {@code MKV (H.265 · CRF 23)}.
 */
public final class ExportSummary {

    private ExportSummary() {
    }

    public static String describe(ExportSettings settings) {
        String format = settings.container().name();
        if (settings.container().requiresVp9Video()) {
            return format + " (VP9)";
        }
        if (settings.copiesVideo()) {
            return format + " (Lossless)";
        }
        return format + " (" + codecName(settings.encoder()) + " · " + quality(settings) + ")";
    }

    private static String codecName(VideoEncoder encoder) {
        return encoder == VideoEncoder.LIBX265 ? "H.265" : "H.265 " + encoder.name();
    }

    private static String quality(ExportSettings settings) {
        QualitySetting quality = settings.quality();
        if (quality.mode() == QualityMode.BITRATE) {
            DecimalFormat megabits = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.ROOT));
            return megabits.format(quality.value()) + " Mbps";
        }
        return settings.encoder().constantQualityName() + " " + quality.constantQuality();
    }
}
