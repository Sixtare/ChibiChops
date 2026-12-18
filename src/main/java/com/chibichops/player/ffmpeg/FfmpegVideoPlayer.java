package com.chibichops.player.ffmpeg;

import com.chibichops.domain.VideoInfo;
import com.chibichops.player.PlayerListener;
import com.chibichops.player.VideoPlayer;
import javafx.animation.AnimationTimer;
import javafx.animation.PauseTransition;
import javafx.scene.image.ImageView;
import javafx.stage.Window;
import javafx.util.Duration;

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
 * </ul>
 *
 * <h2>Keeping the processor free</h2>
 * <ul>
 *     <li>Frames are decoded at the size they are shown at ({@link PreviewGeometry}). When the window is
 *         resized, a second decoder prepares the new size alongside the first and takes over once it has
 *         caught up with the picture, so playback goes on undisturbed and the sound is not touched.</li>
 *     <li>Where possible the graphics card decodes and scales ({@link VideoAcceleration}); a file it cannot
 *         handle is decoded on the processor instead.</li>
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
    /** A resize has to settle for this long before the preview is decoded at the new size. */
    private static final Duration RESIZE_SETTLE = Duration.millis(250);
    /** How far ahead of the picture a replacement decoder starts, to be ready before it is needed. */
    private static final long REPLACEMENT_LEAD_MICROS = 500_000;

    private final DecoderCommands commands;
    private final VideoAcceleration acceleration = VideoAcceleration.detect();
    private final PauseTransition resizeSettled = new PauseTransition(RESIZE_SETTLE);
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

    private ImageView view;
    private VideoSurface surface;
    private VideoInfo video;
    private AudioOutput audioOutput;
    private AudioDecoder audioDecoder;
    /** The decoder whose frames are on screen. */
    private VideoStream stream;
    /** A decoder preparing to take over from {@link #stream} at another size, or {@code null}. */
    private VideoStream replacement;
    private int generation;
    /** Position of the picture on screen. */
    private long shownMicros;
    /** The graphics card could not decode the loaded video. */
    private boolean hardwareFailed;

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
        resizeSettled.setOnFinished(event -> adaptPreviewSize());
    }

    @Override
    public void attachVideoSurface(ImageView newView) {
        view = newView;
        surface = new VideoSurface(newView);
        newView.fitWidthProperty().addListener((obs, old, width) -> resizeSettled.playFromStart());
        newView.fitHeightProperty().addListener((obs, old, height) -> resizeSettled.playFromStart());
    }

    @Override
    public void load(VideoInfo newVideo) {
        Objects.requireNonNull(newVideo, "newVideo");
        if (surface == null) {
            throw new IllegalStateException("attachVideoSurface must be called before load");
        }
        releaseMedia();

        video = newVideo;
        hardwareFailed = false;
        audioOutput = newVideo.hasAudio() ? AudioOutput.open().orElse(null) : null;
        applyGain();

        startSession(0);
        if (stream != null) {
            LOG.log(System.Logger.Level.INFO, "Preview {0}x{1} @ {2} fps, {3} decoding, audio: {4}",
                    stream.geometry().width(), stream.geometry().height(), stream.geometry().frameRate(),
                    stream.hardware() ? "GPU" : "CPU", audioOutput != null);
        }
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
        restartReplacement();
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
        long target = Math.max(0, Math.min(lastFrameMicros(), positionMs * 1000));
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
        PreviewGeometry geometry = targetGeometry();
        // Seeking happens many times a second while scrubbing: the frame buffers are reused.
        FrameQueue reusable = stream != null && stream.geometry().equals(geometry) ? stream.frames() : null;
        closeDecoders();

        ended = false;
        awaitingFirstFrame = true;
        errorReported = false;
        shownMicros = micros;
        if (reusable != null) {
            reusable.recycleAllReady();
        }
        clock.reset(micros);
        if (audioOutput != null) {
            audioOutput.resetTo(micros);
        }

        try {
            stream = openStream(micros, geometry, reusable);
            if (audioOutput != null) {
                audioDecoder = new AudioDecoder(commands.audio(video.file(), micros), audioOutput, generation);
                audioDecoder.start();
            }
        } catch (IOException e) {
            closeDecoders();
            reportStartFailure(e);
        }
        updatePulse();
    }

    /** Starts decoding the video at {@code startMicros} into {@code reusable}, or into new buffers. */
    private VideoStream openStream(long startMicros, PreviewGeometry geometry, FrameQueue reusable)
            throws IOException {
        boolean hardware = acceleration == VideoAcceleration.VAAPI && !hardwareFailed
                && DecoderCommands.supportsVaapi(video.video());
        List<String> command = hardware
                ? commands.vaapiVideo(video.file(), startMicros, geometry, video.video())
                : commands.video(video.file(), startMicros, geometry);
        FrameQueue frames = reusable != null ? reusable : new FrameQueue(FrameQueue.capacityFor(
                geometry.frameBytes(), FRAME_MEMORY_BUDGET, MIN_BUFFERED_FRAMES, MAX_BUFFERED_FRAMES),
                geometry.frameBytes());

        VideoDecoder decoder = new VideoDecoder(command, frames, ++generation, startMicros, geometry.frameRate());
        decoder.start();
        return new VideoStream(decoder, frames, geometry, generation, startMicros, hardware);
    }

    /** The preview size that suits the area the video is shown in now. */
    private PreviewGeometry targetGeometry() {
        Window window = view.getScene() == null ? null : view.getScene().getWindow();
        double scaleX = window == null ? 1 : window.getOutputScaleX();
        double scaleY = window == null ? 1 : window.getOutputScaleY();
        return PreviewGeometry.forDisplay(video.video(), view.getFitWidth() * scaleX, view.getFitHeight() * scaleY);
    }

    // ----- Changing the preview size -----

    private void adaptPreviewSize() {
        if (stream == null) {
            return;
        }
        PreviewGeometry target = targetGeometry();
        PreviewGeometry coming = replacement != null ? replacement.geometry() : stream.geometry();
        if (target.equals(coming)) {
            return;
        }
        discardReplacement();
        if (!target.equals(stream.geometry())) {
            prepareReplacement(target);
        }
        updatePulse();
    }

    private void prepareReplacement(PreviewGeometry geometry) {
        long start = shownMicros;
        if (playing) {
            // Ahead of the picture, on the frame times of the running stream so that the cadence is kept.
            double frame = geometry.frameDurationMicros();
            long ahead = clock.nowMicros() + REPLACEMENT_LEAD_MICROS - stream.startMicros();
            start = stream.startMicros() + Math.round(Math.ceil(ahead / frame) * frame);
        }
        try {
            replacement = openStream(Math.max(0, Math.min(lastFrameMicros(), start)), geometry, null);
        } catch (IOException e) {
            // The current size keeps playing.
            LOG.log(System.Logger.Level.WARNING, "Could not change the preview size", e);
        }
    }

    /** A replacement prepared while playing starts ahead of the picture, which a paused player never reaches. */
    private void restartReplacement() {
        if (replacement != null) {
            PreviewGeometry geometry = replacement.geometry();
            discardReplacement();
            prepareReplacement(geometry);
        }
    }

    /**
     * Switches to the replacement decoder if it has caught up with the picture, and returns its frame to
     * show; {@code null} while the current decoder has to carry on.
     */
    private VideoFrame takeOverIfReady(long deadlineMicros) {
        VideoStream next = replacement;
        boolean running = clock.isRunning();
        double frame = next.geometry().frameDurationMicros();
        VideoFrame head;
        while ((head = next.frames().peekReady()) != null
                && running && head.presentationMicros < deadlineMicros - frame) {
            next.frames().recycle(next.frames().pollReady()); // The picture has moved past this one.
        }
        if (head == null) {
            if (next.decoder().isEndOfStream()) {
                abandonReplacement();
            }
            return null;
        }
        boolean due = !playing || (running && head.presentationMicros <= deadlineMicros);
        boolean buffered = !playing || next.frames().readyCount() >= PREROLL_FRAMES || next.decoder().isEndOfStream();
        if (!due || !buffered) {
            return null;
        }
        stream.close();
        stream = next;
        replacement = null;
        return next.frames().pollReady();
    }

    /** The replacement ended without a frame to show. */
    private void abandonReplacement() {
        PreviewGeometry geometry = replacement.geometry();
        boolean cardGaveUp = replacement.hardware() && replacement.decoder().hasFailed();
        discardReplacement();
        if (cardGaveUp) {
            hardwareFailed = true;
            prepareReplacement(geometry);
        }
    }

    private void discardReplacement() {
        if (replacement != null) {
            replacement.close();
            replacement = null;
        }
    }

    // ----- Falling back from the graphics card -----

    private boolean hasHardwareGivenUp() {
        return stream.hardware() && stream.decoder().isEndOfStream() && stream.decoder().hasFailed()
                && !hasCurrentFrames();
    }

    /** Decodes on the processor from where the graphics card stopped; the clock and the sound carry on. */
    private void retryOnProcessor() {
        LOG.log(System.Logger.Level.INFO, "The graphics card could not decode {0}; using the processor",
                video.file().getFileName());
        hardwareFailed = true;
        discardReplacement();
        long from = awaitingFirstFrame ? stream.startMicros() : shownMicros;
        PreviewGeometry geometry = targetGeometry();
        FrameQueue reusable = stream.geometry().equals(geometry) ? stream.frames() : null;
        stream.close();
        if (reusable != null) {
            reusable.recycleAllReady();
        }
        try {
            stream = openStream(from, geometry, reusable);
        } catch (IOException e) {
            closeDecoders();
            reportStartFailure(e);
        }
    }

    /**
     * Runs the presentation timer only while there is something to present: during playback, or until the
     * frame at a new position is shown. A paused player costs nothing.
     */
    private void updatePulse() {
        boolean needed = stream != null && (playing || awaitingFirstFrame || replacement != null);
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
        if (stream == null) {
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
        if (hasHardwareGivenUp()) {
            retryOnProcessor();
            return;
        }
        if (playing && !clock.isRunning() && isBufferedEnoughToStart(nowNanos)) {
            if (audioOutput != null) {
                audioOutput.start();
            }
            clock.start();
        }
        if (clock.isRunning() && isAudioClockUsable()) {
            clock.syncTo(audioOutput.playedMicros());
        }

        long deadline = clock.nowMicros() + refresh.periodNanos() / 2_000;
        VideoFrame frame = replacement != null ? takeOverIfReady(deadline) : null;
        if (frame == null) {
            frame = clock.isRunning() ? latestDueFrame(deadline) : firstFrameWhilePaused();
        }
        if (frame != null) {
            surface.render(stream.geometry().width(), stream.geometry().height(), frame.pixels);
            shownMicros = frame.presentationMicros;
            stream.frames().recycle(frame);
            awaitingFirstFrame = false;
            firePositionChanged(shownMicros / 1000);
        }

        checkEndOfStream();
    }

    private boolean isBufferedEnoughToStart(long nowNanos) {
        boolean videoReady = stream.frames().readyCount() >= PREROLL_FRAMES || stream.decoder().isEndOfStream();
        boolean audioReady = audioDecoder == null
                || audioOutput.bufferedBytes() >= PREROLL_AUDIO_BYTES
                || audioDecoder.isEndOfStream();
        return (videoReady && audioReady) || nowNanos - playRequestedAt > PREROLL_TIMEOUT_NANOS;
    }

    /** The sound card position is a valid reference while it advances through decoded audio. */
    private boolean isAudioClockUsable() {
        if (audioDecoder == null || !audioOutput.hasStartedPlaying()) {
            return false;
        }
        boolean drained = audioDecoder.isEndOfStream() && audioOutput.bufferedBytes() == 0;
        return !drained;
    }

    /** The most recent frame due by {@code deadlineMicros}; older due frames are skipped. */
    private VideoFrame latestDueFrame(long deadlineMicros) {
        FrameQueue frames = stream.frames();
        VideoFrame due = null;
        VideoFrame next;
        while ((next = frames.peekReady()) != null) {
            if (next.generation != stream.generation()) {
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
        FrameQueue frames = stream.frames();
        VideoFrame next;
        while ((next = frames.peekReady()) != null && next.generation != stream.generation()) {
            frames.recycle(frames.pollReady());
        }
        return awaitingFirstFrame ? frames.pollReady() : null;
    }

    private void checkEndOfStream() {
        if (!stream.decoder().isEndOfStream() || hasCurrentFrames() || hasHardwareGivenUp()) {
            return;
        }
        // Nothing (more) to show at this position, e.g. after seeking to the very end while paused.
        awaitingFirstFrame = false;
        String failure = stream.decoder().failure();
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
            discardReplacement();
            pause();
            fireFinished();
        }
    }

    private boolean hasCurrentFrames() {
        VideoFrame next = stream.frames().peekReady();
        return next != null && next.generation == stream.generation();
    }

    private long frameDurationMicros() {
        return Math.round(PreviewGeometry.forStream(video.video()).frameDurationMicros());
    }

    /** The last frame starts one frame before the end: seeking further would leave nothing to show. */
    private long lastFrameMicros() {
        return Math.max(0, video.durationMs() * 1000 - frameDurationMicros());
    }

    private void applyGain() {
        if (audioOutput != null) {
            audioOutput.setGain(muted ? 0 : volume);
        }
    }

    private void closeDecoders() {
        discardReplacement();
        if (stream != null) {
            stream.close();
            stream = null;
        }
        if (audioDecoder != null) {
            audioDecoder.close();
            audioDecoder = null;
        }
    }

    private void releaseMedia() {
        resizeSettled.stop();
        pulse.stop();
        pulseRunning = false;
        closeDecoders();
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
        video = null;
        ended = false;
    }

    private void reportStartFailure(IOException e) {
        reportError("Could not start FFmpeg to play the video.", String.valueOf(e.getMessage()));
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

    /** A running video decoder and the frames it fills. */
    private record VideoStream(VideoDecoder decoder, FrameQueue frames, PreviewGeometry geometry,
                               int generation, long startMicros, boolean hardware) {

        void close() {
            decoder.close();
        }
    }
}
