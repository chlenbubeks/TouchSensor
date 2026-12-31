#!/usr/bin/env bash
# Linux x86_64, Android NDK r27c. The shipped .so files can be regenerated without Gradle.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
NDK=${ANDROID_NDK_HOME:?Point ANDROID_NDK_HOME at the Android NDK}
WORK=${WORK:-$ROOT/build/native}
TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64
export PATH="$TC/bin:$NDK/shader-tools/linux-x86_64:$PATH"
src=$ROOT/app/src/main/cpp
ffsrc=$WORK/ffmpeg-7.1.6
mkdir -p "$WORK"
if [[ ${1:-all} != raster && ${1:-all} != engine && ! -f "$ffsrc/configure" ]]; then
 (cd "$ROOT/third_party/ffmpeg"
 echo 'd1406dea139dba8b99409d78222272fe25fe30cc5dad7e11c70874f45e4ed17f  ffmpeg-7.1.6.tar.xz' | sha256sum -c -
 tar xf ffmpeg-7.1.6.tar.xz -C "$WORK")
fi
if [[ ${1:-all} == all || ${1:-all} == engine ]]; then
 bash "$ROOT/tools/native/compile-shaders.sh" "$src" "$WORK"
fi
for abi in ${ABIS:-arm64-v8a x86 armeabi-v7a x86_64}; do
 opt=()
 case "$abi" in
 arm64-v8a) arch=aarch64; target=aarch64-linux-android;;
 armeabi-v7a) arch=arm; target=armv7a-linux-androideabi; opt+=(--cpu=armv7-a --enable-neon);;
 x86) arch=x86; target=i686-linux-android; opt+=(--disable-asm);;
 x86_64) arch=x86_64; target=x86_64-linux-android; opt+=(--disable-x86asm);;
 *) exit 1;;
 esac
 out=$ROOT/app/src/main/jniLibs/$abi
 mkdir -p "$WORK/$abi" "$out"
 cd "$WORK/$abi"
 echo "Building $abi"
 cc="$TC/bin/${target}24-clang"
 cxx="$cc++"
 flags=(-shared -fPIC -fvisibility=hidden -ffunction-sections -fdata-sections -O3 -std=c++17 -static-libstdc++ -ffp-contract=off -Wl,--gc-sections,--exclude-libs,ALL,-z,max-page-size=16384,-z,relro,-z,now,--no-undefined -ljnigraphics -llog)
 if [[ ${1:-all} != raster && ${1:-all} != engine ]]; then
  if [[ ! -f ffbuild/config.mak ]]; then
   "$ffsrc/configure" --enable-cross-compile --target-os=android --arch="$arch" --cc="$cc" --cxx="$cxx" --ld="$cc" --ar=llvm-ar --ranlib=llvm-ranlib --strip=llvm-strip --nm=llvm-nm --sysroot="$TC/sysroot" \
    --disable-programs --disable-doc --disable-debug --disable-network --disable-autodetect --disable-shared --enable-static --enable-pic --enable-small --disable-avdevice --disable-avfilter --disable-postproc --enable-swresample --disable-everything \
    --enable-avformat --enable-avcodec --enable-swscale --enable-zlib \
    --enable-demuxer=mov,avi,matroska,mxf,wav,flac,mp3,aac,ogg,aiff --enable-parser=h264,hevc,vp9,mjpeg,dnxhd,aac,mpegaudio,flac,opus,vorbis --enable-decoder=prores,dnxhd,ffv1,huffyuv,ffvhuff,qtrle,rawvideo,mjpeg,png,vp9,h264,hevc,aac,alac,flac,mp3float,mp3,opus,vorbis,pcm_s16le,pcm_s24le,pcm_s32le,pcm_s16be,pcm_s24be,pcm_s32be,pcm_f32le,pcm_f64le,pcm_u8 \
    --extra-cflags="-O2 -ffunction-sections -fdata-sections -fvisibility=hidden -D_FILE_OFFSET_BITS=64" "${opt[@]}"
  fi
  make -j"${JOBS:-2}" > build.log
  if [[ ${1:-all} == deps ]]; then continue; fi
  "$cxx" "${flags[@]}" -I. -I"$ffsrc" "$src/decoder.cpp" -Wl,--start-group libavformat/libavformat.a libavcodec/libavcodec.a libswscale/libswscale.a libswresample/libswresample.a libavutil/libavutil.a -Wl,--end-group -lz -lm -latomic -Wl,-soname,libtscodec.so -o "$out/libtscodec.so"
  llvm-strip --strip-unneeded "$out/libtscodec.so"
 fi
 if [[ ${1:-all} != codec && ${1:-all} != raster ]]; then
  "$cxx" "${flags[@]}" -I"$WORK" "$src/engine.cpp" -lvulkan -Wl,-soname,libtsengine.so -o "$out/libtsengine.so"
  llvm-strip --strip-unneeded "$out/libtsengine.so"
 fi
 if [[ ${1:-all} != codec ]]; then
  "$cxx" "${flags[@]}" "$src/raster.cpp" -Wl,-soname,libtsraster.so -o "$out/libtsraster.so"
  llvm-strip --strip-unneeded "$out/libtsraster.so"
 fi
done
