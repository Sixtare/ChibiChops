package com.chibichops.domain;

/**
 * How the output quality of a re-encode is controlled.
 */
public enum QualityMode {
    /** Target an average bitrate, in megabits per second. */
    BITRATE,
    /** Target a constant visual quality (CRF / QP), letting the bitrate vary. */
    CONSTANT_QUALITY;

    public QualityMode toggled() {
        return this == BITRATE ? CONSTANT_QUALITY : BITRATE;
    }
}
