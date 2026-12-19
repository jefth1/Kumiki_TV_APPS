#!/usr/bin/env bash
# Recompila libffmpegJNI.so (FFmpeg 6.0, LGPL 2.1: sin --enable-gpl ni --enable-nonfree).
# Uso: ffmpeg/nativo/compilar.sh <carpeta del NDK> <carpeta con el código de FFmpeg release/6.0>
set -euo pipefail
NDK="$1"; FFMPEG="$(cd "$2" && pwd)"
AQUI="$(cd "$(dirname "$0")" && pwd)"
DESTINO="$AQUI/../src/main/jniLibs"
API=24
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
# Solo audio: canales de TV (MPEG capa I/II), Dolby (AC3/E-AC3/TrueHD), DTS y otros.
DECODERS=(mp1 mp1float mp2 mp2float mp3 mp3float ac3 ac3_fixed eac3 truehd mlp dca vorbis opus flac alac pcm_mulaw pcm_alaw amrnb amrwb)
OPCIONES=(--target-os=android --enable-static --disable-shared --disable-doc --disable-programs
  --disable-everything --disable-avdevice --disable-avformat --disable-swscale --disable-postproc
  --disable-avfilter --disable-symver --enable-swresample --disable-v4l2-m2m --disable-vulkan
  --disable-autodetect --enable-pic)
for d in "${DECODERS[@]}"; do OPCIONES+=(--enable-decoder="$d"); done

for ABI in arm64-v8a armeabi-v7a; do
  case $ABI in
    arm64-v8a)   ARCH=aarch64; CPU=armv8-a; PREFIJO=aarch64-linux-android$API; EXTRA=() ;;
    armeabi-v7a) ARCH=arm; CPU=armv7-a; PREFIJO=armv7a-linux-androideabi$API
                 EXTRA=(--extra-cflags="-march=armv7-a -mfloat-abi=softfp" --extra-ldflags="-Wl,--fix-cortex-a8") ;;
  esac
  (cd "$FFMPEG" && make distclean >/dev/null 2>&1 || true
   ./configure --libdir="android-libs/$ABI" --arch=$ARCH --cpu=$CPU --cross-prefix="$TC/$PREFIJO-" \
     --cc="$TC/$PREFIJO-clang" --cxx="$TC/$PREFIJO-clang++" \
     --nm="$TC/llvm-nm" --ar="$TC/llvm-ar" --ranlib="$TC/llvm-ranlib" --strip="$TC/llvm-strip" \
     "${OPCIONES[@]}" "${EXTRA[@]}" >/dev/null
   grep -q 'FFMPEG_LICENSE "LGPL' config.h || { echo 'FFmpeg no quedó LGPL' >&2; exit 1; }
   make -j"$(nproc)" >/dev/null && make install-libs >/dev/null)
  CONSTRUIR="$(mktemp -d)"
  mkdir -p "$CONSTRUIR/src"; cp "$AQUI/ffmpeg_jni.cc" "$AQUI/CMakeLists.txt" "$CONSTRUIR/src/"
  ln -s "$FFMPEG" "$CONSTRUIR/src/ffmpeg"
  "${CMAKE:-cmake}" -S "$CONSTRUIR/src" -B "$CONSTRUIR/b" -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=$ABI \
    -DANDROID_PLATFORM=android-$API -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON >/dev/null
  "${CMAKE:-cmake}" --build "$CONSTRUIR/b" -j"$(nproc)" >/dev/null
  mkdir -p "$DESTINO/$ABI"
  "$TC/llvm-strip" --strip-unneeded -o "$DESTINO/$ABI/libffmpegJNI.so" "$CONSTRUIR/b/libffmpegJNI.so"
  rm -rf "$CONSTRUIR"
  echo "listo $ABI: $(du -h "$DESTINO/$ABI/libffmpegJNI.so" | cut -f1)"
done
