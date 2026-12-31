# TouchSensor 1.7 · Python API 1

[Руководство на русском](Python.ru.md) · [All twelve templates](../assets/templates) · [Catalog](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/docs/nodes.json)

## Start with a working project

Open **Projects → Examples → Python · Phase**. The Python node drives rotation of seven cubes. Open the inspector, tap **Python / Bake**, then **Test**. Move the frequency control and test again. **Live** replaces saved samples and evaluates the formula as the frame changes. **Bake** records six channels for the project duration. The project can then play without running the code.

For a clip, open **Python · Pulse**, select the PULSE title and open **Nodes**. Edit its Python node, then apply the graph. For a macro, return to Timeline or Cut Edit and choose **⋯ → Scripting · Python**. In Nodes use **☰ → Scripting · Python**. Try **auto zoom** on a selected visual clip with beat markers. Test inspects a copy at the playhead. Apply commits the complete edit as one undo step. Play the result to see edits on other frames.

## Editor and files

- Tap a script name to read it or the triangle to test it. Search names, star favorites and start a blank script with **New**.
- **Save** stores the source in My scripts on this device. **Attach** stores a named copy in the project. Attaching another script with the same name replaces it. Opening an attachment does not run it.
- **↓ .py** opens UTF-8 source. **↑ .py** saves the current text. Set desired initial control values in the declarations. **View** changes the preview split. A− and A+ change the font. The console shows output, errors and total call time including the service.
- MicroPython 1.29.0 includes math and json. Filesystem, sockets, Android objects, pip, external imports and native extensions are unavailable. Use TOP and GLSL for pixel processing.
- Review imported code before allowing it. Authorization follows the exact text until the app process ends. Edited code needs a fresh decision. The built-in default waveform is always available. Revoke removes the current authorization. A locked Live node sends zeros and blocks an export that needs its signal. A saved Bake plays without permission.

## Frame operator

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

## Graph actions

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

## Timeline and Cut Edit actions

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

## Limits and troubleshooting

The isolated service has a 4 MiB VM heap, 64 KiB UTF-8 script limit and 256 KiB input packet. Each frame call has a 120 ms execution budget. Actions have 2.2 seconds. A watchdog can restart the worker. Output text is capped at 16 KiB. A macro accepts up to 2,048 edits, 128 created nodes and 256 grouped effects. A project accepts up to 32 attached scripts. A graph accepts up to 600,000 total sampled frames and manual Bake checks the serialized graph size. Shorten the range if it is too large.

The memory budget applies to Python objects. Video frames stay in the renderer. A failed action discards its edits. Check the selected line and Test after correcting the source. For a shared project include the baked samples or tell the recipient which Live nodes need review.
