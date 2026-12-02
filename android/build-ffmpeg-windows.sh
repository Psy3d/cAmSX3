#!/usr/bin/env bash
# cAmSX3: the Windows-host twin of build-ffmpeg.sh (run by Git for Windows' bash from ffmpeg.cmake).
#
# Same ffmpeg version, components and flags as build-ffmpeg.sh; only the host plumbing differs:
#  - the NDK's Windows clang is driven with --target/--sysroot (its aarch64-linux-androidNN-clang
#    wrappers are .cmd files ffmpeg's configure cannot run),
#  - make is MinGW's mingw32-make with a POSIX shell, and a MinGW gcc builds ffmpeg's host tools,
#  - ar's @response-file step is unreliable under Windows make, so the libraries are re-archived
#    from their objects when that step leaves them empty.
#
# Usage: android/build-ffmpeg-windows.sh <ndk dir> <install prefix>
# Environment: MINGW_BIN (folder with gcc/ar/mingw32-make), FFMPEG_TARBALL (use a local copy of
# ffmpeg-n8.1.1.tar.gz instead of downloading it), FFMPEG_API (default 29), JOBS.

set -euo pipefail

VERSION=8.1.1
SHA512=e858e92e5eb08d562302cde371af55917df6e1fe53994e18462a3c929a40ede1828c2bd53c2a7d65a2cfd791782ead3cd94efb2def904f49cb5dd8ab5cd4256f
URL="https://github.com/ffmpeg/ffmpeg/archive/n${VERSION}.tar.gz"

to_posix() { local p="${1//\\//}"; if [[ "$p" =~ ^([A-Za-z]):(.*)$ ]]; then p="/${BASH_REMATCH[1],,}${BASH_REMATCH[2]}"; fi; echo "$p"; }

NDK="$(to_posix "${1:?usage: build-ffmpeg-windows.sh <ndk dir> <install prefix>}")"
PREFIX="$(to_posix "${2:?usage: build-ffmpeg-windows.sh <ndk dir> <install prefix>}")"
API="${FFMPEG_API:-29}"
JOBS="${JOBS:-${NUMBER_OF_PROCESSORS:-8}}"
MINGW="$(to_posix "${MINGW_BIN:?set MINGW_BIN to a MinGW-w64 bin folder}")"

TC="$NDK/toolchains/llvm/prebuilt/windows-x86_64"
SYSROOT="$TC/sysroot"
CC="$TC/bin/clang"
CXX="$TC/bin/clang++"
[ -x "$CC.exe" ] || { echo "build-ffmpeg-windows.sh: no compiler at $CC.exe" >&2; exit 1; }

WORK="${PREFIX}.work"
rm -rf "$WORK"
mkdir -p "$WORK"

TARBALL="$WORK/ffmpeg-n${VERSION}.tar.gz"
if [ -n "${FFMPEG_TARBALL:-}" ]; then
	cp "$(to_posix "$FFMPEG_TARBALL")" "$TARBALL"
else
	echo "build-ffmpeg-windows.sh: downloading ffmpeg ${VERSION}"
	curl -fL --retry 3 -o "$TARBALL" "$URL"
fi
GOT=$(sha512sum "$TARBALL" | cut -d' ' -f1)
if [ "$GOT" != "$SHA512" ]; then
	echo "build-ffmpeg-windows.sh: SHA512 mismatch for the ffmpeg ${VERSION} tarball" >&2
	echo "  expected $SHA512" >&2
	echo "  got      $GOT" >&2
	exit 1
fi

mkdir -p "$WORK/src"
tar -xzf "$TARBALL" -C "$WORK/src" --strip-components=1

