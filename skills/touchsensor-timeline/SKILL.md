---
name: touchsensor-timeline
description: Build or edit TouchSensor Timeline and Cut Edit JSON projects with video slots, music, beat markers, transitions, curves, titles and motion graphics. Generate relinkable templates from exact frame boundaries.
---

# Cut to frames in TouchSensor 1.71.5

## Choose a deliverable

- For replaceable media, start with [Match Cut](assets/match-cut.touchsensor.json). It shows a portrait timeline with an incoming transition, zoom keys and an audio slot.
- For motion graphics, adapt [Kinetic](assets/kinetic.touchsensor.json). Keep its typed `art` and animation fields. For per-clip node graphs use [Tidal Shift](assets/tidal-shift.touchsensor.json). Copy a working effect graph before changing parameters.
- For user media keep original IDs, trim offsets, effects, curves, markers, links and track assignments unless the edit requires changing them. Work on a copy. Use the user's language for titles.

## Generate a ready-to-fill project

Run Python 3 from this folder. The first point is zero, every inner point is the start of another clip and the final point is the exclusive end.

~~~sh
python3 scripts/cut.py --frames 0 15 45 60 90 --fps 30 --width 1080 --height 1920 --beats --audio --name "Four cuts" --output four.touchsensor.json
~~~

This gives 4 slots of 15, 30, 15 and 30 frames, three beat markers and one continuous 90-frame audio slot. Skip `--beats` to keep simple cut markers. Supply `--kind image` for a photo sequence. To cut every second beat at 120 BPM and 30 fps use 30-frame intervals. For other tempos compute `round((start_seconds + beat_number * 60 / bpm) * fps)` independently at each beat. Check for duplicate points after rounding.

## Edit the result

1. Root `format` is `TouchSensor.Timeline` and `version` is 1. Choose even dimensions from 2 through 8192, fps from 1 through 240 and at least one video track and one audio track. Keep both `clips` and `markers` arrays.
2. V1 is `track: 0`. Positive indices draw above it. A1 is `-1`. Place each visual on a valid video track and each audio clip on a negative track. Keep same-track cuts adjacent. Use a higher track for overlays. Raise the root track count first.
3. Give every clip a unique `id` and an `fx` array. Use `start` and `frames` for timeline placement, `in` and `sourceFrames` for source trim and available length. For 1× playback check `in + frames <= sourceFrames`. A blank `uri` prompts media selection. Reuse an existing authorized `content://` URI only on its original device. State the minimum length to select for each slot.
4. Timeline markers use absolute `at`. A curve on a newly created clip starts at local frame 0. For a zoom ending at frame 29 of a 30-frame shot use `"curves":{"zoom":[{"frame":0,"value":1,"shape":"Smooth"},{"frame":29,"value":1.12}]}`. Preserve offsets when trimming existing animation.
5. For a white transition into the second shot set `"transition":{"type":"WHITE","frames":6}` on that incoming clip. Use at least two frames and keep it within both shots. A node transition takes its own graph. Effects inside `fx` each require a `graph` containing a `nodes` array.
6. Deliver a UTF-8 `.touchsensor.json` file and a short shot list with absolute timecodes, source requirements and marker positions. Verify cuts at the frame before, on and after each boundary. Count the duration as the largest exclusive end. The generator checks template arguments. For edited files use the app's `Timeline(String)` parser and verify relinking and sound separately.
