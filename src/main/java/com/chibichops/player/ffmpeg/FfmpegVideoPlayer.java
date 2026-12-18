package com.chibichops.player.ffmpeg;

import com.chibichops.domain.VideoInfo;
import com.chibichops.player.PlayerListener;
import com.chibichops.player.VideoPlayer;
import javafx.animation.AnimationTimer;
import javafx.scene.image.ImageView;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * {@link VideoPlayer} that decodes with FFmpeg and renders with JavaFX, without any media framework.
 *
 * <h2>Pipeline</h2>
 * <pre>
 *  ffmpeg (video) --BGRA pipe--> VideoDecoder thread --> FrameQueue --+
 *                                                                     +--> FX pulse: pick frame by clock --> VideoSurface
 *  ffmpeg (audio) --PCM pipe---> AudioDecoder thread --> AudioOutput --+   (sound card position steers the clock)
 * </pre>
 *
 * <h2>Why it does not stutter</h2>
 * <ul>
 *     <li>Frames are presented from an {@link AnimationTimer}, i.e. once per JavaFX pulse, which is synced
 *         to the display refresh: each frame is shown on the refresh nearest to its timestamp
 *         ({@link RefreshPeriodEstimator}), so timing jitter cannot cause uneven frame durations.</li>
 *     <li>Decoding runs ahead on its own thread into a pool of pre-allocated buffers, so the FX thread never
 *         waits for FFmpeg and playback allocates nothing per frame.</li>
 *     <li>Playback only starts once a few frames and some audio are buffered, after a seek as well.</li>
 *     <li>The clock follows the sound card smoothly ({@link PlaybackClock}); if decoding ever falls behind,
 *         late frames are skipped instead of slowing the picture down, so audio and video stay in sync.</li>
 *     <li>The preview resolution is bounded ({@link PreviewGeometry}) to keep the raw stream affordable.</li>
 * </ul>
 */
public final class FfmpegVideoPlayer implements VideoPlayer {

    private static final System.Logger LOG = System.getLogger(FfmpegVideoPlayer.class.getName());

    /** Frames that must be decoded before playback starts. */
    private static final int PREROLL_FRAMES = 3;
    /** Audio that must be buffered before playback starts: 60 ms. */
    private static final int PREROLL_AUDIO_BYTES =
            (int) (AudioOutput.FORMAT.getFrameRate() * 0.06) * AudioOutput.FORMAT.getFrameSize();
    /** Playback starts anyway after this long, so a slow source can never block it. */
    private static final long PREROLL_TIMEOUT_NANOS = 1_000_000_000L;
    /** Memory dedicated to decoded frames, and the bounds on how many frames that buys. */
    private static final long FRAME_MEMORY_BUDGET = 128L * 1024 * 1024;
    private static final int MIN_BUFFERED_FRAMES = 4;
    private static final int MAX_BUFFERED_FRAMES = 16;

    private final DecoderCommands commands;
    private final List<PlayerListener> listeners = new CopyOnWriteArrayList<>();
    private static final long NO_PULSE = Long.MIN_VALUE;

    private final PlaybackClock clock = new PlaybackClock(this::clockNanos);
    private final RefreshPeriodEstimator refresh = new RefreshPeriodEstimator();
    private final AnimationTimer pulse = new AnimationTimer() {
        @Override
        public void handle(long now) {
            onPulse(now);
        }
    };

    private VideoSurface surface;
    private VideoInfo video;
    private PreviewGeometry geometry;
    private FrameQueue frames;
    private AudioOutput audioOutput;
    private Session session;
    private int generation;

    private boolean pulseRunning;
    private boolean playing;
    private boolean ended;
    private boolean awaitingFirstFrame;
    private boolean errorReported;
    private long playRequestedAt;
    /** Timestamp of the pulse being handled, or {@link #NO_PULSE} outside of one. */
    private long pulseNanos = NO_PULSE;
    private double volume = 1.0;
    private boolean muted;

    public FfmpegVideoPlayer(Path ffmpeg) {
        this.commands = new DecoderCommands(Objects.requireNonNull(ffmpeg, "ffmpeg"));
    }

    @Override
    public void attachVideoSurface(ImageView view) {
        surface = new VideoSurface(view);
    }

