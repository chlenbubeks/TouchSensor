#!/usr/bin/env bash
# Optional desktop render after integration-check.sh. Refuse to overwrite existing files.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
target=$(realpath -m "${1:?Specify a new output.mp4 file}")
[[ ! -e "$target" ]]
cd "$root"
out="${WORK:-$root/build/native}/integration"
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
compiled=$(sed -n 's/^EXPORT_CP=//p' "$out/classpath")
test -n "$compiled"
cp="$out:$JSON_JAR:$sdk/platforms/android-35/android.jar:$compiled"
java -Xms64m -Xmx512m -XX:ErrorFile="$out/hs_err_pid%p.log" -Djava.library.path="$out" -cp "$cp" com.nodeframe.mobile.ChromaCheck |
  ffmpeg -nostdin -n -v error -f rawvideo -pixel_format bgra -video_size 1080x1080 -framerate 30 -i pipe:0 \
    -an -vf scale=out_color_matrix=bt709:in_range=full:out_range=tv -pix_fmt yuv420p -c:v libx264 -crf 15 \
    -threads 2 -preset veryfast -color_primaries bt709 -colorspace bt709 -color_trc bt709 -movflags +faststart "$target"
