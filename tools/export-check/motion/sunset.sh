#!/usr/bin/env bash
# From tools/export-check use SUNSET_OUT=/absolute/directory bash run.sh to rebuild the sample.
set -euo pipefail
out=${1:?Output directory}
mkdir -p "$out"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
runner=(java -Djava.awt.headless=true -Djava.io.tmpdir="$tmp" -Xmx950m -cp "${CLASSPATH:?}")
encode() {
  ffmpeg -v error -y -an -f rawvideo -pix_fmt rgb24 -framerate 30 -s "$1" -i - \
     -vf 'scale=720:1280:flags=lanczos:out_color_matrix=bt709:out_range=tv' \
     -an -c:v libx264 -preset veryfast -threads 2 -crf 16 -pix_fmt yuv420p -bf 0 -g 15 \
     -colorspace bt709 -color_trc bt709 -color_primaries bt709 -movflags +faststart "$2"
}
"${runner[@]}" com.nodeframe.mobile.SunsetArt 1440 | encode 1440x2560 "$tmp/coast.mp4"
ffmpeg -v error -y -i "$tmp/coast.mp4" -pix_fmt rgb24 -f rawvideo "$tmp/coast.rgb"
"${runner[@]}" com.nodeframe.mobile.SunsetLine --pack "$tmp/coast.mp4" "$out/Sunset-Line.touchsensor.zip" "$tmp/coast.rgb" /dev/stdout | encode 720x1280 "$out/Sunset-Line.mp4"
