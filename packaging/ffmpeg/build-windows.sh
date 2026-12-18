#!/usr/bin/env bash
# Cross-compiles the ffmpeg.exe and ffprobe.exe shipped with the Windows package, with only the libraries
# ChibiChops uses, and archives the exact sources they were built from (the GPL requires offering them).
#
#   build-windows.sh OUTPUT_DIR
#
# Writes OUTPUT_DIR/bin (the programs and their licenses) and OUTPUT_DIR/ffmpeg-<version>-sources.tar.
# Needs, on Ubuntu 24.04: mingw-w64 nasm cmake meson ninja-build pkg-config make curl xz-utils git gcc libc6-dev
# Downloads are kept in SOURCES_DIR (by default OUTPUT_DIR/sources) and checked against sources.txt.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "${1:?usage: build-windows.sh OUTPUT_DIR}"
out=$(cd "$1" && pwd)
sources=${SOURCES_DIR:-$out/sources}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
prefix=$work/prefix
host=x86_64-w64-mingw32
jobs=$(nproc)
mkdir -p "$sources" "$prefix" "$work/shim" "$work/src"

# Download and verify.
grep -v '^#' "$here/sources.txt" | while read -r sum name url; do
    [ -f "$sources/$name" ] || curl -sSfL --retry 3 -o "$sources/$name" "$url"
    echo "$sum  $sources/$name" | sha256sum -c --quiet -
done
grep -v '^#' "$here/sources.txt" | while read -r _ name _; do
    tar -xf "$sources/$name" -C "$work/src"
done

# The compilers with POSIX threads, under the usual names.
for tool in gcc g++; do
    ln -s "$(command -v "$host-$tool-posix")" "$work/shim/$host-$tool"
done
export PATH="$work/shim:$PATH"
export PKG_CONFIG_LIBDIR="$prefix/lib/pkgconfig"

cat > "$work/toolchain.cmake" <<CMAKE
set(CMAKE_SYSTEM_NAME Windows)
set(CMAKE_SYSTEM_PROCESSOR x86_64)
set(CMAKE_C_COMPILER $host-gcc)
set(CMAKE_CXX_COMPILER $host-g++)
set(CMAKE_RC_COMPILER $host-windres)
set(CMAKE_ASM_NASM_COMPILER nasm)
set(CMAKE_FIND_ROOT_PATH $prefix)
CMAKE

cat > "$work/meson.cross" <<MESON
[binaries]
c = '$host-gcc'
ar = '$host-ar'
strip = '$host-strip'
windres = '$host-windres'
[host_machine]
system = 'windows'
cpu_family = 'x86_64'
cpu = 'x86_64'
endian = 'little'
MESON

step() {
    echo "== $1"
    cd "$work/src/$2"
}

step zlib zlib-1.3.2
make -s -j"$jobs" -f win32/Makefile.gcc PREFIX="$host-" libz.a
install -D -m 644 -t "$prefix/include" zlib.h zconf.h
install -D -m 644 -t "$prefix/lib" libz.a

step x264 x264-b35605ace3ddf7c1a5d67a2eb553f034aef41d55
./configure --host="$host" --cross-prefix="$host-" --prefix="$prefix" --enable-static --disable-cli
make -s -j"$jobs" install

# One library with 8, 10 and 12 bit encoding: the deeper two are built apart and merged into the first.
step x265 x265_4.2/source
x265() {
    cmake -S . -B "$1" -DCMAKE_TOOLCHAIN_FILE="$work/toolchain.cmake" -DCMAKE_INSTALL_PREFIX="$prefix" \
        -DCMAKE_BUILD_TYPE=Release -DENABLE_SHARED=OFF -DENABLE_CLI=OFF "${@:2}" > /dev/null
    cmake --build "$1" -j "$jobs" -- --quiet
}
x265 12bit -DHIGH_BIT_DEPTH=ON -DMAIN12=ON -DEXPORT_C_API=OFF
x265 10bit -DHIGH_BIT_DEPTH=ON -DEXPORT_C_API=OFF
mkdir -p 8bit
cp 12bit/libx265.a 8bit/libx265_main12.a
cp 10bit/libx265.a 8bit/libx265_main10.a
x265 8bit -DEXTRA_LIB="x265_main10.a;x265_main12.a" -DEXTRA_LINK_FLAGS=-L. \
    -DLINKED_10BIT=ON -DLINKED_12BIT=ON
cmake --install 8bit > /dev/null
(
    cd 8bit
    mv libx265.a libx265_main.a
    "$host-ar" -M <<MRI
CREATE libx265.a
ADDLIB libx265_main.a
ADDLIB libx265_main10.a
ADDLIB libx265_main12.a
SAVE
END
MRI
    cp libx265.a "$prefix/lib/libx265.a"
)
sed -i 's/-lgcc_s/-lgcc_eh/g' "$prefix/lib/pkgconfig/x265.pc"

