package com.chibichops.player;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.ReadOnlyLongWrapper;

import java.util.Objects;

/**
 * Keeps playback inside the trim range selected by the user.
 * <ul>
 *     <li>Playback pauses when it reaches the end of the range; playing again restarts from its start.</li>
 *     <li>Seeks are clamped to the range.</li>
 *     <li>While a trim handle is dragged across the playhead, the playhead follows the handle; the player
 *         seeks once, when the handle is released.</li>
 *     <li>If playback had stopped at the end of the range and the end is moved further, playback resumes.</li>
 * </ul>
 * Confined to the JavaFX application thread, like {@link VideoPlayer}.
 */
public final class TrimPlayback {

    private final VideoPlayer player;
    private final ReadOnlyLongWrapper playhead = new ReadOnlyLongWrapper(this, "playhead");
    private final ReadOnlyBooleanWrapper playing = new ReadOnlyBooleanWrapper(this, "playing");

    private long startMs;
    private long endMs;
    /** Playback stopped at the end of the range (or of the file). */
    private boolean ended;
    /** A trim handle is being dragged. */
    private boolean adjusting;
    /** The playhead was moved by a trim handle and the player has not seeked there yet. */
    private boolean playheadPushed;

    public TrimPlayback(VideoPlayer player) {
        this.player = Objects.requireNonNull(player, "player");
        player.addListener(new PlayerEvents());
    }

    /** Current position shown to the user, always inside the trim range. */
    public ReadOnlyLongProperty playheadProperty() {
        return playhead.getReadOnlyProperty();
    }

    public ReadOnlyBooleanProperty playingProperty() {
        return playing.getReadOnlyProperty();
    }

    /** Starts over for a newly loaded video of {@code durationMs}, with the range covering all of it. */
    public void reset(long durationMs) {
        startMs = 0;
        endMs = durationMs;
        ended = false;
        adjusting = false;
        playheadPushed = false;
        playhead.set(0);
    }

    public void togglePlay() {
        if (player.isPlaying()) {
            player.pause();
            return;
        }
        if (ended || playhead.get() >= endMs) {
            moveTo(startMs);
        }
        ended = false;
        player.play();
    }

    /** Moves playback to {@code positionMs}, clamped to the trim range. */
    public void seek(long positionMs) {
        ended = false;
        playheadPushed = false;
        moveTo(clamp(positionMs));
    }

    /** Updates the trim range; the playhead is pushed inside it if needed. */
    public void setTrimRange(long newStartMs, long newEndMs) {
        startMs = newStartMs;
        endMs = newEndMs;
        long position = playhead.get();
        if (position < startMs || position > endMs) {
            playhead.set(clamp(position));
            playheadPushed = true;
        }
        if (!adjusting) {
            applyTrimAdjustment();
        }
    }

    /** A trim handle started being dragged: seeking is deferred to {@link #endTrimAdjust()}. */
    public void beginTrimAdjust() {
        adjusting = true;
    }

    /** The trim handle was released. */
    public void endTrimAdjust() {
        adjusting = false;
        applyTrimAdjustment();
    }

    private void applyTrimAdjustment() {
        if (playheadPushed) {
            playheadPushed = false;
            long position = playhead.get();
            player.seek(position);
            if (position >= endMs && player.isPlaying()) {
                player.pause();
                ended = true;
            }
        } else if (ended && playhead.get() < endMs) {
            ended = false;
            player.play();
        }
    }

    private void moveTo(long positionMs) {
        playhead.set(positionMs);
        player.seek(positionMs);
    }

    private long clamp(long positionMs) {
        return Math.max(startMs, Math.min(endMs, positionMs));
    }

    private final class PlayerEvents implements PlayerListener {

        @Override
        public void onPositionChanged(long positionMs) {
            if (playheadPushed || ended) {
                // The playhead is held by a trim handle, or parked at the end of the range.
                return;
            }
            if (positionMs >= endMs && player.isPlaying()) {
                ended = true;
                player.pause();
                playhead.set(endMs);
                return;
            }
            playhead.set(clamp(positionMs));
        }

        @Override
        public void onPlayingChanged(boolean isPlaying) {
            playing.set(isPlaying);
        }

        @Override
        public void onFinished() {
            ended = true;
            playhead.set(endMs);
        }
    }
}
