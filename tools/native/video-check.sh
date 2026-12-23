#!/usr/bin/env bash
# Native Linux test against the same demuxers, decoders and pixel conversion as Android.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
work=${WORK:-$root/build/native}
mkdir -p "$work/host"
if [[ ! -f "$work/ffmpeg-7.1.6/configure" ]]; then
  (cd "$root/third_party/ffmpeg"
   echo 'd1406dea139dba8b99409d78222272fe25fe30cc5dad7e11c70874f45e4ed17f  ffmpeg-7.1.6.tar.xz' | sha256sum -c -
   tar xf ffmpeg-7.1.6.tar.xz -C "$work")
fi
cd "$work/host"
if [[ ! -f ffbuild/config.mak ]]; then
 "$work/ffmpeg-7.1.6/configure" --disable-asm --disable-programs --disable-doc --disable-debug --disable-network --disable-autodetect --disable-shared --enable-static --enable-pic --enable-small --disable-avdevice --disable-avfilter --disable-postproc --enable-swresample --disable-everything --enable-avformat --enable-avcodec --enable-swscale --enable-zlib --enable-demuxer=mov,avi,matroska,mxf,wav,flac,mp3,aac,ogg,aiff --enable-parser=h264,hevc,vp9,mjpeg,dnxhd,aac,mpegaudio,flac,opus,vorbis --enable-decoder=prores,dnxhd,ffv1,huffyuv,ffvhuff,qtrle,rawvideo,mjpeg,png,vp9,h264,hevc,aac,alac,flac,mp3float,mp3,opus,vorbis,pcm_s16le,pcm_s24le,pcm_s32le,pcm_s16be,pcm_s24be,pcm_s32be,pcm_f32le,pcm_f64le,pcm_u8
fi
make -j2 > make.log
g++ -O2 -std=c++17 -I. -I"$work/ffmpeg-7.1.6" -I"$root/app/src/main/cpp" "$root/tools/native/video-check.cpp" -Wl,--start-group libavformat/libavformat.a libavcodec/libavcodec.a libswscale/libswscale.a libswresample/libswresample.a libavutil/libavutil.a -Wl,--end-group -lz -lpthread -lm -o video-check
video() {
 local output=$1
 shift
 ffmpeg -loglevel error -y -f lavfi -i 'testsrc2=size=160x96:rate=12:duration=2' -threads 1 "$@" "$output"
}
video sample.mov -c:v prores_ks -pix_fmt yuv422p10le
video sample.mkv -c:v ffv1
video sample.avi -c:v huffyuv -pix_fmt yuv422p
video sample.mp4 -c:v libx264 -g 12 -bf 3
video sample.webm -c:v libvpx-vp9 -g 12
video animation.mov -c:v qtrle -pix_fmt rgb24
video raw.avi -c:v rawvideo -pix_fmt bgr24
video huff.avi -c:v ffvhuff
video mjpeg.avi -c:v mjpeg -pix_fmt yuvj420p
video png.mov -c:v png -pix_fmt rgba
video hevc.mp4 -c:v libx265 -x265-params pools=none:frame-threads=1:log-level=error -g 12
ffmpeg -loglevel error -y -f lavfi -i 'testsrc2=size=320x192:rate=24:duration=1' -threads 1 \
  -c:v dnxhd -profile:v dnxhr_lb -pix_fmt yuv422p -f mxf sample.mxf
ffmpeg -loglevel error -y -f lavfi -i 'color=red@0.5:size=160x96:rate=12:duration=1,format=rgba' -threads 1 \
  -c:v qtrle -pix_fmt argb alpha.mov
ffmpeg -v error -y -display_rotation:v:0 90 -i sample.mp4 -c:v copy rotated.mp4
bash "$root/tools/native/audio-fixtures.sh" "$work/host"
./video-check sample.{mov,mkv,avi,mp4,webm} animation.mov raw.avi huff.avi mjpeg.avi png.mov hevc.mp4 sample.mxf
