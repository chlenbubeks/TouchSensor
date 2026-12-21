#!/usr/bin/env bash
# Called by ../run.sh after Java2D stand-ins and app classes are ready.
set -euo pipefail
out=${1:?working directory}
dest=${2:?destination directory}
mkdir -p "$dest"
jvm=(java -Xmx512m -Djava.awt.headless=true)
"${jvm[@]}" com.nodeframe.mobile.MotionExample "$dest/Motion-Lab.touchsensor.json" "$out/studio.rgb" studio
ffmpeg -loglevel error -f rawvideo -s 640x360 -r 30 -pix_fmt rgb24 -i "$out/studio.rgb" \
       -c:v libx264 -preset fast -crf 18 -pix_fmt yuv420p -movflags +faststart -y "$dest/Motion-Lab.mp4"
rm "$out/studio.rgb"
"${jvm[@]}" com.nodeframe.mobile.MotionCatalog "$out/cards"
"${jvm[@]}" com.nodeframe.mobile.MotionCatalog "$out/sets" scenes
for file in "$out"/{cards,sets}/*.rgb
do
  quality=83
  if [[ $file == */sets/* ]]; then quality=77; fi
  ffmpeg -loglevel error -f rawvideo -s 320x180 -r 10 -pix_fmt rgb24 -i "$file" \
         -c:v libwebp_anim -compression_level 3 -quality "$quality" -loop 0 -y "${file%.rgb}.webp"
done
python3 motion/catalog.py "$out/cards" "$out/sets" "$dest/Motion.html" "$dest/Motion.zip"
"${jvm[@]}" com.nodeframe.mobile.CheckCatalog "$dest/Motion.zip"