    @Override
    public void load(VideoInfo newVideo) {
        Objects.requireNonNull(newVideo, "newVideo");
        if (surface == null) {
            throw new IllegalStateException("attachVideoSurface must be called before load");
        }
        releaseMedia();

        video = newVideo;
        geometry = PreviewGeometry.forStream(newVideo.video());
        int capacity = FrameQueue.capacityFor(
                geometry.frameBytes(), FRAME_MEMORY_BUDGET, MIN_BUFFERED_FRAMES, MAX_BUFFERED_FRAMES);
        frames = new FrameQueue(capacity, geometry.frameBytes());
        surface.configure(geometry.width(), geometry.height());
        audioOutput = newVideo.hasAudio() ? AudioOutput.open().orElse(null) : null;
        applyGain();
        LOG.log(System.Logger.Level.INFO, "Preview {0}x{1} @ {2} fps, {3} frame buffers, audio: {4}",
                geometry.width(), geometry.height(), geometry.frameRate(), capacity, audioOutput != null);

        startSession(0);
        play();
    }

    @Override
    public void unload() {
        releaseMedia();
    }

    @Override
    public void play() {
        if (video == null || playing) {
            return;
        }
        if (ended) {
            startSession(0);
        }
        playing = true;
        playRequestedAt = System.nanoTime();
        updatePulse();
        firePlayingChanged(true);
    }

    @Override
    public void pause() {
        if (!playing) {
            return;
        }
        playing = false;
        clock.pause();
        if (audioOutput != null) {
            audioOutput.pause();
        }
        updatePulse();
        firePlayingChanged(false);
    }

    @Override
    public boolean isPlaying() {
        return playing;
    }

    @Override
    public void seek(long positionMs) {
        if (video == null) {
            return;
        }
        // The last frame starts one frame before the end: seeking further would leave nothing to show.
        long lastFrameMicros = Math.max(0, video.durationMs() * 1000 - Math.round(geometry.frameDurationMicros()));
        long target = Math.max(0, Math.min(lastFrameMicros, positionMs * 1000));
        startSession(target);
        if (playing) {
            playRequestedAt = System.nanoTime();
        }
    }

    @Override
    public void setVolume(double newVolume) {
        volume = Math.max(0, Math.min(1, newVolume));
        applyGain();
    }

    @Override
    public void setMuted(boolean newMuted) {
        muted = newMuted;
        applyGain();
    }