# Keep in step with build-ffmpeg.sh.
COMPONENTS=(
	--disable-everything --disable-network
	--enable-decoder=aac --enable-decoder=aac_latm --enable-decoder=atrac3 --enable-decoder=atrac3p
	--enable-decoder=atrac9 --enable-decoder=mp3 --enable-decoder=pcm_s16le --enable-decoder=pcm_s8
	--enable-decoder=mov --enable-decoder=h264 --enable-decoder=mpeg4 --enable-decoder=mpeg2video
	--enable-decoder=mjpeg --enable-decoder=mjpegb
	--enable-encoder=pcm_s16le --enable-encoder=mp3 --enable-encoder=ac3 --enable-encoder=aac
	--enable-encoder=ffv1 --enable-encoder=mpeg4 --enable-encoder=mjpeg --enable-encoder=h264
	--enable-muxer=avi --enable-muxer=h264 --enable-muxer=mjpeg --enable-muxer=mp4
	--enable-demuxer=h264 --enable-demuxer=m4v --enable-demuxer=mp3 --enable-demuxer=mpegvideo
	--enable-demuxer=mpegps --enable-demuxer=mjpeg --enable-demuxer=mov --enable-demuxer=avi
	--enable-demuxer=aac --enable-demuxer=pmp --enable-demuxer=oma --enable-demuxer=pcm_s16le
	--enable-demuxer=pcm_s8 --enable-demuxer=wav
	--enable-parser=h264 --enable-parser=mpeg4video --enable-parser=mpegaudio --enable-parser=mpegvideo
	--enable-parser=mjpeg --enable-parser=aac --enable-parser=aac_latm
	--enable-decoder=ac3 --enable-demuxer=ac3 --enable-parser=ac3
	--enable-decoder=alac --enable-demuxer=aiff --enable-demuxer=asf --enable-decoder=wmav1 --enable-decoder=wmav2
	--enable-decoder=pcm_s16be --enable-decoder=pcm_s24be --enable-decoder=pcm_s32be --enable-decoder=pcm_f32be
	--enable-decoder=pcm_f64be --enable-decoder=pcm_s24le --enable-decoder=pcm_s32le --enable-decoder=pcm_f32le
	--enable-decoder=pcm_u8 --enable-decoder=pcm_alaw --enable-decoder=pcm_mulaw
	--enable-decoder=adpcm_ima_qt --enable-decoder=adpcm_ima_wav --enable-decoder=adpcm_ms
	--enable-decoder=msmpeg4v1 --enable-decoder=msmpeg4v2 --enable-decoder=msmpeg4v3 --enable-decoder=h263
	--enable-decoder=mpeg1video --enable-decoder=mp2 --enable-decoder=eac3 --enable-decoder=dca
	--enable-decoder=flac --enable-decoder=vorbis --enable-decoder=opus
	--enable-demuxer=matroska --enable-demuxer=mpegts
	--enable-parser=dca --enable-parser=flac --enable-parser=vorbis --enable-parser=opus --enable-parser=h263
	--enable-protocol=file
	--enable-bsf=mjpeg2jpeg
)

TARGET_FLAGS="--target=aarch64-linux-android${API} --sysroot=$SYSROOT"

cd "$WORK/src"
./configure \
	--prefix="$PREFIX" \
	--target-os=android --arch=aarch64 --enable-cross-compile \
	--cc="$CC" --cxx="$CXX" --host-cc="$MINGW/gcc" \
	--ar="$TC/bin/llvm-ar" --nm="$TC/bin/llvm-nm" --ranlib="$TC/bin/llvm-ranlib" --strip="$TC/bin/llvm-strip" \
	--pkg-config=false \
	--enable-static --disable-shared --enable-pic \
	--disable-programs --disable-doc --disable-debug \
	--disable-avdevice --disable-avfilter \
	--enable-runtime-cpudetect --disable-autodetect \
	--extra-cflags="$TARGET_FLAGS -fvisibility=hidden -ffunction-sections -fdata-sections" \
	--extra-ldflags="$TARGET_FLAGS" \
	"${COMPONENTS[@]}"

MAKE="$MINGW/mingw32-make.exe"
SH="$(command -v sh)"
# V=1: ffmpeg's quiet mode prefixes recipe lines with "@printf ...;", which mingw32-make hands
# to the shell verbatim ("@printf: command not found"), so the build runs verbose instead.
# AS: on a case-insensitive file system make finds foo.s for every foo.S and takes the
# no-preprocessor %.s rule, so the NEON macros (libavutil/aarch64/asm.S) are never expanded.
# Make the assembler always run the C preprocessor first.
AS_PP="$CC -x assembler-with-cpp"
"$MAKE" SHELL="$SH" V=1 AS="$AS_PP" -j"$JOBS" || "$MAKE" SHELL="$SH" V=1 AS="$AS_PP" -j1

LIBS=(libavcodec libavformat libavutil libswscale libswresample)
for lib in "${LIBS[@]}"; do
	if [ ! -s "$lib/$lib.a" ] || [ "$(stat -c%s "$lib/$lib.a")" -lt 1000 ]; then
		echo "build-ffmpeg-windows.sh: re-archiving $lib from its objects"
		rm -f "$lib/$lib.a"
		"$TC/bin/llvm-ar" rcs "$lib/$lib.a" $(find "$lib" -name "*.o" ! -path "*tests*")
	fi
done

rm -rf "$PREFIX"
"$MAKE" SHELL="$SH" V=1 install-headers
mkdir -p "$PREFIX/lib"
for lib in "${LIBS[@]}"; do
	cp "$lib/$lib.a" "$PREFIX/lib/"
done

{
	echo "ffmpeg ${VERSION} (${URL}, sha512 ${SHA512})"
	echo "api ${API}, ndk $(basename "$NDK"), built on Windows"
	grep -m1 FFMPEG_CONFIGURATION config.h
} > "$PREFIX/BUILDINFO"

cd /
rm -rf "$WORK"
echo "build-ffmpeg-windows.sh: installed ffmpeg ${VERSION} to $PREFIX"
