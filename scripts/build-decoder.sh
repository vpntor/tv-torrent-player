#!/usr/bin/env bash
# Build the DTS decoder for Android. Requires Linux, Android NDK r27c and GNU make.
set -euo pipefail
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
ndk=${ANDROID_NDK_HOME:-$sdk/ndk/27.2.12479018}
export PATH="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH" LC_ALL=C TZ=UTC
command -v aarch64-linux-android21-clang >/dev/null
here=$(cd "$(dirname "$0")" && pwd)
out=${DECODER_OUT:-$here/../android-tv/decoder-ffmpeg/src/main/jni/ffmpeg-prebuilt}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
archive=ffmpeg-6.0.tar.xz
if [[ -n ${FFMPEG_ARCHIVE:-} ]]; then
    cp "$FFMPEG_ARCHIVE" "$archive"
else
    curl --fail --location --proto '=https' --proto-redir '=https' "https://ffmpeg.org/releases/$archive" -o "$archive"
fi
echo "57be87c22d9b49c112b6d24bc67d42508660e6b718b3db89c44e47e289137082  $archive" | sha256sum -c -
tar -xf "$archive"
for abi in armeabi-v7a arm64-v8a; do
    case $abi in
        armeabi-v7a)
            target=armv7a-linux-androideabi21
            flags=(--arch=arm --cpu=armv7-a "--extra-cflags=-march=armv7-a -mfloat-abi=softfp -O2" --extra-ldflags=-Wl,--fix-cortex-a8)
            ;;
        arm64-v8a)
            target=aarch64-linux-android21
            flags=(--arch=aarch64 --extra-cflags=-O2)
            ;;
    esac
    mkdir "$work/$abi"
    cd "$work/$abi"
    ../ffmpeg-6.0/configure --prefix=/ffmpeg --target-os=android "${flags[@]}" \
        --enable-cross-compile --cc="$target-clang" --cxx="$target-clang++" \
        --nm=llvm-nm --ar=llvm-ar --ranlib=llvm-ranlib --strip=llvm-strip \
        --disable-shared --enable-static --enable-pic --disable-programs \
        --disable-doc --disable-debug --disable-everything --disable-autodetect \
        --disable-avdevice --disable-avformat --disable-swscale --disable-postproc \
        --disable-avfilter --disable-symver --disable-gpl --disable-nonfree \
        --disable-network --enable-swresample --enable-decoder=dca \
        --enable-parser=dca --extra-ldexeflags=-pie --disable-v4l2-m2m --disable-vulkan
    make -j"${JOBS:-4}" DESTDIR="$PWD/install" install-libs install-headers
    mkdir -p "$out/$abi/lib"
    cp install/ffmpeg/lib/lib{avcodec,avutil,swresample}.a "$out/$abi/lib/"
    cp -R install/ffmpeg/include "$out/$abi/"
done
