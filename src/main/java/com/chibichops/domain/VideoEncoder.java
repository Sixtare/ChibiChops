package com.chibichops.domain;

/**
 * Video encoders offered to the user.
 */
public enum VideoEncoder {

    COPY("Original (copy)", "copy",
            "Copies the stream without re-encoding. Fastest, maintains original quality.",
            "CRF", false),
    LIBX265("H.265 (libx265)", "libx265",
            "Software H.265/HEVC codec. High compression, slow encoding, works on any PC.",
            "CRF", true),
    NVENC("NVENC (hevc_nvenc)", "hevc_nvenc",
            "NVIDIA hardware encoder. Fast, lower compression, requires NVIDIA GTX 900+ graphics card.",
            "QP", false),
    AMF("AMF (hevc_amf)", "hevc_amf",
            "AMD hardware encoder. Fast, lower compression, requires AMD Radeon RX 400+ graphics card.",
            "QP", false),
    QSV("QSV (hevc_qsv)", "hevc_qsv",
            "Intel Quick Sync hardware encoder. Fast, lower compression, requires Intel CPU with iGPU.",
            "Quality", false);

    private final String displayName;
    private final String ffmpegName;
    private final String description;
    private final String constantQualityName;
    private final boolean supportsPreset;

    VideoEncoder(String displayName,
                 String ffmpegName,
                 String description,
                 String constantQualityName,
                 boolean supportsPreset) {
        this.displayName = displayName;
        this.ffmpegName = ffmpegName;
        this.description = description;
        this.constantQualityName = constantQualityName;
        this.supportsPreset = supportsPreset;
    }

    public String displayName() {
        return displayName;
    }

    /** Name of the encoder on the FFmpeg command line. */
    public String ffmpegName() {
        return ffmpegName;
    }

    public String description() {
        return description;
    }

    /** Name of the constant-quality scale of this encoder: CRF, QP... */
    public String constantQualityName() {
        return constantQualityName;
    }

    /** Whether the {@link EncoderPreset} applies; hardware encoders ignore it. */
    public boolean supportsPreset() {
        return supportsPreset;
    }

    public boolean isCopy() {
        return this == COPY;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
