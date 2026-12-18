<p align="center">
  <img src="packaging/icon/chibichops.svg" width="96" alt="">
</p>

<h1 align="center">ChibiChops</h1>

<p align="center">
  Trim, convert and compress videos, without the weight of a video editor.
</p>

<p align="center">
  <a href="https://github.com/Sixtare/ChibiChops/releases/latest"><b>Download for Linux and Windows</b></a>
</p>

![The editor: a queue of videos, a cut picked on the audio waveform and the output settings](docs/screenshot.png)

![A batch being converted, with the progress of each video](docs/screenshot-export.png)

## Features

- Open MP4, MKV, AVI, MOV, FLV, WMV and WebM videos (file chooser or drag and drop) and play them with sound
- Convert many videos in one go: each one can have its own cut, the output settings apply to all, a video
  that fails does not stop the others, and the batch can be cancelled
- Save next to each source or into a folder of your choice
- Remove videos from the list one by one or all at once
- Pick the segment to keep by dragging its edges over the audio waveform; playback stays inside it
- Export the segment as-is (stream copy, instant and lossless) or re-encoded to H.265 with:
  - `libx265` (software, any PC), NVENC (NVIDIA), AMF (AMD) or Quick Sync (Intel)
  - a target bitrate or a constant quality (CRF/QP), and an encoding preset for `libx265`
- Convert to any of the formats above; WebM is always encoded as VP9 + Opus
- Estimated output size before exporting

Outputs are named after the source, the cut and the encoder (`holiday-trimmed-1500-9000-libx265.mkv`), or
`holiday-converted-libx265.mkv` for a whole video. Existing files are never overwritten.

In a batch, a target bitrate higher than that of a source is lowered to the source's.

## Install

Download the package for your system from the [latest release](https://github.com/Sixtare/ChibiChops/releases/latest).
It brings its own Java runtime, so the only thing to install besides it is
[FFmpeg](https://ffmpeg.org/download.html): `ffmpeg` and `ffprobe` must be in your `PATH`
(or set the `CHIBICHOPS_FFMPEG` / `CHIBICHOPS_FFPROBE` environment variables to their full paths).
FFmpeg 4.4 or newer works; re-encoding to H.265 in FLV (and reliably in WMV) needs FFmpeg 6.1 or newer.

**Linux** (x64): install FFmpeg with your package manager, then

```shell
tar -xzf ChibiChops-*-linux-x64.tar.gz
./ChibiChops/install.sh            # adds it to your application menu; --uninstall removes it
```

The app also runs without installing, with `ChibiChops/bin/ChibiChops`.

**Windows** (x64): install FFmpeg (for example `winget install ffmpeg`), extract the zip and run
`ChibiChops\ChibiChops.exe`. The program is not signed, so SmartScreen may ask for confirmation the first
time ("More info", then "Run anyway").

On Linux the preview is decoded by the graphics card when it supports VA-API, which needs the card's VA-API
driver (part of Mesa for AMD and Intel). Without it, or for files the card cannot decode, the processor is
used. Should the preview look wrong on the card, start the app with `-Dchibichops.hwdecode=false`, for
example through `JAVA_TOOL_OPTIONS`.

## Building from source

Needs JDK 21 or newer, and FFmpeg as above. Video playback is built in: there is no media framework to
install. macOS has no package; running from source should work there too, but it has not been tested.

```shell
./mvnw javafx:run        # Windows: mvnw.cmd javafx:run
packaging/package.sh     # self-contained package in target/dist (Linux, or Git Bash on Windows)
```

Pushing a tag such as `v2.0.0` makes GitHub Actions test and package both systems and draft the release.

## Testing

```shell
./mvnw test
```

Tests that drive the real FFmpeg (probing, exporting to every format, playback decoding) generate their own
sample videos and are skipped automatically when FFmpeg is not installed.

## Architecture

```
com.chibichops
├── Main, ChibiChopsApp      entry point; the only place where implementations are wired together
├── domain                   pure model and rules: no JavaFX, no FFmpeg
│                            (VideoInfo, TimeRange, ExportSettings, Container, SizeEstimator...)
├── media                    interfaces: VideoProber, VideoExporter, WaveformReader
│   └── ffmpeg               their implementations, on top of the ffprobe/ffmpeg command-line tools
├── player                   VideoPlayer interface and TrimPlayback (keeps playback inside the trim range)
│   └── ffmpeg               the playback engine
├── ui                       FXML controllers, one per view, the shared EditorModel and the Theme
│   └── controls             reusable controls (TrimTimeline, IconView)
└── platform                 OS-specific integration (Windows title bar theme)
```

Controllers receive their dependencies through their constructors (FXMLLoader controller factory) and talk
to each other only through `EditorModel`. Adding an encoder or a container means adding an enum constant to
`VideoEncoder` or `Container`; replacing FFmpeg means implementing `VideoProber`, `VideoExporter`,
`WaveformReader` and `VideoPlayer`.

### Playback engine

Playback uses FFmpeg, which the exporter already needs, instead of a separate media framework:

- one FFmpeg process decodes the video to raw BGRA frames, another decodes the audio to PCM, each through
  its own pipe;
- frames go through a fixed pool of pre-allocated buffers (no garbage per frame) and are shown through a
  JavaFX `PixelBuffer`, the zero-conversion path to the GPU;
- audio plays through the JDK's Java Sound API, and the sound card position is the master clock: the
  video follows it smoothly, so they stay in sync (measured within 3 ms);
- each frame is presented on the display refresh nearest to its timestamp; JavaFX pulses run at 500 Hz
  (see `Main`) so that frames are never shown late;
- the preview is decoded at the size it is shown at, capped at 1080p / 60 fps; exports always use the
  original resolution. After a resize a second decoder prepares the new size and takes over once it has
  caught up, without touching the sound;
- on Linux the graphics card decodes and scales through VA-API, with the processor as fallback.

Measured on 1080p60 H.264: no dropped or late frames, frame-time deviation below 1 ms; no dropped frames
while resizing. On a Ryzen 5 5500 with a Radeon RX 6600, playing a 20 Mbps file takes about 3% of the
processor with the video shown 640 pixels wide, and about 12% at 1920.

## Credits

The interface uses the [Inter](https://github.com/rsms/inter) and
[JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) fonts, bundled under the SIL Open Font License
(see `src/main/resources/com/chibichops/fonts`).
