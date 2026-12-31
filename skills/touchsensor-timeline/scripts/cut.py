"""Generate a portable TouchSensor 1.71.5 Timeline template without media."""
import argparse
import json
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--frames", type=int, nargs="+", required=True, help="0, cuts, exclusive end")
    parser.add_argument("--fps", type=int, default=30)
    parser.add_argument("--width", type=int, default=1080)
    parser.add_argument("--height", type=int, default=1920)
    parser.add_argument("--name", default="Cut template")
    parser.add_argument("--kind", choices=("image", "video"), default="video")
    parser.add_argument("--audio", action="store_true", help="include one soundtrack slot")
    parser.add_argument("--beats", action="store_true", help="flag internal cut markers as beats")
    parser.add_argument("--output", type=Path, required=True)
    opt = parser.parse_args()
    points = opt.frames
    if len(points) < 2 or points[0] != 0 or any(a >= b for a, b in zip(points, points[1:])):
        parser.error("--frames must start at zero and increase strictly up to an exclusive end")
    if points[-1] > 536870911 or not 1 <= opt.fps <= 240:
        parser.error("Timeline limit exceeded or fps outside 1..240")
    if any(v % 2 or not 2 <= v <= 8192 for v in (opt.width, opt.height)):
        parser.error("Dimensions must be even and in 2..8192")
    if not opt.name.strip() or not opt.output.name.endswith(".touchsensor.json"):
        parser.error("Supply a project name and a .touchsensor.json destination")
    clips, markers = [], []
    for i, (start, end) in enumerate(zip(points, points[1:]), 1):
        clips.append({"id": f"slot{i}", "kind": opt.kind, "name": f"Shot {i:02d}", "uri": "",
                      "track": 0, "start": start, "frames": end-start, "in": 0,
                      "sourceFrames": end-start, "fx": []})
        if start:
            label = "Beat" if opt.beats else "Cut"
            markers.append({"name": f"{label} {i-1}", "at": start, "color": -8582459, "beat": opt.beats})
    if opt.audio:
        clips.append({"id": "music", "kind": "audio", "name": "Soundtrack", "uri": "",
                      "track": -1, "start": 0, "frames": points[-1], "in": 0,
                      "sourceFrames": points[-1], "fx": []})
    project = {"format": "TouchSensor.Timeline", "version": 1, "name": opt.name.strip(),
               "width": opt.width, "height": opt.height, "fps": opt.fps,
               "videoTracks": 2, "audioTracks": 1, "clips": clips, "markers": markers}
    try:
        with opt.output.open("x", encoding="utf-8") as out:
            json.dump(project, out, ensure_ascii=False, indent=2, allow_nan=False)
            out.write("\n")
    except OSError as err:
        parser.error(str(err))
    print(f"{len(points)-1} shots, {len(markers)} markers, {points[-1]} frames at {opt.fps} fps")


if __name__ == "__main__":
    main()
