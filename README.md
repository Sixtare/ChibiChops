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
It brings its own Java runtime. The Windows package also includes [FFmpeg](https://ffmpeg.org); on Linux,
install it with your package manager: `ffmpeg` and `ffprobe` must be in your `PATH`.
To use another FFmpeg, set the `CHIBICHOPS_FFMPEG` / `CHIBICHOPS_FFPROBE` environment variables to the full
paths. FFmpeg 4.4 or newer works; re-encoding to H.265 in FLV (and reliably in WMV) needs 6.1 or newer.

**Linux** (x64): install FFmpeg with your package manager, then

```shell
tar -xzf ChibiChops-*-linux-x64.tar.gz
./ChibiChops/install.sh            # adds it to your application menu; --uninstall removes it
```

The app also runs without installing, with `ChibiChops/bin/ChibiChops`.

**Windows** (x64): extract the zip and run `ChibiChops\ChibiChops.exe`. The program is not signed, so
SmartScreen may ask for confirmation the first time ("More info", then "Run anyway").

On Linux the preview is decoded by the graphics card when it supports VA-API, which needs the card's VA-API
driver (part of Mesa for AMD and Intel). Without it, or for files the card cannot decode, the processor is
used. Should the preview look wrong on the card, start the app with `-Dchibichops.hwdecode=false`, for
example through `JAVA_TOOL_OPTIONS`.

ChibiChops is free software under the [GNU General Public License 3.0](LICENSE). The FFmpeg in the Windows
package is GPL too, and each release that ships it also offers its source code.
