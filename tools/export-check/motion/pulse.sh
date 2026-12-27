#!/usr/bin/env bash
# From tools/export-check, run PULSE_OUT=/absolute/directory bash run.sh.
# PULSE_CHECK=1 reuses the shipped project and verifies its original picture and audio.
set -euo pipefail
out=${1:?Output directory}
examples="$(cd "$(dirname "$0")/../../../examples" && pwd)"
mkdir -p "$out"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
runner=(java -Djava.awt.headless=true -Djava.io.tmpdir="$tmp" -Xmx900m -cp "${CLASSPATH:?}" com.nodeframe.mobile.PulseCut)
archive="$out/Pulse-Cut.touchsensor.zip"
unzip -p "$examples/sunset-line.touchsensor.zip" media/00000.bin > "$tmp/coast.mp4"
mode=--pack
if [[ ${PULSE_CHECK:-0} == 1 ]]; then
    mode=--check
    cp "$examples/pulse-cut.touchsensor.zip" "$archive"
fi
"${runner[@]}" "$mode" "$tmp/coast.mp4" "$archive" "$tmp/pulse.wav"
rgb=${PULSE_RGB:-$tmp/coast.rgb}
if [[ -z ${PULSE_RGB:-} ]]; then
    ffmpeg -v error -y -i "$tmp/coast.mp4" -pix_fmt rgb24 -f rawvideo "$rgb"
fi
test "$(wc -c < "$rgb")" -eq $((720 * 1280 * 3 * 304))
"${runner[@]}" --check "$tmp/coast.mp4" "$archive" "$tmp/remix.wav" "$rgb" /dev/stdout | \
    ffmpeg -v error -y -f rawvideo -pix_fmt rgb24 -framerate 30 -s 720x1280 -i - \
        -i "$tmp/pulse.wav" -map 0:v:0 -map 1:a:0 \
        -vf 'scale=720:1280:flags=lanczos:out_color_matrix=bt709:out_range=tv' \
        -c:v libx264 -preset veryfast -threads 2 -crf 16 -pix_fmt yuv420p -bf 0 -g 15 \
        -colorspace bt709 -color_trc bt709 -color_primaries bt709 \
        -c:a aac -b:a 192k -movflags +faststart "$tmp/Pulse-Cut.mp4"
cmp "$tmp/pulse.wav" "$tmp/remix.wav"
mv "$tmp/Pulse-Cut.mp4" "$out/"
