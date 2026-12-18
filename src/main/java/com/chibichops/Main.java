package com.chibichops;

import javafx.application.Application;

/**
 * Entry point. Kept separate from {@link ChibiChopsApp} because a main class that extends
 * {@link Application} refuses to start when JavaFX is on the class path instead of the module path.
 */
public final class Main {

    /**
     * JavaFX pulse rate, in Hz. The default (60) is implemented as a 16 ms timer, i.e. 62.5 Hz, which beats
     * against 60 fps video and, where rendering is not throttled by vsync, leaves gaps of a whole pulse
     * between frames. At 500 Hz each video frame is presented within 2 ms of its due time; measured on
     * 1080p60, this removes all uneven frame durations at no extra CPU cost, because pulses with nothing
     * new to draw are almost free. Can be overridden with {@code -Djavafx.animation.pulse=...}.
     */
    static final String PULSE_RATE_HZ = "500";

    private Main() {
    }

    public static void main(String[] args) {
        if (System.getProperty("javafx.animation.pulse") == null) {
            System.setProperty("javafx.animation.pulse", PULSE_RATE_HZ);
        }
        Application.launch(ChibiChopsApp.class, args);
    }
}