step libvpx libvpx-1.17.0
CROSS="$host-" ./configure --target=x86_64-win64-gcc --prefix="$prefix" --as=nasm --enable-static \
    --disable-shared --disable-examples --disable-tools --disable-docs --disable-unit-tests \
    --enable-vp9-highbitdepth
make -s -j"$jobs" install

step opus opus-1.6.1
./configure --host="$host" --prefix="$prefix" --disable-shared --enable-static --disable-doc \
    --disable-extra-programs --disable-stack-protector
make -s -j"$jobs" install

step lame lame-3.100
./configure --host="$host" --prefix="$prefix" --disable-shared --enable-static --disable-frontend
make -s -j"$jobs" install

step dav1d dav1d-1.5.5
meson setup build --cross-file "$work/meson.cross" --prefix="$prefix" --libdir=lib --buildtype=release \
    --default-library=static -Denable_tools=false -Denable_tests=false > /dev/null
ninja -C build install > /dev/null

step nv-codec-headers nv-codec-headers-12.2.72.0
make -s PREFIX="$prefix" install

step AMF amf-headers-v1.5.3
mkdir -p "$prefix/include"
cp -r AMF "$prefix/include/"

step libvpl libvpl-2.17.0
cmake -S . -B build -DCMAKE_TOOLCHAIN_FILE="$work/toolchain.cmake" -DCMAKE_INSTALL_PREFIX="$prefix" \
    -DCMAKE_INSTALL_LIBDIR=lib -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DBUILD_TESTS=OFF \
    -DBUILD_EXAMPLES=OFF -DINSTALL_EXAMPLES=OFF > /dev/null
cmake --build build -j "$jobs" -- --quiet
cmake --install build > /dev/null

step ffmpeg ffmpeg-9.1
./configure --arch=x86_64 --target-os=mingw32 --cross-prefix="$host-" --prefix="$prefix" \
    --pkg-config=pkg-config --pkg-config-flags=--static --extra-cflags="-I$prefix/include" \
    --extra-ldflags="-L$prefix/lib -static" --extra-libs="-lstdc++" --extra-version=chibichops \
    --enable-gpl --enable-version3 --enable-static --disable-shared --disable-debug --disable-doc \
    --disable-ffplay --disable-network --disable-autodetect --enable-w32threads --enable-zlib \
    --enable-libx264 --enable-libx265 --enable-libvpx --enable-libopus --enable-libmp3lame \
    --enable-libdav1d --enable-libvpl --enable-ffnvcodec --enable-nvenc --enable-nvdec --enable-cuvid \
    --enable-amf --enable-d3d11va --enable-dxva2
make -s -j"$jobs"

# The programs, with the license of everything linked into them.
rm -rf "$out/bin"
licenses=$out/bin/licenses
mkdir -p "$licenses"
cp ffmpeg.exe ffprobe.exe "$out/bin/"
"$host-strip" "$out/bin/ffmpeg.exe" "$out/bin/ffprobe.exe"
cd "$work/src"
license() { cp "$2" "$licenses/$1.txt"; }
license FFmpeg-GPL-3.0 ffmpeg-9.1/COPYING.GPLv3
license FFmpeg ffmpeg-9.1/LICENSE.md
license x264 x264-b35605ace3ddf7c1a5d67a2eb553f034aef41d55/COPYING
license x265 x265_4.2/COPYING
license libvpx libvpx-1.17.0/LICENSE
license opus opus-1.6.1/COPYING
license lame lame-3.100/COPYING
license dav1d dav1d-1.5.5/COPYING
license zlib zlib-1.3.2/LICENSE
license libvpl libvpl-2.17.0/LICENSE
sed -n '/Copyright/,/\*\//p' nv-codec-headers-12.2.72.0/include/ffnvcodec/nvEncodeAPI.h \
    > "$licenses/nv-codec-headers.txt"
sed -n '/Copyright/,/THE SOFTWARE\./p' amf-headers-v1.5.3/AMF/core/Factory.h > "$licenses/AMF.txt"
license mingw-w64-runtime /usr/share/doc/mingw-w64-x86-64-dev/copyright
cat > "$licenses/README.txt" <<NOTICE
ffmpeg.exe and ffprobe.exe are FFmpeg 9.1 (https://ffmpeg.org), licensed under the GNU General Public
License version 3 or later, built with the libraries whose licenses are in this folder.

Their complete source code, with the script that builds them, is in ffmpeg-9.1-sources.tar, offered next to
this program on https://github.com/Sixtare/ChibiChops/releases
NOTICE

tar -cf "$out/ffmpeg-9.1-sources.tar" -C "$here" build-windows.sh sources.txt \
    -C "$sources" $(grep -v '^#' "$here/sources.txt" | awk '{print $2}')
