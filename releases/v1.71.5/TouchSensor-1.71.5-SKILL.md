---
name: touchsensor
description: Author and test MicroPython scripts for TouchSensor. Create and validate TouchSensor Nodes and Timeline JSON projects, write GLSL plugins, extend the Android editor with Java nodes, and check compatibility and builds.
---

# TouchSensor 1.71.5 for AI agents and developers

TouchSensor is an Android editor for images, video, audio and numeric signals. You can build projects in the visual editor or write them as JSON in a text editor. Use this guide to choose a workflow, locate a working example and verify your changes.

**Quick links** · [Cut Edit](#cut-edit-in-167) · [Authoring for 1.7](#authoring-for-17) · [Engine](#rendering-engine-in-15) · [Timeline](#timeline-timing-in-141) · [Motion graphics](#motion-design-in-14) · [Node projects](#3-create-a-nodes-project-in-json) · [GLSL plugins](#4-create-a-json-and-glsl-plugin) · [Java nodes](#5-add-a-built-in-java-node) · [Node and parameter catalog](#8-node-and-parameter-catalog) · [TOP](#top--104-types) · [MATH](#math--20-types) · [AUDIO](#audio--8-types) · [GEO](#geo--31-types)

The editor defaults to English. To switch to Russian, go to **Settings → App settings → Language** and select Russian. This guide uses the English UI. Keep type IDs, port identifiers, JSON keys and expression tokens stable across languages. Resolve labels at display time with `AppLanguage.tr(english, russian)`. Use `AppLanguage.locale()` to format dates and numbers for display.

Tap **?** beside a node in the **+** menu to expand its description without losing your search. **Delete** is the first button below the node name in the inspector. When adding a type, describe its purpose in both languages in `NodeHelp`.

### Rendering in 1.71.5

In Auto mode the streaming decoder stays open when preview quality changes. If two requests map to the same video timestamp, the preview can redraw the original texture at the new size. When the extractor omits the HEVC profile, the app checks the sequence headers for 8-bit Main 4:2:0. Existing HDR and high-bit-depth checks still apply.

Preview and export share updated blur, color balance, Bloom and Impact FX paths, including shake, flash, RGB Split and Slit Cut. Frame dimensions and sample counts are unchanged. Compare the same range of a clip at the same resolution in **Settings → Debug**. Check first frame time, p95 and frames over budget. For export, also compare MP4 wall time.

### On-device benchmark in 1.71.4

Open **Settings → Debug menu → Benchmark** and tap **Run test**. Debug recording is optional. With built-in media, **All FX** runs 495 checks covering two silent videos, a textured 3D model, heavy effect stacks, Timeline presets, transitions, Cut Edit, TOP, GEO, graphics and animation. **Quick** runs 22 examples. **Stress** repeats eight scenes for 90 seconds. Hide moving previews before starting if you are sensitive to flashing images.

**Use your own video.** Tap **+ Choose video** and select a range in the gallery. Choose **Video → Compare → 720p → 30 FPS** for a short storage test. Optionally select **H.264** or **H.265** to measure writing a file. Tap **Run test**, then **Copy for chat**. Tests use up to four seconds from the start of the selection at a fixed 30 fps. The FPS target sets the frame budget. With no selection, **Video** tests the bundled AVC and HEVC clips.

**Compare** tests both the original and a temporary copy. The app streams the entire compressed file to private disk storage in small blocks. Cloud providers may download the file. Check free space first. **Original** skips copying. **Built-in clips** restores the standard scenes. In **All FX**, effects reuse up to seven decoded frames from your selection. The multilayer scene reads the video directly. Generators and geometry retain their own inputs.

Compare **first**, **avg**, **p95** and **over** within each SOURCE pair. Preview reads the original first and export frame rendering reads the copy first. **copyMs** measures copying separately. Optional **mp4WallMs** includes encoder startup, rendering, preview updates and finalization. **verifiedFrames** appears after MP4 validation. Repeat with identical settings because Android may cache reads. Temporary files are removed. Tests leave the project untouched and omit file names and paths from reports.

Auto accelerates Lookup, Tile, Displace, Emboss, edge detection and noise. RGB Split can combine channel shifts in one pass for opaque frames. These paths also run in the editor.

Compare builds with the same resolution, FPS target, engine settings and live preview setting. The first frame is timed separately. The mean and p95 cover subsequent frames. FPS measures render throughput. The target sets a per-frame budget of 33.33 ms at 30 FPS. Setup, preview updates and pauses between scenes count towards elapsed time only.

**Copy for chat** includes the summary and slowest cases. **Copy all** and **Save .txt** include individual frame times. The last report stays on the device. If the app exits unexpectedly, the last line starting with > identifies the most recently started scene. Severe thermal status, leaving the activity or tapping Stop ends the run. An in-flight operation may need to return first.

The benchmark uses temporary projects. It excludes camera and screen capture, external plug-ins, standalone MATH and AUDIO nodes and personal graphs. GEO uses the TouchSensor software rasterizer.

### Playback and profiling in 1.71.2

Version 1.71.2 checks decoder output color separately from the file metadata. Empty HDR placeholders on a validated SDR stream no longer trigger fallback. Indexed playback can read the next block while displaying the current block. In Auto, a slow seek alone no longer shrinks a lightweight scene. Manual preview quality and export dimensions are preserved.

Compare individual `Play` entries for the same project and settings in a new debug recording. `decoder.output` gives the color decision. `batchWait` measures the wait for the next indexed block. `native.*` measures C++ filter time within the corresponding effect. These timings overlap.

Open **Settings → Debug menu → Start log**. You can also use the graph menu or tap the project title in Timeline or Cut Edit. Close the panel and play a short clip twice with matching resolution and FPS. Start with the effect disabled and enable it for the second pass. Use **Mark** between passes. For a raw test, turn off automatic preparation, clear prepared frames and check the route in the report. Stop recording and use **Copy report** or **Save .txt**.

Compare the rows for the same operation, output size and frame rate. The summary separates direct video, compositing, cached playback, seeking, node cards, precomputation and export. The budget is 16.67 ms at 60 FPS or 33.33 ms at 30 FPS. Each group shows the average, p95, worst time and project frame number. See [ENGINE.md](ENGINE.md) for timing boundaries and retention. Recording is off by default. Review the report before sharing it. **Clear** removes the in-app record. Clipboard and exported files remain under your control.

### Plain video in 1.71

On Android 9 or newer, open **Settings → Rendering engine**. Auto enables **Direct video · preview and export** by default. Leave **Parallel video export** on for regular MP4 delivery. With compatible hardware, Timeline and Cut Edit send SDR AVC and HEVC Main frames through the GPU to the viewer or encoder. Trimming, speed, framing and project FPS still apply. Transitions and overlays use the full compositor.

When one unmodified clip matches the codec, dimensions, duration and exact presentation clock, **Reuse unchanged video · original bitrate** lets the exporter keep its original compressed pictures. Audio follows the project mix. Entering a bitrate disables reuse. Open export details to check the active route. If colors or rotation look wrong, turn direct video off and repeat the same project.

### Python in 1.7

Use `MATH_PYTHON` for per-frame control. For a one-off edit, deliver a `.py` file without a `process` function. Specify the target editor, input wiring, clip selection, required markers and an expected test result. Authorization is an explicit user choice. Never embed trust in JSON.

[API](docs/Python.md) · [Phase](examples/python-phase.touchsensor.json) · [Pulse](examples/python-pulse.touchsensor.json) · [All 12 templates](app/src/main/assets/python/templates)

#### Start with a working project

Open **Projects → Examples → Python · Phase**. The Python node drives rotation of seven cubes. Open the inspector, tap **Python / Bake**, then **Test**. Move the frequency control and test again. **Live** replaces saved samples and evaluates the formula as the frame changes. **Bake** records six channels for the project duration. The project can then play without running the code.

For a clip, open **Python · Pulse**, select the PULSE title and open **Nodes**. Edit its Python node, then apply the graph. For a macro, return to Timeline or Cut Edit and choose **⋯ → Scripting · Python**. In Nodes use **☰ → Scripting · Python**. Try **auto zoom** on a selected visual clip with beat markers. Test inspects a copy at the playhead. Apply commits the complete edit as one undo step. Play the result to see edits on other frames.

#### Editor and files

- Tap a script name to read it or the triangle to test it. Search names, star favorites and start a blank script with **New**.
- **Save** stores the source in My scripts on this device. **Attach** stores a named copy in the project. Attaching another script with the same name replaces it. Opening an attachment does not run it.
- **↓ .py** opens UTF-8 source. **↑ .py** saves the current text. Set desired initial control values in the declarations. **View** changes the preview split. A− and A+ change the font. The console shows output, errors and total call time including the service.
- MicroPython 1.29.0 includes math and json. Filesystem, sockets, Android objects, pip, external imports and native extensions are unavailable. Use TOP and GLSL for pixel processing.
- Review imported code before allowing it. Authorization follows the exact text until the app process ends. Edited code needs a fresh decision. The built-in default waveform is always available. Revoke removes the current authorization. A locked Live node sends zeros and blocks an export that needs its signal. A saved Bake plays without permission.

#### Frame operator

Add **+ → MATH → Python**. Return a finite number or a list or tuple of one to six finite numbers. Missing channels are zero. Each call starts with a clean script namespace. Keep results deterministic for jumps, reverse playback and exports.

~~~python
# @param amount 0.25 0 1
# @param hz 0.5 0 3
def process(ctx):
    wave = math.sin(2 * math.pi * params["hz"] * ctx.time)
    bass = max(ctx.audio["bass"], ctx.inputs[0]["bass"])
    return [1 + params["amount"] * wave, 25 * wave, bass]
~~~

Bind Transform Scale to **python1.chan1** and Rotation to **python1.chan2**, using the actual node name. Connect Audio Analyze to the first port for chan3. Timeline supplies its own band mix.

| Field | Meaning |
| --- | --- |
| ctx.frame, ctx.fps, ctx.time | Zero-based frame, project rate and frame divided by rate. Clip operators use local time with trim offset. Transitions start at zero. |
| ctx.width, ctx.height | Project canvas in normal playback, card previews and baking. |
| ctx.inputs | Three dictionaries. Each has chan1 through chan6 and aliases value, rms, peak, bass, mid and treble. Unconnected inputs supply zero. |
| ctx.audio | Timeline bass, mid, treble and band1 through band4. Outside a timeline use the inputs. |
| params, ctx.params | Up to six controls in declaration order. Each line specifies name, default, minimum and maximum. Use unique ASCII identifiers up to 32 characters. |

A manual Bake replaces only this node's samples. The code and connections remain editable. Use Live or rebake after timing, input or parameter changes. The table holds its end values beyond its interval. Live device sources require manual real-time capture. Offline export first computes active Python dependencies on a private copy. Progress identifies the node and frame. Stop discards the working copy.

#### Graph actions

Run top-level code from the Nodes script menu. Use catalog type IDs and zero-based input and parameter slots. Read numeric sources by literal name, for example **op("lfo1")["chan1"]**. Reads refer to the snapshot taken on opening the editor.

~~~python
src = graph.create("NOISE")
move = graph.create("TRANSFORM")
osc = graph.create("LFO")
osc.set(1, 0.8)
move.scale = 1.1
graph.connect(src, move)
move.bind("rotation", osc, "chan1", 30, 0)
graph.output(move)
print("Rotation linked")
~~~

- **graph.nodes** lists id, name, type, x and y. **graph.selected** and **op(name)** provide node handles. **graph.create(kind, name="", x=None, y=None)** returns a handle. Omit the name and position for defaults.
- **graph.connect(source, destination, port=0)** routes a compatible signal. **graph.output(node)** selects the visual result. No permission requests or device, screen, web, streaming or plugin creation are available to macros.
- **node.set(slot, value)** writes a number. Transform also accepts scale, rotation, x, y, scaleX, scaleY, pivotX and pivotY. Blur accepts size. **node.bind(slot, source, channel="chan1", gain=1, offset=0)** attaches an expression. An existing binding drives the slot until unbound.

#### Timeline and Cut Edit actions

Select a clip before opening the editor. Times are absolute integer project frames. The original range is **[timeline.start, timeline.end)**. **timeline.beats** contains sorted unique beat frames in that range. Use the Beats tool to create markers first.

~~~python
for frame in timeline.beats:
    if frame > timeline.start:
        timeline.split(frame)
    timeline.add_effect("Shake", frame, 0.6, 9)
    timeline.add_effect("Flash", frame, 0.22, 4)
~~~

- **timeline.selected** is the original clip ID. **timeline.clips** entries have id, kind, track, start and end. **timeline.markers** entries have at, name and beat. **timeline.tracks** lists indices. Track 0 is V1 and −1 is A1.
- **timeline.select(id)** and **timeline.track(index)** change the destination for subsequent edits. The lists still describe the original snapshot. A split keeps later commands pointed at the appropriate fragment.
- **timeline.key(name, frame, value)** supports opacity, angle, zoom, scaleX, scaleY, x, y, anchorX, anchorY for pictures and gain for audio. **timeline.marker(frame, label)** adds a regular marker.
- **timeline.add_effect(name, frame, strength, duration)** uses an Impact ID or English name. Strength spans 0–4 and duration spans 1–3600 frames. **timeline.transition(frames)** makes a dissolve into the selected second clip at an adjacent cut.

#### Limits and troubleshooting

The isolated service has a 4 MiB VM heap, 64 KiB UTF-8 script limit and 256 KiB input packet. Each frame call has a 120 ms execution budget. Actions have 2.2 seconds. A watchdog can restart the worker. Output text is capped at 16 KiB. A macro accepts up to 2,048 edits, 128 created nodes and 256 grouped effects. A project accepts up to 32 attached scripts. A graph accepts up to 600,000 total sampled frames and manual Bake checks the serialized graph size. Shorten the range if it is too large.

The memory budget applies to Python objects. Video frames stay in the renderer. A failed action discards its edits. Check the selected line and Test after correcting the source. For a shared project include the baked samples or tell the recipient which Live nodes need review.

### Preview in 1.67

In **Timeline** and **Cut Edit**, tap **Auto** near the project name. Choose full resolution, 1/2, 1/3, 1/4 or 1/8. Each option shows its pixel dimensions. For a 1920 × 1080 project, try **1/4** (480 × 270), then **1/2** (960 × 540). The viewer keeps the same framing. Project FPS and export dimensions stay unchanged.

- **Auto-cache when idle** is on by default. The editor prepares composited frames with effects from the playhead to the end, then wraps to the start. An active A–B loop has priority. A green line above the tracks marks prepared ranges. The top button shows progress for the whole project.
- Tap **▶** for immediate playback. **Hold ▶** or choose **Cache & play** to prepare the whole timeline or the active A–B loop first. Playback starts at the playhead when it is inside the range.
- Background work pauses during playback and export. Edits, resolution changes and newly loaded audio invalidate stale frames. Closing the editor releases the temporary cache.
- The default cache budget is 512 MB. Choose from 128 MB to 2 GB. If space runs out, prepared ranges remain available. Lower the resolution or increase the budget and retry. **Clear** also turns auto-cache off. Larger previews use compressed JPEG frames. The viewer may cap resolution on devices with limited memory.
- In **Nodes → Preview → Output resolution**, choose a project fraction or a fixed width. The graph output stays live, with a maximum long edge of 1920 pixels.

Viewer fractions and the cache budget are local preferences. Preserve the project fields `width`, `height`, `fps` and `proxy` when changing preview resolution. The `proxy` field caps source media before compositing.

### Beats in 1.66

In Cut Edit, open **Beats**. In Timeline, select an audio clip or open **Markers**. Extract the audio track first if the music is part of a video.

- **Auto beats** analyzes the selected clip on the device. Review the markers on the waveform and choose **Apply**. Close the window to cancel without changing the project.
- Select **Adjust**. **Pulse** follows the main beat. Use **Accents** with a shorter minimum gap for fills and offbeats. Both modes read stereo samples and analyze 16 frequency bands. **Quick** uses cached levels from three bands. The BPM estimate refers to the original audio before retiming. Music with a loose tempo may yield individual attacks without a reliable BPM.
- **Tap 3·2·1** plays the chosen track solo from the playhead or from the beginning of the clip if the cursor is outside. Wait for the countdown, then tap **TAP** in time. **Undo tap** removes the last hit. Press **Stop**, shift the take by whole frames if needed, then **Apply**. Close to discard. A saved take is a single undo step.
- Drag a marker on the waveform or by its icon along the bottom of the ruler. Hold it to enter a frame number, nudge by one frame, change its name or color, or delete it. Edited beats retain their audio anchors on subsequent scans.

### Templates and gallery in 1.65

Open **Examples → Match Cut**. Pick a shot, then choose a file from Recent or a folder. For video and audio, set **In** and **Out**, for example `01:04` and `01:08`. Drag either end or the entire interval, or enter seconds directly. Preview with ▶ and tap **Use range**. A still goes straight into its slot. If Android cannot preview a format, try using the whole file.

- In **Projects**, choose **⋯ → Use as template** to make a copy with empty media slots. The original stays intact. The editor offers to add media to a blank project and to replace missing files on load. Skip or return later via **Template media** in Nodes or **Check template media** in Timeline settings.
- Timeline preserves the duration of a slot. If the selected span differs, the editor shows the fitted rate, from 0.05× to 16×. Four seconds of source fit a two-second slot at 2×. Changing the source span replaces a speed curve with a fixed rate. Normal imports through **+** skip the range step.
- Nodes uses Movie File In trim parameters. A trimmed Audio File In creates a local stereo WAV in archive storage. Manage copies under Settings.
- The gallery requests access when selecting media. Android 14 and later support limited photo and video access. **Files** opens the system picker. Keep access to the originals for later previews and exports. Pack the project with its media for another device.
- Search project names and card metadata. Star frequently used nodes. Use the magnifier in the Timeline dock to search tools. Tap the active Cut Edit tab again to fold or unfold its shelf.

For a reusable Timeline JSON see [Match Cut](examples/match-cut.touchsensor.json). Keep unique clip IDs and supply `kind`, `track`, `start`, `frames`, `in`, `sourceFrames`, and `fx`. Use `"uri": ""` for video, image and audio slots. The project loader accepts missing URIs for those types. Only Android content URIs are valid nonempty media references. For a Nodes template omit `uri` on VIDEO, IMAGE or AUDIO_FILE nodes, keep their names and leave all connections intact. Never guess a gallery ID. Let the user pick actual media. A template with missing media is intended for editing. Fill the slots before export.

### Authoring for 1.7

The fastest safe workflow is to choose a project type, copy a matching example, modify the smallest possible set of fields and reopen the saved result. Use [the machine-readable catalog](docs/nodes.json) for all 163 node IDs, 986 fixed parameter slots (968 indexed and 18 named), channel names and choice values. [The Russian catalog](docs/nodes.ru.json) uses the same keys. For a `TRANSFORM` use the named fields under `named`. A `PLUGIN` gets its inputs and parameters from its embedded manifest. Read `common` separately. Never translate JSON keys or type IDs.

| Goal | Start here | Inspect or change |
| --- | --- | --- |
| Edit a vertical video | [Sunset Line](examples/sunset-line.touchsensor.zip) | Open [Cut Edit](#cut-edit-in-167). The archive includes footage. Inspect hit timing and transitions. |
| Move a field of objects with a finger | [Phase Array](examples/phase-array.touchsensor.json) | `FieldPad` drives two fields and the camera. `Palette` reads CSV. |
| Use a textured model and phone angles | [Gyro Knot](examples/gyro-knot.touchsensor.zip) | `Tilt` starts in fixed mode for repeatable renders. Select an object inside `Knot`. |
| Render an animated landscape | [First Light](examples/first-light.touchsensor.zip) | `Camera` uses `Time.seconds`. A GLB carries 45,418 vertices and 89,808 triangles. |
| Draw a transparent data overlay | [Ridge Line](examples/ridge-line.touchsensor.json) | Replace the single table `Ascent`, then inspect the six views. |
| Combine that overlay and footage | [North Ridge](examples/north-ridge.touchsensor.zip) | The video is inside the package. Inspect the clip’s `nodes`, eight Y curves, `speedMap` and `beatGrid`. |
| Animate letters and warped layers | [Signal Relay](examples/signal-relay.touchsensor.json) | Inspect `art`, `parentId`, `xyPad`, `mesh`, `linkId` and the per-clip strengths. |

#### A small complete Nodes project

This 90-frame test drives a circle from live XY values and its radius from four CSV rows. The TOP output has a transparent background. Change the pad or record a gesture. A binding refers to a **name** and connections use **IDs**. Output binding keys on a node are strings containing zero-based parameter indices.

```json
{
  "format":"TouchSensorProject","version":2,"name":"Orbit sample",
  "settings":{"width":1280,"height":720,"fps":30,"durationUnit":"FRAMES","durationFrames":90},
  "selectedNodeId":"pad",
  "graph":{
    "previewId":"out","outputId":"out",
    "nodes":[
      {"id":"pad","name":"Control","type":"MATH_PAD","x":0,"y":0,"values":[0.5,0.5,120]},
      {"id":"csv","name":"Radii","type":"MATH_TABLE","x":0,"y":174,
       "text":"Radius\n0.08\n0.24\n0.14\n0.08\n","values":[0,30,0,0,1,1,0]},
      {"id":"dot","name":"Disc","type":"CIRCLE","x":235,"y":72,
       "values":[0.5,0.5,0.08,0.08,0,0,0.46,1,0.78,1],
       "bindings":{"0":"0.2 + Control.x * 0.6","1":"0.8 - Control.y * 0.6","2":"Radii.chan1","3":"Radii.chan1"}},
      {"id":"out","name":"Output","type":"OUTPUT","x":470,"y":72}
    ],
    "connections":[{"from":"dot","to":"out","input":0}]
  }
}
```

- **Authoring a take.** A `MATH_PAD` has X and Y in [0,1], with Y increasing upward, followed by record BPM. Recording creates two ordinary `MATH_ANIMATION` nodes. For editable takes, leave an axis unbound or use an unmodified single reference such as `PathX.chan1`. Each axis needs its own curve without an input wire, gain 1 and offset 0. Apply gain or arithmetic at the **destination**. Never persist a live override. Punch replaces the intersecting four-beat bar and preserves the other frames.
- **Sensor.** `MATH_GYRO` takes live, gain, smoothing in ms and three fixed angles. A portable default is `[0,1,70,0,0,0]`. In a live edit, set the reference pose, then freeze the displayed angles for offline rendering. Fixed angular velocities are zero. Mapping `Tilt.pitch` and `Tilt.roll` into camera X and Y changes position, so include distance and an appropriate multiplier.
- **Table.** Store UTF-8 data in `text`. Use a header line for CSV, an array of objects for JSON, an array of rows with headers, or an object whose `rows` or `data` contains such an array. Keep cells flat. Limits are 1 MiB, 128 columns, 100,000 cells and 8,192 characters per cell. `MATH_TABLE` sends up to six numeric columns starting at the selected column. Its optional numeric input supplies a row index. A `TOP_TABLE` can own its own data, accept an index or share a `MATH_TABLE`. Shared timing comes from the input. Use column −1 to follow it, or a zero-based column to show another field. The view modes are text, number, bars and line. Use manual Y limits for stable charts. The last three parameters set area opacity, bold and reveal.
- **Frequency.** Connect `AUDIO_FILE` or `AUDIO_IN` to `AUDIO_BAND`. A useful starting point for bass is `[45,85,12,175,1]`. Bind `Bass.chan1` to several destinations with distinct gain. Microphone and motion sensors are live inputs. Use recorded assets or fixed data for repeatability.
- **Geometry.** `GEO_GLB` needs a self-contained glTF 2.0 binary, triangles, embedded PNG/JPEG and a real picker URI or packed asset. Select all with 0 or a named part via the inspector. Use the authored transform with normalization off. A scene fits 60,000 vertices, 90,000 triangles and 128 meshes, also subject to texture memory. Bake skinning, animation, compression and external dependencies beforehand. `GEO_FIELD` transforms each mesh about its own center. Feed individual copies on input 0 and optionally a moving center on input 1. Parameters 0–5 define center, radius, inner fraction and strength. Parameters 6–12 move, rotate and scale. Parameters 13–18 control tint, falloff and second-input radius. Send GEO through `GEO_RENDER` to obtain a TOP.
- **Inspect a wire.** Tap the connection to check the latest numeric value and two seconds of live samples, or open RGB/alpha on a TOP. UI history does not belong in the project.

#### A small complete Timeline project

This example moves a layer with two curves and applies a shutter. The same XY assignment can drive several properties. Clip time starts at zero and the cut clock is `timeOffset + localFrame`. In the project clock, quarter-note spacing at 30 fps and 120 BPM is 15 frames. The grid rounds each absolute position independently.

```json
{
  "format":"TouchSensor.Timeline","version":1,"name":"Pad practice",
  "width":960,"height":540,"fps":30,"videoTracks":2,"audioTracks":1,
  "beatGrid":{"snap":true,"sub":2,"tempo":[{"frame":0,"bpm":120},{"frame":60,"bpm":100}]},
  "clips":[
    {"id":"base","name":"Ink","kind":"solid","track":0,"start":0,"frames":120,"in":0,"color":-15657956,"fx":[]},
    {"id":"card","name":"Jade","kind":"solid","track":1,"start":0,"frames":120,"in":0,
     "color":-6357041,"fx":[],"zoom":0.32,"shutter":180,"shutterSamples":8,
     "xyPad":{"curves":{
       "x":[{"frame":0,"value":0,"shape":"Smooth"},{"frame":60,"value":1,"shape":"Smooth"},{"frame":119,"value":0}],
       "y":[{"frame":0,"value":0.5,"shape":"Smooth"},{"frame":60,"value":1,"shape":"Smooth"},{"frame":119,"value":0.5}]}},
     "xyRoutes":{
       "angle":{"axis":0,"min":-22,"max":22},
       "x":{"axis":0,"min":-0.2,"max":0.2},
       "zoom":{"axis":1,"min":0,"max":0.18,"add":true}}}
  ],
  "markers":[{"at":60,"name":"Turn","color":-11521}]
}
```

#### Timeline fields and edit rules

1. **Clocks and tempo.** `beatGrid.tempo` stores `{frame,bpm}` sections. A section begins a new 4/4 bar. `sub` 1 marks quarters and 2 marks eighths. `snap` controls key snapping. Keep 20–400 BPM, at most 4,096 tempo points. For a clip with existing media, place `speedMap` on that video or audio clip, for example `{"base":0,"origin":0,"rate":1,"curves":{"rate":[{"frame":0,"value":0.5,"shape":"Smooth"},{"frame":60,"value":1.5}]}}`. The renderer integrates rate over time. `base` is the source boundary at `origin`, both in frame units at project FPS. For reverse, use the upper exclusive boundary. Use 0.05–16× and at most 16,384 rate keys. A speed change alters the pitch of time-mapped audio. To line up a hit, use **Align source frame here** and apply the timing to matching audio. Keep `sourceFrames` accurate. Trimming and splitting preserve the original clock.
2. **Pad routes.** Put `xyPad` on the clip. Put `xyRoutes` on the parameter owner, for example a clip, its `art` or an effect. Use `axis` 0 or 1, `min`, `max` and optional `add`. Evaluation order is ordinary value and keys, then XY, then audio modulation. Never store the temporary `live` member. For linked cards keep IDs stable.
3. **Parents and effects.** `parentId` refers to another picture clip's ID or the shared `motionRoot` of split pieces. Preserve this root when splitting, drop it on independent duplication and reject missing parents or cycles. Keep chain length at most 48. A linked effect is a full `fx[]` object on each clip with the same unique `linkId`. Keep `graph` and all node IDs consistent. Use a different `mix` from 0 to 1 on each copy. Mix, bypass, animation and audio can differ. The app propagates edits made in its inspector. When editing raw JSON, update the shared graph in every copy.
4. **Deformation.** `mesh` stores `side` and `keys`. Each key has `frame` and a flat row-major `xy` array of `2 × side²` normalized coordinates. The UI offers 3, 4, 5, 6 and 8. The reader accepts 2–12. `plane` stores eight coordinates per key, ordered top left, top right, bottom right, bottom left. The identity is `[0,0,1,0,1,1,0,1]`. `stabilize` stores corrections, `crop`, `auto` and `amount`. Analyze again after changing the footage or its timing. Check tracked corners after occlusion. `shutterSamples` from 2 to 32 averages subframe poses. Default `shutter` 180° covers half a frame. Set one sample to switch it off. This models layer motion, including animated warps.
5. **Type and charts.** Set `art.letterField` true on a text graphic. Use `letterSweep` false to key `letterCenter`, or true to run the automatic sweep. Adjust `letterRadius`, `letterFalloff` (`Smooth`, `Linear`, `Hard`, `Cosine`), `letterLift`, `letterSlide`, `letterWidth`, `letterHeight`, `letterAngle`, `letterOpacity` and `letterTint`. Use `art.table` with `raw`, `column`, `step`, `offset`, `loop` and for charts `interpolate` and `count`. In a clip graph, Data View can be composited above `IMAGE` with `uri` set to `clip:A`. The first Composite input is foreground in Over. The other input carries the underlying clip.
6. **Mixer and frequency control.** Set root `"mixer":{"tracks":{"-1":1,"-2":2,"-3":3},"1":{"gain":1,"pan":0},"2":{"gain":0.8},"duck":0.65,"threshold":0.055,"attack":30,"release":320}` for three existing audio tracks. Group 0 is main, 1 voice, 2 music, 3 effects. `solo` is a group ID or −1. `mute` is a group flag. Voice ducks music. Durations are in ms. For F1 add root `"frequencyBands":{"3":{"low":45,"high":85,"attack":12,"release":180}}` and place `"bands":{"zoom":{"band":3,"gain":0.18}}` on a clip. F1–F4 use indices 3–6. Share a definition across the project with a separate gain per binding.

#### Storage and delivery in 1.6

- Use `.touchsensor.json` for manual changes. For file-backed scenes choose **Pack with media…** and reopen via **Open project archive**. A `.touchsensor.zip` contains `manifest.json`, `project.json`, payloads under `media/` and `luts/` and a final `complete.json`. The app assigns local URIs and LUT IDs on import. Plugin definitions stay embedded. Use `PortableProject.write` and `read` to rebuild or verify packages. Preserve archive order. Never invent file authorizations, package host paths or persist live capture sessions.
- To export data, choose **More export options**. Resumable MP4 and the format queue keep a frozen project in private storage and verify full source checksums on restart. Resume the saved job from **Projects**. Some stateful nodes replay frames to restore history before encoding more video. Transparent ZIP output contains numbered RGBA PNGs and `sequence.json`, straight sRGB alpha, no soundtrack. Use transparent project backgrounds and remove opaque bottom layers first.
- HDR is opt-in. Match source and project FPS. Use compatible 10-bit BT.2020 PQ or HLG, a supported HEVC Main 10 encoder and Android 13+ for HDR retention. Use supported SDR tone mapping on Android 10+ via GL or Android 12+ via codec. Only single-source linear graphs or contiguous video cuts with the supported transforms and effects pass this pipeline. It rejects unsupported composites and checks the output bitstream and timestamps. Do not promise HDR for arbitrary graphs.
- Run the [host tests](tools/export-check/README.md) for a reproducible round trip. Real picker access, orientation and hardware HDR still require a compatible physical device.


### Rendering engine in 1.5

Read [ENGINE.md](ENGINE.md) when a request concerns GPU processing, file support, audio fidelity or export speed. The project schema is unchanged. Device settings such as renderer, cache, decoder and direct export are separate from project JSON. Never invent keys to force these preferences in a shared file.

1. For a self-contained example, load [Chroma Drift](examples/chroma-drift.touchsensor.json). Its eight visual passes are driven by the `Drift` LFO. `Flow` → `Depth` → `Contours` → `Foil` → `Pearl` → `Iridescence` feeds Output. `Palette` connects to port 1 of Lookup and `Light` connects to port 1 of Composite. Keep both branches at the same resolution for GPU merging. Each `bindings` entry is indexed by the destination parameter, for example `"7": "0.3 + Drift.chan1 * 0.18"` on Noise.
2. Choose Auto to match the existing opaque 8-bit reference. Use FP16 for chains of small color adjustments, soft masks and procedural gradients. An operation outside the GPU subset remains valid. Splits, feedback and custom shaders may trigger intermediate bitmap boundaries. Retain meaningful effects and original resolution. Never drop a branch or key to get a faster measurement.
3. Composite works in port order. For a two-input Over, connect the subject to 0 and its background to 1. Preserve `values[4]` for reverse order, `values[5]` for fixed layer and `values[12]` for legacy mixing. Keep one channel of partial opacity in test fixtures. Comparing only opaque colors will miss compositing errors.
4. Keep video and audio separate. Use `AUDIO_FILE` plus `AUDIO_OUT` in Nodes. Add an audio clip or extract the soundtrack in Timeline. FFmpeg reads local video and Timeline audio, including supported audio tracks in video containers. Timeline mixes stereo at 44.1 kHz. The project frame clock counts stereo sample frames, four bytes per pair in the cache. Never ship device cache files.
5. For a speed comparison, use the same resolution, FPS, frame count, codec, bitrate and media. Record the phone, mode, cache state and completed frames. Check **Settings → Rendering engine → This session**. Direct GPU export is an optional Android Surface path with narrow eligibility. Its absence does not indicate that Vulkan has failed.
6. When porting a node, keep the Java reference. Extend `GpuChain` and `TopProgram.Session`, implement the shader in `app/src/main/cpp`, register its operation in the offline compiler and add comparisons in `tools/native`. Include branches, a disabled effect, odd sizes, cropped and rotated footage, zero alpha, reverse seeks and an unsupported GPU. Rebuild all ABI variants with `bash tools/native/build.sh` before packaging any native source change. The Gradle build packages prebuilt libraries. Keep the FFmpeg source and notices alongside them.

### Timeline timing in 1.41

- Keep the project format `TouchSensor.Timeline` and `version: 1`. The app version and the schema version are independent. A clip includes `start` and excludes `start + frames`.
- Split clips with `Timeline.split`. For a partially played entrance, `enter.splitOffset` counts frames from the start of the entrance. For an exit, `exit.splitOffset` counts backward from the end. The animation’s `frames` stores the original curve length. If you split four frames into a 12-frame entrance, the second piece continues at `"splitOffset":4`. Preserve the zero offset on the first piece too. Omit this field for a fresh animation that starts at the new boundary. `timeOffset` still sets local keyframe time.
- Save `templateFps` only on library copies of individual graphics. On insertion, `MotionClip.insert` rescales duration, entrances, delays, keys, masks, effects, freeze frames and paths, then removes this field. Older templates without it retain their frame numbers. Whole scenes read the source FPS from the project root.
- Use `Timeline.resizeRight` to change length. Extending a reversed clip to the right uses source frames before `in`. Shortening it restores that allowance. Call `TimelineLooks.fitKeys` to preserve boundary values when transferring keys between trimmed clips. Edit existing keys with `Timeline.writeValue` to retain interpolation and Bézier handles.
- Audio analysis reads 10 ms windows and takes the maximum per band across the windows in each source frame. Reverse playback changes which source frame is sampled. Test with a short transient near the end of a frame surrounded by silence.
- `bash tools/export-check/run.sh` includes `EditTimingCheck`. The separate Android tests live in `app/src/androidTest`. See [instrumentation commands](tools/export-check/README.md#android-instrumentation).

### Motion design in 1.4

To create editable motion graphics, use `TouchSensor.Timeline` with `version: 1`. [Motion Lab](examples/motion-lab.touchsensor.json) contains 12 two-second scenes at 30 FPS. It demonstrates a text matte, charts, particles, animated strokes, idle audio graphics and 3D projection. All assets are procedural. To overlay a title on an edit, keep the required `graphic` clips and check their track indices.

**Quick start for project generators**

1. Choose width, height and FPS. Four seconds at 30 FPS span frames 0 through 119 inclusive. The latest clip end determines duration. Give each clip a unique `id` and include `kind`, `start`, `frames`, `track`, `in`, `sourceFrames` and an `fx` array. Graphics also need an `art` object. IDs are case-sensitive.
2. Put the bottom image on track 0 and stack the others on 1, 2 and so on. Keep clips on the same track from overlapping. Set `videoTracks` above the highest video track index. Include at least one audio track even in a silent project.
3. Choose one `art.style` per element from the table or the original 32 styles below. Use separate clips for multiple elements. A scene has no dedicated `kind`. To move and navigate its layers together, give them the same nonempty `sceneId` and `sceneName` and set `primaryTitle: true` on the main title. Generate a new `sceneId` for each insertion.
4. Inspect the first frame, the frame after the entrance, the middle, the final frame and the adjacent cut. MP4 shows transparency over black when no background is present. Place graphics above footage to composite them. **Scenes** can omit background layers on insertion.
5. Save UTF-8 JSON with the extension `.touchsensor.json`. Validate it with `Timeline(String)` and open it via **Projects → Open project JSON**. Use `TimelineRenderer` to compare frames locally. See the [test guide](tools/export-check/README.md) for the full checks and thumbnail generation.

**80 additional `art.style` values**

| Group | Identifiers | Controls |
| --- | --- | --- |
| Kinetic type | `scramble`, `fliptype`, `splittext`, `fan`, `drop`, `arcText`, `ticker`, `karaoke` | Adjust `text`, `font`, `spacing`, `stagger`, `intro`, `delay` and `ease`. Set entrance duration and highlight color for karaoke. Set `speed` for the ticker. |
| Particles | `snow`, `rain`, `confetti`, `firefly`, `ember`, `fountain`, `firework`, `warp` | `seed` changes the initial distribution. Set `count` to 2–220 elements. Adjust `weight`, `speed` and, where available, `wind`, `gravity` and `spread`. |
| Backgrounds | `aurora`, `gridFloor`, `checkers`, `rays`, `liquid`, `sunset`, `halftone`, `gradient` | Set `color`, `accent` and `third` as ARGB. Backgrounds fill the frame. Give them a dedicated bottom track. |
| Symbols | `heart`, `gear`, `petal`, `moon`, `bolt`, `pin`, `infinity`, `blob` | Start with `size`, `color`, `accent`, `intro` duration and the `ease` curve. |
| Instruments | `radar`, `clockFace`, `focus`, `compass`, `loader`, `reticle`, `scan`, `horizon` | Use `size`, `weight`, `speed` and `phase`. These drawn indicators follow project time. |
| Audio | `spectrumRing`, `waveScope`, `mirrorEq`, `vu`, `audioTide`, `bandRings`, `led`, `speaker` | `idle: false` removes the baseline amplitude. `gain` amplifies the input and `amount` scales the response. These graphics visualize three bands and do not measure individual samples. |
| Strokes | `ink`, `dash`, `pearls`, `neon`, `brush`, `route`, `stitches`, `pulseLine` | Set `lines`, `stroke`, `intro`, `trimStart`, `trim`, `backward` and `together`. Some brushes use `count` for the number of elements. |
| Charts | `columns`, `linePlot`, `donut`, `area`, `pie`, `bubbles`, `web`, `ranking` | Supply `series` as a string of 2–24 space-separated numbers such as `"18 36 27 51.5 46 64 92"`. Use a decimal point and values from 0 to 100000000 with at least one positive value. `numbers` shows labels and `hole` sets the donut opening. |
| Captions | `banner`, `message`, `location`, `terminal`, `badge`, `credit`, `subtitle`, `ticket` | Set `text` for the main line and `sub` for a secondary line where supported. Check contrast against the panel using `color`, `accent` and `third`. |
| Projections | `cube3`, `globe3`, `torus3`, `terrain3`, `helix3`, `tunnel3`, `crystal3`, `galaxy3` | 3D geometry projects onto a Timeline graphic layer. Set `tilt` and `yaw` in degrees. `perspective` from 2.7 to 15 controls distance. `detail` from 0.3 to 2 sets density. Controls vary by object. |

**Blending and mattes**

A clip’s `blend` accepts `Normal` (default), `Add`, `Screen`, `Multiply`, `Overlay`, `SoftLight`, `HardLight`, `Darken`, `Lighten`, `Difference`, `Exclusion`, `Subtract` and `Divide`. Set `opacity` and its keys on the clip. Use a separate graphic layer as the matte source. Set `matteTrack` to its zero-based track index, e.g. 2 for V3. Set `matteMode` to `Alpha`, `InverseAlpha`, `Luma` or `InverseLuma`. Luma combines brightness and alpha. Avoid cycles and chains of mattes. While the source overlaps its target, it is hidden as a standalone layer. In a gap, a normal matte evaluates to zero and an inverted one to one.

**Keyframes and paths**

- Additional `loop.style` options include `OrbitZoom`, `Flutter`, `Spring`, `Jelly`, `Rock`, `Swim`, `Vortex`, `Glide`, `Skip`, `Tumble`, `Tremor` and `StepSpin`. `loop.origin` shifts the local loop clock in frames. `MotionTransfer` copies transform, opacity, loop, path, entrance, exit, trail and their keys and audio bindings. The target keeps its image, mask and effects.
- Both `ease` and `shape` support `Smooth`, `Ease`, `Out`, `Linear`, `Elastic`, `Bounce`, `SineIn`, `SineOut`, `SineInOut`, `CubicIn`, `CubicOut`, `CubicInOut`, `ExpoIn`, `ExpoOut`, `ExpoInOut`, `CircIn`, `CircOut`, `CircInOut`, `BackIn`, `BackOut`, `BackInOut`, `Steps4`, `Steps8` and `Smooth5`. Key shapes also support `Hold` and `Bezier`. Allow room beyond endpoint values for anticipation and overshoot.
- For a Bézier segment, `out` on the left key and `in` on the right key store handle values. `outTime` and `inTime` give handle lengths from the respective segment ends as fractions from 0 to 1. Both default to 1/3. A zoom curve can use `"curves":{"zoom":[{"frame":0,"value":0.5,"shape":"Bezier","out":0.5,"outTime":0.7},{"frame":60,"value":1,"in":1.2,"inTime":0.2}]}`.
- Supply `path.xy` and a positive `path.frames`. The flat `xy` array holds 2–512 X,Y pairs. Each coordinate must be finite and within ±8. Optional `knots` store up to 48 editable points. `closed` closes the path and `smooth` smooths it. The renderer reads `xy`. When editing JSON by hand, update `xy` and remove stale `knots`, `smooth` and `closed`. In Java, use `MotionCurvePath.store` to recalculate them together.
- Put up to 24 strokes in `art.lines`. Each is a flat array of 2–512 coordinate pairs. Set `together: false` to draw them in sequence. With no strokes the editor shows a sample. `trimStart` and `trim` set the endpoints as fractions of length.
- **Motion → Path → Create stroke layer** samples the shape at the playhead while preserving path timing. **Use a drawn line as path** takes one stroke and respects trim, direction, scale and rotation. The new path spans the clip and can be edited independently. To keep the shapes aligned, avoid adding another animated offset to the source line.

**Portable test scene**

The circle follows a neon line. Both elements use the same coordinates and easing. The stroke’s `intro` matches the path’s `frames`. For a more complex drawing, replace the points in both arrays.

```json
{
  "format":"TouchSensor.Timeline", "version":1, "name":"Trace",
  "width":1280, "height":720, "fps":30, "videoTracks":3, "audioTracks":1,
  "markers":[],
  "clips":[
    {"id":"paper", "name":"Paper", "kind":"solid", "track":0,
     "start":0, "frames":120, "sourceFrames":120, "in":0, "uri":"", "fx":[], "color":-15789797},
    {"id":"line", "name":"Line", "kind":"graphic", "track":1, "sceneId":"trace-01", "sceneName":"Trace",
     "start":0, "frames":120, "sourceFrames":120, "in":0, "uri":"", "fx":[],
     "art":{"style":"neon", "lines":[[0.15,0.65,0.37,0.26,0.59,0.68,0.85,0.32]],
            "size":1, "color":-2753447, "accent":-1, "stroke":0.009, "intro":100, "ease":"CubicInOut"}},
    {"id":"tip", "name":"Tip", "kind":"graphic", "track":2, "sceneId":"trace-01", "sceneName":"Trace",
     "start":0, "frames":120, "sourceFrames":120, "in":0, "uri":"", "fx":[],
     "art":{"style":"disc","color":-1,"size":0.052,"intro":0},
     "path":{"xy":[0.15,0.65,0.37,0.26,0.59,0.68,0.85,0.32],"frames":100,"ease":"CubicInOut"}}
  ]
}
```

**Source code map**

`MotionScenes` holds 24 recipes and 10 palettes. `TimelineSceneShelf` expands a scene into clips and lets you change the text and background before insertion. `MotionCollection` saves selected graphics and fills, rescales frames by FPS and transfers mattes between selected layers. It excludes external media, effects, nodes, hand-drawn clip masks and transitions. Save the entire project as JSON to preserve a full edit. `TimelineStore` keeps separate local libraries for scenes, individual graphics and motion presets.

Add templates to `MotionClip.LIBRARY` in groups of eight. Update section names and controls in `TimelineMotion`, geometry in `MotionStudio`, `MotionSpace` or `MotionStroke` and then `MotionCheck`, `SceneCheck` and the catalog generator. `MotionTrace` converts paths and strokes in both directions. `MotionLayers` handles blending and mattes. `MotionChooser` previews motion using `MotionRig` and `MotionEase`.

### Motion graphics in 1.3

Start with [Kinetic](examples/kinetic.touchsensor.json), a portable Timeline project with six 60-frame scenes at 30 FPS built entirely from fills and transparent layers. Read `MotionClip` for templates and placement, `MotionArt` for vector drawing, `MotionRig` for transforms, `MotionGizmo` for gestures and `TimelineMotion` for panels. `tools/export-check/motion/MotionExample.java` builds the example.

**Create a title in code**

Add this object to `clips` in a `TouchSensor.Timeline` version 1 project. The clip name and display text are independent. This title runs for 120 frames at 30 FPS and requires at least two video tracks. Leave space on V2 or move it up by updating `track` and `videoTracks`. Use a dark `solid` on V1 for a background.

```json
{
  "id": "intro-title", "name": "Lift off", "kind": "graphic", "uri": "",
  "track": 1, "start": 0, "frames": 120, "sourceFrames": 120, "in": 0, "fx": [],
  "art": {
    "style": "cascade", "text": "LIFT OFF", "size": 0.30,
    "font": 0, "align": 1, "color": -1, "accent": -2753447,
    "spacing": 0.02, "stagger": 0.63, "delay": 2, "intro": 22, "ease": "Out",
    "curves": {"spacing": [
      {"frame": 20, "value": 0.02, "shape": "Smooth"},
      {"frame": 104, "value": 0.15}
    ]}
  },
  "loop": {"style": "Float", "strength": 0.45, "rate": 0.5},
  "exit": {"style": "Rise", "frames": 12, "ease": "Smooth"}
}
```

**Original `art.style` values**

| Group | Identifiers and controls |
| --- | --- |
| Text | `type`, `cascade`, `words`, `wave`, `tracking`, `wipe`, `echo`, `outline`. `text` supports line breaks. The editor allows up to 5 lines and 300 characters. `font` 0–5 selects Black, Sans, Serif, Mono, Condensed or Light. `italic` enables italics. `align` 0, 1 or 2 selects left, center or right. `spacing`, `leading`, `stroke` and `shadow` use font-size units. `stagger` spreads entrances across characters or words. |
| Shapes | `disc`, `box`, `polygon`, `star`, `ring`, `arrow`, `underline`, `cross`. Set `stroke` to zero to fill closed shapes. `width` multiplies width, `round` rounds corners, `points` sets vertex or ray count and `inset` sets the inner star radius. For rings, arrows and underlines, `trim` from 0 to 1 sets the visible fraction. Ring `offset` uses turns and `tip` adds an endpoint dot. |
| Patterns | `burst`, `orbit`, `dots`, `bars`, `ripple`, `spark`, `spiral`, `ribbon`. Set `count` from 2 to 96, capped at 32 for dots and ribbons. `weight` sets thickness, `spread` sets extent, `speed` and `phase` control motion. In `bars` each third responds to bass, mids or treble on top of the base animation. |
| Information | `lower`, `tag`, `counter`, `meter`, `dial`, `timer`, `callout`, `chapter`. Provide `sub` for lower thirds and chapters. `from` and `to` define a numeric range. `text` sets the suffix for a counter or dial. On a timer `from` specifies seconds. Extend the clip separately. |

**Time, repeats and motion**

- Store `color` and `accent` as signed ARGB integers. `size` is a fraction of the shorter side. `intro` and `delay` are in frames. `intro: 0` shows the finished entrance immediately. Background speed is independent. Set `repeat` to 0 for once, 1 for loop or 2 for ping-pong. Manual `progress` from 0 to 1 overrides automatic progress. To restore automatic timing, delete `progress` and its entries in `curves` and `bands`. Timers run their own clock.
- `art.repeater` draws multiple copies on one layer. For instance, `{"layout":"Ring","copies":24,"lag":1,"spread":0.334,"zoom":0.39,"spin":15}` places 24 copies in a ring, each rotated 15° and delayed one frame from the previous copy. Choose Row, Grid, Ring or Spiral. Use `columns` for Grid and `turns` for Spiral. `angle` rotates the arrangement in degrees. `endScale` sets the final copy’s relative size. Start with 4–8 copies, up to 24. Allow at least `delay + intro + lag × (copies − 1)` frames for the full entrance.
- A visual clip defaults to `anchorX` and `anchorY` of 0.5. `zoom` multiplies `scaleX` and `scaleY`. Negative scales mirror the layer. `x` and `y` are fractions of width and height, positive to the right and down. `"bands":{"zoom":{"band":0,"gain":0.3}}` adds 0.3 times the bass level to zoom.
- Set `enter` and `exit` with `style`, `frames` and `ease`. Styles include Fade, Zoom, Left, Right, Up, Spin, Down, Pop, Whip, FlipX, FlipY, Swing, Rise, Stretch, Fall, Roll and Punch. Remove the object to disable it. Basic easings include Smooth, Ease, Out, Linear, Elastic and Bounce.
- For `loop.style` choose Float, Pulse, Spin, Orbit, Swing, Bounce, Drift, Shake, Breathe, Pendulum, Heartbeat or Bass. `strength` sets intensity, `rate` sets cycles per second and `phase` sets the fraction of a turn. Bass responds to an audio track and leaves scale unchanged during silence.
- A clip can include `"path":{"xy":[0.12,0.64,0.5,0.23,0.88,0.64],"frames":70,"start":0,"orient":true,"ease":"Smooth","repeat":2}`. Pass 2–512 pairs in frame fractions from the upper left. With the default anchor and zero offsets the layer center passes through each point. Distance accounts for aspect ratio. `start` uses local frames. `orient` rotates the layer to follow the tangent. Drawing a new path replaces the old one.
- `trail` from 0 to 8 draws copies of the current image at past positions. `trailLag` sets their frame spacing and `trailFade` multiplies opacity. More copies increase render cost.
- Store `curves` and `bands` alongside the numeric parameter they control. Size belongs to `art`, copy rotation to `art.repeater`, loop speed to `loop` and path progress to `path`. Freeze and reverse change source animation time. Clip keys follow edit time. Preserve `timeOffset` on the second half after splitting. Graphic layers accept effects and masks like other visual clips.

### Timeline in 1.2

[Focus Lab](examples/focus-lab.touchsensor.json) has six scenes with animated regions. All 14 effects are ordinary graphs with procedural sources. The 36 additional recipes also live in `TimelineLooks.java`. IDs 0–47 retain their 1.1 meanings.

| `look` | Preset |
| --- | --- |
| 48 | Face blur |
| 49 | Mosaic patch |
| 50 | Redaction bar |
| 51 | Spotlight |
| 52 | Magnifier |
| 53 | Soft background |
| 54 | Focus box |
| 55 | Color window |
| 56 | Auto levels |
| 57 | Auto white balance |
| 58 | Lift shadows |
| 59 | Soft highlights |
| 60 | Cool tungsten |
| 61 | Vibrance |
| 62 | Low light |
| 63 | Remove green cast |
| 64 | Edge-aware denoise |
| 65 | Chroma denoise |
| 66 | Midtone clarity |
| 67 | Color isolation |
| 68 | Hue replacement |
| 69 | Directional blur |
| 70 | Zoom blur |
| 71 | Spin blur |
| 72 | Tilt shift |
| 73 | Blurred fill |
| 74 | Round corners |
| 75 | Photo frame |
| 76 | Picture in picture |
| 77 | Cinema bars |
| 78 | Caption shade |
| 79 | Handheld |
| 80 | Impact shake |
| 81 | Slow push |
| 82 | Photo pan |
| 83 | Bass zoom |

Region coordinates are normalized from (0, 0) at the upper left of the effect input. Width and height are frame fractions. The region operates on the previous effects’ output before clip masks, color and motion. Animate the center with arrays in `fx[i].curves` under `<nodeId>.1` and `<nodeId>.2`. Key time equals the local frame plus `timeOffset`. `TimelineTracker.applyRegion` updates the measured interval only, retaining outside keys. For redaction use a solid fill with extra margin. Tracking can drift. Inspect the entire motion, both endpoints and adjacent cuts.

Picture Frame graphs use the effect-level `fitMedia` flag to preserve the full source width. Turning it off restores clip framing. Place picture-in-picture on an upper video track. For bass zoom, recipe 83 sets `bands["<nodeId>.0"]` with `band=0` and `gain=0.54`. Use an active audio track. Presets saved since 1.2 include a temporary `presetTiming` object. Insertion rescales keys to the target clip and removes that object.

### Cut Edit in 1.67

Leave **Parallel video export** enabled in Timeline and Cut Edit. In **Auto**, compatible H.264 and H.265 videos use sequential decoding. Each requested presentation time is checked against the file index. A missing sample triggers indexed system decoding. Select the Android-only decoder in the engine settings to compare the paths on a device.

A–B replay reuses rendered pictures within the shared frame cache budget. Switching the cache off disables this reuse. Timeline evaluates active layers and Nodes retains static graph branches. Stills, freezes and repeated slow-motion frames can share a texture across timestamps when every visible layer stays constant. Project size, frame rate, duration and selected bitrate stay in effect.

Keep holds as one clip with a duration. Use the normal speed map for slow motion. Keep animated bindings, transitions and masks intact. The renderer detects repeated pictures in the app. No new JSON keys are required.

Use a `TouchSensor.Timeline` project, version 1. **Rotate** and the orientation sensor switch between Timeline and portrait Cut Edit. Width, height, FPS, media references, clip selection and undo history carry over. Choosing a ratio explicitly resizes the project. Hold Loop to set an inclusive A–B preview range. It does not trim the export.

- **Clock.** A project frame `f` is inside a clip when `start ≤ f < start + frames`. The effect clock is `timeOffset + f − start`, with `timeOffset` defaulting to 0. For a clip starting at 90 with offset 18, a hit at project frame 102 belongs at 30 in `cutHits` and the effect curves. Keep these clocks through splits, reverse and speed changes. Use `CutCue.make` with project frames and `CutCue.timing` with effect clocks.
- **Impact FX.** Each `fx` entry stores an ordinary graph. Keep `cutNode` equal to its [TOP_IMPACT](#top_impact) ID. Set `<id>.0` for style and `<id>.1` for strength. `<id>.2` is the envelope and `<id>.3` is phase. Use `cutShape` values `HIT`, `PULSE`, `RISE` or `HOLD`. `cutFrames` is the length per hit. The renderer samples the curves. The editor uses the timing fields to rebuild those two curves, replacing manual changes to them. Preserve other curves, graph wiring and audio bindings. To place a center directly, open **FX → FX stack**, select a style such as Speed lines and choose **Place center on preview**.
- **Combos and scopes.** The 19 combinations in **FX → Combos** expand into two or three separate graphs ordered in the clip's `fx` array. Each has its own duration, curves and bypass. To apply Beat FX to a sequence or an A–B preview range, use a single `adjust` clip above all visible shots, ending at the exclusive range end. Convert all hits to that layer's clock. For linked copies, `mix` controls one clip and the base node strength is shared.
- **Beats.** **Beats → Auto beats** analyzes an audio clip. **Tap** adds markers with `beat: true` and `cutTap: true`. **Auto cut** splits the selected picture clip. **Beat FX** builds keys at beats, markers or tempo-grid points. Step selects every nth point and Gap sets minimum spacing in frames. Later marker edits leave the keys in place. Run the operation again from the effect to retime it. A batch allows at most 128 cuts or 1,024 hits. Large embedded graphs can lower the cut limit.
- **Beat anchors.** Inspect `markers` in [Pulse Cut](examples/pulse-cut.touchsensor.zip). Store the absolute project frame in `at`, the audio clip ID in `source`, the fractional source-frame position in `samplePoint` and its floor in `sampleFrame`. For a forward 1× clip with `start=40` and `in=6`, a manual tap at `at=50` anchors to `samplePoint=16.5` and `sampleFrame=16`. For speed maps use `CutBeats.tap` and `Retime.boundary`. Call `Timeline.updateBeats()` after edits. For a global beat use `beat=true` and omit all three anchor fields. Retain manual `cutTap` markers when refreshing detected beats. Detection defaults to full mix, 50/100 sensitivity and 180 ms spacing. Cut spacing uses frames.
- **FX placement.** In `CutStamp.plan`, mode 0 stamps the playhead, 1 uses clip beats, 2 uses alternating beats starting with the first, 3 creates a full-edit adjustment layer and 4 limits it to the loop. Use `end=B+1` in `CutLoop`. Pick style 1 or 24–29 for shakes, 30–35 for drag and snap or 36–41 for digital treatments. Preserve IDs 0–23 in older projects. Favorites and preview options stay on the device.
- **Layers and scene cuts.** V1 maps to `track=0`, V2 to 1 and A1 to −1. Set `videoTracks` and `audioTracks` high enough to contain every clip before saving. Use `TrackStack.above` with the clip start and length for overlays. **Speed → Twixtor** finds existing cuts in rendered slow-motion packs. Review each candidate for flashes and holds. This operation preserves source frames.
- **Constant speed.** For video and audio without a freeze use `ClipSpeed.apply(t, c, rate, at, includeSound)`. The range is 0.05–16× and the return value is the new playhead. For 100 selected source frames at `in=17`, `timeOffset=0`, and 3×, store `"frames":34,"speedMap":{"base":17,"origin":0,"rate":3,"sourceSpan":100}`. Keep the original `sourceFrames`. For reverse use `base=117` with `reverse=true`. The final partial frame ends exactly on the source out-point. When creating the map set `origin` to the current `timeOffset`. Keep the same map on both halves of a subsequent split. Keys in `curves.rate` enable curve mode. A normal-rate integer span needs no map. When editing JSON directly, shift later clips on the same lane by the duration delta. Reproject music markers with `updateBeats()`.
- **Motion.** `CutVelocity.apply` fits one of ten curves to the existing source range. It writes `speedMap`. Preserve the boundary key at the exclusive end of the shot. `CutOps.repeat` fills an interval with a stutter or freeze while the animation clock continues. Ripple trim and delete affect later clips on the same track. For new join presets 8–19, place a transition graph on the incoming clip and allow at least three frames on both sides.
- **Framing.** For a video or image with `"fit":false`, `cropX` and `cropY` range from 0 (left/top) to 1 (right/bottom) and default to 0.5. Only the axis that overflows moves. Use clip-level curves, or **Fill → Reframe on preview → Key this position**. `"fit":true` centers the full image. Use standard SDR export for animated crops or Impact FX.

This standalone `.touchsensor.json` needs no media permission. At 30 FPS the speed lines appear at frame 10. Check frames 9, 10, 15 and 22, split at 15 and compare the output. To move the hit manually, shift all six keys and the `cutHits` entry by the same frame delta.

```json
{
  "format": "TouchSensor.Timeline", "version": 1, "name": "Speed lines",
  "width": 540, "height": 960, "fps": 30,
  "videoTracks": 1, "audioTracks": 1, "markers": [],
  "clips": [{
    "id": "shot", "name": "Slate", "kind": "solid", "uri": "", "track": 0,
    "start": 0, "frames": 45, "in": 0, "sourceFrames": 45, "color": -14996688,
    "fx": [{
      "name": "Speed lines", "cutNode": "hit",
      "cutHits": [10], "cutFrames": 12, "cutShape": "HIT",
      "hit.0": 7, "hit.1": 0.86, "hit.9": 1, "hit.10": 0.95, "hit.11": 0.85,
      "curves": {
        "hit.2": [
          {"frame": 9, "value": 0, "shape": "Hold"},
          {"frame": 10, "value": 1, "shape": "Out"},
          {"frame": 21, "value": 0, "shape": "Hold"},
          {"frame": 22, "value": 0, "shape": "Hold"}
        ],
        "hit.3": [
          {"frame": 10, "value": 0, "shape": "Linear"},
          {"frame": 21, "value": 1, "shape": "Hold"}
        ]
      },
      "graph": {
        "version": 9, "previewId": "out", "outputId": "out",
        "nodes": [
          {"id":"a","type":"IMAGE","name":"ClipA","uri":"clip:A","x":0,"y":0},
          {"id":"hit","type":"TOP_IMPACT","name":"ImpactFX1","inputId":"a","x":250,"y":0},
          {"id":"out","type":"OUTPUT","name":"Output1","inputId":"hit","x":500,"y":0}
        ]
      }
    }]
  }]
}
```

### Timeline graphs

[Signal Bloom](examples/signal-bloom.touchsensor.json) contains nine 54-frame clips and eight transitions. It runs for 16.2 seconds at 30 FPS without external media. Open **Projects → Examples → Signal Bloom**. Tap the transition icon at a cut. Hold a tile to preview it on the current frame and tap once to apply.

- The gallery contains 100 built-in effects. `TimelineGraph.LIBRARY` defines 16 basics and `TimelineLooks.make(id, offset, length)` builds the other 84, with preset IDs 0–83. Copy the actual effect from an example or generator. Preserve its `graph`, `name`, position and length. `look` identifies the original preset. The ID alone cannot reconstruct the graph. Save the modified graph after editing.
- The Timeline graph editor supports 65 addable TOPs, plus Table and Timeline from MATH. Check `TimelineGraph` for supported types. Preserve `clip:A` and `clip:B` paths, output and wiring. `TimelineLooks.transition(index, frames)` builds 20 transition graphs with indices 0–19. `Progress` runs from 0 to 1. Verify clean A and B endpoints and a visible effect at the midpoint.
- The optional root field `"disabledTracks":{"0":true,"-1":true}` hides V1 and mutes A1. For V2 and A2 use keys `"1"` and `"-2"`. This affects preview and export. Muted audio is excluded from the mix and frequency bindings. Remove a key to re-enable that track.
- After changing the gallery or graphs, run `bash tools/export-check/run.sh` as described in `tools/export-check/README.md`. `TimelineLookCheck` and `TimelineCheck` compare results on the JVM. Test gestures, real media decoding and hardware export on a phone separately.

### Multitrack Timeline projects

For a multitrack edit, use the standalone `TouchSensor.Timeline` root format, version 1. Regular graphs use `TouchSensorProject` and can include `TOP_MONTAGE`. Start with [Tidal Shift](examples/tidal-shift.touchsensor.json) or copy this minimal example. Save UTF-8 text as `.touchsensor.json` and open **Projects → Open project JSON**.

```json
{
  "format": "TouchSensor.Timeline",
  "version": 1,
  "name": "Two colors",
  "width": 1080,
  "height": 1080,
  "fps": 30,
  "videoTracks": 2,
  "audioTracks": 1,
  "proxy": 0,
  "clips": [
    {
      "id": "a", "kind": "solid", "name": "Red", "uri": "", "track": 0,
      "start": 0, "frames": 60, "sourceFrames": 60, "in": 0, "fx": [],
      "color": -65536, "enter": {"style": "Fade", "frames": 10, "ease": "Smooth"}
    },
    {
      "id": "b", "kind": "solid", "name": "Blue", "uri": "", "track": 0,
      "start": 60, "frames": 60, "sourceFrames": 60, "in": 0, "fx": [],
      "color": -16776961, "transition": {"type": "DISSOLVE", "frames": 15},
      "curves": {"opacity": [
        {"frame": 0, "value": 1, "shape": "Smooth"},
        {"frame": 59, "value": 0.4}
      ]}
    }
  ],
  "markers": [{"at": 60, "name": "Cut", "color": -22430}]
}
```

**Timing and media**

- Choose even dimensions from 2 to 8192 and integer FPS from 1 to 240 within codec capabilities. Duration is the latest clip end. Starts are inclusive and ends exclusive. This project lasts exactly 120 frames. `track: 0` is V1, positive indices stack upward and audio starts at −1 for A1. Keep at least one track of each type and avoid overlaps within a track.
- Each `id` must be unique. Use `video`, `image`, `graphic`, `solid`, `adjust` or `audio` for `kind`. Store color as signed ARGB. `start` and `frames` set placement and length. `in` and `sourceFrames` specify source start and full source duration in project frames. `reverse` reverses playback. `freeze` selects a source frame. Preserve `timeOffset` when trimming animated clips. Images default to a center crop that fills the canvas. `fit: true` keeps the entire frame visible.
- Select media through Android. A `content://` URI depends on the device and its permissions. Never invent a URI or embed paths from a development machine. For portable examples use fills, generators or media already selected by the author. `gain` sets audio clip volume. Video and audio use separate clips. **Extract audio** retains source position, trim and direction. **Find beats** creates markers with source ID and audio frame. Regular markers use `at`, `name` and `color`.
- Set `proxy` to 0, 360, 540 or 720 for the long edge of disk-cached proxy frames. Zero disables proxies. Export reads the originals. LUT import saves a local `.cube` copy with a UUID. Relink media and LUTs on another device.

**Graphs, effects and animation**

1. A clip’s `nodes` and each `fx` item are objects with `name` and `graph`. Each `graph` is a GraphDocument with an output. Use `uri: "clip:A"` on IMAGE to read the current frame or the lower layers for `adjust`. Effects run in array order. `mix` from 0 to 1 controls strength and `off: true` bypasses the effect. Color, mask, motion and compositing follow. Supported TOPs are listed in `TimelineGraph.LIBRARY` and `TimelineGraph.EXTRA`. Cost estimates depend on graph contents.
2. Store `transition` on the second of two adjacent clips. Its length ranges from two frames to the shorter clip’s length. It straddles the cut and keeps the total duration. Choose `DISSOLVE`, `BLACK`, `WHITE`, `WIPE`, `UP`, `PUSH` or `IRIS`, or use `graph` and `frames` as in Tidal Shift. Remove the field for a hard cut. A transition graph needs two IMAGE sources, `clip:A` and `clip:B`. A MATH_CONSTANT named `Progress` receives 0–1. For a standard Composite connect B to input 0 and A to input 1. Bind the mix to `op('Progress')['chan1']`. Test the first, middle and last frames.
3. Animate `x` and `y` in frame fractions, `zoom` as a scale, `angle` in degrees and `opacity`. Set `enter` and `exit` using a `style` from [motion graphics](#motion-graphics-in-13), `frames` and `ease`. Each key in `curves` uses local `frame`, `value` and outgoing `shape` as listed under Keyframes and paths. For Bézier curves `out` and `in` are handle values in parameter units.
4. Effect parameters use `<nodeId>.<index>` with zero-based indices. Store a constant on the effect, keys in its `curves` or a signal in `bands`. On a clip, `"bands":{"zoom":{"band":0,"gain":0.2}}` adds up to 0.2 to scale based on bass. Bands 0, 1 and 2 correspond to bass, mids and treble. The curve applies first, then the amplified signal. A graph parameter expression takes precedence.
5. Use Lift, Gamma, Gain and Offset with X and Y suffixes for `colorGrade` coordinates. RGB, Red, Green and Blue each have five curve points indexed 0–4. Selective correction uses `hue`, `width`, `shift` and `sat`. Each `masks` key holds `frame` and a flat `points` array of normalized pairs. Preserve vertex count and winding. The editor draws 48 vertices. `cutout` isolates the object and `inverse` inverts the mask. The point tracker estimates forward displacement only.

**Verify changes**

`TimelineActivity` and `TimelineTools` handle commands, `TimelineStrip` draws tracks and `TimelineNodes` handles graphs. `TimelineStore` retains up to 40 versions. Background export takes a project snapshot through `AdvancedExport` and the shared `TimelineRenderer`. `TimelineAudio` prepares sound. Run `./gradlew assembleDebug :app:lintDebug` and the [JVM checks](tools/export-check/README.md). `TimelineCheck` compares monitor and export frames and checks history, trims, reverse playback, graphs and sound. JVM tests do not measure phone performance or run Android MediaCodec.

### Montage in 0.9

For sequences inside a graph, use [TOP_MONTAGE](#top_montage). [Prism Cut](examples/prism-cut.touchsensor.json) demonstrates generators and effects without external media. Open **Projects → Examples → Prism Cut**. For your own media, choose **Projects → New montage**. The editor has 163 node types including 104 TOPs.

### Interface and export folder in 0.8.9

- In `MainActivity` use `dialogContent` for panels and `prompt()` for `StudioDialog` dialogs. Respect **Settings → App settings → Interface animations**. `reveal` checks `motionEnabled()`. Category palettes live in `TouchSensorTheme.family` and vector icons in `StudioIcon`.
- Select a folder once via **Settings → Export folder**. Android grants document tree access through `ACTION_OPEN_DOCUMENT_TREE`. `ExportFolder` stores URI, name and flags locally. Keep device paths and permissions out of graph JSON. Select **Ask each time** to choose each destination separately.
- Export and recording use `prepareMp4`. Create a separate document off the UI thread with `DocumentsContract.createDocument`. Offer `ACTION_CREATE_DOCUMENT` on failure. Retain persistent tree permission after background export. JSON import and export are separate actions.
- `tools/export-check/folder` tests persistence, permission revocation and folder changes with a JVM test provider. Verify the actual system picker on Android.

- [Project format and expressions](#3-create-a-nodes-project-in-json)
- [GLSL plugins](#4-create-a-json-and-glsl-plugin)
- [New Java nodes](#5-add-a-built-in-java-node)
- [Files, audio and screen workflows](#7-files-audio-and-screen-workflows)
- [All node types and parameters](#8-node-and-parameter-catalog)

## 1. Choose the right level of change

| Goal | What to edit |
| --- | --- |
| Build a scene, wire existing nodes or bind a parameter to audio | A `.touchsensor.json` file |
| Create a generator, 2D effect or texture mixer | A JSON plugin manifest and GLSL fragment shader |
| Add math, audio analysis, device access or a port type | A built-in Java node |
| Change storage, permissions, the editor, timing or export | The relevant subsystem and its UI call sites |

Open an existing project first. Check the exact type and find the closest implementation. Use `GraphDocument.Type` IDs even when a TouchDesigner name looks similar. UI labels can be localized and users can rename individual nodes.

## 2. Source code map

Java files live in `app/src/main/java/com/nodeframe/mobile/`. The Android manifest is `app/src/main/AndroidManifest.xml` and resources are under `app/src/main/res/`.

| Area | Classes and responsibilities |
| --- | --- |
| Editor | `MainActivity` connects Home, projects, parameter panels, preview, timeline and system dialogs. `GraphEditor` draws cards and wires and forwards actions to the model. |
| Graph model | `GraphDocument` stores `Type`, parameter metadata, nodes, connections, selected output and expressions. Use it to add, rename and wire nodes. |
| Projects | `ProjectStore` manages the list. `TextProject` reads and writes portable JSON and validates imports. `ProjectSettings` stores canvas size, FPS and duration. `GraphHistory` manages undo and redo. |
| Evaluation | `GraphDocument.resolvePreview()` provides a render plan. `TopProgram.compile` builds the reachable graph. `TopProgram.Session` retains computed frames and temporal state. |
| TOP | `TopRaster` implements raster operations and generators. `TopEffects` and `TopGlEffects` handle supported effect chains. `TopShader` runs GLSL. |
| GEO | `GeoScene` builds and transforms polygon meshes. `GeoRenderer` projects a 3D scene to RGBA. `TopProgram` evaluates the GEO input to `GEO_RENDER` and renders card previews. |
| MATH and AUDIO | `ValueSignals` evaluates numeric channels and audio features. `ChannelExpression` parses arithmetic bindings. `BindingChannelMenu` lists channels. `AudioOutput` handles playback. |
| Preview | `VideoPreview` displays the selected output. `NodePreviews` handles card thumbnails. Check both after changing visual rendering. |
| Export | `ExportService` runs MP4 export in the background. `VideoExporter` and `AdvancedExport` prepare and encode frames. `LiveRecording` captures the preview between Start and Stop. |
| Plugins | `NodePlugin` validates manifests. `PluginStore` imports and stores definitions. Built-in templates cover a generator, an effect and a mixer. |
| Screen | `ScreenSessionService` manages the authorized Android session. `ScreenFrames` delivers live frames and `ScreenStillFrames` retains the Screen Grab image. |
| Network video and web | `TopHttpSources` manages sources and WebView. `MjpegStreamReader` reads JPEG and MJPEG. `TopMjpegOutput` serves a local stream. |
| Help | `NodeReference` maps types to Derivative documentation. Screen nodes link to Android documentation. Check links when adding a type. |

### Textures, channels and state

- **TOP** carries images. Nodes process RGBA, generate images from scratch or combine textures. Examples include `Composite`, `Transform`, `Matte` and `GLSL`.
- **MATH** carries numbers. `MATH_CONSTANT` stores `chan1`–`chan6` and `MATH_RANGE` remaps values.
- **AUDIO** carries numeric channels or audio features. `AUDIO_ANALYZE` and compatible sources expose `chan1`, `rms`, `peak`, `bass`, `mid` and `treble`. `AUDIO_LFO` produces a control signal. Create a separate `AUDIO_FILE` → `AUDIO_OUT` route for audible playback.
- **GEO** carries polygon geometry in right-handed coordinates with +Y up. Connect GEO wires to GEO inputs, including the single input of `GEO_RENDER`. Its output is a TOP texture.
- `TOP_DEPTH` converts GEO to a depth map. `TOP_CHOP_TO` converts MATH or AUDIO signals to a texture. Both results can feed TOPs.
- Texture, geometry and numeric ports carry different data. To drive color, a camera or position, bind a TOP or GEO parameter to a MATH or AUDIO channel.
- Identical values can have different histories. Keep session state by node ID for `FEEDBACK`, `CACHE`, `TEXTURE_3D`, `OPTICAL_FLOW`, `AUDIO_COUNT` and other temporal operators. Handle backward seeks, resets and project changes. Ordinary wires cannot form cycles. Feedback refers separately to a previous frame’s output.
- Respect lifecycle boundaries. Run rendering, decoding and heavy frame processing off the UI thread. A cache and multiple consumers may share a bitmap. Release only frames owned by the current operation.

### Timeline, preview and export

`ProjectSettings` defines canvas dimensions, FPS and duration. Width and height are even integers of at least 2. FPS is a positive integer. Durations entered in seconds round up to whole frames. At 60 FPS, `2.375` seconds cover 143 frames. Export uses the project frame count and target FPS.

Node cards and the output window have independent FPS caps. Keep project FPS unchanged when adjusting preview. Preview may skip frames. Background export processes project frames in order. Test live recording separately.

**Optimized export** and **Pause node previews during export** are on by default and stored in app preferences. Optimization reuses static branches and avoids repeated video reads when possible. Suspending card previews frees resources. The export panel shows processed frames and the most recent thumbnail. Once throughput is known, both the panel and notification estimate time remaining. The notification supports cancellation. Resolution, duration and FPS belong to the project.

Enable **Turbo export** separately in MP4 settings. It suspends the output window and limits the render thumbnail to a 192 px long edge and one update per 1.5 seconds, with exceptions for the first and last frames. Progress, notifications and cancellation remain active. Turbo enables optimization even when the regular switch is off. Compare resolution, FPS, frame count, codec and audio with standard export.

Since 0.8.6, `ExportGraphPlan` runs in optimized export sessions. It combines consecutive unbound pixel filters while respecting shared inputs, bypass, resizing, opacity and static cache boundaries. An invisible first input to Add, Over, Multiply, Screen, Difference or Subtract can still determine resolution. Skip work only when size is known. Account for background fitting and single connections. Bound weights can rise from zero.

Reuse a finished image only when the decoder returned the same frame object and the path to output is a verified linear chain with no temporal dependencies. Avoid merging frames by rounded FPS. Evaluate Feedback, Cache, Optical Flow, Texture 3D, Blob Track, GLSL and animated bindings at each required step. Run the [JVM export tests](tools/export-check/README.md). The test fixtures `projects/A-mix-zero.touchsensor.json` and `projects/B-direct.touchsensor.json` must match for all 60 frames.

To diagnose slow export, find the two `TouchSensorExport` entries in Logcat after saving the MP4. `untilMuxedMs` measures elapsed time until the temporary file is ready. `renderMs` includes `movieReadMs`, node work and bitmap preparation. `queueAndLoopMs` includes waiting for queue space. `thumbnailMs` measures progress thumbnails and `saveMs` measures copying to the destination. Rendering and encoding overlap. `encoder` names the encoder. On Android 9+, `indexedSources`, `scaledPtsSources` and `fallbackSources` count optimized video read strategies. `reusedPictures` counts reused final images in a linear graph.

At the export boundary, the image fills the canvas with an aspect-preserving center crop. Test wide content at 1080×1080, square content at 1920×1080 and wide content at 1080×1920. Every file must match project dimensions. Borders introduced by Fit or compositing are part of the image.

`ExportTimeEstimate` smooths frame throughput. When saving to a file provider it estimates progress by bytes written. In `ExportService.Snapshot.estimatedRemainingMs`, `-1` means there is no reliable estimate for this stage yet.

`Movie File In` supplies video only. For its soundtrack, load the same file into `Audio File In`. Test mixed layer sizes, translucent edges, port 0 and missing inputs. Compare preview, card and export wherever the operation is supported.

### Screen capture and overlays

**Screen In TOP** delivers full-display frames after Android grants `MediaProjection` consent. Tap **Capture the entire screen**. In this mode Android disables the single-app option. For a live overlay start from Screen Out so it requests the appropriate capture scope. Permission lasts for one session. The foreground service notification can stop it. Android may hide protected content.

**Screen Out TOP** displays a texture over other apps. Connect an input and tap **Show over other apps**. This requires Android 8.0 or later and separate permission to display over other apps. The inspector shows 0–100% opacity and JSON stores 0–1. Changes update the current window’s alpha. Zero hides the layer until the value changes. The maximum observes Android touch pass-through limits. System restrictions apply to apps and protected windows.

On API 37+ the Screen In → Screen Out route requests single-app capture when the platform supports it. On Android 14 QPR2 through 16, select one app, return to full-screen TouchSensor and reopen that app. `ScreenOutScope` waits for the source visibility sequence while the display is on and unlocked. `ScreenSessionService` shows the overlay after receiving a frame and hides it when the source disappears. If scope cannot be confirmed, output stays in the preview panel. The editor window is excluded from capture to avoid feedback. The overlay covers the available display. **Show processed screenshot** works from Android 8.0. After permission you have three seconds to switch screens. Capture stops before the overlay appears. The static graph renders at display size and animated operations keep running. **Test overlay** shows a floating card for seven seconds without a graph or screen capture.

Distinguish denial, revoked permission, notification stop, resize and app exit. Show a status message until the source has a frame. Preserve the export requirement for sources that can render by timeline position. Verify system permissions and overlays on a physical device and state explicitly when those tests were skipped.

## 3. Create a Nodes project in JSON

Save UTF-8 text as `.touchsensor.json` and choose **Projects → Open project JSON**. **Save sample JSON** writes a ready-made example to a system folder. In this scene an LFO changes the scale of a blue texture through Transform. It requires no media permissions.

```json
{
  "format": "TouchSensorProject",
  "version": 2,
  "name": "Pulsing texture",
  "settings": {
    "width": 1280,
    "height": 720,
    "fps": 30,
    "durationUnit": "FRAMES",
    "durationFrames": 150
  },
  "selectedNodeId": "move",
  "graph": {
    "version": 9,
    "previewId": "out",
    "outputId": "out",
    "nodes": [
      {"id": "color", "type": "CONSTANT", "name": "Blue", "x": 20, "y": 24, "values": [0.08, 0.35, 0.85, 1]},
      {"id": "wave", "type": "LFO", "name": "Wave", "x": 20, "y": 240},
      {
        "id": "move",
        "type": "TRANSFORM",
        "name": "Pulse",
        "x": 250,
        "y": 24,
        "scale": 0.8,
        "bindings": {"0": "0.8 + 0.18 * Wave.chan1"}
      },
      {"id": "out", "type": "OUTPUT", "name": "Output", "x": 500, "y": 24}
    ],
    "connections": [
      {"from": "color", "to": "move", "input": 0},
      {"from": "move", "to": "out", "input": 0}
    ]
  }
}
```

1. Import the file and verify `Blue` → `Pulse` → `Output`. Select the output and start the timeline.
2. Change the first three `values` entries on `Blue` to edit color. Change `0.18` to adjust pulse depth.
3. Save from the app menu, inspect the file in a text editor and reimport it. Compare wires, values, expression, positions and selected output.

### Format rules

| Field | Usage |
| --- | --- |
| `format`, `version` | Use `TouchSensorProject` with outer version `2`. |
| `settings` | Supply `width`, `height`, `fps`, `durationUnit` (`FRAMES` or `SECONDS`) and `durationFrames` or `durationSeconds`. Fractional seconds can be a string such as `"2.375"`. |
| `graph.version` | The inner schema version determines parameter migrations for older projects. It is independent of the file version. |
| `graph.nodes` | `id` is the unique wiring key. `type` is a `GraphDocument.Type` constant. `name` is a unique label used in expressions. `x` and `y` position the node on the graph canvas. |
| `graph.connections` | Each wire is `{from, to, input}`. `from` and `to` are node IDs. `input` is the zero-based destination port. Use one wire per input. |
| `values`, `text`, `plugin` | `values` follows `Type.parameters()` order. `text` holds text or shader source. A `PLUGIN` node embeds its manifest in `plugin`. |
| Transform | Use named fields such as `scale`, `rotation`, `offsetX` and `offsetY`. `GraphDocument.Step` defines binding indices. |
| `bindings`, `bindingAdjustments` | Both maps use stringified parameter indices as keys. Bindings contain formulas. Adjustments store `[gain, offset]`, for example `"0": [0.6, 0.8]`. |
| `referenceId` | Target node ID for Select or Feedback where references are supported. |
| `previewId`, `outputId`, `audioOutputId` | IDs for the preview and selected outputs. Use an `OUTPUT` node for `outputId` and `AUDIO_OUT` for `audioOutputId`. |
| `uri`, `label` | Android URI and display label for external media. The project stores a reference. If it stops working after transfer, select the original file again in that node. |

Older documents store port 0 as `inputId` and other ports in `extraInputs`. Use one representation per port. For hand-written projects, see [gradient and circle](examples/gradient-composite.touchsensor.json) and [AUDIO LFO motion](examples/audio-reactive-touchsensor.touchsensor.json).

Omit `graph.version` in a new file to use the current schema. Names are unique ignoring case. For portable projects use procedural nodes or let the user link files through Android. `durationUnit` selects how the editor displays time. If `durationSeconds` is present, the app computes `durationFrames` from FPS even when both fields are supplied. With `"durationSeconds": "2.375", "fps": 60` the result is 143 frames. For an exact count specify only `durationFrames`.

On import, coordinates are limited to ±1,000,000. Prefer positions in the hundreds or thousands for easy navigation. The editor rejects renames that activate an incompatible expression reference or make a formula too long.

| Import issue | What to check |
| --- | --- |
| `graph.connections[2].from` | The source ID of the third wire must exist in `graph.nodes`. |
| `graph.connections[2].input` | Check the destination port table. Composite uses inputs 0–3 in JSON and 1–4 in the UI. |
| `spin.bindings.1` | Check the formula, channel names and parameter index. For names containing spaces use `op('Node Name')['chan1']`. |
| `settings.width` | Use an even integer of at least 2. |
| Project opens with an empty media input | Select the original file in the media node via Android’s picker. Previous access may be unavailable after transfer. |

The arithmetic parser accepts expressions such as `0.5 + AudioAnalyze1.rms * 2`, `max(0, Wave.chan1)` and `op('Audio Source')['bass']`. Use `+`, `-`, `*`, `/`, `%`, `^`, parentheses, `pi`, `sin`, `cos`, `abs`, `sqrt`, `floor`, `round`, `min`, `max` and `pow`. The limit is 1024 characters. Formulas address channels by **node name**. Wires use **ID**. The adjusted value is `gain × expression result + offset`. Fall back to the stored value for a missing channel or nonfinite result. Expressions evaluate numeric parameters only.

For a Transform with `offsetX: 0.1`, set `bindings["2"]` to `Wave.chan1` and `bindingAdjustments["2"]` to `[0.2, 0.4]`. A channel value of `-1` produces `0.2` and `1` produces `0.6`. An unavailable channel leaves the offset at `0.1`. Check the catalog for available channels and verify references after renaming.

### Transform parameters

Store values in named node fields. Use the first column for `bindings` and `bindingAdjustments`.

| Index | JSON field | Default | Units, UI range or enum values |
| ---: | --- | ---: | --- |
| 0 | `scale` | 1 | Both axes, 0…3, step 0.01 |
| 1 | `rotation` | 0 | Degrees, −180…180, step 1 |
| 2 | `offsetX` | 0 | Positive right, −1…1, step 0.01 in `translateUnit` |
| 3 | `offsetY` | 0 | Positive down, −1…1, step 0.01 in `translateUnit` |
| 4 | `scaleX` | 1 | X multiplier, −3…3, step 0.01 |
| 5 | `scaleY` | 1 | Y multiplier, −3…3, step 0.01 |
| 6 | `pivotX` | 0.5 | From left, 0…1, step 0.01 in `pivotUnit` |
| 7 | `pivotY` | 0.5 | From top, 0…1, step 0.01 in `pivotUnit` |
| 8 | `sampling` | 1 | 0 = Nearest, 1 = Linear |
| 9 | `transformOrder` | 0 | 0 = Scale Rotate Translate, 1 = Scale Translate Rotate, 2 = Rotate Scale Translate, 3 = Rotate Translate Scale, 4 = Translate Scale Rotate, 5 = Translate Rotate Scale |
| 10 | `translateUnit` | 0 | 0 = fraction of image size, 1 = pixels |
| 11 | `pivotUnit` | 0 | 0 = fraction of image size, 1 = pixels |
| 12 | `growPixels` | 0 | Grow or shrink by pixels, −256…256, step 1 |
| 13 | `transformExtend` | 0 | 0 = Zero, 1 = Hold, 2 = Repeat, 3 = Mirror |
| 14 | `backgroundR` | 0 | Red, 0…1, step 0.01 |
| 15 | `backgroundG` | 0 | Green, 0…1, step 0.01 |
| 16 | `backgroundB` | 0 | Blue, 0…1, step 0.01 |
| 17 | `backgroundA` | 0 | Background opacity, 0…1, step 0.01 |

Overall scale multiplies each axis scale. JSON can supply pixel distances outside the slider range. For example, `translateUnit: 1, offsetX: 120` moves 120 pixels to the right.

## 4. Create a JSON and GLSL plugin

Open [`examples/luma-tint.plugin.json`](examples/luma-tint.plugin.json). **Luma Tint** colors a texture by brightness, retains source alpha and lets you choose intensity and tint.

```glsl
precision mediump float;
uniform sampler2D uTexture0;
uniform float uAmount;
uniform bool uCool;
varying vec2 vUv;

void main() {
    vec4 inputColor = texture2D(uTexture0, vUv);
    float luma = dot(inputColor.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 tint = uCool ? vec3(0.55, 0.8, 1.0) : vec3(1.0, 0.72, 0.45);
    vec3 tinted = luma * tint;
    gl_FragColor = vec4(
        mix(inputColor.rgb, tinted, clamp(uAmount, 0.0, 1.0)),
        inputColor.a
    );
}
```

1. Open **Plugins → Import JSON** and choose the file.
2. Add **Luma Tint**, wire a texture to its first input and preview its output.
3. At `uAmount = 0` the image should match the original. At `uAmount = 1` expect the full tint. Toggle `uCool` to test a boolean uniform. Bind `uAmount` to an LFO to test timeline evaluation.
4. To create a variant, assign a new `id`, descriptive `name`, inputs, parameters and GLSL. If importing a folder, `fragmentFile` can name a shader file in that same folder.

**Plugin contract**

A plugin accepts 0–4 textures and returns one. `uTexture0`–`uTexture3` match input indices. `vUv` gives sampling coordinates, `uResolution` gives dimensions and `uTime` is in seconds. Supported manifest types are `float`, `int`, `bool` and `choice`. GLSL receives a choice index as an `int`. Uniform names must be unique. The `gl_` prefix and built-in texture, resolution and time names are reserved. Limits are 16 parameters and 24,000 fragment characters.

| Field | What to supply |
| --- | --- |
| `id` | 1–64 ASCII letters, digits, dots, hyphens or underscores. Start with a letter or digit. |
| `name` | A clear name up to 96 characters. |
| `inputs` | An ordered array of ports like `{"name":"Source","type":"texture"}`. Use an empty array for a generator. |
| `outputs` | An array with one port such as `{"name":"Result","type":"texture"}`. |
| `parameters` | Each entry needs `name`, `uniform`, `type` and `default`. For numbers add `min`, `max` and `step`. For `choice` supply `choices` in index order. A `bool` defaults to `true` or `false`. |
| `fragment` | Inline GLSL with escaped newlines. Folder imports can specify a separate file via `fragmentFile`. |

Instance values override manifest defaults. If `plugin.parameters[0]` defines `uAmount` with a default of 0.6, `values:[0.2]` makes that instance use 0.2. The node embeds its own manifest, so inspect it in the actual `.touchsensor.json` after editing. Match parameter types and uniform declarations in GLSL. Test mixers with a nearly transparent texture and an opaque one. For generators test extreme coordinates and several canvas aspect ratios.

Start with GLSL ES 1.00. The mobile renderer adapts some GLSL TOP constructs, including `vUV`, `sTD2DInputs` and `TDOutputSwizzle`. Verify graph import and shader compilation separately. Use existing input nodes for local files, screen and microphone access.

## 5. Add a built-in Java node

Follow the existing **Clamp** implementation in `MATH_CLAMP`. Choose a unique ID for the new operator. The current Clamp handles six channels.

1. **Model** — Declare a constant in `GraphDocument.Type` following `MATH_CLAMP` with one input and two controls such as Min = 0 and Max = 1. Return `MATH` from `category()`. Decide the output channel count. For a single `chan1` reuse the existing channel availability rules.
2. **Evaluation** — Add a branch in `ValueSignals` modeled on `case MATH_CLAMP:`. For a one-channel version read `chan1`, default to 0 if disconnected, normalize reversed limits with `min` and `max` and return the result through `one(...)`. Test below, at, inside and above the limits.
3. **UI** — Verify that MATH lists the type and the inspector shows its controls. Connect a numeric node and bind `chan1` to Transform. Add a `NodeReference` entry where relevant Math documentation exists.
4. **Storage** — Preserve existing `Type` names and parameter order. Append parameters with backward-compatible defaults. Update the schema version and migration together if older saves need conversion.
5. **Verification** — Make a small JSON project with `MATH_CONSTANT` feeding `MATH_CLAMP`. Check import, output, resaving, reopening a previous project and invalid connections. Build the APK.

For a **TOP**, implement the operation in `TopRaster` or another supported evaluation path. For sources, multiple inputs and temporal operations, verify the render plan reaches every dependency. Compare parameter and alpha behavior across raster and GPU implementations. For **AUDIO**, define expression channels, playback support and capture or decoder ownership.

### When to use a plugin

If a fragment shader can implement the operation, start with a JSON plugin. Existing texture inputs and parameters let it share the editor and project storage. Use Java for Android behavior, persistent runtime state, numeric channels or a different execution contract.

## 6. Build, verify and deliver

Run the Gradle Wrapper from the project root with JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. The first build requires Gradle and the declared dependencies.

```sh
./gradlew assembleDebug lintDebug
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. In Windows PowerShell run `.\gradlew.bat assembleDebug lintDebug`. Without Android Studio, point `ANDROID_HOME` to the installed SDK. Use `--offline` with a populated Gradle cache.

| Change | Minimum checks |
| --- | --- |
| Project format | Open every example, export and reimport, load legacy JSON and check clear errors for invalid types, ports, references and expressions. Failed imports must leave the project list intact. |
| Rhythm and particles | Run `bash tools/export-check/run.sh`. `RhythmCheck` covers timeline rates, steps, templates, duplication, alpha, seeking and normal versus optimized frame output. |
| Node | Check model, wiring, serialization, missing inputs, parameter limits and bindings. For textures test RGB and alpha at different input sizes. |
| Temporal operation | Repeat the same frame, seek backward, reset, test independent instances and verify frame order. |
| Plugin | Read JSON with `NodePlugin.fromJson`, verify input count and parameters, compile the fragment and check the default image. |
| Screen access | Test each permission denial, stop, capture revocation, configuration changes and Screen In → Screen Out. Check overlays on a phone. |
| Release | Build the debug APK, verify version and signature and repeat `assembleDebug` from the extracted source archive. |

Follow the user’s device or emulator preference for Android tests. Use JVM checks for models and expressions, a shader compiler for GLSL and Gradle build and lint for the project. Only report physical phone results after testing on a real phone.

Pair each delivered APK with a source ZIP of the same version. Include `SKILL.md`, `examples/`, manifest, resources and Gradle Wrapper. Exclude caches, local SDK paths, signing keys and intermediate APKs. If a chat export is requested, keep it separate.

## 7. Files, audio and screen workflows

### Process a file and export a repeatable MP4

Here the same soundtrack drives rotation and plays through the output. Pick a video with audio. After importing, select the file in both `Movie` and `Song`. You can also select a separate audio file in `Song`.

```json
{
  "format": "TouchSensorProject",
  "version": 2,
  "name": "Audio-driven rotation",
  "settings": {"width": 1080, "height": 1080, "fps": 30, "durationUnit": "SECONDS", "durationSeconds": "8.5"},
  "graph": {
    "previewId": "out",
    "outputId": "out",
    "audioOutputId": "speakers",
    "nodes": [
      {"id": "movie", "type": "VIDEO", "name": "Movie", "x": 20, "y": 24},
      {"id": "song", "type": "AUDIO_FILE", "name": "Song", "x": 20, "y": 240, "values": [1, 1, 1]},
      {"id": "analysis", "type": "AUDIO_ANALYZE", "name": "Analysis", "x": 230, "y": 240, "values": [0, 1, 0.1]},
      {"id": "spin", "type": "TRANSFORM", "name": "Spin", "x": 260, "y": 24,
        "bindings": {"1": "min(30, Analysis.rms * 45)"}},
      {"id": "out", "type": "OUTPUT", "name": "Out", "x": 520, "y": 24},
      {"id": "speakers", "type": "AUDIO_OUT", "name": "Speakers", "x": 520, "y": 240, "values": [0.8, 0, 1]}
    ],
    "connections": [
      {"from": "movie", "to": "spin"},
      {"from": "spin", "to": "out"},
      {"from": "song", "to": "analysis"},
      {"from": "song", "to": "speakers"}
    ]
  }
}
```

The numeric route `Song → Analysis` extracts features. `Song → Speakers` supplies the audible track. File export samples video on project time and includes the selected track when audio is enabled. Expect 1080×1080 and 255 frames at 30 FPS. If motion is absent or audio is quiet, check the file, `rms`, playback on `AUDIO_FILE`, volume and `Active` on `AUDIO_OUT`.

### Live screen and recording

```json
{
  "format": "TouchSensorProject",
  "version": 2,
  "name": "Screen inversion",
  "settings": {"width": 1280, "height": 720, "fps": 30, "durationUnit": "FRAMES", "durationFrames": 300},
  "graph": {
    "previewId": "effect",
    "nodes": [
      {"id": "screen", "type": "SCREEN_IN", "name": "PhoneScreen", "x": 20, "y": 24},
      {"id": "effect", "type": "INVERT", "name": "InvertColors", "x": 250, "y": 24},
      {"id": "overlay", "type": "SCREEN_OUT", "name": "DisplayEffect", "x": 480, "y": 24, "values": [0.65]}
    ],
    "connections": [
      {"from": "screen", "to": "effect"},
      {"from": "effect", "to": "overlay"}
    ]
  }
}
```

- Open `PhoneScreen` and approve capture in Android’s dialog. `previewId: "effect"` previews the processed texture.
- For an overlay use the available action in `DisplayEffect`. The app requests the appropriate capture mode. Choose **Show processed screenshot** for a full-screen still.
- To record live output to MP4, start capture and open **Record output** in the editor. Tap **Stop** to finish. Regular MP4 export rejects graphs that depend on the screen, camera or microphone, even if the microphone drives an image only through an expression.
- Tap **Stop screen session** in the inspector or stop via the notification. Check source changes, resize, locking and permission revocation on a physical phone.

### GEO scenes and animation

In **+ → GEO** add Box, Transform 3D and Color. Connect them in order, then wire Color to `Render 3D` under TOP. Send Render 3D to Output, Composite or another texture input.

GEO nodes pass XYZ models. Transform 3D applies scale, then rotations around X, Y and Z, then translation to every model in the input group. Merge combines branches and retains their colors. Place Transform 3D after Merge to rotate the whole scene.

Drive GEO parameters through MATH or AUDIO bindings. For Y rotation, name a `MATH_TIMELINE` node `Clock` and add `"bindings": {"4": "Clock.seconds * 60"}` to `GEO_TRANSFORM`. Index 4 is Y rotation. Animate camera position or target similarly. [Geometry Studio](examples/geometry-scene.touchsensor.json) includes a torus, a sphere and a plane.

Rendering uses depth, directional light and ambient light. Models use solid RGB. Render 3D alpha controls the background. For an overlay set background alpha to zero and feed Render 3D into Composite’s foreground input. Build the intended background in the graph before MP4 export. Per-frame 3D rendering runs on the CPU. Reduce mesh detail or preview resolution for heavy scenes.

In wireframe mode the nearest surface hides lines behind it. At the viewport or near plane, the renderer clips existing edges and preserves depth. Test overlapping planes with different colors and swap their order on Merge.

### Animate a procedural pattern from project time

Connect `Checkerboard` → `Kaleidoscope` → `Output`. Add `Timeline` under MATH, name it `Clock` and bind the kaleidoscope rotation to `Clock.seconds * 45`. Seeking recomputes rotation from the selected frame. The expression supplies the signal without a wire to the TOP.

The kaleidoscope uses `"type": "KALEIDOSCOPE", "bindings": {"1": "Clock.seconds * 45"}`. For stepped motion connect `Clock` to `Quantize` with step `0.25` and use `Quantize1.chan1 * 45`. To vary the sector count predictably bind it to `3 + Random1.chan1 * 9`.

### Rhythm, sequencer and particles

Available since 0.8.8. Open **Projects → Examples → Pulse Garden · particles** or inspect the [source JSON](examples/pulse-garden.touchsensor.json). For a smaller example save this block as UTF-8 with the extension `.touchsensor.json`.

```json
{
  "format": "TouchSensorProject",
  "version": 2,
  "name": "Tempo Sparks",
  "settings": {"width": 720, "height": 720, "fps": 30, "durationUnit": "FRAMES", "durationFrames": 120},
  "graph": {
    "previewId": "out",
    "outputId": "out",
    "nodes": [
      {"id": "b", "type": "MATH_BEAT", "name": "Beat1", "x": 20, "y": 80, "values": [120]},
      {"id": "s", "type": "MATH_SEQUENCER", "name": "Steps1", "x": 250, "y": 80,
       "values": [8, 2, 120, 0, 2, 0.5, 0, 0.15, 1, 0, 0.3, 0.1, 0.8, 0.2, 0.25, 0.4]},
      {"id": "p", "type": "TOP_PARTICLES", "name": "Stars", "x": 480, "y": 80,
       "bindings": {"8": "0.08 + Steps1.value * 0.06", "17": "3 + Beat1.accent * 2"}},
      {"id": "out", "type": "OUTPUT", "name": "Output", "x": 710, "y": 80}
    ],
    "connections": [
      {"from": "b", "to": "s", "input": 0},
      {"from": "s", "to": "p", "input": 0},
      {"from": "p", "to": "out", "input": 0}
    ]
  }
}
```

The first wire carries elapsed beats. The second controls particle energy. Two expressions change ring radius and dot size. For music reaction replace the second wire with `AUDIO_ANALYZE`. For playback also connect the original `AUDIO_FILE` to `AUDIO_OUT`. Set Beat manually or tap the tempo. It does not detect tempo from a recording. For a background in MP4, use `TOP_OVER` with particles on input 0 and `RAMP` on input 1.

A forward pass lasts `steps × 60 / (BPM × steps per beat)` seconds. Here it takes two seconds, so 120 frames at 30 FPS contain two passes. For a seamless loop fit whole sequencer cycles, bars and particle lifetimes into the duration. Keep parameter expressions periodic. Omit the repeated first frame at the end.

**Duplicate a node**

Choose **Duplicate node** at the bottom of the inspector. The copy gets a unique `id` and name. It retains incoming wires, Select and Feedback references, plugin settings, text, URI, file label, keys, expressions, gains, offsets and common parameters. It reads the same sources. Duplicate a controller and update the binding for independent motion. Output selection and downstream wires stay with the original. One undo removes the copy. Duplication does not start capture, microphone, export or a server, or copy file contents.

### AUDIO and MATH channels

| Source nodes | Channel names and meaning |
| --- | --- |
| `MATH_PAD` | `x` equals `chan1` and `y` equals `chan2`. Up is positive Y. Assign either axis to multiple destinations. |
| `MATH_TABLE` | `chan1` to `chan6` read six consecutive numeric columns starting with the selected column. |
| `MATH_GYRO` | `pitch`, `roll`, `yaw` are angles in degrees. `wx`, `wy`, `wz` measure degrees per second. Fixed mode has zero angular rates. |
| `AUDIO_BAND` | `chan1` is the smoothed amplitude of the chosen frequency range after gain. |
| `MATH_CONSTANT`, `MATH_NULL`, `MATH_OP`, `MATH_RANGE` | `chan1`–`chan6` in index order. `value` aliases `chan1`. |
| `MATH_CLAMP`, `MATH_QUANTIZE`, `MATH_LOGIC`, `MATH_COMPARE`, `MATH_TRIG`, `MATH_MIX` | `chan1`–`chan6`. Each matching channel pair is evaluated separately. Mix reads the mixing fraction from `chan1` on input 2. |
| `MATH_RANDOM` | `chan1` or `value` depends on seed and time. Zero frequency produces a constant. |
| `MATH_BEAT` | `beats`, `phase`, `pulse`, `count`, `bar`, `accent` |
| `MATH_SEQUENCER` | `value`, `index`, `phase`, `gate`, `raw`, `cycle` |
| `MATH_ANIMATION` | `chan1` or `value` interpolates keys at the timeline position or first input channel. |
| `MATH_TIMELINE` | `seconds` / `chan1` in seconds, `frame` / `chan2` zero-based frame, `phase` / `chan3` fractional second, `milliseconds` / `chan4` in milliseconds. |
| `LFO`, `AUDIO_LFO` | `chan1` or `value`. Frequency is in hertz, phase in turns. Input 0 multiplies frequency by `2^octaves` and input 1 resets phase. |
| `AUDIO_COUNT` | `chan1`, `value` and `count`. Threshold crossings trigger events. Connect reset to input 1 and a variable step to input 2. |
| `AUDIO_IN`, `AUDIO_FILE`, `AUDIO_ANALYZE`, `AUDIO_NULL` | `chan1` is the primary channel. `rms` / `level` / `chan2` is root mean square. `peak` / `chan3` gives peak level. `bass` / `low` / `chan4`, `mid` / `middle` / `chan5` and `treble` / `high` / `chan6` give frequency bands. `AUDIO_ANALYZE.values[0]` selects the feature copied to `chan1`. |
| `AUDIO_OUT` | Playback endpoint. Read expression channels from the source or analyzer. |

`AUDIO_IN` measures microphone levels after system permission. `AUDIO_LFO`, `AUDIO_COUNT` and MATH produce control values. For audible playback use `AUDIO_FILE → AUDIO_OUT`. `AUDIO_NULL`, `MATH_NULL`, `AUDIO_BAND` and `AUDIO_ANALYZE` can pass this route through. Playback volume uses stored file and output settings clamped to 0–1. Processing numeric features affects expressions separately. For playback, capture and other system functions check `MainActivity` and `GraphDocument.resolveAudioRoute`. An evaluated graph value can differ from the stored value sent to Android.

## 8. Node and parameter catalog

These tables give type IDs and field order. Indices start at **zero**. Omit trailing `values` entries to use defaults. Insert `null` to skip a middle entry. Store enum indices as numbers and toggles as 0 or 1. Parameter labels are for display.

**UI ranges** describe sliders and recommended values. JSON can contain finite numbers outside these ranges. Each operation enforces its own limits. `TEXTURE_3D` clamps depth and step to 1…120, `BLUR` caps radius and `AUDIO_FILE` uses speeds from 0.05 to 8. Android, available memory, codec throughput and capture resolution still impose limits. Check `GraphDocument.Step.safeValue` and the node implementation.

`common` has an independent index order. `"common": [0, 640, 360, 0, 1, 0.7]` fits the TOP to 640×360 using Contain, linear filtering and opacity 0.7. The final MP4 still uses project dimensions. On `SCREEN_OUT`, `values[0]` sets system window opacity and common settings affect the texture. The system control is unavailable in `bindings`.

`COMPOSITE` parameter 12 preserves older behavior. Keep its default for new graphs. In Over mode use input 0 for foreground and 1 for background. Preserve mode and input order in migrated projects. `GLSL` keeps its fragment in `text`. `PLUGIN` reads uniform types and defaults dynamically from `plugin.parameters`.

**Before delivering JSON**, check type IDs, units, ports, output, references and expressions. Run the examples and the new Nodes project through `TextProject.read`. For Timeline use `Timeline(String)`. Compare the graph after export and reimport. For plugins check the manifest and shader compilation separately where available. Report which checks ran.

### Common parameters `common`

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Bypass | `0` | 0 = Off, 1 = On |
| `1` | Output width, px (0 = auto) | `0` | `0…1920`, step `1` |
| `2` | Output height, px (0 = auto) | `0` | `0…1080`, step `1` |
| `3` | Output fit | `0` | 0 = Contain, 1 = Cover, 2 = Stretch |
| `4` | Output filter | `1` | 0 = Nearest, 1 = Linear |
| `5` | Output opacity | `1` | `0…1`, step `0.01` |

### TOP · 104 types

| Type ID | Name | Inputs and purpose | Output |
| --- | --- | --- | --- |
| [`TOP_IMPACT`](#top_impact) | Impact FX | 0 = texture | RGBA texture |
| [`TOP_TABLE`](#top_table) | Data View | 0 = Table or row index (optional) | RGBA texture |
| [`TOP_REGION`](#top_region) | Region FX | 0 = texture | RGBA texture |
| [`TOP_BALANCE`](#top_balance) | Image Balance | 0 = texture | RGBA texture |
| [`TOP_CLEANUP`](#top_cleanup) | Detail Repair | 0 = texture | RGBA texture |
| [`TOP_HUE_RANGE`](#top_hue_range) | Hue Range | 0 = texture | RGBA texture |
| [`TOP_MOTION_BLUR`](#top_motion_blur) | Lens Blur | 0 = texture | RGBA texture |
| [`TOP_CARD`](#top_card) | Picture Frame | 0 = texture | RGBA texture |
| [`TOP_MATTE_BARS`](#top_matte_bars) | Frame Matte | 0 = texture | RGBA texture |
| [`TOP_CAMERA_MOVE`](#top_camera_move) | Camera Move | 0 = texture | RGBA texture |
| [`TOP_MONTAGE`](#top_montage) | Montage | 0–5 = TOP branches on ports A–F | RGBA texture |
| [`TOP_PARTICLES`](#top_particles) | Particles | 0 = energy (optional MATH or AUDIO) | RGBA texture |
| [`VIDEO`](#video) | Movie File In | No inputs | RGBA texture |
| [`IMAGE`](#image) | Image | No inputs | RGBA texture |
| [`TRANSFORM`](#transform) | Transform | 0 = texture | RGBA texture |
| [`OUTPUT`](#output) | Output | 0 = texture | Terminal node, no output wire |
| [`BLOB_TRACK`](#blob_track) | Blob Track | 0 = texture | RGBA texture |
| [`CHROMA_KEY`](#chroma_key) | Chroma Key | 0 = texture | RGBA texture |
| [`BLUR`](#blur) | Blur | 0 = texture | RGBA texture |
| [`LEVEL`](#level) | Level | 0 = texture | RGBA texture |
| [`HSV_ADJUST`](#hsv_adjust) | HSV Adjust | 0 = texture | RGBA texture |
| [`INVERT`](#invert) | Invert | 0 = texture | RGBA texture |
| [`EDGE_DETECT`](#edge_detect) | Edge Detect | 0 = texture | RGBA texture |
| [`PIXELATE`](#pixelate) | Pixelate | 0 = texture | RGBA texture |
| [`MIRROR`](#mirror) | Mirror | 0 = texture | RGBA texture |
| [`THRESHOLD`](#threshold) | Threshold | 0 = texture | RGBA texture |
| [`NULL`](#null) | Null | 0 = texture | RGBA texture |
| [`COMPOSITE`](#composite) | Composite | 0–3 = layers 1–4. By default the first connected layer is on top. | RGBA texture |
| [`SWITCH`](#switch) | Switch | 0–3 = candidate inputs. The node settings determine how to interpret the index. | RGBA texture |
| [`SELECT`](#select) | Select | No wired inputs. `referenceId` selects the source. | RGBA texture |
| [`CACHE`](#cache) | Cache | 0 = texture | RGBA texture |
| [`FEEDBACK`](#feedback) | Feedback | 0 = source and fallback initial frame, 1 = initial frame. `referenceId` selects the node whose previous output to read. | RGBA texture |
| [`TIME_MACHINE`](#time_machine) | Time Machine | 0 = frame or Texture 3D, 1 = delay map | RGBA texture |
| [`DISPLACE`](#displace) | Displace | 0 = image, 1 = displacement map | RGBA texture |
| [`NOISE`](#noise) | Noise | No inputs | RGBA texture |
| [`RAMP`](#ramp) | Ramp | No inputs | RGBA texture |
| [`CONSTANT`](#constant) | Constant | No inputs | RGBA texture |
| [`CIRCLE`](#circle) | Circle | No inputs | RGBA texture |
| [`RECTANGLE`](#rectangle) | Rectangle | No inputs | RGBA texture |
| [`TEXT`](#text) | Text | No inputs | RGBA texture |
| [`CROP`](#crop) | Crop | 0 = texture | RGBA texture |
| [`FIT`](#fit) | Fit | 0 = texture | RGBA texture |
| [`FLIP`](#flip) | Flip | 0 = texture | RGBA texture |
| [`RESOLUTION`](#resolution) | Resolution | 0 = texture | RGBA texture |
| [`TILE`](#tile) | Tile | 0 = texture | RGBA texture |
| [`CORNER_PIN`](#corner_pin) | Corner Pin | 0 = texture | RGBA texture |
| [`LENS_DISTORT`](#lens_distort) | Lens Distort | 0 = texture | RGBA texture |
| [`BLOOM`](#bloom) | Bloom | 0 = texture | RGBA texture |
| [`LUMA_BLUR`](#luma_blur) | Luma Blur | 0 = image, 1 = blur map | RGBA texture |
| [`MONOCHROME`](#monochrome) | Monochrome | 0 = texture | RGBA texture |
| [`RGB_KEY`](#rgb_key) | RGB Key | 0 = texture | RGBA texture |
| [`MATTE`](#matte) | Matte | 0 = foreground, 1 = background, 2 = mask. With two inputs, the second serves as the mask. | RGBA texture |
| [`LOOKUP`](#lookup) | Lookup | 0 = index image, 1 = color lookup table | RGBA texture |
| [`OPTICAL_FLOW`](#optical_flow) | Optical Flow | 0 = texture | RGBA texture |
| [`SLOPE`](#slope) | Slope | 0 = texture | RGBA texture |
| [`GLSL`](#glsl) | GLSL | 0–3 = textures uTexture0–uTexture3 | RGBA texture |
| [`TEXTURE_3D`](#texture_3d) | Texture 3D | 0 = texture | RGBA texture |
| [`DEVICE_IN`](#device_in) | Device In | No inputs | RGBA texture |
| [`CHECKERBOARD`](#checkerboard) | Checkerboard | No inputs | RGBA texture |
| [`GRID`](#grid) | Grid | No inputs | RGBA texture |
| [`KALEIDOSCOPE`](#kaleidoscope) | Kaleidoscope | 0 = texture | RGBA texture |
| [`SHARPEN`](#sharpen) | Sharpen | 0 = texture | RGBA texture |
| [`CHANNEL_SHUFFLE`](#channel_shuffle) | Channel Shuffle | 0 = main texture, 1 = secondary texture | RGBA texture |
| [`POSTERIZE`](#posterize) | Posterize | 0 = texture | RGBA texture |
| [`ALPHA_LEVELS`](#alpha_levels) | Alpha Levels | 0 = texture | RGBA texture |
| [`GEO_RENDER`](#geo_render) | Render 3D | 0 = GEO scene | RGBA texture |
| [`PLUGIN`](#plugin) | Plugin | Manifest determines the order of 0–4 textures in `inputs` | RGBA texture |
| [`SCREEN_IN`](#screen_in) | Screen In | No inputs | RGBA texture |
| [`SCREEN_OUT`](#screen_out) | Screen Out | 0 = texture | Terminal node, no output wire |

See the [other 35 TOPs](#top--additions-in-084) for their ports, behavior and parameter tables.

#### VIDEO

Reads frames from a video file using the timeline, playback controls, or a fixed position.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Playback mode | `0` | 0 = Timeline, 1 = Sequential, 2 = Specify Index |
| `1` | Playback | `1` | 0 = Off, 1 = On |
| `2` | Speed | `1` | `-16…16`, step `0.01` |
| `3` | Position | `0` | `-1000000…1000000`, step `0.01` |
| `4` | Position units | `0` | 0 = Movie Frames, 1 = Seconds, 2 = Fraction |
| `5` | Cue | `0` | 0 = Off, 1 = On |
| `6` | Cue, s | `0` | `0…2147483`, step `0.01` |
| `7` | Trim | `0` | 0 = Off, 1 = On |
| `8` | Start, s | `0` | `0…2147483`, step `0.01` |
| `9` | End, s (0 = end of file) | `0` | `0…2147483`, step `0.01` |
| `10` | Before start | `1` | 0 = Hold, 1 = Cycle, 2 = Mirror, 3 = Zero |
| `11` | After end | `1` | 0 = Hold, 1 = Cycle, 2 = Mirror, 3 = Zero |
| `12` | Frame interpolation | `0` | 0 = Off, 1 = On |
| `13` | Alpha in bottom half | `0` | 0 = Off, 1 = On |

#### IMAGE

Loads a still image as a texture.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Alpha in bottom half | `0` | 0 = Off, 1 = On |

#### TRANSFORM

Moves, scales, and rotates an image around an adjustable pivot.

Use the separate [Transform parameters](#transform-parameters) table for named fields and binding indices.

#### OUTPUT

Marks the final image in a graph for preview or export.

This node has no `values` parameters.

#### BLOB_TRACK

Tracks bright or dark regions across frames and marks them with boxes or center points.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Brightness threshold | `0.6` | `0…1`, step `0.01` |
| `1` | Min area fraction | `0.004` | `0…1`, step `0.001` |
| `2` | Box width, px | `2` | `0…100`, step `0.1` |
| `3` | Merge within gap, px | `0` | `0…720`, step `0.1` |
| `4` | Max movement, px | `154` | `0…1280`, step `0.1` |
| `5` | Red | `0.345` | `0…1`, step `0.01` |
| `6` | Green | `0.969` | `0…1`, step `0.01` |
| `7` | Blue | `0.682` | `0…1`, step `0.01` |
| `8` | Box padding, px | `0` | `0…720`, step `0.1` |
| `9` | New position weight | `0.55` | `0…1`, step `0.01` |
| `10` | Mono Source | `0` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha, 5 = RGB, 6 = RGBA |
| `11` | Max area fraction | `1` | `0…1`, step `0.001` |
| `12` | Delete Nearby Blobs | `0` | 0 = Off, 1 = On |
| `13` | Max regions | `24` | `1…128`, step `1` |
| `14` | Tracking interval, ms | `66.67` | `0…500`, step `1` |
| `15` | Box opacity | `1` | `0…1`, step `0.01` |
| `16` | Polarity | `0` | 0 = Bright, 1 = Dark |
| `17` | Display | `0` | 0 = Box, 1 = Center, 2 = Both |

#### CHROMA_KEY

Makes pixels near a selected hue transparent to remove a colored background.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Red | `0` | `0…1`, step `0.01` |
| `1` | Green | `1` | `0…1`, step `0.01` |
| `2` | Blue | `0` | `0…1`, step `0.01` |
| `3` | Tolerance | `0.35` | `0…1`, step `0.01` |
| `4` | Softness | `0.12` | `0…1`, step `0.01` |
| `5` | Method | `0` | 0 = RGB distance, 1 = HSV range |
| `6` | Minimum hue, ° | `80` | `0…360`, step `1` |
| `7` | Maximum hue, ° | `160` | `0…360`, step `1` |
| `8` | Minimum saturation | `0.3` | `0…1`, step `0.01` |
| `9` | Maximum saturation | `1` | `0…1`, step `0.01` |
| `10` | Minimum brightness | `0.2` | `0…1`, step `0.01` |
| `11` | Maximum brightness | `1` | `0…1`, step `0.01` |
| `12` | Output | `0` | 0 = Keyed image, 1 = Matte |

#### BLUR

Softens an image by blurring neighboring pixels.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X radius, px | `6` | `0…32`, step `1` |
| `1` | Y radius, px (−1 = X) | `-1` | `-1…1280`, step `1` |
| `2` | Filter | `0` | 0 = Box, 1 = Gaussian, 2 = Triangle |
| `3` | Extend mode | `0` | 0 = Hold, 1 = Repeat, 2 = Mirror, 3 = Transparent |

#### LEVEL

Remaps brightness and adjusts black and white levels, gamma, and contrast.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Brightness | `0` | `-1…1`, step `0.01` |
| `1` | Contrast | `1` | `0…3`, step `0.01` |
| `2` | Gamma | `1` | `0.1…4`, step `0.01` |
| `3` | Opacity | `1` | `0…1`, step `0.01` |
| `4` | Input black point | `0` | `0…1`, step `0.01` |
| `5` | Input white point | `1` | `0…1`, step `0.01` |
| `6` | Output black point | `0` | `0…1`, step `0.01` |
| `7` | Output white point | `1` | `0…1`, step `0.01` |
| `8` | Invert | `0` | 0 = Off, 1 = On |

#### HSV_ADJUST

Adjusts the hue, saturation, and value of the input colors.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Hue, ° | `0` | `-180…180`, step `1` |
| `1` | Saturation | `1` | `0…2`, step `0.01` |
| `2` | Brightness | `1` | `0…2`, step `0.01` |
| `3` | Hue center, ° | `120` | `0…360`, step `1` |
| `4` | Hue width, ° | `360` | `0…360`, step `1` |
| `5` | Softness, ° | `0` | `0…180`, step `1` |

#### INVERT

Inverts selected color or alpha channels.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Invert strength | `1` | `0…1`, step `0.01` |
| `1` | Red | `1` | 0 = Off, 1 = On |
| `2` | Green | `1` | 0 = Off, 1 = On |
| `3` | Blue | `1` | 0 = Off, 1 = On |
| `4` | Alpha | `0` | 0 = Off, 1 = On |

#### EDGE_DETECT

Draws edges where neighboring pixels differ in brightness.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Edge strength | `1` | `0…4`, step `0.01` |
| `1` | Channel | `0` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha |
| `2` | Step, px | `1` | `1…24`, step `1` |
| `3` | Output | `0` | 0 = Edges, 1 = Overlay |
| `4` | Red | `1` | `0…1`, step `0.01` |
| `5` | Green | `1` | `0…1`, step `0.01` |
| `6` | Blue | `1` | `0…1`, step `0.01` |

#### PIXELATE

Makes an image look blocky using adjustable pixel blocks.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Block width, px | `10` | `1…64`, step `1` |
| `1` | Block height, px (−1 = width) | `-1` | `-1…2560`, step `1` |
| `2` | Blend | `1` | `0…1`, step `0.01` |

#### MIRROR

Reflects parts of the image across adjustable axes to create symmetry.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Horizontal | `1` | `0…1`, step `1` |
| `1` | Vertical | `0` | `0…1`, step `1` |
| `2` | X axis | `0.5` | `0…1`, step `0.01` |
| `3` | Y axis | `0.5` | `0…1`, step `0.01` |
| `4` | Angle, ° | `0` | `-180…180`, step `1` |
| `5` | Extend mode | `0` | 0 = Hold, 1 = Repeat, 2 = Mirror, 3 = Transparent |

#### THRESHOLD

Compares a channel against a threshold to build a mask or update transparency.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Brightness threshold | `0.5` | `0…1`, step `0.01` |
| `1` | Channel | `0` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha, 5 = RGB Average |
| `2` | Condition | `0` | 0 = ≥, 1 = <, 2 = >, 3 = ≤ |
| `3` | Output | `0` | 0 = Matte, 1 = Source alpha |

#### NULL

Passes its input texture through as a named point in the graph.

This node has no `values` parameters.

#### COMPOSITE

Combines up to four textures using blend modes such as Over, Add, or Multiply.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mode | `0` | 0 = Over, 1 = Add, 2 = Multiply, 3 = Screen, 4 = Difference, 5 = Subtract, 6 = Min, 7 = Max, 8 = Overlay, 9 = Hard Light, 10 = Soft Light, 11 = Dodge, 12 = Burn, 13 = Exclusion, 14 = Under, 15 = Atop, 16 = Inside, 17 = Outside, 18 = Xor, 19 = Average, 20 = Divide |
| `1` | Blend | `1` | `0…1`, step `0.01` |
| `2` | Layer fit | `0` | 0 = Fit, 1 = Fill, 2 = Stretch, 3 = Fit Horizontal, 4 = Fit Vertical, 5 = Native |
| `3` | Layer filter | `1` | 0 = Nearest, 1 = Linear |
| `4` | Reverse layer order | `0` | 0 = Off, 1 = On |
| `5` | Fixed layer | `0` | 0 = Input 1, 1 = Input 2, 2 = Input 3, 3 = Input 4 |
| `6` | Select input | `0` | 0 = Off, 1 = On |
| `7` | Input index | `0` | `0…3`, step `1` |
| `8` | Layer X offset | `0` | `-1…1`, step `0.01` |
| `9` | Layer Y offset | `0` | `-1…1`, step `0.01` |
| `10` | Layer scale | `1` | `0…4`, step `0.01` |
| `11` | Layer rotation, ° | `0` | `-180…180`, step `1` |
| `12` | Legacy blend | `0` | 0 = Off, 1 = On |
| `13` | Horizontal alignment | `0` | 0 = Center, 1 = Left, 2 = Right |
| `14` | Vertical alignment | `0` | 0 = Center, 1 = Top, 2 = Bottom |

#### SWITCH

Selects one of up to four inputs by index, with optional interpolation between inputs.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Input index | `0` | `-128…128`, step `0.01` |
| `1` | Smooth switching | `0` | 0 = Off, 1 = On |
| `2` | Outside range | `0` | 0 = Clamp, 1 = Loop, 2 = ZigZag |

#### SELECT

Reads a texture from a named TOP node without drawing a wire to it.

This node has no `values` parameters.

#### CACHE

Stores recent input frames so you can retrieve older frames by index.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Frames in memory | `16` | `1…120`, step `1` |
| `1` | Frames back | `0` | `-119…119`, step `0.01` |
| `2` | Freeze cache | `0` | 0 = Off, 1 = On |
| `3` | Step, frames | `1` | `1…120`, step `1` |
| `4` | Interpolation | `0` | 0 = Off, 1 = On |
| `5` | Reset | `0` | 0 = Off, 1 = On |

#### FEEDBACK

Reuses and transforms a previous frame to create trails or feedback loops.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Previous frame amount | `0.82` | `0…1`, step `0.01` |
| `1` | Previous frame scale | `1.02` | `0.7…1.3`, step `0.01` |
| `2` | Rotation per frame, ° | `0` | `-30…30`, step `0.1` |
| `3` | X offset | `0` | `-0.2…0.2`, step `0.001` |
| `4` | Y offset | `0` | `-0.2…0.2`, step `0.001` |
| `5` | Reset history | `0` | 0 = No, 1 = Yes |

#### TIME_MACHINE

Uses a delay map to sample different parts of an image from different points in its frame history.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Frames in memory | `24` | `1…120`, step `1` |
| `1` | Delay, frames | `8` | `0…119`, step `1` |
| `2` | Delay map | `0` | 0 = Bright delays more, 1 = Dark delays more |
| `3` | Frame at black | `-119` | `-119…0`, step `1` |
| `4` | Frame at white | `0` | `-119…0`, step `1` |

#### DISPLACE

Warps an image by shifting pixels according to a second texture.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X offset | `0.08` | `-1…1`, step `0.01` |
| `1` | Y offset | `0.08` | `-1…1`, step `0.01` |
| `2` | Map channels | `0` | 0 = Red / Green, 1 = Luminance, 2 = Red / Blue, 3 = Custom |
| `3` | Extend mode | `0` | 0 = Clamp, 1 = Repeat, 2 = Transparent |
| `4` | X midpoint | `0.5` | `0…1`, step `0.01` |
| `5` | Y midpoint | `0.5` | `0…1`, step `0.01` |
| `6` | Respect aspect ratio | `0` | 0 = Off, 1 = On |
| `7` | Map X offset | `0` | `-1…1`, step `0.01` |
| `8` | Map Y offset | `0` | `-1…1`, step `0.01` |
| `9` | X channel | `1` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha |
| `10` | Y channel | `2` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha |
| `11` | Y axis points up | `0` | 0 = Off, 1 = On |

#### NOISE

Generates procedural noise with adjustable scale, detail, and animation.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Scale | `6` | `1…100`, step `0.1` |
| `1` | Seed | `0` | `-100…100`, step `1` |
| `2` | Speed | `0.5` | `-4…4`, step `0.01` |
| `3` | Octaves | `3` | `1…8`, step `1` |
| `4` | Brightness | `1` | `0…2`, step `0.01` |
| `5` | Mode | `0` | 0 = Mono, 1 = RGB |
| `6` | Contrast | `1` | `0…4`, step `0.01` |
| `7` | X offset | `0` | `-4…4`, step `0.01` |
| `8` | Y offset | `0` | `-4…4`, step `0.01` |
| `9` | Algorithm | `0` | 0 = Smooth Value, 1 = Perlin, 2 = White, 3 = Cell |
| `10` | Harmonic gain | `0.5` | `0…1`, step `0.01` |
| `11` | Exponent | `1` | `0.1…8`, step `0.01` |
| `12` | Respect aspect ratio | `0` | 0 = Off, 1 = On |

#### RAMP

Generates a color gradient in a linear, radial, angular, or diamond shape.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Shape | `0` | 0 = Linear, 1 = Radial, 2 = Angular, 3 = Diamond |
| `1` | Angle, ° | `0` | `0…360`, step `1` |
| `2` | Repeat | `1` | `0.1…12`, step `0.01` |
| `3` | Phase | `0` | `-1…1`, step `0.01` |
| `4` | Outside bounds | `0` | 0 = Clamp, 1 = Repeat, 2 = Mirror |
| `5` | X center | `0.5` | `0…1`, step `0.01` |
| `6` | Y center | `0.5` | `0…1`, step `0.01` |
| `7` | R start | `0` | `0…1`, step `0.01` |
| `8` | G start | `0` | `0…1`, step `0.01` |
| `9` | B start | `0` | `0…1`, step `0.01` |
| `10` | R end | `1` | `0…1`, step `0.01` |
| `11` | G end | `1` | `0…1`, step `0.01` |
| `12` | B end | `1` | `0…1`, step `0.01` |
| `13` | A start | `1` | `0…1`, step `0.01` |
| `14` | A end | `1` | `0…1`, step `0.01` |
| `15` | Interpolation | `0` | 0 = Linear, 1 = Smooth, 2 = Step |

#### CONSTANT

Fills an entire texture with one color and alpha value.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Red | `0.2` | `0…1`, step `0.01` |
| `1` | Green | `0.4` | `0…1`, step `0.01` |
| `2` | Blue | `0.9` | `0…1`, step `0.01` |
| `3` | Alpha | `1` | `0…1`, step `0.01` |
| `4` | RGBA units | `0` | 0 = Unit, 1 = 8 bit, 2 = 16 bit |
| `5` | Premultiply RGB by alpha | `0` | 0 = Off, 1 = On |

#### CIRCLE

Draws a circle or ellipse with adjustable position, size, and color.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X center | `0.5` | `0…1`, step `0.01` |
| `1` | Y center | `0.5` | `0…1`, step `0.01` |
| `2` | X radius | `0.22` | `0…1`, step `0.01` |
| `3` | Y radius | `0.22` | `0…1`, step `0.01` |
| `4` | Stroke width (0 = fill) | `0` | `0…0.3`, step `0.005` |
| `5` | Angle, ° | `0` | `-180…180`, step `1` |
| `6` | Red | `1` | `0…1`, step `0.01` |
| `7` | Green | `1` | `0…1`, step `0.01` |
| `8` | Blue | `1` | `0…1`, step `0.01` |
| `9` | Alpha | `1` | `0…1`, step `0.01` |
| `10` | Sides (0 = ellipse) | `0` | `0…128`, step `1` |
| `11` | Arc start, ° | `0` | `-360…360`, step `1` |
| `12` | Arc length, ° | `360` | `-360…360`, step `1` |
| `13` | Smoothing | `1` | 0 = Off, 1 = On |
| `14` | Radius units | `0` | 0 = Fraction Aspect, 1 = Fraction, 2 = Pixels |

#### RECTANGLE

Draws a rectangle with adjustable size, color, and corner rounding.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X center | `0.5` | `0…1`, step `0.01` |
| `1` | Y center | `0.5` | `0…1`, step `0.01` |
| `2` | Width | `0.5` | `0…1`, step `0.01` |
| `3` | Height | `0.5` | `0…1`, step `0.01` |
| `4` | Corner radius | `0` | `0…0.3`, step `0.005` |
| `5` | Angle, ° | `0` | `-180…180`, step `1` |
| `6` | Red | `1` | `0…1`, step `0.01` |
| `7` | Green | `1` | `0…1`, step `0.01` |
| `8` | Blue | `1` | `0…1`, step `0.01` |
| `9` | Alpha | `1` | `0…1`, step `0.01` |
| `10` | Stroke width (0 = fill) | `0` | `0…0.3`, step `0.005` |
| `11` | Smoothing | `1` | 0 = Off, 1 = On |
| `12` | Size units | `0` | 0 = Fraction, 1 = Pixels, 2 = Fraction Aspect |

#### TEXT

Draws text into a texture with adjustable layout and styling.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X position | `0.5` | `0…1`, step `0.01` |
| `1` | Y position | `0.5` | `0…1`, step `0.01` |
| `2` | Size relative to height | `0.14` | `0.01…1`, step `0.01` |
| `3` | Alignment | `1` | 0 = Left, 1 = Center, 2 = Right |
| `4` | Line spacing | `1.2` | `0.5…3`, step `0.05` |
| `5` | Font | `0` | 0 = Sans, 1 = Serif, 2 = Mono |
| `6` | Font style | `0` | 0 = Normal, 1 = Bold, 2 = Italic, 3 = Bold Italic |
| `7` | Red | `1` | `0…1`, step `0.01` |
| `8` | Green | `1` | `0…1`, step `0.01` |
| `9` | Blue | `1` | `0…1`, step `0.01` |
| `10` | Alpha | `1` | `0…1`, step `0.01` |
| `11` | Vertical | `0` | 0 = Center, 1 = Top, 2 = Bottom |
| `12` | Max width | `1` | `0.01…1`, step `0.01` |
| `13` | Wrap text | `0` | 0 = Off, 1 = On |

#### CROP

Cuts away parts of an image using adjustable margins on each side.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Left | `0` | `-1…1`, step `0.01` |
| `1` | Top | `0` | `-1…1`, step `0.01` |
| `2` | Right | `0` | `-1…1`, step `0.01` |
| `3` | Bottom | `0` | `-1…1`, step `0.01` |
| `4` | Size | `0` | 0 = Crop, 1 = Keep canvas |
| `5` | Extend mode | `2` | 0 = Hold, 1 = Repeat, 2 = Transparent, 3 = Mirror |

#### FIT

Fits an image inside a target canvas using modes such as Contain, Cover, or Stretch.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mode | `0` | 0 = Contain, 1 = Cover, 2 = Stretch, 3 = Native, 4 = Fit Horizontal, 5 = Fit Vertical |
| `1` | X offset | `0` | `-0.5…0.5`, step `0.01` |
| `2` | Y offset | `0` | `-0.5…0.5`, step `0.01` |
| `3` | Scale | `1` | `0…3`, step `0.01` |
| `4` | Width | `1280` | `16…1920`, step `1` |
| `5` | Height | `720` | `16…1080`, step `1` |
| `6` | Horizontal alignment | `1` | 0 = Left, 1 = Center, 2 = Right |
| `7` | Vertical alignment | `1` | 0 = Top, 1 = Center, 2 = Bottom |
| `8` | R background | `0` | `0…1`, step `0.01` |
| `9` | G background | `0` | `0…1`, step `0.01` |
| `10` | B background | `0` | `0…1`, step `0.01` |
| `11` | A background | `0` | `0…1`, step `0.01` |

#### FLIP

Flips the entire image horizontally, vertically, or both.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Horizontal | `0` | 0 = Off, 1 = On |
| `1` | Vertical | `0` | 0 = Off, 1 = On |
| `2` | Swap axes | `0` | 0 = Off, 1 = Transpose, 2 = Anti-transpose |

#### RESOLUTION

Changes the texture resolution using a selected scaling filter.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Width | `320` | `1…1920`, step `1` |
| `1` | Height | `180` | `1…1080`, step `1` |
| `2` | Filter | `1` | 0 = Nearest, 1 = Linear |
| `3` | Mode | `2` | 0 = Contain, 1 = Cover, 2 = Stretch |
| `4` | High-quality downsampling | `0` | 0 = Off, 1 = On |

#### TILE

Repeats a texture across the canvas to make a pattern.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X repeats | `2` | `0.1…16`, step `0.1` |
| `1` | Y repeats | `2` | `0.1…16`, step `0.1` |
| `2` | X shift | `0` | `-1…1`, step `0.01` |
| `3` | Y shift | `0` | `-1…1`, step `0.01` |
| `4` | Extend mode | `0` | 0 = Repeat, 1 = Mirror, 2 = Clamp, 3 = Transparent |
| `5` | Crop left | `0` | `0…1`, step `0.01` |
| `6` | Crop right | `0` | `0…1`, step `0.01` |
| `7` | Crop top | `0` | `0…1`, step `0.01` |
| `8` | Crop bottom | `0` | `0…1`, step `0.01` |

#### CORNER_PIN

Maps an image onto a quadrilateral by moving its four corners independently.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Top left X | `0` | `-1…2`, step `0.01` |
| `1` | Top left Y | `0` | `-1…2`, step `0.01` |
| `2` | Top right X | `1` | `-1…2`, step `0.01` |
| `3` | Top right Y | `0` | `-1…2`, step `0.01` |
| `4` | Bottom right X | `1` | `-1…2`, step `0.01` |
| `5` | Bottom right Y | `1` | `-1…2`, step `0.01` |
| `6` | Bottom left X | `0` | `-1…2`, step `0.01` |
| `7` | Bottom left Y | `1` | `-1…2`, step `0.01` |
| `8` | Filter | `1` | 0 = Nearest, 1 = Linear |
| `9` | Mode | `0` | 0 = Pin, 1 = Extract |

#### LENS_DISTORT

Applies radial and tangential warping to mimic or correct lens distortion.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Radial distortion K1 | `0` | `-2…2`, step `0.01` |
| `1` | Radial distortion K2 | `0` | `-2…2`, step `0.01` |
| `2` | X center | `0.5` | `0…1`, step `0.01` |
| `3` | Y center | `0.5` | `0…1`, step `0.01` |
| `4` | Scale | `1` | `0.1…3`, step `0.01` |
| `5` | Extend mode | `0` | 0 = Transparent, 1 = Clamp, 2 = Repeat |
| `6` | Radial K3 | `0` | `-2…2`, step `0.01` |
| `7` | Tangential P1 | `0` | `-2…2`, step `0.01` |
| `8` | Tangential P2 | `0` | `-2…2`, step `0.01` |
| `9` | Inverse distortion | `0` | 0 = Off, 1 = On |

#### BLOOM

Spreads light from bright pixels to produce a soft glow.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Threshold | `0.7` | `0…1`, step `0.01` |
| `1` | Threshold softness | `0.15` | `0…1`, step `0.01` |
| `2` | Radius, px | `30` | `0…160`, step `1` |
| `3` | Intensity | `0.9` | `0…5`, step `0.01` |
| `4` | Mode | `0` | 0 = Add, 1 = Screen, 2 = Glow with alpha, 3 = Input, 4 = Preprocess, 5 = Opaque glow |
| `5` | Input black point | `0` | `0…1`, step `0.01` |
| `6` | Input gamma | `1` | `0.05…10`, step `0.01` |
| `7` | Input brightness | `1` | `0…10`, step `0.01` |
| `8` | Min radius fraction | `0.2` | `0…1`, step `0.01` |
| `9` | Max radius fraction | `1` | `0…1`, step `0.01` |
| `10` | S-curve | `0` | `0…1`, step `0.01` |
| `11` | Fill | `0` | `0…1`, step `0.01` |
| `12` | Background gain | `1` | `0…10`, step `0.01` |

#### LUMA_BLUR

Varies blur strength across the image using the brightness of a control texture.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Min radius, px | `0` | `0…64`, step `1` |
| `1` | Max radius, px | `36` | `0…160`, step `1` |
| `2` | Map gamma | `1` | `0.05…5`, step `0.01` |
| `3` | Invert map | `0` | 0 = Off, 1 = On |
| `4` | Map channel | `0` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha, 5 = RGB Average, 6 = RGBA Average |
| `5` | Map black point | `0` | `0…1`, step `0.01` |
| `6` | Map white point | `1` | `0…1`, step `0.01` |

#### MONOCHROME

Converts an image to a single tone using a selected channel or channel mix.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Channel | `0` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha, 5 = Average, 6 = Custom, 7 = RGBA Average |
| `1` | Blend | `1` | `0…1`, step `0.01` |
| `2` | R weight | `0.2126` | `0…1`, step `0.001` |
| `3` | G weight | `0.7152` | `0…1`, step `0.001` |
| `4` | B weight | `0.0722` | `0…1`, step `0.001` |
| `5` | R tint | `1` | `0…1`, step `0.01` |
| `6` | G tint | `1` | `0…1`, step `0.01` |
| `7` | B tint | `1` | `0…1`, step `0.01` |
| `8` | Alpha | `0` | 0 = Preserve, 1 = Luminance, 2 = Red, 3 = Green, 4 = Blue, 5 = Alpha, 6 = RGB Average, 7 = RGBA Average |

#### RGB_KEY

Isolates pixels close to a target RGB color to create transparency or a mask.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Red | `0` | `0…1`, step `0.01` |
| `1` | Green | `1` | `0…1`, step `0.01` |
| `2` | Blue | `0` | `0…1`, step `0.01` |
| `3` | Tolerance | `0.22` | `0…1`, step `0.01` |
| `4` | Softness | `0.1` | `0…1`, step `0.01` |
| `5` | Despill strength | `0` | `0…1`, step `0.01` |
| `6` | Output | `0` | 0 = RGBA, 1 = Mask, 2 = Inverted mask |
| `7` | Method | `1` | 0 = RGB distance, 1 = Channel ranges |
| `8` | R minimum | `0` | `0…1`, step `0.01` |
| `9` | R maximum | `0.36` | `0…1`, step `0.01` |
| `10` | R lower softness | `0` | `0…1`, step `0.01` |
| `11` | R upper softness | `0.08` | `0…1`, step `0.01` |
| `12` | G minimum | `0.45` | `0…1`, step `0.01` |
| `13` | G maximum | `1` | `0…1`, step `0.01` |
| `14` | G lower softness | `0.08` | `0…1`, step `0.01` |
| `15` | G upper softness | `0` | `0…1`, step `0.01` |
| `16` | B minimum | `0` | `0…1`, step `0.01` |
| `17` | B maximum | `0.36` | `0…1`, step `0.01` |
| `18` | B lower softness | `0` | `0…1`, step `0.01` |
| `19` | B upper softness | `0.08` | `0…1`, step `0.01` |
| `20` | Invert new alpha | `0` | 0 = Off, 1 = On |
| `21` | Alpha | `0` | 0 = Source × New, 1 = New |

#### MATTE

Uses a mask to control foreground transparency and optionally reveal a background.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mask channel | `4` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha, 5 = RGB Average, 6 = RGBA Average, 7 = RGB Max, 8 = RGBA Max |
| `1` | Combine | `0` | 0 = Multiply, 1 = Replace, 2 = Min, 3 = Max |
| `2` | Invert | `0` | 0 = Off, 1 = On |
| `3` | Strength | `1` | `0…1`, step `0.01` |
| `4` | Black level | `0` | `0…1`, step `0.01` |
| `5` | White level | `1` | `0…1`, step `0.01` |
| `6` | Swap inputs | `0` | 0 = Off, 1 = On |

#### LOOKUP

Remaps image channels by sampling colors from a lookup texture.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Index | `6` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha, 5 = Separate RGB, 6 = Separate RGBA, 7 = RGBA Average |
| `1` | Lookup row | `0.5` | `0…1`, step `0.01` |
| `2` | Index offset | `0` | `-1…1`, step `0.01` |
| `3` | Index scale | `1` | `-2…2`, step `0.01` |
| `4` | Blend | `1` | `0…1`, step `0.01` |
| `5` | UV line | `0` | 0 = Off, 1 = On |
| `6` | Dark U | `0` | `0…1`, step `0.01` |
| `7` | Dark V | `0.5` | `0…1`, step `0.01` |
| `8` | Light U | `1` | `0…1`, step `0.01` |
| `9` | Light V | `0.5` | `0…1`, step `0.01` |
| `10` | Minimum index | `0` | `0…1`, step `0.01` |
| `11` | Maximum index | `1` | `0…1`, step `0.01` |

#### OPTICAL_FLOW

Estimates pixel movement between frames and shows its direction or strength.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Search radius, px | `8` | `1…24`, step `1` |
| `1` | Block size, px | `8` | `3…32`, step `1` |
| `2` | Sensitivity | `0.04` | `0…0.5`, step `0.01` |
| `3` | Gain | `1` | `0…8`, step `0.01` |
| `4` | Output | `0` | 0 = Vectors RG, 1 = Magnitude, 2 = Color-coded direction |
| `5` | Grid | `0` | 0 = Legacy, 1 = 1×1, 2 = 2×2, 3 = 4×4 |
| `6` | Quality | `1` | 0 = Low, 1 = Medium, 2 = High |
| `7` | Error in blue channel | `0` | 0 = Off, 1 = On |
| `8` | Additional Y gain | `1` | `0…8`, step `0.01` |
| `9` | Manual time | `0` | 0 = Off, 1 = On |
| `10` | Timestamp, s | `0` | `0…300`, step `0.01` |
| `11` | Units | `0` | 0 = Per frame (legacy), 1 = Screen widths/s |

#### SLOPE

Measures changes between neighboring pixels to produce gradients or a normal map.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Step, px | `1` | `1…16`, step `1` |
| `1` | Gain | `1` | `0…10`, step `0.01` |
| `2` | Channel | `0` | 0 = Luminance, 1 = Red, 2 = Green, 3 = Blue, 4 = Alpha |
| `3` | Output | `0` | 0 = XY → RG, 1 = Magnitude, 2 = Normal map |
| `4` | Zero level | `0.5` | `0…1`, step `0.01` |
| `5` | Extend mode | `0` | 0 = Hold, 1 = Repeat, 2 = Transparent, 3 = Mirror |
| `6` | Y channel | `0` | 0 = Same, 1 = Luminance, 2 = Red, 3 = Green, 4 = Blue, 5 = Alpha, 6 = RGB Average, 7 = RGBA Average |
| `7` | Y axis points up | `0` | 0 = Off, 1 = On |
| `8` | Difference | `0` | 0 = Previous / Next, 1 = Previous / Current, 2 = Current / Next |

#### GLSL

Runs a custom fragment shader with up to four texture inputs.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | uValue parameter | `1` | `-10…10`, step `0.01` |
| `1` | uTime speed | `1` | `-4…4`, step `0.01` |
| `2` | Animate uTime | `1` | 0 = Off, 1 = On |

#### TEXTURE_3D

Stacks frames into a volume and shows a slice along one of its planes.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Depth, frames | `16` | `1…120`, step `1` |
| `1` | Slice position | `1` | `0…1`, step `0.01` |
| `2` | Interpolation | `0` | 0 = Nearest, 1 = Blend |
| `3` | Slice plane | `0` | 0 = XY, 1 = XZ, 2 = YZ |
| `4` | Type | `0` | 0 = 3D Texture, 1 = 2D Texture Array |
| `5` | Active | `1` | 0 = Off, 1 = On |
| `6` | Step, frames | `1` | `1…120`, step `1` |
| `7` | Reset | `0` | 0 = Off, 1 = On |

#### DEVICE_IN

Supplies live video from the front or rear camera after permission is granted.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Camera | `0` | 0 = Rear, 1 = Front |
| `1` | Capture rate | `24` | `5…60`, step `1` |
| `2` | Mirror | `0` | 0 = Off, 1 = On |
| `3` | Extra rotation, ° | `0` | `-180…180`, step `1` |
| `4` | Active | `1` | 0 = Off, 1 = On |
| `5` | Capture | `1` | 0 = Off, 1 = On |
| `6` | Exposure compensation, EV | `0` | `-6…6`, step `0.1` |

#### CHECKERBOARD

Generates alternating tiles with independent RGBA colors, rows, columns, and offsets.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Columns | `8` | `1…200`, step `1` |
| `1` | Rows | `6` | `1…200`, step `1` |
| `2` | X offset, cells | `0` | `-8…8`, step `0.01` |
| `3` | Y offset, cells | `0` | `-8…8`, step `0.01` |
| `4` | Light R | `0.85` | `0…1`, step `0.01` |
| `5` | Light G | `0.85` | `0…1`, step `0.01` |
| `6` | Light B | `0.85` | `0…1`, step `0.01` |
| `7` | Light A | `1` | `0…1`, step `0.01` |
| `8` | Dark R | `0.15` | `0…1`, step `0.01` |
| `9` | Dark G | `0.15` | `0…1`, step `0.01` |
| `10` | Dark B | `0.15` | `0…1`, step `0.01` |
| `11` | Dark A | `1` | `0…1`, step `0.01` |

#### GRID

Draws a grid with adjustable spacing, line width, and separate colors for the lines and background.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Columns | `8` | `1…200`, step `1` |
| `1` | Rows | `6` | `1…200`, step `1` |
| `2` | X offset, cells | `0` | `-8…8`, step `0.01` |
| `3` | Y offset, cells | `0` | `-8…8`, step `0.01` |
| `4` | Line width, fraction of cell | `0.08` | `0…1`, step `0.01` |
| `5` | Line R | `0.9` | `0…1`, step `0.01` |
| `6` | Line G | `0.95` | `0…1`, step `0.01` |
| `7` | Line B | `1` | `0…1`, step `0.01` |
| `8` | Line A | `1` | `0…1`, step `0.01` |
| `9` | Background R | `0` | `0…1`, step `0.01` |
| `10` | Background G | `0` | `0…1`, step `0.01` |
| `11` | Background B | `0` | `0…1`, step `0.01` |
| `12` | Background A | `0` | `0…1`, step `0.01` |

#### KALEIDOSCOPE

Reflects the input around a point to build a circular pattern with repeating sectors.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Sectors | `6` | `1…32`, step `1` |
| `1` | Rotation, ° | `0` | `-180…180`, step `1` |
| `2` | Zoom | `1` | `0.1…8`, step `0.01` |
| `3` | Center X | `0.5` | `0…1`, step `0.01` |
| `4` | Center Y | `0.5` | `0…1`, step `0.01` |
| `5` | Extend mode | `0` | 0 = Hold, 1 = Repeat, 2 = Transparent, 3 = Mirror |
| `6` | Filter | `1` | 0 = Nearest, 1 = Linear |

#### SHARPEN

Makes details more distinct while preserving the original transparency.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Amount | `1` | `0…4`, step `0.01` |
| `1` | Radius, px | `1` | `1…24`, step `1` |
| `2` | Threshold | `0` | `0…1`, step `0.01` |

#### CHANNEL_SHUFFLE

Builds an RGBA texture by picking each output channel from either input or a constant.

Input 0 sets output size. A channel from input 1 is stretched to that size if necessary. Without input 0, the selected texture or canvas sets the size. A missing image supplies zero. Constants work without wires.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Red source | `0` | 0 = In 0 R, 1 = In 0 G, 2 = In 0 B, 3 = In 0 A, 4 = In 1 R, 5 = In 1 G, 6 = In 1 B, 7 = In 1 A, 8 = 0, 9 = 1 |
| `1` | Green source | `1` | 0 = In 0 R, 1 = In 0 G, 2 = In 0 B, 3 = In 0 A, 4 = In 1 R, 5 = In 1 G, 6 = In 1 B, 7 = In 1 A, 8 = 0, 9 = 1 |
| `2` | Blue source | `2` | 0 = In 0 R, 1 = In 0 G, 2 = In 0 B, 3 = In 0 A, 4 = In 1 R, 5 = In 1 G, 6 = In 1 B, 7 = In 1 A, 8 = 0, 9 = 1 |
| `3` | Alpha source | `3` | 0 = In 0 R, 1 = In 0 G, 2 = In 0 B, 3 = In 0 A, 4 = In 1 R, 5 = In 1 G, 6 = In 1 B, 7 = In 1 A, 8 = 0, 9 = 1 |
| `4` | Secondary filter | `1` | 0 = Nearest, 1 = Linear |

#### POSTERIZE

Reduces the number of color or brightness levels with adjustable blend, while preserving alpha.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Levels | `8` | `2…256`, step `1` |
| `1` | Mode | `0` | 0 = RGB, 1 = Luminance |
| `2` | Blend | `1` | `0…1`, step `0.01` |

#### ALPHA_LEVELS

Adjusts gain and bias for alpha, optionally inverts it, or shows it as a grayscale matte.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Alpha gain | `1` | `0…8`, step `0.01` |
| `1` | Alpha bias | `0` | `-1…1`, step `0.01` |
| `2` | Invert | `0` | 0 = Off, 1 = On |
| `3` | Output | `0` | 0 = RGBA, 1 = Mask |

#### GEO_RENDER

Converts a GEO scene to RGBA. An empty input returns the background. Camera position and target use scene coordinates. Field of view is vertical. Orthographic size is the visible height in scene units.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Projection | `0` | 0 = Perspective, 1 = Orthographic |
| `1` | Camera X | `4` | `-20…20`, step `0.01` |
| `2` | Camera Y | `3` | `-20…20`, step `0.01` |
| `3` | Camera Z | `6` | `-20…20`, step `0.01` |
| `4` | Target X | `0` | `-20…20`, step `0.01` |
| `5` | Target Y | `0` | `-20…20`, step `0.01` |
| `6` | Target Z | `0` | `-20…20`, step `0.01` |
| `7` | Field of view, ° | `45` | `5…160`, step `1` |
| `8` | Orthographic height | `6` | `0.01…30`, step `0.01` |
| `9` | Mode | `0` | 0 = Shaded, 1 = Wireframe |
| `10` | Ambient light | `0.25` | `0…1`, step `0.01` |
| `11` | Light azimuth, ° | `35` | `-180…180`, step `1` |
| `12` | Light elevation, ° | `50` | `-90…90`, step `1` |
| `13` | Background R | `0` | `0…1`, step `0.01` |
| `14` | Background G | `0` | `0…1`, step `0.01` |
| `15` | Background B | `0` | `0…1`, step `0.01` |
| `16` | Background A | `0` | `0…1`, step `0.01` |

#### PLUGIN

Runs a GLSL plugin with inputs and controls defined in its manifest.

The instance manifest determines port and parameter indices in `plugin.inputs` and `plugin.parameters` order. See [Create a JSON and GLSL plugin](#4-create-a-json-and-glsl-plugin).

#### SCREEN_IN

Supplies screen frames after you approve capture in Android.

This node has no `values` parameters.

#### SCREEN_OUT

Shows the graph result over other apps with adjustable opacity.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Layer opacity | `0.75` | `0…1`, step `0.01` |

### TOP · Impact FX

#### TOP_IMPACT

Create camera hits, anime speed lines, glitch and light effects. Animate Envelope and Phase or use Cut Edit in Timeline.

One TOP input. Strength is multiplied by Envelope. At zero the input passes through unchanged. Center coordinates start at the top left. The available controls depend on the selected style.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Style | `0` | 0 = Punch in, 1 = Shake, 2 = Tilt snap, 3 = Whip, 4 = Stretch, 5 = Shockwave, 6 = Ink hit, 7 = Speed lines, 8 = Manga dots, 9 = Dash, 10 = Negative, 11 = Edge glow, 12 = RGB split, 13 = Double, 14 = Glitch, 15 = Tape, 16 = Heat wave, 17 = Split lens, 18 = Flash, 19 = Film burn, 20 = Noir, 21 = Soft glow, 22 = Zoom blur, 23 = Shutter, 24 = Kick shake, 25 = Handheld, 26 = Roll shake, 27 = Bass bounce, 28 = Jitter, 29 = Quake, 30 = Drag blur, 31 = Ghost trail, 32 = Slit cut, 33 = Jerk snap, 34 = Elastic, 35 = Scan lock, 36 = Pixel sort, 37 = Prism, 38 = Star glints, 39 = LED grid, 40 = Duotone, 41 = Laser edge |
| `1` | Strength | `0.88` | `0…1`, step `0.01` |
| `2` | Envelope | `1` | `0…1`, step `0.01` |
| `3` | Phase | `0` | `0…1`, step `0.01` |
| `4` | Center X | `0.5` | `0…1`, step `0.01` |
| `5` | Center Y | `0.5` | `0…1`, step `0.01` |
| `6` | Angle, ° | `0` | `-180…180`, step `0.1` |
| `7` | Detail | `1` | `0.25…3`, step `0.01` |
| `8` | Seed | `7` | `0…999`, step `1` |
| `9` | Red | `1` | `0…1`, step `0.01` |
| `10` | Green | `0.87` | `0…1`, step `0.01` |
| `11` | Blue | `0.62` | `0…1`, step `0.01` |

### TOP · Additions in 1.2

#### TOP_TABLE

Draw a table as text, numbers or a chart. Connect a Table node to share its data and clock.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Column (-1 = input) | `-1` | `-1…127`, step `1` |
| `1` | Frames per row | `10` | `1…300`, step `1` |
| `2` | Row offset | `0` | `-100…100`, step `1` |
| `3` | Loop | `1` | 0 = Off, 1 = On |
| `4` | Interpolate | `0` | 0 = Off, 1 = On |
| `5` | Display | `0` | 0 = Text, 1 = Number, 2 = Bars, 3 = Line |
| `6` | Row window | `16` | `2…128`, step `1` |
| `7` | Text size | `0.15` | `0.01…0.85`, step `0.001` |
| `8` | Red | `0.43` | `0…1`, step `0.01` |
| `9` | Green | `0.92` | `0…1`, step `0.01` |
| `10` | Blue | `1` | `0…1`, step `0.01` |
| `11` | Alpha | `1` | `0…1`, step `0.01` |
| `12` | Decimals | `1` | `0…6`, step `1` |
| `13` | X position | `0.5` | `0…1`, step `0.001` |
| `14` | Y position | `0.5` | `0…1`, step `0.001` |
| `15` | Width | `1` | `0.01…1`, step `0.001` |
| `16` | Height | `1` | `0.01…1`, step `0.001` |
| `17` | Text alignment | `1` | 0 = Left, 1 = Center, 2 = Right |
| `18` | Y axis | `0` | 0 = Auto, 1 = Manual |
| `19` | Y minimum | `0` | `-100…100`, step `0.01` |
| `20` | Y maximum | `100` | `-100…100`, step `0.01` |
| `21` | Line width | `0.011` | `0.001…0.12`, step `0.001` |
| `22` | Points | `1` | 0 = None, 1 = All, 2 = Last |
| `23` | Area opacity | `0` | `0…1`, step `0.01` |
| `24` | Bold | `0` | 0 = Off, 1 = On |
| `25` | Plot width | `0` | 0 = Fit, 1 = Reveal |

#### TOP_REGION

Applies blur, mosaic, magnification, an outline or background dimming to a selected region. Takes one TOP and returns RGBA at the same size.

| Index | Parameter | Default | UI range and step or enum values |
| --- | --- | --- | --- |
| `0` | Mode | `0` | 0 = Region blur, 1 = Mosaic, 2 = Cover, 3 = Spotlight, 4 = Magnifier, 5 = Defocus background, 6 = Outline, 7 = Color spotlight |
| `1` | Center X | `0.5` | `0…1`, step `0.01` |
| `2` | Center Y | `0.5` | `0…1`, step `0.01` |
| `3` | Width | `0.36` | `0.01…1.5`, step `0.01` |
| `4` | Height | `0.34` | `0.01…1.5`, step `0.01` |
| `5` | Roundness | `0.27` | `0…1`, step `0.01` |
| `6` | Feather | `0.09` | `0…1`, step `0.01` |
| `7` | Amount | `0.6` | `0…1`, step `0.01` |
| `8` | Red | `1` | `0…1`, step `0.01` |
| `9` | Green | `0.82` | `0…1`, step `0.01` |
| `10` | Blue | `0.17` | `0…1`, step `0.01` |

#### TOP_BALANCE

Corrects exposure, white balance, shadows and highlights. Automatic adjustments measure each frame. Takes one TOP and returns RGBA at the same size.

| Index | Parameter | Default | UI range and step or enum values |
| --- | --- | --- | --- |
| `0` | Exposure, EV | `0` | `-3…3`, step `0.01` |
| `1` | Shadows | `0.38` | `-1…1`, step `0.01` |
| `2` | Highlights | `0` | `-1…1`, step `0.01` |
| `3` | Vibrance | `0` | `-1…1`, step `0.01` |
| `4` | Temperature | `0` | `-1…1`, step `0.01` |
| `5` | Tint | `0` | `-1…1`, step `0.01` |
| `6` | Auto contrast | `0` | `0…1`, step `0.01` |
| `7` | Auto white balance | `0` | `0…1`, step `0.01` |
| `8` | Clip tails, % | `1` | `0…10`, step `0.1` |

#### TOP_CLEANUP

Reduces luma and color noise while preserving edges or enhances local contrast. Takes one TOP and returns RGBA at the same size.

| Index | Parameter | Default | UI range and step or enum values |
| --- | --- | --- | --- |
| `0` | Luma denoise | `0.7` | `0…1`, step `0.01` |
| `1` | Chroma denoise | `0.58` | `0…1`, step `0.01` |
| `2` | Edge threshold | `0.16` | `0.01…1`, step `0.01` |
| `3` | Clarity | `0` | `-1…1`, step `0.01` |
| `4` | Radius | `0.35` | `0…1`, step `0.01` |

#### TOP_HUE_RANGE

Isolates a color or shifts its hue with soft range boundaries. Takes one TOP and returns RGBA at the same size.

| Index | Parameter | Default | UI range and step or enum values |
| --- | --- | --- | --- |
| `0` | Hue, ° | `0` | `0…360`, step `1` |
| `1` | Width, ° | `22` | `0…180`, step `1` |
| `2` | Falloff, ° | `20` | `0…180`, step `1` |
| `3` | Hue shift, ° | `0` | `-180…180`, step `1` |
| `4` | Inside saturation | `1` | `0…2`, step `0.01` |
| `5` | Outside saturation | `0` | `0…2`, step `0.01` |
| `6` | Min saturation | `0.1` | `0…1`, step `0.01` |

#### TOP_MOTION_BLUR

Simulates directional, zoom, spin or tilt-shift blur on one frame. Takes one TOP and returns RGBA at the same size.

| Index | Parameter | Default | UI range and step or enum values |
| --- | --- | --- | --- |
| `0` | Mode | `0` | 0 = Directional, 1 = Zoom blur, 2 = Spin blur, 3 = Tilt shift |
| `1` | Length | `0.42` | `0…1`, step `0.01` |
| `2` | Angle, ° | `0` | `-180…180`, step `1` |
| `3` | Center X | `0.5` | `0…1`, step `0.01` |
| `4` | Center Y | `0.5` | `0…1`, step `0.01` |
| `5` | In focus | `0.24` | `0…1`, step `0.01` |
| `6` | Feather | `0.24` | `0…1`, step `0.01` |
| `7` | Samples | `9` | `2…24`, step `1` |

#### TOP_CARD

Fits video inside a frame with a transparent, solid or blurred background. Takes one TOP and returns RGBA at the same size.

| Index | Parameter | Default | UI range and step or enum values |
| --- | --- | --- | --- |
| `0` | Background | `0` | 0 = Blurred copy, 1 = Transparent, 2 = Solid color |
| `1` | Scale | `0.87` | `0.05…1`, step `0.01` |
| `2` | Position X | `0.5` | `0…1`, step `0.01` |
| `3` | Position Y | `0.5` | `0…1`, step `0.01` |
| `4` | Roundness | `0.08` | `0…1`, step `0.01` |
| `5` | Border width | `0.01` | `0…0.15`, step `0.001` |
| `6` | Shadow | `0.5` | `0…1`, step `0.01` |
| `7` | Backdrop blur | `0.7` | `0…1`, step `0.01` |
| `8` | Backdrop brightness | `0.6` | `0…1.5`, step `0.01` |
| `9` | Red | `1` | `0…1`, step `0.01` |
| `10` | Green | `1` | `0…1`, step `0.01` |
| `11` | Blue | `1` | `0…1`, step `0.01` |

#### TOP_MATTE_BARS

Adds cinematic bars or a soft gradient behind titles. Takes one TOP and returns RGBA at the same size.

| Index | Parameter | Default | UI range and step or enum values |
| --- | --- | --- | --- |
| `0` | Mode | `0` | 0 = Cinema bars, 1 = Bottom gradient, 2 = Top gradient |
| `1` | Aspect ratio | `2.39` | `0.3…4`, step `0.01` |
| `2` | Height | `0.38` | `0…1`, step `0.01` |
| `3` | Softness | `0.96` | `0…1`, step `0.01` |
| `4` | Opacity | `1` | `0…1`, step `0.01` |
| `5` | Red | `0` | `0…1`, step `0.01` |
| `6` | Green | `0` | `0…1`, step `0.01` |
| `7` | Blue | `0` | `0…1`, step `0.01` |

#### TOP_CAMERA_MOVE

Simulates camera zoom, pan and shake. Auto framing removes empty edges. Takes one TOP and returns RGBA at the same size.

| Index | Parameter | Default | UI range and step or enum values |
| --- | --- | --- | --- |
| `0` | Zoom | `1.04` | `1…3`, step `0.01` |
| `1` | Center X | `0.5` | `0…1`, step `0.01` |
| `2` | Center Y | `0.5` | `0…1`, step `0.01` |
| `3` | Rotation, ° | `0` | `-45…45`, step `0.1` |
| `4` | Shake | `0.23` | `0…1`, step `0.01` |
| `5` | Frequency, Hz | `1.6` | `0…18`, step `0.1` |
| `6` | Phase | `0` | `0…1`, step `0.01` |
| `7` | Auto crop | `1` | 0 = Off, 1 = On |

### TOP · Additions in 0.8.4

Ports and `values` use zero-based indices. TOP ports accept textures. All nodes here return textures except the endpoints `TOP_MOVIE_FILE_OUT` and `TOP_VIDEO_STREAM_OUT`. Follow a type ID for its exact parameter order, defaults and enums.

| JSON type | Name | Inputs | Behavior |
| --- | --- | --- | --- |
| [`TOP_ADD`](#top_add) | Add | 0, 1 TOP | Adds colors using the shared blending controls. |
| [`TOP_ANALYZE`](#top_analyze) | Analyze | 0 TOP | Reduces the texture to a 1×1 result. Single channels appear as opaque gray. Sum saturates at 8-bit limits. |
| [`TOP_ANTI_ALIAS`](#top_anti_alias) | Anti Alias | 0 TOP | Softens jagged edges on high-contrast diagonals. |
| [`TOP_CHANNEL_MIX`](#top_channel_mix) | Channel Mix | 0 TOP | Slots 0–15 are a row-major RGBA 4×4 matrix, with one RGBA weight vector per output channel. It defaults to identity. Slots 16–19 add RGBA offsets. |
| [`TOP_CHOP_TO`](#top_chop_to) | CHOP to | 0 MATH or AUDIO | Strip gives one gray pixel per channel, e.g. one for LFO and four for Timeline. Bars draws bars on the canvas. RGB and RGBA pack successive groups of three or four channels into pixels in a row. |
| [`TOP_CONVOLVE`](#top_convolve) | Convolve | 0 TOP | Slots 0–8 are a row-major 3×3 kernel. A zero divisor becomes 1. Negative weights preserve the center pixel’s alpha. |
| [`TOP_CUBE_MAP`](#top_cube_map) | Cube Map | 0–5 TOP faces `+X, −X, +Y, −Y, +Z, −Z` | Builds a 3×2 atlas of centered squares. A size of 0 uses the canvas. Missing faces are transparent. |
| [`TOP_DEPTH`](#top_depth) | Depth | 0 GEO | Projects geometry to linear depth with perspective or orthographic projection. Set camera, target, near and far distances to match the scene. |
| [`TOP_DIFFERENCE`](#top_difference) | Difference | 0, 1 TOP | Absolute color difference using shared blending controls. Alpha covers areas visible in either input. |
| [`TOP_EMBOSS`](#top_emboss) | Emboss | 0 TOP | Creates gray relief with source alpha. |
| [`TOP_FUNCTION`](#top_function) | Function | 0 TOP | Applies a selectable math function with argument and mix controls. |
| [`TOP_GLSL_MULTI`](#top_glsl_multi) | GLSL Multi | 0–7 TOP, `uTexture0…uTexture7` | Store a GLSL ES 1.00 fragment in `text`. Use `uValue`, `uTime`, `vUv`, `uResolution` and `uTexture` for input 0. |
| [`TOP_HSV_TO_RGB`](#top_hsv_to_rgb) | HSV to RGB | 0 TOP | Reads H, S and V from R, G and B respectively and retains alpha. |
| [`TOP_LAYER_MIX`](#top_layer_mix) | Layer Mix | 0–3 TOP | Input 0 is on top. The first connected layer sets size. Other layers are centered with their aspect ratios preserved. |
| [`TOP_LAYOUT`](#top_layout) | Layout | 0–3 TOP | Fills cells row by row in port order. Empty cells are transparent. |
| [`TOP_LIMIT`](#top_limit) | Limit | 0 TOP | Clamps, wraps or mirrors RGB while retaining alpha. |
| [`TOP_LUMA_LEVEL`](#top_luma_level) | Luma Level | 0 TOP | Computes the change in luminance and scales all RGB channels together to retain their ratios. |
| [`TOP_MATH`](#top_math) | Math | 0 TOP A, 1 TOP B | Uses a constant for a missing B. Division by zero yields zero before gain and offset. Alpha comes from A. |
| [`TOP_MOVIE_FILE_OUT`](#top_movie_file_out) | Movie File Out | 0 TOP | **Export MP4** opens standard export for this branch with project settings. |
| [`TOP_MULTIPLY`](#top_multiply) | Multiply | 0, 1 TOP | Multiplies colors using the shared blending controls. |
| [`TOP_NORMAL_MAP`](#top_normal_map) | Normal Map | 0 TOP | Encodes a normal from luminance gradients in RGB and preserves alpha. |
| [`TOP_OVER`](#top_over) | Over | 0, 1 TOP | Composites input 0 over input 1 using alpha and shared blending controls. |
| [`TOP_PROJECTION`](#top_projection) | Projection | 0 TOP | Converts a panorama to fisheye or a cube atlas to panorama. Pixels outside the fisheye circle are transparent. |
| [`TOP_REMAP`](#top_remap) | Remap | 0 TOP image, 1 TOP map | Map R supplies X and G supplies Y. Map alpha controls the blend toward those coordinates. An absent map passes input 0 through. |
| [`TOP_REORDER`](#top_reorder) | Reorder | 0, 1 TOP | Select output RGBA from input 0 channels (0–3), input 1 channels (4–7), constant zero (8) or constant one (9). Slot 4 selects filtering for input 1. |
| [`TOP_RGB_TO_HSV`](#top_rgb_to_hsv) | RGB to HSV | 0 TOP | Stores H, S and V in R, G and B respectively and retains alpha. |
| [`TOP_SCREEN`](#top_screen) | Screen | 0, 1 TOP | Brightens with the Screen formula and shared blending controls. |
| [`TOP_SCREEN_GRAB`](#top_screen_grab) | Screen Grab | None | **Capture one frame…** opens Android’s system dialog. The still stays in memory for the current session and can be cleared in the inspector. |
| [`TOP_SPECTRUM`](#top_spectrum) | Spectrum | 0 TOP | Computes a 2D alpha-weighted luminance spectrum. FFT size rounds to the nearest of 32, 64, 128 and 256. |
| [`TOP_SSAO`](#top_ssao) | SSAO | 0 TOP depth map | Estimates occlusion from neighboring depths. Transparent pixels do not occlude neighbors. |
| [`TOP_SUBTRACT`](#top_subtract) | Subtract | 0, 1 TOP | Subtracts input 1 from input 0 using shared blending controls. Preserves input 0 alpha. |
| [`TOP_TONE_MAP`](#top_tone_map) | Tone Map | 0 TOP | Applies Reinhard, ACES or Hable to RGB while preserving alpha. |
| [`TOP_VIDEO_STREAM_IN`](#top_video_stream_in) | Video Stream In | None | Set `text` to an HTTP(S) URL for multipart MJPEG or a periodically updated JPEG. Keep credentials out of the URL. |
| [`TOP_VIDEO_STREAM_OUT`](#top_video_stream_out) | Video Stream Out | 0 TOP | Port 0 selects automatically. Start local MJPEG in the inspector, which shows the URL. Restart after graph edits. |
| [`TOP_WEB_RENDER`](#top_web_render) | Web Render | None | Put an HTTPS URL in `text` and start page capture from the inspector. JavaScript defaults to off. |

**Shared blending controls** use Mix at index 0 (default 1), Fit at 1 (default 0) and Filter at 2 (default 1). Fit uses 0 = Contain, 1 = Cover, 2 = Stretch. Filter uses 0 = Nearest, 1 = Linear. With both layers connected, input 0 sets the size. Convolve and Remap use border modes 0 = Hold, 1 = Repeat, 2 = Mirror, 3 = Transparent.

**Depth and panorama examples**

Connect `GEO_BOX → TOP_DEPTH → TOP_SSAO → OUTPUT`. Depth encodes linear camera distance from black at the near plane to white at the far plane. Match Render 3D projection, position and target when combining them. For a panorama connect `TOP_CUBE_MAP → TOP_PROJECTION` with `values[0] = 1`. Center longitude looks along +Z and positive rotation turns toward +X.

**Color precision**

RGB to HSV and HSV to RGB use 8-bit graph channels, so a round trip can change low bits. Tone Map takes normalized RGB. Function computes sine and cosine of `x × argument`. Power raises `x` to the argument. Exponential and logarithm are normalized to 0…1. Absolute preserves the original nonnegative channels. Test dark, bright and translucent textures.

**Network sources and stills**

Projects save URL, port and JavaScript state. Tap **Start** in the inspector to connect. Video Stream Out serves `127.0.0.1` on the same device while the editor is visible. Open the link in a second app in split screen. Web Render produces 960×540 frames subject to Android WebView limits. Use live MP4 recording for a live source. NDI In and NDI Out are unavailable because they require a compatible NDI library. Screen Grab can feed effects. Capture again when reopening the project. MP4 export freezes its current image at export start.

#### TOP_ADD

Adds the color values of two images.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mix | `1` | `0…1`, step `0.01` |
| `1` | Fit | `0` | 0 = Contain, 1 = Cover, 2 = Stretch |
| `2` | Filter | `1` | 0 = Nearest, 1 = Linear |

#### TOP_ANALYZE

Reduces the selected channel to one pixel with average, minimum, maximum, or sum.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Operation | `0` | 0 = Average, 1 = Minimum, 2 = Maximum, 3 = Sum |
| `1` | Channel | `0` | 0 = RGBA, 1 = Luminance, 2 = Red, 3 = Green, 4 = Blue, 5 = Alpha |

#### TOP_ANTI_ALIAS

Softens visible stair-stepping along high-contrast edges.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Threshold | `0.08` | `0…1`, step `0.01` |
| `1` | Strength | `0.8` | `0…1`, step `0.01` |

#### TOP_CHANNEL_MIX

Combines the RGBA channels using a 4 × 4 matrix and offsets.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | R ← R | `1` | `-4…4`, step `0.01` |
| `1` | R ← G | `0` | `-4…4`, step `0.01` |
| `2` | R ← B | `0` | `-4…4`, step `0.01` |
| `3` | R ← A | `0` | `-4…4`, step `0.01` |
| `4` | G ← R | `0` | `-4…4`, step `0.01` |
| `5` | G ← G | `1` | `-4…4`, step `0.01` |
| `6` | G ← B | `0` | `-4…4`, step `0.01` |
| `7` | G ← A | `0` | `-4…4`, step `0.01` |
| `8` | B ← R | `0` | `-4…4`, step `0.01` |
| `9` | B ← G | `0` | `-4…4`, step `0.01` |
| `10` | B ← B | `1` | `-4…4`, step `0.01` |
| `11` | B ← A | `0` | `-4…4`, step `0.01` |
| `12` | A ← R | `0` | `-4…4`, step `0.01` |
| `13` | A ← G | `0` | `-4…4`, step `0.01` |
| `14` | A ← B | `0` | `-4…4`, step `0.01` |
| `15` | A ← A | `1` | `-4…4`, step `0.01` |
| `16` | R bias | `0` | `-2…2`, step `0.01` |
| `17` | G bias | `0` | `-2…2`, step `0.01` |
| `18` | B bias | `0` | `-2…2`, step `0.01` |
| `19` | A bias | `0` | `-2…2`, step `0.01` |

#### TOP_CHOP_TO

Turns MATH or AUDIO channel values into a grayscale strip, bars, or RGB/RGBA pixel groups.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Format | `0` | 0 = Strip, 1 = Bars, 2 = RGB, 3 = RGBA |
| `1` | Minimum | `0` | `-10…10`, step `0.01` |
| `2` | Maximum | `1` | `-10…10`, step `0.01` |

#### TOP_CONVOLVE

Applies an editable 3 × 3 kernel to neighboring pixels.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | K11 | `0` | `-16…16`, step `0.01` |
| `1` | K12 | `0` | `-16…16`, step `0.01` |
| `2` | K13 | `0` | `-16…16`, step `0.01` |
| `3` | K21 | `0` | `-16…16`, step `0.01` |
| `4` | K22 | `1` | `-16…16`, step `0.01` |
| `5` | K23 | `0` | `-16…16`, step `0.01` |
| `6` | K31 | `0` | `-16…16`, step `0.01` |
| `7` | K32 | `0` | `-16…16`, step `0.01` |
| `8` | K33 | `0` | `-16…16`, step `0.01` |
| `9` | Divisor | `1` | `-16…16`, step `0.01` |
| `10` | Bias | `0` | `-1…1`, step `0.01` |
| `11` | Extend mode | `0` | 0 = Hold, 1 = Repeat, 2 = Mirror, 3 = Transparent |

#### TOP_CUBE_MAP

Packs six picture inputs into a 3 × 2 atlas in signed axis order.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Face size, px (0 = Auto) | `0` | `0…1024`, step `1` |

#### TOP_DEPTH

Renders a GEO scene as linear grayscale camera depth.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Projection | `0` | 0 = Perspective, 1 = Orthographic |
| `1` | Camera X | `4` | `-20…20`, step `0.01` |
| `2` | Camera Y | `3` | `-20…20`, step `0.01` |
| `3` | Camera Z | `6` | `-20…20`, step `0.01` |
| `4` | Target X | `0` | `-20…20`, step `0.01` |
| `5` | Target Y | `0` | `-20…20`, step `0.01` |
| `6` | Target Z | `0` | `-20…20`, step `0.01` |
| `7` | Field of view, ° | `45` | `5…160`, step `1` |
| `8` | Orthographic height | `6` | `0.01…30`, step `0.01` |
| `9` | Near distance | `0.01` | `0.01…20`, step `0.01` |
| `10` | Far distance | `20` | `0.02…100`, step `0.01` |

#### TOP_DIFFERENCE

Displays absolute color differences while keeping areas uncovered by both inputs transparent.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mix | `1` | `0…1`, step `0.01` |
| `1` | Fit | `0` | 0 = Contain, 1 = Cover, 2 = Stretch |
| `2` | Filter | `1` | 0 = Nearest, 1 = Linear |

#### TOP_EMBOSS

Creates directional relief from local luminance differences.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Angle, ° | `45` | `-180…180`, step `1` |
| `1` | Strength | `1` | `0…8`, step `0.01` |
| `2` | Radius, px | `1` | `1…16`, step `1` |

#### TOP_FUNCTION

Evaluates a mathematical function independently on each RGB channel.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Function | `0` | 0 = Sine, 1 = Cosine, 2 = Square Root, 3 = Absolute, 4 = Power, 5 = Exponential, 6 = Logarithm, 7 = Invert |
| `1` | Mix | `1` | `0…1`, step `0.01` |
| `2` | Argument | `2` | `-10…10`, step `0.01` |

#### TOP_GLSL_MULTI

Runs a fragment shader with eight addressable texture inputs.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | uValue parameter | `1` | `-10…10`, step `0.01` |
| `1` | Time speed | `1` | `-8…8`, step `0.01` |
| `2` | Time | `1` | 0 = Off, 1 = On |

#### TOP_HSV_TO_RGB

Converts three channels encoded as HSV into RGB.

This node has no `values` parameters.

#### TOP_LAYER_MIX

Stacks up to four inputs with independent opacities. Input 1 is in front.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Layer 1 opacity | `1` | `0…1`, step `0.01` |
| `1` | Layer 2 opacity | `1` | `0…1`, step `0.01` |
| `2` | Layer 3 opacity | `1` | `0…1`, step `0.01` |
| `3` | Layer 4 opacity | `1` | `0…1`, step `0.01` |

#### TOP_LAYOUT

Places up to four inputs in fixed cells in the project frame.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Columns | `2` | `1…4`, step `1` |
| `1` | Gap, px | `0` | `0…100`, step `1` |
| `2` | Fit | `0` | 0 = Contain, 1 = Cover, 2 = Stretch |

#### TOP_LIMIT

Limits or repeats color values within a chosen range.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Minimum | `0` | `0…1`, step `0.01` |
| `1` | Maximum | `1` | `0…1`, step `0.01` |
| `2` | Gain | `1` | `-4…4`, step `0.01` |
| `3` | Mode | `0` | 0 = Clamp, 1 = Wrap, 2 = Mirror |

#### TOP_LUMA_LEVEL

Adjusts luminance brightness, contrast, and gamma.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Brightness | `0` | `-1…1`, step `0.01` |
| `1` | Contrast | `1` | `0…4`, step `0.01` |
| `2` | Gamma | `1` | `0.01…4`, step `0.01` |

#### TOP_MATH

Combines RGB values with a second image or a constant.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Operation | `0` | 0 = Add, 1 = Subtract, 2 = Multiply, 3 = Divide, 4 = Minimum, 5 = Maximum |
| `1` | Constant B | `1` | `-8…8`, step `0.01` |
| `2` | Gain | `1` | `-8…8`, step `0.01` |
| `3` | Bias | `0` | `-8…8`, step `0.01` |

#### TOP_MOVIE_FILE_OUT

Sends its input to the project video exporter.

This node has no `values` parameters.

#### TOP_MULTIPLY

Multiplies normalized color values from the two inputs.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mix | `1` | `0…1`, step `0.01` |
| `1` | Fit | `0` | 0 = Contain, 1 = Cover, 2 = Stretch |
| `2` | Filter | `1` | 0 = Nearest, 1 = Linear |

#### TOP_NORMAL_MAP

Creates RGB surface normals from changes in input luminance.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Strength | `2` | `0…16`, step `0.01` |
| `1` | Radius, px | `1` | `1…16`, step `1` |
| `2` | Invert Y | `0` | 0 = Off, 1 = On |

#### TOP_OVER

Composites the first image over the second with alpha.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mix | `1` | `0…1`, step `0.01` |
| `1` | Fit | `0` | 0 = Contain, 1 = Cover, 2 = Stretch |
| `2` | Filter | `1` | 0 = Nearest, 1 = Linear |

#### TOP_PROJECTION

Converts a panoramic image to fisheye, or a cube atlas to a panoramic image.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Projection | `0` | 0 = Equirectangular → Fisheye, 1 = Cube Atlas → Equirectangular |
| `1` | Yaw, ° | `0` | `-180…180`, step `1` |
| `2` | Field of view, ° | `180` | `1…360`, step `1` |

#### TOP_REMAP

Samples the first input using coordinates from red and green in the second.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Strength | `1` | `0…1`, step `0.01` |
| `1` | Extend mode | `0` | 0 = Hold, 1 = Repeat, 2 = Mirror, 3 = Transparent |

#### TOP_REORDER

Picks each output channel from either input or a constant.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Red source | `0` | 0 = In 0 R, 1 = In 0 G, 2 = In 0 B, 3 = In 0 A, 4 = In 1 R, 5 = In 1 G, 6 = In 1 B, 7 = In 1 A, 8 = 0, 9 = 1 |
| `1` | Green source | `1` | 0 = In 0 R, 1 = In 0 G, 2 = In 0 B, 3 = In 0 A, 4 = In 1 R, 5 = In 1 G, 6 = In 1 B, 7 = In 1 A, 8 = 0, 9 = 1 |
| `2` | Blue source | `2` | 0 = In 0 R, 1 = In 0 G, 2 = In 0 B, 3 = In 0 A, 4 = In 1 R, 5 = In 1 G, 6 = In 1 B, 7 = In 1 A, 8 = 0, 9 = 1 |
| `3` | Alpha source | `3` | 0 = In 0 R, 1 = In 0 G, 2 = In 0 B, 3 = In 0 A, 4 = In 1 R, 5 = In 1 G, 6 = In 1 B, 7 = In 1 A, 8 = 0, 9 = 1 |
| `4` | Secondary filter | `1` | 0 = Nearest, 1 = Linear |

#### TOP_RGB_TO_HSV

Stores hue, saturation, and value in the output RGB channels.

This node has no `values` parameters.

#### TOP_SCREEN

Applies the Screen blend mode to two images.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mix | `1` | `0…1`, step `0.01` |
| `1` | Fit | `0` | 0 = Contain, 1 = Cover, 2 = Stretch |
| `2` | Filter | `1` | 0 = Nearest, 1 = Linear |

#### TOP_SCREEN_GRAB

Captures one Android screen image after permission and a short delay.

This node has no `values` parameters.

#### TOP_SPECTRUM

Shows centered 2D Fourier magnitude of image luminance.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | FFT size, px | `64` | `32…256`, step `32` |
| `1` | Gain | `1` | `0…64`, step `0.01` |

#### TOP_SSAO

Estimates ambient occlusion from a grayscale depth input.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Radius, px | `4` | `1…32`, step `1` |
| `1` | Strength | `1` | `0…8`, step `0.01` |
| `2` | Bias | `0.015` | `0…1`, step `0.005` |

#### TOP_SUBTRACT

Subtracts the second image’s colors from the first while keeping the first image’s alpha.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Mix | `1` | `0…1`, step `0.01` |
| `1` | Fit | `0` | 0 = Contain, 1 = Cover, 2 = Stretch |
| `2` | Filter | `1` | 0 = Nearest, 1 = Linear |

#### TOP_TONE_MAP

Adjusts exposure and applies a tone mapping curve to RGB.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Curve | `0` | 0 = Reinhard, 1 = ACES, 2 = Hable |
| `1` | Exposure, EV | `0` | `-8…8`, step `0.01` |
| `2` | White point | `4` | `0.01…16`, step `0.01` |

#### TOP_VIDEO_STREAM_IN

Reads MJPEG frames from an HTTP or HTTPS address.

This node has no `values` parameters.

#### TOP_VIDEO_STREAM_OUT

Publishes the input as an MJPEG stream on this device.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Port (0 = Auto) | `0` | `0…65535`, step `1` |

#### TOP_WEB_RENDER

Renders an HTTPS webpage as a TOP texture with optional JavaScript.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | JavaScript | `0` | 0 = Off, 1 = On |

#### TOP_MONTAGE

**Montage** switches graph branches with frame precision. Reference inputs 0–5 via `graph.connections`. Several clips may use the same port. Render 3D content through `GEO_RENDER` first. External audio follows project time through a separate AUDIO route. Montage preserves alpha for downstream compositing.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | After last frame | `0` | 0 = Hold, 1 = Cycle, 2 = Transparent |
| `1` | Transition easing | `1` | 0 = Linear, 1 = Smooth, 2 = Ease in, 3 = Ease out |
| `2` | Source fit | `1` | 0 = Fit, 1 = Fill, 2 = Stretch |
| `3` | Source clock | `0` | 0 = Clip, 1 = Project |
| `4` | Edge softness | `0.035` | `0…1`, step `0.005` |
| `5` | Frame offset | `0` | `-300…300`, step `1` |

Include 1–128 entries in the node’s `clips` array. Insert this example object into `graph.nodes`. Edge softness affects wipes and iris. The bindable frame offset is added to project time before clip selection.

```json
{
  "id": "edit",
  "type": "TOP_MONTAGE",
  "name": "Montage1",
  "x": 540,
  "y": 120,
  "values": [0, 1, 1, 0, 0.035, 0],
  "clips": [
    {"port": 0, "frames": 90, "inFrame": 0, "speed": 1, "transition": "DISSOLVE", "overlap": 15},
    {"port": 1, "frames": 75, "inFrame": 74, "speed": -1}
  ]
}
```

Connect TOPs to inputs 0 and 1 and Montage to `OUTPUT`. Set `settings.durationFrames` to 150 at 30 FPS. The first clip spans frames 0–89. The second starts at 75 and ends at 149, dissolving across the last 15 frames of the first. Its source runs backward from 74 to 0. The UI project counter starts at 1 and the source start field at 0.

- Required integers are `port` from 0 to 5 and `frames` of at least 1. The entire sequence may span up to 2,147,483,647 frames.
- `inFrame` and `speed` default to 0 and 1. With the clip clock, source position is `max(0, inFrame + offset * speed)` where `offset` counts from the clip start. Fractional speeds from −1000 to 1000 are valid. Zero freezes the source. Allow enough initial frames for reverse playback. Use Timeline mode in Movie File In. The project clock ignores `inFrame` and `speed`.
- Store the outgoing transition on the **preceding** Montage clip. Choose `CUT` (default), `DISSOLVE`, `BLACK`, `WHITE`, `WIPE`, `UP`, `PUSH` or `IRIS`. Omitted `overlap` is zero. Set a positive integer overlap for a visible transition.
- Actual overlap is the minimum of `overlap` and half of each clip length rounded down. It is zero on the final clip and on `CUT`. Subtract actual overlaps from the sum of clip lengths. A shorter project truncates the export. A longer one invokes the after-last-frame setting.
- Use `content://` URIs accessible on this device. Permissions do not transfer. Relink images and videos when needed. Use generators for portable examples and live recording for camera or screen capture.

**Implementation**

`Montage` stores immutable clips and computes positions. `MontagePixels` mixes colors with alpha. `MontageDraft` isolates pending edits. `MontageEditor` and `MontageStrip` manage monitoring and seeking. `TopProgram.Session` separates overlapping clocks even for a shared source. For a new transition update the enum, pixel mixing, English and Russian labels and `MontageCheck`. Compare the start, middle, both boundaries and frames after seeking. `prism-cut.touchsensor.json` should match across preview, normal export and Turbo.

#### TOP_PARTICLES

A software generator for transparent 2D textures. It computes positions from age, initial direction, speed, drag, gravity and spin. Seeking needs no warm-up. Geometry collisions and TouchDesigner simulation imports are unsupported.

The UI offers up to 4096 particles and evaluation accepts 0…8192. Negative time scale reverses motion. At zero scale drive phase with `Beat1.phase`. Center uses fractions from the top left. Emitter radius uses the shorter frame side. Direction 0° points right and 90° points down. Initial speed is in short sides per second. Gravity accelerates downward. Particle radius uses pixels at a 1080 px short side. Trail length is in seconds. A fixed seed repeats particle placement.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | --- | --- |
| `0` | Emitter | `1` | 0 = Point, 1 = Ring, 2 = Disc, 3 = Line, 4 = Rectangle |
| `1` | Particle count | `550` | `0…4096`, step `1` |
| `2` | Lifetime, s | `2` | `0.05…10`, step `0.01` |
| `3` | Emission | `0` | 0 = Stream, 1 = Burst |
| `4` | Time scale | `1` | `-3…3`, step `0.01` |
| `5` | Phase offset | `0` | `-1…1`, step `0.01` |
| `6` | Center X | `0.5` | `0…1`, step `0.01` |
| `7` | Center Y | `0.5` | `0…1`, step `0.01` |
| `8` | Emitter radius | `0.1` | `0…1`, step `0.001` |
| `9` | Direction, ° | `0` | `-180…180`, step `1` |
| `10` | Spread, ° | `360` | `0…360`, step `1` |
| `11` | Initial speed | `0.19` | `-1.5…1.5`, step `0.001` |
| `12` | Speed variation | `0.55` | `0…1`, step `0.01` |
| `13` | Gravity | `0` | `-2…2`, step `0.001` |
| `14` | Spin, °/s | `95` | `-360…360`, step `1` |
| `15` | Drag | `0.45` | `0…6`, step `0.01` |
| `16` | Turbulence | `0.022` | `0…0.3`, step `0.001` |
| `17` | Radius at 1080 px | `3.5` | `0.1…26`, step `0.1` |
| `18` | Size variation | `0.65` | `0…1`, step `0.01` |
| `19` | Trail, s | `0.07` | `0…0.8`, step `0.005` |
| `20` | Glow | `0.65` | `0…2`, step `0.01` |
| `21` | Blend | `0` | 0 = Add, 1 = Over |
| `22` | Opacity | `1` | `0…1`, step `0.01` |
| `23` | Seed | `1` | `-1000…1000`, step `1` |
| `24` | Start R | `0.28` | `0…1`, step `0.01` |
| `25` | Start G | `1` | `0…1`, step `0.01` |
| `26` | Start B | `0.87` | `0…1`, step `0.01` |
| `27` | End R | `0.41` | `0…1`, step `0.01` |
| `28` | End G | `0.18` | `0…1`, step `0.01` |
| `29` | End B | `1` | `0…1`, step `0.01` |
| `30` | Drive floor | `0.28` | `0…2`, step `0.01` |
| `31` | Drive gain | `1` | `-5…5`, step `0.01` |

Input 0 is an optional numeric signal. With no input, energy is 1. Otherwise `clamp(base + chan1 × gain, 0, 4)` controls size and brightness. Set base to zero for darkness in silence. More particles, radius and glow increase load. Dense fields render internally at lower resolution before upscaling, which can soften details. Reduce particle count and trail length first.

**Vortex**, **Fireworks**, **Snow** and **Fountain** replace only unbound values. A full reset also removes expressions. Store actual values in JSON. The project does not save the preset name.

### MATH · 20 types

| Type ID | Name | Inputs and purpose | Output |
| --- | --- | --- | --- |
| [`MATH_PAD`](#math_pad) | XY Pad | No inputs | x, y |
| [`MATH_GYRO`](#math_gyro) | Gyroscope | No inputs | pitch, roll, yaw, wx, wy, wz |
| [`MATH_PYTHON`](#math_python) | Python | 0, 1, 2 · MATH / AUDIO | chan1–chan6 |
| [`MATH_TABLE`](#math_table) | Table · CSV / JSON | 0 = row index (optional) | chan1–chan6 |
| [`MATH_CONSTANT`](#math_constant) | Constant | No inputs | chan1–chan6 |
| [`MATH_NULL`](#math_null) | Null | 0 = numeric signal | chan1–chan6 |
| [`MATH_OP`](#math_op) | Math | 0 = A, 1 = B | chan1–chan6 |
| [`LFO`](#lfo) | LFO | 0 = frequency offset in octaves, 1 = phase reset | chan1 |
| [`MATH_RANGE`](#math_range) | Range | 0 = numeric signal | chan1–chan6 |
| [`MATH_CLAMP`](#math_clamp) | Clamp | 0 = value | chan1–chan6 |
| [`MATH_QUANTIZE`](#math_quantize) | Quantize | 0 = value | chan1–chan6 |
| [`MATH_LOGIC`](#math_logic) | Logic | 0 = A, 1 = B | chan1–chan6 |
| [`MATH_COMPARE`](#math_compare) | Compare | 0 = A, 1 = B | chan1–chan6 |
| [`MATH_TRIG`](#math_trig) | Trig | 0 = value | chan1–chan6 |
| [`MATH_MIX`](#math_mix) | Mix | 0 = A, 1 = B, 2 = weight of B | chan1–chan6 |
| [`MATH_RANDOM`](#math_random) | Random | No inputs | chan1 |
| [`MATH_BEAT`](#math_beat) | Beat | No inputs | beats, phase, pulse, count, bar, accent |
| [`MATH_SEQUENCER`](#math_sequencer) | Step Sequencer | 0 = beats (optional) | value, index, phase, gate, raw, cycle |
| [`MATH_TIMELINE`](#math_timeline) | Timeline | No inputs | seconds, frame, phase, milliseconds |
| [`MATH_ANIMATION`](#math_animation) | Animation | 0 = position (optional) | chan1 |

#### MATH_PAD

Map X and Y to several nodes, record your gestures and edit each axis in Animation.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X | `0.5` | `0…1`, step `0.001` |
| `1` | Y | `0.5` | `0…1`, step `0.001` |
| `2` | Record BPM | `120` | `20…400`, step `0.1` |

#### MATH_GYRO

Drive 3D or effect parameters with pitch, roll and yaw in degrees. wx, wy, wz are angular rates.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Live sensor | `1` | 0 = Off, 1 = On |
| `1` | Gain | `1` | `-4…4`, step `0.01` |
| `2` | Smoothing, ms | `70` | `0…1000`, step `1` |
| `3` | Fixed pitch | `0` | `-180…180`, step `0.1` |
| `4` | Fixed roll | `0` | `-90…90`, step `0.1` |
| `5` | Fixed yaw | `0` | `-180…180`, step `0.1` |

#### MATH_PYTHON

Store UTF-8 source in `text`. Store up to six numbers in `values` in `# @param` declaration order. Connect up to three MATH or AUDIO inputs on ports 0–2. Preserve parameter order when revising bindings. Remove `pythonBake` when replacing source. The `scripts` attachment array belongs in `graph` or at Timeline root. Each entry has `name` and `code`. Let the app generate saved samples.

The editor replaces these static placeholders with the declared names and ranges.

| Index | Field | Default | Range |
| --- | --- | --- | --- |
| `0` | P1 | `1` | `0…4` |
| `1` | P2 | `0` | `-2…2` |
| `2` | P3 | `0` | `-2…2` |
| `3` | P4 | `0` | `-2…2` |
| `4` | P5 | `0` | `-2…2` |
| `5` | P6 | `0` | `-2…2` |

#### MATH_TABLE

Import CSV or JSON. The selected column and next five feed chan1 to chan6. Connect a number to select the row.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Column | `0` | `0…127`, step `1` |
| `1` | Frames per row | `10` | `1…300`, step `1` |
| `2` | Row offset | `0` | `-100…100`, step `1` |
| `3` | Loop | `1` | 0 = Off, 1 = On |
| `4` | Interpolate | `0` | 0 = Off, 1 = On |
| `5` | Gain | `1` | `-10…10`, step `0.01` |
| `6` | Bias | `0` | `-10…10`, step `0.01` |

#### MATH_CONSTANT

Outputs fixed values on up to six numeric channels for use in expressions.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | chan1 | `1` | `-10…10`, step `0.01` |
| `1` | chan2 | `0` | `-10…10`, step `0.01` |
| `2` | chan3 | `0` | `-10…10`, step `0.01` |
| `3` | chan4 | `0` | `-10…10`, step `0.01` |
| `4` | chan5 | `0` | `-10…10`, step `0.01` |
| `5` | chan6 | `0` | `-10…10`, step `0.01` |

#### MATH_NULL

Passes numeric channels through and supplies a fallback value when disconnected.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Fallback value | `0` | `-10…10`, step `0.01` |

#### MATH_OP

Combines or transforms numeric channels with operations such as addition and multiplication.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Operation | `0` | 0 = Add, 1 = Subtract, 2 = Multiply, 3 = Divide, 4 = Min, 5 = Max, 6 = Power, 7 = Modulo, 8 = Average, 9 = Length |
| `1` | Fallback A | `0` | `-10…10`, step `0.01` |
| `2` | Fallback B | `1` | `-10…10`, step `0.01` |
| `3` | Pre-gain offset | `0` | `-10…10`, step `0.01` |
| `4` | Multiply by | `1` | `-10…10`, step `0.01` |
| `5` | Post-gain offset | `0` | `-10…10`, step `0.01` |
| `6` | Pre-combine operation | `0` | 0 = Off, 1 = Negate, 2 = Abs, 3 = Sqrt, 4 = Square, 5 = Reciprocal |
| `7` | Post-combine operation | `0` | 0 = Off, 1 = Negate, 2 = Abs, 3 = Sqrt, 4 = Square, 5 = Reciprocal |
| `8` | Rounding | `0` | 0 = Off, 1 = Floor, 2 = Ceil, 3 = Round |

#### LFO

Generates a repeating control waveform to animate parameters over time.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Shape | `0` | 0 = Sine, 1 = Triangle, 2 = Saw, 3 = Square, 4 = Ramp, 5 = Gaussian |
| `1` | Frequency, Hz | `1` | `0…12`, step `0.01` |
| `2` | Amplitude | `1` | `-10…10`, step `0.01` |
| `3` | Offset | `0` | `-10…10`, step `0.01` |
| `4` | Phase, cycles | `0` | `-1…1`, step `0.01` |
| `5` | Peak shape | `0` | `-1…1`, step `0.01` |
| `6` | Reset condition | `0` | 0 = Rising, 1 = While On, 2 = Falling, 3 = While Off |
| `7` | Reset | `0` | 0 = Off, 1 = On |

#### MATH_RANGE

Maps numeric values from one configurable range into another.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Input minimum | `0` | `-5…5`, step `0.01` |
| `1` | Input maximum | `1` | `-5…5`, step `0.01` |
| `2` | Output minimum | `0` | `-5…5`, step `0.01` |
| `3` | Output maximum | `1` | `-5…5`, step `0.01` |
| `4` | Outside range | `1` | 0 = Extrapolate, 1 = Clamp, 2 = Loop, 3 = ZigZag |
| `5` | Fallback value | `0` | `-5…5`, step `0.01` |

#### MATH_CLAMP

Limits each numeric channel to an adjustable minimum and maximum.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Minimum | `0` | `-10…10`, step `0.01` |
| `1` | Maximum | `1` | `-10…10`, step `0.01` |
| `2` | Fallback value | `0` | `-10…10`, step `0.01` |

#### MATH_QUANTIZE

Snaps numeric values to multiples of a chosen step, with rounding options.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Step | `0.25` | `0…10`, step `0.01` |
| `1` | Grid origin | `0` | `-10…10`, step `0.01` |
| `2` | Rounding | `0` | 0 = Nearest, 1 = Floor, 2 = Ceil |
| `3` | Fallback value | `0` | `-10…10`, step `0.01` |

#### MATH_LOGIC

Converts numbers into on and off signals, then combines them with Boolean operations.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Operation | `0` | 0 = A AND B, 1 = A OR B, 2 = A XOR B, 3 = NOT (A AND B), 4 = NOT (A OR B), 5 = NOT A |
| `1` | Magnitude threshold | `0` | `0…10`, step `0.01` |
| `2` | Fallback A | `0` | `-10…10`, step `0.01` |
| `3` | Fallback B | `0` | `-10…10`, step `0.01` |

#### MATH_COMPARE

Compares two numeric signals and outputs a result for each channel.

Tolerance defines equality as `abs(A − B) ≤ tolerance`. Strict comparisons require a larger difference. Inclusive comparisons include the equality interval.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Condition | `0` | 0 = A = B, 1 = A ≠ B, 2 = A < B, 3 = A ≤ B, 4 = A > B, 5 = A ≥ B |
| `1` | Tolerance | `0` | `0…10`, step `0.001` |
| `2` | Fallback A | `0` | `-10…10`, step `0.01` |
| `3` | Fallback B | `0` | `-10…10`, step `0.01` |

#### MATH_TRIG

Applies a trigonometric function to each numeric channel.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Function | `0` | 0 = sin, 1 = cos, 2 = tan, 3 = asin, 4 = acos, 5 = atan |
| `1` | Angle units | `0` | 0 = Radians, 1 = Degrees |
| `2` | Fallback value | `0` | `-360…360`, step `0.01` |

#### MATH_MIX

Blends two numeric signals, optionally using a third signal to control the mix.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Fallback A | `0` | `-10…10`, step `0.01` |
| `1` | Fallback B | `1` | `-10…10`, step `0.01` |
| `2` | Amount of B | `0.5` | `0…1`, step `0.01` |
| `3` | Clamp amount | `1` | 0 = Off, 1 = On |

#### MATH_RANDOM

Generates a seeded random signal that repeats at the same project time.

Seed and the current time interval determine the result. The same frame gives the same value after seeking and on export.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Seed | `0` | `-1000…1000`, step `1` |
| `1` | Samples per second | `1` | `0…60`, step `0.01` |
| `2` | Minimum | `0` | `-10…10`, step `0.01` |
| `3` | Maximum | `1` | `-10…10`, step `0.01` |

#### MATH_BEAT

Tap a tempo or enter BPM. Use beats as the clock for Step Sequencer, phase for a ramp, pulse for a switch or accent for a fading flash.

Beat has no inputs. It uses the exact project frame and FPS, falling back to milliseconds for live rendering without a frame index. Press **Tap tempo** repeatedly. It averages the last eight taps, rounds to 0.1 BPM, ignores intervals below 100 ms and starts a new sequence after a gap over three seconds. Tapping changes tempo while retaining the timeline origin. Adjust offset to align a recording.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Tempo, BPM | `120` | `20…300`, step `0.1` |
| `1` | Beats per period | `1` | `0.125…16`, step `0.125` |
| `2` | Offset in beats | `0` | `-8…8`, step `0.01` |
| `3` | Pulse width | `0.125` | `0…1`, step `0.005` |
| `4` | Decay exponent | `3` | `0.1…12`, step `0.1` |
| `5` | Beats per bar | `4` | `1…16`, step `1` |

Channels `chan1`…`chan6` also have names. `beats` is `seconds × BPM / 60 + offset`. `phase` is the fractional part of `beats / beats per period`. `pulse` is 1 while phase is below the pulse length. `count` is the zero-based period number. `bar` runs from 0 to 1 through the measure. `accent` raises `(1 − phase)` to the decay exponent. Higher exponents shorten the bright interval. Binding `Beat1.phase * 360` turns an image once per period. The first wired channel carries `beats`. Zero BPM stops the clock. A period of 0.5 gives two pulses per beat and 4 gives one pulse per four beats.

#### MATH_SEQUENCER

Play up to 16 editable steps. Tap a pad to toggle it or hold it for a precise value. A Beat input overrides local tempo.

Input 0 reads a continuous beat count from the first MATH or AUDIO channel. A connected Beat supplies tempo and offset. Adjust parameter 1 for fractional steps per beat. Without a wire, use local BPM and **Tap tempo**. Reducing the step count retains hidden levels. Ping-pong avoids repeating endpoints. Swing changes adjacent step lengths while preserving their combined duration. Offset is in steps and may be negative.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Step count | `16` | `1…16`, step `1` |
| `1` | Steps per beat | `2` | `0.125…8`, step `0.125` |
| `2` | Local tempo, BPM | `120` | `20…300`, step `0.1` |
| `3` | Direction | `0` | 0 = Forward, 1 = Reverse, 2 = Ping-pong |
| `4` | Transition | `0` | 0 = Hold, 1 = Linear, 2 = Smooth, 3 = Decay |
| `5` | Gate length | `0.5` | `0…1`, step `0.01` |
| `6` | Offset in steps | `0` | `-16…16`, step `0.01` |
| `7` | Swing | `0` | `-0.95…0.95`, step `0.01` |
| `8` | Step 1 | `1` | `0…1`, step `0.01` |
| `9` | Step 2 | `0` | `0…1`, step `0.01` |
| `10` | Step 3 | `0.35` | `0…1`, step `0.01` |
| `11` | Step 4 | `0` | `0…1`, step `0.01` |
| `12` | Step 5 | `0.75` | `0…1`, step `0.01` |
| `13` | Step 6 | `0` | `0…1`, step `0.01` |
| `14` | Step 7 | `0.25` | `0…1`, step `0.01` |
| `15` | Step 8 | `0.5` | `0…1`, step `0.01` |
| `16` | Step 9 | `1` | `0…1`, step `0.01` |
| `17` | Step 10 | `0` | `0…1`, step `0.01` |
| `18` | Step 11 | `0.4` | `0…1`, step `0.01` |
| `19` | Step 12 | `0` | `0…1`, step `0.01` |
| `20` | Step 13 | `0.7` | `0…1`, step `0.01` |
| `21` | Step 14 | `0.25` | `0…1`, step `0.01` |
| `22` | Step 15 | `0` | `0…1`, step `0.01` |
| `23` | Step 16 | `0.6` | `0…1`, step `0.01` |

Output channels in order are `value` (after interpolation), `index` (zero-based step), `phase` (fraction through step), `gate` (pulse on a nonzero step), `raw` (original level) and `cycle` (phase of the whole pass). Tap a step to enable or mute it. Hold it to edit the number or open **ƒ**. Changing presets and clearing free steps preserve bindings. With card previews enabled, the current step follows the preview frame.

#### MATH_TIMELINE

Supplies the current render time and frame as channels for parameter bindings.

Reference FPS affects `frame`. At zero the node uses project frames. A standalone live render outside the project timeline derives the frame from time at 30 FPS. `phase` rises from 0 toward 1 within each second and resets.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Reference FPS (0 = project FPS) | `0` | `0…240`, step `1` |

#### MATH_ANIMATION

Draw keyframes to animate a parameter via chan1. Drag diamonds to change timing and value. An optional MATH or AUDIO input controls the curve position.

One node stores one curve and outputs `chan1`, also available as `value`. Use separate curves for independent movements. Reference a shared curve in multiple expressions for synchronized parameters.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Before first key | `0` | 0 = Hold, 1 = Cycle, 2 = Ping-pong, 3 = Zero |
| `1` | After last key | `0` | 0 = Hold, 1 = Cycle, 2 = Ping-pong, 3 = Zero |
| `2` | Input index units | `0` | 0 = Fraction, 1 = Frames from zero, 2 = Seconds |

**Animate Transform scale**

Add this object to `graph.nodes` and set `"bindings": {"0": "Pulse.chan1"}` on the target. Retain other controls and bindings. Drive Transform through the expression and leave its texture input for the image.

```json
{
  "id": "pulse",
  "type": "MATH_ANIMATION",
  "name": "Pulse",
  "x": 40,
  "y": 260,
  "values": [0, 2, 0],
  "keys": [
    {"frame": 0, "value": 1.0, "interpolation": "SMOOTH"},
    {"frame": 15, "value": 1.4, "interpolation": "EASE_OUT"},
    {"frame": 30, "value": 1.1, "interpolation": "HOLD"}
  ]
}
```

At 30 FPS the scale starts at 1, reaches 1.4 after half a second and 1.1 after one second. The curve then reverses. JSON uses zero-based frames and the UI counts from 1. A key at `frame: 15` appears at frame 16. Changing FPS retains indices. To preserve time, multiply indices by new FPS divided by old FPS and resolve any collisions after rounding.

- Store `keys` alongside `values` on the node. Supply at least one key. `frame` must be a unique integer from 0 to 2147483646 and `value` a finite float. The editor sorts keys. Keys beyond a shortened project remain stored. Export ends at the project boundary.
- Generate explicit keys. If the entire array is missing, the loader inserts a 0 → 1 → 0 pulse at indices 0, 30 and 60. Adding via **+** or resetting in the inspector fits the pulse to project length. One- and two-frame projects receive one and two keys respectively.
- `interpolation` controls the segment to the next key. Use `LINEAR` for constant speed, `SMOOTH` for a soft start and stop, `EASE_IN` for quadratic acceleration, `EASE_OUT` for deceleration, `CUBIC` for an automatic spline without overshoot or `HOLD` for a step. The default is `SMOOTH`.
- Cycle includes both endpoints. With frames 5…9, frame 9 is followed by 5. Ping-pong goes from 9 to 8 without duplicating endpoints. Zero returns 0 outside the keys. Hold uses the nearest endpoint.
- Without a wire, project time sets position. A MATH or AUDIO wire on input 0 supplies its first channel instead. Fraction 0.5 samples midway between the first and last keys. Frame indices start at zero. Seconds are multiplied by project FPS. Fractional positions interpolate. For `rms`, bind parameter 0 of `MATH_CONSTANT` to `Analysis.rms * 3` and wire it to Animation. Avoid circular dependencies.
- In the UI open **ƒ → Animate with keys** on an unbound parameter. The first key takes its current value. Switches default to `HOLD`. If the formula references one Animation node, **Edit keyframes** opens that curve. Complex expressions are preserved. Editing a shared curve affects every dependent parameter.
- Tap empty space to seek. **+ Key** inserts the current value. **Value** edits the selected frame. Dragging a diamond adds one history entry on release. Use the arrows to switch keys and **Frame** to move a key or seek precisely. Select project output and enable node previews. During a drag the thumbnail uses a graph copy. Canceling preserves the original curve.

In [Orbit](examples/keyframe-orbit.touchsensor.json), `Orbit.chan1` sets an angle in radians for three satellite coordinates. `Tilt.chan1` sets ring rotation in degrees. This 720×720 project spans 120 frames at 30 FPS. Open **Projects → Examples → Orbit · keyframes**.

**Implementation**

`AnimationCurve` is immutable. Retain it in `GraphDocument.Step` snapshots, including value replacement and program comparisons. Use integer project frames in `ValueSignals` when available. `TopProgram` evaluates the curve and dependent branches for every frame. `KeyframeGraph` and `CurvePlot` display curves. `tools/export-check/AnimationCheck.java` compares each Orbit frame in normal and optimized sessions and tests seeking, bindings and history.

### AUDIO · 8 types

| Type ID | Name | Inputs and purpose | Output |
| --- | --- | --- | --- |
| [`AUDIO_BAND`](#audio_band) | Audio Band | 0 = Audio File In / Audio In | chan1 |
| [`AUDIO_IN`](#audio_in) | Audio In | No inputs | chan1, rms, peak, bass, mid, treble |
| [`AUDIO_FILE`](#audio_file) | Audio File In | No inputs | chan1, rms, peak, bass, mid, treble |
| [`AUDIO_ANALYZE`](#audio_analyze) | Audio Analyze | 0 = numeric signal | chan1, rms, peak, bass, mid, treble |
| [`AUDIO_OUT`](#audio_out) | Audio Out | 0 = numeric signal | Terminal node, no output wire |
| [`AUDIO_NULL`](#audio_null) | Null | 0 = numeric signal | chan1, rms, peak, bass, mid, treble |
| [`AUDIO_COUNT`](#audio_count) | Count | 0 = signal to count, 1 = reset signal, 2 = step size | chan1 (count) |
| [`AUDIO_LFO`](#audio_lfo) | LFO | 0 = frequency offset in octaves, 1 = phase reset | chan1 |

#### AUDIO_BAND

Separate a frequency band from Audio File In or Audio In. chan1 follows energy with its own attack and release.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Low, Hz | `45` | `10…19990`, step `1` |
| `1` | High, Hz | `85` | `11…20000`, step `1` |
| `2` | Attack, ms | `15` | `0…3000`, step `1` |
| `3` | Release, ms | `140` | `0…5000`, step `1` |
| `4` | Gain | `1` | `0…20`, step `0.01` |

#### AUDIO_IN

Reads microphone levels and frequency bands after permission is granted.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Gain | `1` | `0…8`, step `0.01` |
| `1` | Active | `1` | 0 = Off, 1 = On |

#### AUDIO_FILE

Reads audio from a file or video track for playback and analysis.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Gain | `1` | `0…8`, step `0.01` |
| `1` | Speed | `1` | `0.1…4`, step `0.01` |
| `2` | Playback | `1` | 0 = Off, 1 = On |

#### AUDIO_ANALYZE

Exposes audio level, peaks, or frequency bands as control values with optional smoothing.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | chan1 source | `0` | 0 = RMS, 1 = Peak, 2 = Bass, 3 = Mid, 4 = Treble |
| `1` | Gain | `1` | `0…8`, step `0.01` |
| `2` | Smoothing, s | `0` | `0…5`, step `0.01` |

#### AUDIO_OUT

Plays the connected file-based audio route with volume and mute controls.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Volume | `1` | `0…1`, step `0.01` |
| `1` | Mute | `0` | 0 = Off, 1 = On |
| `2` | Active | `1` | 0 = Off, 1 = On |

#### AUDIO_NULL

Passes audio analysis channels through as a named point in the graph.

This node has no `values` parameters.

#### AUDIO_COUNT

Counts signal crossings of a threshold, with adjustable steps and reset.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Threshold | `0.25` | `0…1`, step `0.01` |
| `1` | Initial value | `0` | `-16…16`, step `1` |
| `2` | Step | `1` | `-16…16`, step `1` |
| `3` | Edge | `0` | 0 = Rising, 1 = Falling, 2 = Both |
| `4` | Limit | `0` | 0 = None, 1 = Clamp, 2 = Wrap |
| `5` | Minimum | `0` | `-16…16`, step `1` |
| `6` | Maximum | `16` | `0…64`, step `1` |
| `7` | Reset | `0` | 0 = Off, 1 = On |
| `8` | Separate falling threshold | `0` | 0 = Off, 1 = On |
| `9` | Falling threshold | `0.25` | `0…1`, step `0.01` |
| `10` | Count interval, s | `0` | `0…30`, step `0.01` |
| `11` | Reset condition | `0` | 0 = Rising, 1 = While On, 2 = Falling, 3 = While Off |

#### AUDIO_LFO

Produces a slow repeating numeric signal with adjustable frequency and phase for audio-driven graphs.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Shape | `0` | 0 = Sine, 1 = Triangle, 2 = Saw, 3 = Square, 4 = Ramp, 5 = Gaussian |
| `1` | Frequency, Hz | `1` | `0…12`, step `0.01` |
| `2` | Amplitude | `1` | `-10…10`, step `0.01` |
| `3` | Offset | `0` | `-10…10`, step `0.01` |
| `4` | Phase, cycles | `0` | `-1…1`, step `0.01` |
| `5` | Peak shape | `0` | `-1…1`, step `0.01` |
| `6` | Reset condition | `0` | 0 = Rising, 1 = While On, 2 = Falling, 3 = While Off |
| `7` | Reset | `0` | 0 = Off, 1 = On |

### GEO · 31 types

All nodes in this section output geometry. Transform 3D, Color, Merge and Null produce an empty scene without input models. Dimensions use scene units. Integer segment counts determine polygon density. See the [20 additional GEO types](#geo--additions-in-083) after the first nine.

| Type ID | Name | Inputs and purpose |
| --- | --- | --- |
| [`GEO_GLB`](#geo_glb) | GLB Model | No inputs |
| [`GEO_FIELD`](#geo_field) | Sphere Field | 0 = meshes, 1 = optional center and radius |
| [`GEO_BOX`](#geo_box) | Box | No inputs |
| [`GEO_SPHERE`](#geo_sphere) | Sphere | No inputs |
| [`GEO_PLANE`](#geo_plane) | Plane | No inputs |
| [`GEO_CYLINDER`](#geo_cylinder) | Cylinder | No inputs |
| [`GEO_TORUS`](#geo_torus) | Torus | No inputs |
| [`GEO_TRANSFORM`](#geo_transform) | Transform 3D | 0 = model or group |
| [`GEO_MERGE`](#geo_merge) | Merge | 0–3 = models or groups. No parameters |
| [`GEO_COLOR`](#geo_color) | Color | 0 = model or group |
| [`GEO_NULL`](#geo_null) | Null | 0 = model or group. No parameters |

#### GEO_GLB

Import a binary glTF 2.0 model with embedded materials and textures. Pick a named object and bind rotation to audio.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Object (0 = all) | `0` | `0…128`, step `1` |
| `1` | Normalize size | `1` | 0 = Off, 1 = On |
| `2` | Size | `2` | `0.01…20`, step `0.01` |
| `3` | Rotate X, ° | `0` | `-360…360`, step `0.1` |
| `4` | Rotate Y, ° | `0` | `-360…360`, step `0.1` |
| `5` | Rotate Z, ° | `0` | `-360…360`, step `0.1` |
| `6` | Translate X | `0` | `-10…10`, step `0.01` |
| `7` | Translate Y | `0` | `-10…10`, step `0.01` |
| `8` | Translate Z | `0` | `-10…10`, step `0.01` |

#### GEO_FIELD

Move, scale, rotate and tint nearby meshes. Connect a moving sphere to the second input or animate the center directly.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Center X | `0` | `-10…10`, step `0.01` |
| `1` | Center Y | `0` | `-10…10`, step `0.01` |
| `2` | Center Z | `0` | `-10…10`, step `0.01` |
| `3` | Radius | `2` | `0.001…15`, step `0.01` |
| `4` | Inner fraction | `0.2` | `0…1`, step `0.01` |
| `5` | Strength | `1` | `-2…2`, step `0.01` |
| `6` | Translate X | `0` | `-5…5`, step `0.01` |
| `7` | Translate Y | `1` | `-5…5`, step `0.01` |
| `8` | Translate Z | `0` | `-5…5`, step `0.01` |
| `9` | Rotate X, ° | `0` | `-360…360`, step `0.1` |
| `10` | Rotate Y, ° | `35` | `-360…360`, step `0.1` |
| `11` | Rotate Z, ° | `0` | `-360…360`, step `0.1` |
| `12` | Scale | `1` | `0.01…5`, step `0.01` |
| `13` | Tint mix | `0.65` | `0…1`, step `0.01` |
| `14` | Red | `1` | `0…1`, step `0.01` |
| `15` | Green | `0.35` | `0…1`, step `0.01` |
| `16` | Blue | `0.08` | `0…1`, step `0.01` |
| `17` | Falloff | `0` | 0 = Smooth, 1 = Linear, 2 = Hard, 3 = Cosine |
| `18` | Use radius of input 2 | `0` | 0 = Off, 1 = On |

#### GEO_BOX

Creates a 3D box with independent width, height, and depth.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Width X | `1.5` | `0.01…10`, step `0.01` |
| `1` | Height Y | `1.5` | `0.01…10`, step `0.01` |
| `2` | Depth Z | `1.5` | `0.01…10`, step `0.01` |

#### GEO_SPHERE

Creates a sphere. Latitude and longitude control how many polygons it has.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Radius | `1` | `0.01…10`, step `0.01` |
| `1` | Latitude segments | `16` | `3…64`, step `1` |
| `2` | Longitude segments | `24` | `3…64`, step `1` |

#### GEO_PLANE

Creates a flat surface in the XZ plane. Use Transform 3D to move or tilt it.

The plane lies in XZ with Y perpendicular to the surface.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Width X | `3` | `0.01…10`, step `0.01` |
| `1` | Depth Z | `3` | `0.01…10`, step `0.01` |

#### GEO_CYLINDER

Creates a cylinder with adjustable radius, height, segments, and caps.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Radius | `0.75` | `0.01…10`, step `0.01` |
| `1` | Height Y | `1.8` | `0.01…10`, step `0.01` |
| `2` | Segments | `24` | `3…64`, step `1` |
| `3` | Caps | `1` | 0 = Off, 1 = On |

#### GEO_TORUS

Creates a ring with separate radii for the ring and its tube.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Ring radius | `1` | `0.01…10`, step `0.01` |
| `1` | Tube radius | `0.32` | `0.01…5`, step `0.01` |
| `2` | Ring segments | `32` | `3…64`, step `1` |
| `3` | Tube segments | `16` | `3…64`, step `1` |

#### GEO_TRANSFORM

Moves, rotates, and scales a 3D mesh or an entire group.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Translate X | `0` | `-10…10`, step `0.01` |
| `1` | Translate Y | `0` | `-10…10`, step `0.01` |
| `2` | Translate Z | `0` | `-10…10`, step `0.01` |
| `3` | Rotate X, ° | `0` | `-180…180`, step `1` |
| `4` | Rotate Y, ° | `0` | `-180…180`, step `1` |
| `5` | Rotate Z, ° | `0` | `-180…180`, step `1` |
| `6` | Scale X | `1` | `-5…5`, step `0.01` |
| `7` | Scale Y | `1` | `-5…5`, step `0.01` |
| `8` | Scale Z | `1` | `-5…5`, step `0.01` |

#### GEO_COLOR

Applies a solid RGB material to the connected geometry.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Red | `0.3` | `0…1`, step `0.01` |
| `1` | Green | `0.65` | `0…1`, step `0.01` |
| `2` | Blue | `0.95` | `0…1`, step `0.01` |

#### GEO_MERGE

Combines up to four geometry inputs into a single scene.

This node has no `values` parameters.

#### GEO_NULL

Passes geometry through unchanged so you can reuse a named point in the graph.

This node has no `values` parameters.

### GEO · Additions in 0.8.3

Each output carries GEO. Connect it to `GEO_RENDER` to create an image. MATH and AUDIO expressions can drive numbers and enum indices. Select a type ID for the zero-based `values` table with defaults and UI ranges.

| ID | Name | Inputs | Behavior |
| --- | --- | --- | --- |
| [`GEO_SWITCH`](#geo_switch) | Switch | 0–3 | Rounds to the nearest input from 0 to 3. An empty selected port yields an empty scene. |
| [`GEO_COPY`](#geo_copy) | Copy | 0 | Count includes the original. Translation and rotation steps use XYZ, with angles in degrees. Up to 128 instances within the total geometry budget. |
| [`GEO_MIRROR`](#geo_mirror) | Mirror | 0 | Reflects across a plane at the given axis coordinate. Can retain the original. Axes 0, 1 and 2 are X, Y and Z. |
| [`GEO_ALIGN`](#geo_align) | Align | 0 | Per axis choose 0 to leave unchanged or move the minimum (1), center (2) or maximum (3) to zero. |
| [`GEO_SUBDIVIDE`](#geo_subdivide) | Subdivide | 0 | Each of up to three levels splits each triangle into four. |
| [`GEO_WELD`](#geo_weld) | Weld | 0 | Merges vertices within the distance tolerance separately in each model. |
| [`GEO_FLAT_NORMALS`](#geo_flat_normals) | Flat Normals | 0 | Separates normals of adjacent faces. |
| [`GEO_REVERSE`](#geo_reverse) | Reverse | 0 | Reverses winding and normals. |
| [`GEO_TRIANGLE_FILTER`](#geo_triangle_filter) | Triangle Filter | 0 | Zero gives an empty scene. One keeps every face. Use the seed to repeat a selection. |
| [`GEO_TWIST`](#geo_twist) | Twist | 0 | Twists around X, Y or Z by an angle in degrees. |
| [`GEO_BEND`](#geo_bend) | Bend | 0 | Bends toward the next axis in the cycle X → Y → Z → X. |
| [`GEO_TAPER`](#geo_taper) | Taper | 0 | Sets scale at the minimum and maximum along the selected axis. |
| [`GEO_SHEAR`](#geo_shear) | Shear | 0 | Coefficients in order are X from Y, X from Z, Y from X, Y from Z, Z from X and Z from Y. |
| [`GEO_SPHERIZE`](#geo_spherize) | Spherize | 0 | Strength runs from 0 to 1. A zero radius uses the automatic scene radius. |
| [`GEO_GRID`](#geo_grid) | Grid | None | Creates an XZ grid. Columns and rows specify cell counts. |
| [`GEO_DISK`](#geo_disk) | Disk | None | Creates a disk in XZ. Set the inner radius above zero for a ring. |
| [`GEO_CONE`](#geo_cone) | Cone | None | A cone along Y with an optional base. |
| [`GEO_CAPSULE`](#geo_capsule) | Capsule | None | Set radius, cylindrical section length, hemisphere segments and radial segments. |
| [`GEO_ICOSPHERE`](#geo_icosphere) | Icosphere | None | Set radius and 0–6 subdivision levels. |
| [`GEO_SUPERELLIPSOID`](#geo_superellipsoid) | Superellipsoid | None | Set XYZ radii, latitude and longitude exponents and their segment counts. |

Copy uses zero-based instance numbers. Three instances with X step 2 have offsets 0, 2 and 4. The scale multiplier is raised to the instance number. Alignment, deformation and reflection affect the entire scene. Twist, Bend and Spherize add one subdivision before active deformation when a scene has at most 128 triangles. Increase source detail or add Subdivide for smoother bends.

Use the [GEO checklist](GEO-BUG-TESTER.md) for new graphs. P0 includes wiring, persistence and frame-accurate normal and Turbo export.

#### GEO_SWITCH

Selects one of the four geometry inputs by index. An empty input produces an empty scene.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Input index | `0` | `0…3`, step `1` |

#### GEO_COPY

Duplicates a scene with a translation, rotation, and scale step per instance.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Instances including original | `3` | `1…32`, step `1` |
| `1` | Translate X step | `1.5` | `-10…10`, step `0.01` |
| `2` | Translate Y step | `0` | `-10…10`, step `0.01` |
| `3` | Translate Z step | `0` | `-10…10`, step `0.01` |
| `4` | Rotate X step, ° | `0` | `-180…180`, step `1` |
| `5` | Rotate Y step, ° | `0` | `-180…180`, step `1` |
| `6` | Rotate Z step, ° | `0` | `-180…180`, step `1` |
| `7` | Scale multiplier | `1` | `0.01…3`, step `0.01` |

#### GEO_MIRROR

Reflects geometry across an axis-aligned plane and optionally keeps the original.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Axis | `0` | 0 = X, 1 = Y, 2 = Z |
| `1` | Plane coordinate | `0` | `-10…10`, step `0.01` |
| `2` | Keep original | `1` | 0 = Off, 1 = On |

#### GEO_ALIGN

Moves the bounds of a scene to the origin independently along each axis.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X alignment | `2` | 0 = Keep, 1 = Minimum to zero, 2 = Center to zero, 3 = Maximum to zero |
| `1` | Y alignment | `1` | 0 = Keep, 1 = Minimum to zero, 2 = Center to zero, 3 = Maximum to zero |
| `2` | Z alignment | `2` | 0 = Keep, 1 = Minimum to zero, 2 = Center to zero, 3 = Maximum to zero |

#### GEO_SUBDIVIDE

Splits each triangle into four per level without smoothing the surface.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Levels | `1` | `0…3`, step `1` |

#### GEO_WELD

Joins nearby vertices within each mesh and removes degenerate triangles.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Tolerance | `0.001` | `0…0.1`, step `0.001` |

#### GEO_FLAT_NORMALS

Sets one normal per triangle for faceted lighting.

This node has no `values` parameters.

#### GEO_REVERSE

Reverses triangle winding and flips the normals.

This node has no `values` parameters.

#### GEO_TRIANGLE_FILTER

Keeps a configurable fraction of triangles using a repeatable seed.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Keep fraction | `0.75` | `0…1`, step `0.01` |
| `1` | Seed | `0` | `-1000…1000`, step `1` |

#### GEO_TWIST

Twists the mesh around an axis across its length.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Angle, ° | `90` | `-720…720`, step `1` |
| `1` | Axis | `1` | 0 = X, 1 = Y, 2 = Z |

#### GEO_BEND

Bends the mesh along an arc with a configurable axis and angle.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Angle, ° | `45` | `-180…180`, step `1` |
| `1` | Axis | `1` | 0 = X, 1 = Y, 2 = Z |

#### GEO_TAPER

Varies the cross-section scale between the two ends of the mesh.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Start scale | `0.5` | `0…4`, step `0.01` |
| `1` | End scale | `1.5` | `0…4`, step `0.01` |
| `2` | Axis | `1` | 0 = X, 1 = Y, 2 = Z |

#### GEO_SHEAR

Skews the mesh by mixing each coordinate with the other axes.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | X from Y | `0.5` | `-4…4`, step `0.01` |
| `1` | X from Z | `0` | `-4…4`, step `0.01` |
| `2` | Y from X | `0` | `-4…4`, step `0.01` |
| `3` | Y from Z | `0` | `-4…4`, step `0.01` |
| `4` | Z from X | `0` | `-4…4`, step `0.01` |
| `5` | Z from Y | `0` | `-4…4`, step `0.01` |

#### GEO_SPHERIZE

Moves vertices toward a sphere around the center of the scene.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Amount | `0.5` | `0…1`, step `0.01` |
| `1` | Radius (0 = auto) | `0` | `0…10`, step `0.01` |

#### GEO_GRID

Creates a subdivided plane in XZ, ready for deformation.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Width X | `3` | `0.01…10`, step `0.01` |
| `1` | Depth Z | `3` | `0.01…10`, step `0.01` |
| `2` | Columns | `12` | `1…64`, step `1` |
| `3` | Rows | `12` | `1…64`, step `1` |

#### GEO_DISK

Creates a filled disk or an annulus in XZ.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Outer radius | `1` | `0.01…10`, step `0.01` |
| `1` | Inner radius | `0` | `0…10`, step `0.01` |
| `2` | Segments | `48` | `3…128`, step `1` |

#### GEO_CONE

Creates an upright cone with an optional base cap.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Radius | `0.75` | `0.01…10`, step `0.01` |
| `1` | Height Y | `1.8` | `0.01…10`, step `0.01` |
| `2` | Segments | `24` | `3…128`, step `1` |
| `3` | Base cap | `1` | 0 = Off, 1 = On |

#### GEO_CAPSULE

Creates a cylinder with two hemispherical ends.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Radius | `0.5` | `0.01…10`, step `0.01` |
| `1` | Cylinder height | `1.5` | `0…10`, step `0.01` |
| `2` | Hemisphere segments | `8` | `1…64`, step `1` |
| `3` | Radial segments | `24` | `3…128`, step `1` |

#### GEO_ICOSPHERE

Builds a sphere from an icosahedron with a configurable subdivision level.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Radius | `1` | `0.01…10`, step `0.01` |
| `1` | Subdivisions | `2` | `0…6`, step `1` |

#### GEO_SUPERELLIPSOID

Generates a rounded box, ellipsoid, or diamond-like mesh by changing two exponents.

| Index | Parameter | Default | UI range and step or enum values |
| ---: | --- | ---: | --- |
| `0` | Radius X | `1` | `0.01…10`, step `0.01` |
| `1` | Radius Y | `1` | `0.01…10`, step `0.01` |
| `2` | Radius Z | `1` | `0.01…10`, step `0.01` |
| `3` | Latitude exponent | `0.65` | `0.15…2`, step `0.01` |
| `4` | Longitude exponent | `0.65` | `0.15…2`, step `0.01` |
| `5` | Latitude segments | `24` | `2…128`, step `1` |
| `6` | Longitude segments | `36` | `3…128`, step `1` |