    @Override
    public void addListener(PlayerListener listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    @Override
    public void close() {
        releaseMedia();
        listeners.clear();
    }

    /** Restarts decoding at {@code micros}; the clock is stopped until the new data is buffered. */
    private void startSession(long micros) {
        if (session != null) {
            session.close();
        }
        generation++;
        ended = false;
        awaitingFirstFrame = true;
        errorReported = false;
        frames.recycleAllReady();
        clock.reset(micros);
        if (audioOutput != null) {
            audioOutput.resetTo(micros);
        }

        session = new Session(generation, micros);
        try {
            session.start();
        } catch (IOException e) {
            session.close();
            session = null;
            reportError("Could not start FFmpeg to play the video.", String.valueOf(e.getMessage()));
        }
        updatePulse();
    }

    /**
     * Runs the presentation timer only while there is something to present: during playback, or until the
     * frame at a new position is shown. A paused player costs nothing.
     */
    private void updatePulse() {
        boolean needed = session != null && (playing || awaitingFirstFrame);
        if (needed && !pulseRunning) {
            refresh.reset();
            pulse.start();
            pulseRunning = true;
        } else if (!needed && pulseRunning) {
            pulse.stop();
            pulseRunning = false;
        }
    }

    /**
     * Inside a pulse the clock reads the pulse timestamp, which is the same for the whole frame being
     * prepared; reading the system time at varying points of the handler would add jitter.
     */
    private long clockNanos() {
        return pulseNanos != NO_PULSE ? pulseNanos : System.nanoTime();
    }

    private void onPulse(long nowNanos) {
        refresh.onPulse(nowNanos);
        if (session == null) {
            return;
        }
        pulseNanos = nowNanos;
        try {
            presentFrame(nowNanos);
        } finally {
            pulseNanos = NO_PULSE;
        }
        updatePulse();
    }

    private void presentFrame(long nowNanos) {
        if (playing && !clock.isRunning() && isBufferedEnoughToStart(nowNanos)) {
            if (audioOutput != null) {
                audioOutput.start();
            }
            clock.start();
        }
        if (clock.isRunning() && isAudioClockUsable()) {
            clock.syncTo(audioOutput.playedMicros());
        }

        VideoFrame frame = clock.isRunning()
                ? latestDueFrame(clock.nowMicros() + refresh.periodNanos() / 2_000)
                : firstFrameWhilePaused();
        if (frame != null) {
            surface.render(frame.pixels);
            long positionMs = frame.presentationMicros / 1000;
            frames.recycle(frame);
            awaitingFirstFrame = false;
            firePositionChanged(positionMs);
        }

        checkEndOfStream();
    }

    private boolean isBufferedEnoughToStart(long nowNanos) {
        boolean videoReady = frames.readyCount() >= PREROLL_FRAMES || session.video.isEndOfStream();
        boolean audioReady = session.audio == null
                || audioOutput.bufferedBytes() >= PREROLL_AUDIO_BYTES
                || session.audio.isEndOfStream();
        return (videoReady && audioReady) || nowNanos - playRequestedAt > PREROLL_TIMEOUT_NANOS;
    }

    /** The sound card position is a valid reference while it advances through decoded audio. */
    private boolean isAudioClockUsable() {
        if (session.audio == null || !audioOutput.hasStartedPlaying()) {
            return false;
        }
        boolean drained = session.audio.isEndOfStream() && audioOutput.bufferedBytes() == 0;
        return !drained;
    }

    /** The most recent frame due by {@code deadlineMicros}; older due frames are skipped. */
    private VideoFrame latestDueFrame(long deadlineMicros) {
        VideoFrame due = null;
        VideoFrame next;
        while ((next = frames.peekReady()) != null) {
            if (next.generation != generation) {
                frames.recycle(frames.pollReady());
                continue;
            }
            if (next.presentationMicros > deadlineMicros) {
                break;
            }
            if (due != null) {
                frames.recycle(due);
            }
            due = frames.pollReady();
        }
        return due;
    }

    /** After a seek while paused, the frame at the new position. */
    private VideoFrame firstFrameWhilePaused() {
        VideoFrame next;
        while ((next = frames.peekReady()) != null && next.generation != generation) {
            frames.recycle(frames.pollReady());
        }
        return awaitingFirstFrame ? frames.pollReady() : null;
    }

    private void checkEndOfStream() {
        if (!session.video.isEndOfStream() || hasCurrentFrames()) {
            return;
        }
        // Nothing (more) to show at this position, e.g. after seeking to the very end while paused.
        awaitingFirstFrame = false;
        String failure = session.video.failure();
        if (failure != null) {
            if (!errorReported) {
                errorReported = true;
                pause();
                reportError("The video could not be played.", failure);
            }
            return;
        }
        if (clock.isRunning() && !ended) {
            ended = true;
            pause();
            fireFinished();
        }
    }

    private boolean hasCurrentFrames() {
        VideoFrame next = frames.peekReady();
        return next != null && next.generation == generation;
    }

    private void applyGain() {
        if (audioOutput != null) {
            audioOutput.setGain(muted ? 0 : volume);
        }
    }

    private void releaseMedia() {
        pulse.stop();
        pulseRunning = false;
        if (session != null) {
            session.close();
            session = null;
        }
        if (audioOutput != null) {
            audioOutput.close();
            audioOutput = null;
        }
        if (surface != null) {
            surface.clear();
        }
        if (playing) {
            playing = false;
            firePlayingChanged(false);
        }
        clock.reset(0);
        frames = null;
        geometry = null;
        video = null;
        ended = false;
    }

    private void reportError(String message, String details) {
        LOG.log(System.Logger.Level.ERROR, message + System.lineSeparator() + details);
        listeners.forEach(l -> l.onError(message, details));
    }

    private void firePositionChanged(long positionMs) {
        listeners.forEach(l -> l.onPositionChanged(positionMs));
    }

    private void firePlayingChanged(boolean isPlaying) {
        listeners.forEach(l -> l.onPlayingChanged(isPlaying));
    }

    private void fireFinished() {
        listeners.forEach(PlayerListener::onFinished);
    }

    /** The decoders serving one playback position. */
    private final class Session implements AutoCloseable {

        final VideoDecoder video;
        final AudioDecoder audio;

        Session(int sessionGeneration, long startMicros) {
            Path file = FfmpegVideoPlayer.this.video.file();
            this.video = new VideoDecoder(commands.video(file, startMicros, geometry),
                    frames, sessionGeneration, startMicros, geometry.frameRate());
            this.audio = audioOutput == null
                    ? null
                    : new AudioDecoder(commands.audio(file, startMicros), audioOutput, sessionGeneration);
        }

        void start() throws IOException {
            video.start();
            if (audio != null) {
                audio.start();
            }
        }

        @Override
        public void close() {
            video.close();
            if (audio != null) {
                audio.close();
            }
        }
    }
}
