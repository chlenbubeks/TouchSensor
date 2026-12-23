#!/usr/bin/env bash
# Public-domain test signals. Only the Linux host needs the ffmpeg CLI.
set -euo pipefail
cd "$1"
ffmpeg -v error -y -f lavfi -i 'aevalsrc=0.46*sin(2*PI*440*t)|0.33*sin(2*PI*1200*t):s=48000:d=1' -c:a pcm_s24le stereo.wav
audio() { ffmpeg -v error -y -i stereo.wav -threads 1 "$@"; }
audio -c:a pcm_s16be audio.aiff
audio -c:a alac audio.m4a
audio -c:a flac audio.flac
audio -c:a libmp3lame -b:a 224k audio.mp3
audio -c:a libopus -b:a 192k audio.opus
audio -c:a libvorbis -q:a 6 audio.ogg
audio -c:a aac -b:a 224k -f adts audio.aac
ffmpeg -v error -y -i sample.mp4 -i stereo.wav -map 0:v -map 1:a -t 1 -c:v copy -c:a aac -b:a 224k audio.mp4
ffmpeg -v error -y -i sample.mov -i stereo.wav -map 0:v -map 1:a -t 1 -c:v copy -c:a pcm_s16le audio.mov
ffmpeg -v error -y -f lavfi -i 'aevalsrc=0.51*sin(2*PI*1000*t):s=44100:d=1' -c:a pcm_s16le mono.wav
