package com.chibichops.player;

import com.chibichops.domain.VideoInfo;
import javafx.scene.image.ImageView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrimPlaybackTest {

    private FakePlayer player;
    private TrimPlayback playback;

    @BeforeEach
    void setUp() {
        player = new FakePlayer();
        playback = new TrimPlayback(player);
        playback.reset(10_000);
    }

    @Test
    void followsThePlayerPosition() {
        player.play();
        player.emitPosition(1234);
        assertEquals(1234, playback.playheadProperty().get());
        assertTrue(playback.playingProperty().get());
    }

    @Test
    void pausesAtTheEndOfTheRangeAndRestartsFromItsStart() {
        playback.setTrimRange(2000, 6000);
        player.play();
        player.emitPosition(6010);

        assertFalse(player.isPlaying());
        assertEquals(6000, playback.playheadProperty().get());

        player.seeks.clear();
        playback.togglePlay();
        assertEquals(List.of(2000L), player.seeks);
        assertTrue(player.isPlaying());
        assertEquals(2000, playback.playheadProperty().get());
    }

    @Test
    void seeksAreClampedToTheRange() {
        playback.setTrimRange(2000, 6000);
        player.seeks.clear();

        playback.seek(500);
        playback.seek(9000);

        assertEquals(List.of(2000L, 6000L), player.seeks);
    }

    @Test
    void draggingTheStartPastThePlayheadSeeksOnceOnRelease() {
        player.play();
        player.emitPosition(3000);
        player.seeks.clear();

        playback.beginTrimAdjust();
        playback.setTrimRange(3500, 10_000);
        playback.setTrimRange(4000, 10_000);
        player.emitPosition(3100); // Ignored: the handle holds the playhead.
        assertEquals(4000, playback.playheadProperty().get());
        assertTrue(player.seeks.isEmpty());

        playback.endTrimAdjust();
        assertEquals(List.of(4000L), player.seeks);
        assertTrue(player.isPlaying(), "playback state is kept");
    }

    @Test
    void draggingTheEndBelowThePlayheadStopsThere() {
        player.play();
        player.emitPosition(7000);

        playback.beginTrimAdjust();
        playback.setTrimRange(0, 5000);
        playback.endTrimAdjust();

        assertEquals(List.of(5000L), player.seeks);
        assertFalse(player.isPlaying());
        assertEquals(5000, playback.playheadProperty().get());
    }

    @Test
    void extendingTheEndAfterReachingItResumesPlayback() {
        playback.setTrimRange(0, 5000);
        player.play();
        player.emitPosition(5000);
        assertFalse(player.isPlaying());

        playback.beginTrimAdjust();
        playback.setTrimRange(0, 8000);
        playback.endTrimAdjust();

        assertTrue(player.isPlaying());
    }

    @Test
    void changingTheRangeWithoutDraggingAppliesImmediately() {
        player.emitPosition(1000);
        player.seeks.clear();

        playback.setTrimRange(2500, 10_000);

        assertEquals(List.of(2500L), player.seeks);
        assertEquals(2500, playback.playheadProperty().get());
    }

    @Test
    void endOfFileStopsAtTheRangeEnd() {
        player.play();
        player.finish();

        assertFalse(playback.playingProperty().get());
        assertEquals(10_000, playback.playheadProperty().get());
        playback.togglePlay();
        assertEquals(0, playback.playheadProperty().get());
        assertTrue(player.isPlaying());
    }

    @Test
    void seekingAfterTheEndAllowsResumingFromThere() {
        playback.setTrimRange(0, 5000);
        player.play();
        player.emitPosition(5000);

        playback.seek(3000);
        player.emitPosition(3000);
        assertEquals(3000, playback.playheadProperty().get());

        player.seeks.clear();
        playback.togglePlay();
        assertTrue(player.seeks.isEmpty(), "resumes where the user seeked");
        assertTrue(player.isPlaying());
    }

    /** Synchronous stand-in for a real player. */
    private static final class FakePlayer implements VideoPlayer {

        final List<Long> seeks = new ArrayList<>();
        private final List<PlayerListener> listeners = new ArrayList<>();
        private boolean playing;

        void emitPosition(long positionMs) {
            listeners.forEach(l -> l.onPositionChanged(positionMs));
        }

        void finish() {
            playing = false;
            listeners.forEach(l -> l.onPlayingChanged(false));
            listeners.forEach(PlayerListener::onFinished);
        }

        @Override
        public void attachVideoSurface(ImageView view) {
        }

        @Override
        public void load(VideoInfo video) {
        }

        @Override
        public void unload() {
        }

        @Override
        public void play() {
            if (!playing) {
                playing = true;
                listeners.forEach(l -> l.onPlayingChanged(true));
            }
        }

        @Override
        public void pause() {
            if (playing) {
                playing = false;
                listeners.forEach(l -> l.onPlayingChanged(false));
            }
        }

        @Override
        public boolean isPlaying() {
            return playing;
        }

        @Override
        public void seek(long positionMs) {
            seeks.add(positionMs);
        }

        @Override
        public void setVolume(double volume) {
        }

        @Override
        public void setMuted(boolean muted) {
        }

        @Override
        public void addListener(PlayerListener listener) {
            listeners.add(listener);
        }

        @Override
        public void close() {
        }
    }
}
