#!/usr/bin/env bash
# Run from tools/export-check via RIDGE_OUT in run.sh. Rebuild the two portable
# scenes, including the original silent landscape footage and transparent title.
set -euo pipefail
out=${1:?Output directory}
mkdir -p "$out"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
runner=(java -Djava.awt.headless=true -Djava.io.tmpdir="$tmp" -Xmx1g -cp "${CLASSPATH:?}")
render() { "${runner[@]}" "com.nodeframe.mobile.$@"; }
encoder=(ffmpeg -v error -hide_banner -y -an -f rawvideo -pix_fmt rgb24 -framerate 30)
settings=(-an -c:v libx264 -preset medium -threads 3 -crf 15 -pix_fmt yuv420p -bf 0 -g 30 -colorspace bt709 -color_trc bt709 -color_primaries bt709 -movflags +faststart)
render AlpineExample --save "$out/First-Light.touchsensor.zip"
render AlpineExample 2560 /dev/stdout | "${encoder[@]}" -s:v 2560x1440 -i - -vf "scale=1280:720:flags=lanczos:out_color_matrix=bt709:out_range=tv" "${settings[@]}" "$out/First-Light.mp4"
ffmpeg -v error -y -i "$out/First-Light.mp4" -pix_fmt rgb24 -f rawvideo "$tmp/land.rgb"
ffprobe -v error -of compact -show_entries stream=codec_name,width,height,nb_frames,duration "$out/First-Light.mp4"
render RidgeFilm "$out/First-Light.mp4" "$out/North-Ridge.touchsensor.zip" "$tmp/land.rgb" /dev/stdout | "${encoder[@]}" -s:v 1280x720 -i - -vf "scale=out_color_matrix=bt709:out_range=tv" "${settings[@]}" "$out/North-Ridge.mp4"
ffprobe -v error -of compact -show_entries stream=codec_name,width,height,nb_frames,duration "$out/North-Ridge.mp4"
render Studio16Examples --png "$out/Ridge-Line-RGBA.zip"
