package com.chibichops.player.ffmpeg;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaybackClockTest {

    private long nanos;
    private PlaybackClock clock;

    @BeforeEach
    void setUp() {
        nanos = 1_000_000_000L;
        clock = new PlaybackClock(() -> nanos);
    }

    private void advanceMillis(long millis) {
        nanos += millis * 1_000_000;
    }

    @Test
    void standsStillUntilStartedAndWhilePaused() {
        clock.reset(5_000_000);
        advanceMillis(100);
        assertEquals(5_000_000, clock.nowMicros());
        assertFalse(clock.isRunning());

        clock.start();
        advanceMillis(250);
        assertEquals(5_250_000, clock.nowMicros());

        clock.pause();
        advanceMillis(1000);
        assertEquals(5_250_000, clock.nowMicros());

        clock.start();
        advanceMillis(50);
        assertEquals(5_300_000, clock.nowMicros());
    }

    @Test
    void smallDriftIsCorrectedGradually() {
        clock.reset(0);
        clock.start();
        advanceMillis(1000);

        clock.syncTo(1_040_000); // Audio 40 ms ahead.
        long afterOneSync = clock.nowMicros();
        assertTrue(afterOneSync > 1_000_000 && afterOneSync < 1_010_000, "moves only a little: " + afterOneSync);

        for (int i = 0; i < 200; i++) {
            clock.syncTo(1_040_000);
        }
        assertEquals(1_040_000, clock.nowMicros(), 100);
    }

    @Test
    void audioFarAheadSnapsTheClock() {
        clock.reset(0);
        clock.start();
        advanceMillis(100);

        clock.syncTo(600_000);

        assertEquals(600_000, clock.nowMicros());
    }

    @Test
    void neverGoesBackwardsWhenAudioIsBehind() {
        clock.reset(0);
        clock.start();
        advanceMillis(1000);
        long before = clock.nowMicros();

        for (int i = 0; i < 50; i++) {
            clock.syncTo(200_000);
            long now = clock.nowMicros();
            assertTrue(now >= before, "went back from " + before + " to " + now);
            before = now;
        }
    }

    @Test
    void resetMayGoBackwards() {
        clock.reset(0);
        clock.start();
        advanceMillis(500);
        clock.nowMicros();

        clock.reset(100_000);

        assertEquals(100_000, clock.nowMicros());
    }

    @Test
    void syncIsIgnoredWhileStopped() {
        clock.reset(1_000_000);
        clock.syncTo(9_000_000);
        assertEquals(1_000_000, clock.nowMicros());
    }
}
