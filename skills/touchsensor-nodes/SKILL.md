---
name: touchsensor-nodes
description: Create, repair or explain portable TouchSensor Nodes .touchsensor.json graphs, TOP composites, GEO scenes, numeric bindings, AUDIO routing and keyframes. Use for the visual graph editor and node parameter lookup.
---

# Author a Nodes project

Work against TouchSensor 1.71.5. Respond in the user's language. Keep file keys, type names and channel names unchanged. Run commands from this folder with Python 3.9 or later.

## Pick the shortest working example

- [Gradient and circle](assets/gradient-composite.touchsensor.json) has two image sources, an Over operation and an output. It works offline.
- [Audio LFO](assets/audio-reactive-touchsensor.touchsensor.json) shows named Transform fields and a gain. This oscillator needs no microphone or music file.
- [Chroma Drift](assets/chroma-drift.touchsensor.json) animates several visual parameters from one signal.
- [Orbit](assets/keyframe-orbit.touchsensor.json) shows paths, keyframe interpolation, a GEO scene and rendering to TOP.

Start with a copy. Preserve IDs in an existing project, including references in bindings and keyframe data. Save a separate UTF-8 JSON file. For a sequence of cuts and tracks, switch to **touchsensor-timeline**.

## Look up the actual operator

~~~sh
python3 scripts/nodes.py find blur
python3 scripts/nodes.py find TRANSFORM
python3 scripts/nodes.py --ru find размытие
python3 scripts/nodes.py check assets/gradient-composite.touchsensor.json
~~~

An exact type prints every field, input, choice and default. Search short fragments to discover types. Both [English](references/nodes.json) and [Russian](references/nodes.ru.json) catalogs include 163 types. Read only the entries you need. A plugin derives its ports and values from its embedded `plugin` manifest.

## Construct the graph

1. Use `format: "TouchSensorProject"` and `version: 2`. Give the root a name and a `settings` object with even positive width and height, integral fps and one duration. For five seconds at 30 fps choose `"durationUnit":"FRAMES","durationFrames":150`. Seconds use `"durationUnit":"SECONDS","durationSeconds":5`. The last visible frame is 149.
2. Place `nodes` and `connections` inside `graph`. Give each node an immutable string `id`, a unique human-readable `name`, the catalog `type` and canvas `x,y`. Use about 240 units between columns. Stack parallel inputs vertically. These coordinates move cards in the editor.
3. For `values` copy defaults up to the last changed index and edit by numeric index. Choices use zero-based indices. For `TRANSFORM` write named fields directly, such as `"scale":1.1,"rotation":8`. The catalog's `bindingIndex` maps a named field to its formula slot.
4. A wire is `{"from":"circle","to":"composite","input":0}`. Use one wire per target port. For Over, place the foreground on port 0 and the backdrop on 1. MATH and AUDIO can share numeric ports. Use a Render 3D TOP to turn GEO into an image. Drive a TOP control with a binding.
5. For a node named Beat, `"bindings":{"0":"1 + Beat.chan1 * 0.15"}` pulses Transform scale. Binding references use names, wires use IDs. `"bindingAdjustments":{"0":[1,0]}` sets gain and offset. For an orbit, vary a MATH_ANIMATION channel in radians and drive x and y with cosine and sine. Check frame zero, extrema, last frame and loop.
6. Connect the picture to `OUTPUT`. Point `graph.outputId` and `graph.previewId` at that node. Set root `selectedNodeId` to the most useful control. For sound, route a separate audio file node through `AUDIO_OUT` and set `graph.audioOutputId`. A video texture alone is silent.

## Deliver

Run `check` on the new file. This is a structural check of explicit v2 wires. The app's `TextProject.read` is authoritative for expressions, references, plugin internals and older files. Inspect transparency over a colored background and confirm required inputs lead to output. Describe how to open the file, the controls to edit, and any source media to reconnect. Never invent device URIs or claim playback based on a JSON check.
