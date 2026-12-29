# TouchSensor 1.67

[Русский](README.md) · **English**

TouchSensor is a node-based Android editor for video, images, 3D geometry, audio, and control signals. Build visual effects by connecting nodes, drive parameters with expressions, save editable JSON projects, and write custom GLSL effects.

**[GitHub Releases](https://github.com/chlenbubeks/TouchSensor/releases)** · **[Node and project guide](SKILL.md)**

The app defaults to English. To switch to Russian, go to **Settings → App settings → Language → Русский**. The language setting preserves your projects, node names, and expressions.

In the **+** menu, tap **?** next to a node to see what it does. Tap its name to add it to the graph.

Open **Settings → Credits** to see who made TouchSensor.

Home, the Nodes editor, and its tool panels share light and dark themes. Node labels use distinct colors for TOP, MATH, AUDIO, and GEO.

## Preview in 1.67

In **Timeline** and **Cut Edit**, tap **Auto** near the project name. Choose full resolution, 1/2, 1/3, 1/4 or 1/8. Each option shows its pixel dimensions. For a 1920 × 1080 project, try **1/4** (480 × 270), then **1/2** (960 × 540). The viewer keeps the same framing. Project FPS and export dimensions stay unchanged.

- **Auto-cache when idle** is on by default. The editor prepares composited frames with effects from the playhead to the end, then wraps to the start. An active A–B loop has priority. A green line above the tracks marks prepared ranges. The top button shows progress for the whole project.
- Tap **▶** for immediate playback. **Hold ▶** or choose **Cache & play** to prepare the whole timeline or the active A–B loop first. Playback starts at the playhead when it is inside the range.
- Background work pauses during playback and export. Edits, resolution changes and newly loaded audio invalidate stale frames. Closing the editor releases the temporary cache.
- The default cache budget is 512 MB. Choose from 128 MB to 2 GB. If space runs out, prepared ranges remain available. Lower the resolution or increase the budget and retry. **Clear** also turns auto-cache off. Larger previews use compressed JPEG frames. The viewer may cap resolution on devices with limited memory.
- In **Nodes → Preview → Output resolution**, choose a project fraction or a fixed width. The graph output stays live, with a maximum long edge of 1920 pixels.

## Beats in 1.66

In Cut Edit, open **Beats**. In Timeline, select an audio clip or open **Markers**. Extract the audio track first if the music is part of a video.

- **Auto beats** analyzes the selected clip on the device. Review the markers on the waveform and choose **Apply**. Close the window to cancel without changing the project.
- Select **Adjust**. **Pulse** follows the main beat. Use **Accents** with a shorter minimum gap for fills and offbeats. Both modes read stereo samples and analyze 16 frequency bands. **Quick** uses cached levels from three bands. The BPM estimate refers to the original audio before retiming. Music with a loose tempo may yield individual attacks without a reliable BPM.
- **Tap 3·2·1** plays the chosen track solo from the playhead or from the beginning of the clip if the cursor is outside. Wait for the countdown, then tap **TAP** in time. **Undo tap** removes the last hit. Press **Stop**, shift the take by whole frames if needed, then **Apply**. Close to discard. A saved take is a single undo step.
- Drag a marker on the waveform or by its icon along the bottom of the ruler. Hold it to enter a frame number, nudge by one frame, change its name or color, or delete it. Edited beats retain their audio anchors on subsequent scans.

## Templates and gallery in 1.65

Open **Examples → Match Cut**. Pick a shot, then choose a file from Recent or a folder. For video and audio, set **In** and **Out**, for example `01:04` and `01:08`. Drag either end or the entire interval, or enter seconds directly. Preview with ▶ and tap **Use range**. A still goes straight into its slot. If Android cannot preview a format, try using the whole file.

- In **Projects**, choose **⋯ → Use as template** to make a copy with empty media slots. The original stays intact. The editor offers to add media to a blank project and to replace missing files on load. Skip or return later via **Template media** in Nodes or **Check template media** in Timeline settings.
- Timeline preserves the duration of a slot. If the selected span differs, the editor shows the fitted rate, from 0.05× to 16×. Four seconds of source fit a two-second slot at 2×. Changing the source span replaces a speed curve with a fixed rate. Normal imports through **+** skip the range step.
- Nodes uses Movie File In trim parameters. A trimmed Audio File In creates a local stereo WAV in archive storage. Manage copies under Settings.
- The gallery requests access when selecting media. Android 14 and later support limited photo and video access. **Files** opens the system picker. Keep access to the originals for later previews and exports. Pack the project with its media for another device.
- Search project names and card metadata. Star frequently used nodes. Use the magnifier in the Timeline dock to search tools. Tap the active Cut Edit tab again to fold or unfold its shelf.

## Preview and export in 1.64

Leave **Parallel video export** enabled in Timeline and Cut Edit. In **Auto**, compatible H.264 and H.265 videos use sequential decoding. Each requested presentation time is checked against the file index. A missing sample triggers indexed system decoding. Select the Android-only decoder in the engine settings to compare the paths on a device.

A–B replay reuses rendered pictures within the shared frame cache budget. Switching the cache off disables this reuse. Timeline evaluates active layers and Nodes retains static graph branches. Stills, freezes and repeated slow-motion frames can share a texture across timestamps when every visible layer stays constant. Project size, frame rate, duration and selected bitrate stay in effect.

## Clip speed in 1.63

Select a video or audio clip and open **Speed**. In Cut Edit, tap **1×, 2×, 3× or 4×** at the start of the Speed tab. Try **0.5×** for slow motion. Choose **Custom** for rates from **0.05× to 16×**. Both `1.25` and `1,25` work.

At 3×, a nine-second shot lasts three seconds. Later clips on that track move six seconds earlier. The original source range is preserved. Choose **1×** for normal speed, or **Undo** to recover a previous speed curve.

A single aligned audio clip from the same file follows the video by default. Switch off **Include audio** in the speed panel to edit video alone. Changing audio speed also changes pitch. Independent music on other tracks stays in place.

## Cut Edit in 1.63

Open **Projects → Examples → Pulse Cut · Cut Edit** for eight seconds of cuts and camera hits. The [Pulse Cut archive](examples/pulse-cut.touchsensor.zip) includes the footage and a 16-hit test track. [Sunset Line](examples/sunset-line.touchsensor.zip) is a second, silent example.

In Timeline, turn the phone upright or tap **Rotate**. Turn it sideways or use the rotation icon at the top to go back. Editor settings include an auto-rotation switch. Selection and history carry over. Choose an aspect ratio such as **9:16** to resize the video itself.

1. **Clip** — Drag the strip under the fixed playhead. Pinch to zoom. Tap a clip and drag its handles to trim. Hold the clip for quick actions. Tap **Move** and drag a clip to an empty slot. Tap a colored strip on the selected clip to edit that effect. Try a freeze, a short repeated fragment or reverse. Ripple edits move later clips on the same track.
2. **Beats** — Add an audio track, then tap **Auto beats** or mark beats by tapping during playback. Select a picture clip. Choose **Auto cut** to split it or **Beat FX** to animate an effect. Check the count and spacing before applying. One Undo reverses the batch.
3. **FX** — Choose from 42 Impact FX styles in seven collections. Hold a card to pin it to ★. Tap a thumbnail to put a hit at the playhead. Open **FX stack** to edit its strength, duration, curve and timing. For supported styles, place the effect center directly on the preview.
   **Combos** offers 19 starting points including Jugg, Jerk and Drag. For example, Impact frame layers Punch in, Ink hit and Speed lines. Each layer is editable separately. Choose **Beats → Beat FX → Apply to** to target a clip, the whole edit or the current A–B preview loop. A sequence or range gets a single adjustment layer above the clips.
4. **Speed** and **Joins** — Try ten speed curves that preserve the cut points. Twelve new transitions bring the total to 20 editable transition graphs. Place two clips together on one video track, then choose a transition near their cut.
5. **Preview** — Hold Loop to set A and B, including the frame at B. Tap the picture to play or pause. Double-tap for full screen. The loop affects preview only. Use the aspect-ratio button and **Fill → Reframe on preview** to follow a subject with keyframes. Use standard SDR export for animated crops and Impact FX.
6. **Beats → Track** — Select the music. Tap on the waveform to mark a beat, drag a marker to move it or hold to edit it. During playback use the orange beat key. In **Detection** select the band, sensitivity and interval. Choose **Beat shake** and a style for hits across the edit. In FX, **Here** selects a different target or timing.
7. **Speed → Twixtor** — Detect existing shot boundaries in a pre-rendered slow-motion pack. Review and nudge cuts before adding markers or splitting the clip. Optionally scan just the A–B loop. Edits preserve the original media.
8. **Clip → Layers** — Select several assets to stack them, lift a copy or create an adjustment layer. Use **Jump to layer** to navigate long stacks. Practical playback capacity depends on available memory, effects and decoding hardware.
9. **Performance** — Adaptive preview changes resolution only while playing. Pause to check the selected detail level. Parallel video export overlaps decode with processing when supported. Keep the same output dimensions, FPS, bitrate and codec when comparing exports.

## Try version 1.6

[Hands-on guide](docs/Guide-1.6.en.md) · [Build the offline HTML guide](tools/guide/README.md) · [JSON node catalog](docs/nodes.json) · [Host tests](tools/export-check/README.md) · [Engine details](ENGINE.md)

Open **Projects → Examples → North Ridge · Timeline**. Edit the [elevation table](docs/north-ridge.csv), then open the clip graph and load it into `Ascent`. The chart will follow your route. Edit the mountain scene in **First Light** or the animated overlay in **Ridge Line**. These are three of six new editable examples.

![North Ridge project with a live elevation plot over a mountain flyover](docs/north-ridge.png)

- **Controls.** Map an XY pad to several parameters, record a gesture and punch in one bar. Mark 4/4 tempo sections with quarter or eighth note snapping. Tap a wire to view its signal history or alpha.
- **Editing.** Match a source frame to a beat on a speed curve. Parent layers and link effect graphs while keeping independent strengths. Use planar tracking, stabilization, mesh warps, per-letter animation and motion blur.
- **Audio and scenes.** Define frequency bands and mix track groups with voice ducking. Import a static textured GLB model, transform objects with a field and bind the camera to phone tilt.
- **Files.** Pack a project together with its media, LUTs and plugin definitions into one ZIP. CSV and JSON tables travel in the project itself.
- **Delivery.** Choose a writable export folder. **More export options** offers resumable MP4, a queue with independent 9:16 / 1:1 / 16:9 framing, transparent PNG sequences and a dedicated HDR workflow. Keeping HDR requires compatible BT.2020 source material, supported effects and a device with HEVC Main 10 HDR editing on Android 13 or later. See [the full conditions](docs/Guide-1.6.en.md#before-exporting).

## Rendering engine in 1.5

Open **Settings → Rendering engine** to choose **Auto**, **High precision · Vulkan FP16** or **Compatibility · CPU**. Tap **Compare CPU and Vulkan** for a local timing and pixel check. Start with [Chroma Drift](examples/chroma-drift.touchsensor.json) under **Projects → Examples**. This self-contained graph animates Noise, two palettes, Lookup, Composite, edges and color with an LFO.

- Compatible Nodes and Timeline runs stay on the GPU between operations. Auto keeps the existing 8-bit math for eligible opaque inputs. FP16 preserves fractional colors in working textures. SDR output is still 8-bit.
- C++ handles eligible blur, curves and 3D LUT work. A bounded seek cache reduces repeated decoding. Full-frame crops retain more of the source's short axis before scaling.
- Local FFmpeg readers support additional footage including ProRes, DNxHR and FFV1. Timeline keeps both stereo channels in the waveform analysis, monitor and exported mix. Reopening audio projects builds a fresh stereo cache.
- **Direct GPU export · beta** is off by default. For matching single-source SDR Nodes projects it can feed the encoder through Android surfaces. Complex graphs and Timeline use the standard export route.

The [engine guide](ENGINE.md) lists compatible effects, limits, native build commands, tests and third-party licenses. The APK and corresponding source include four Android ABIs. Existing JSON projects and node names remain compatible.

## Timeline fixes in 1.41

- Splitting a clip preserves the phase of its entrance and exit, including short pieces, multiple cuts and trails.
- Keyframed sliders, values and the curve playhead follow a seek. Pasting keys from a trimmed clip preserves the two visible endpoint values.
- Newly saved graphics remember their source FPS. A two-second template saved at 30 FPS spans 120 frames at 60 FPS. Older templates without a source FPS keep their frame count.
- Entering a clip length and dragging its right edge now use the same source range for reversed video and audio. Beat markers and audio bindings pick up short peaks within each frame.
- The preview worker parses the project snapshot off the UI thread. The paused monitor discards stale frames after a seek.

[Android and JVM checks](tools/export-check/README.md) include short square MP4 exports with and without audio.

## Motion design in 1.4

Open **Projects → Examples → Motion Lab** for twelve editable scenes in 24 seconds. Jump to the markers to see animated waves inside FLOW, a neon line drawing and rotating 3D shapes. Load the [portable example](examples/motion-lab.touchsensor.json) using **Open project JSON**. Motion Lab needs no external files.

1. In Timeline, choose **Scenes** or **＋ → Motion scenes**. There are 24 designs across Titles, Worlds, Overlays, and Audio & data. Tap the plus sign on a card for a four-second insert. Tap the artwork to customize both lines of text, palette, background, duration and placement. If the timeline already has a picture layer, the background starts off.
2. Every element has a separate track. **Scene layers** lets you select or detach one layer, or move all layers to the playhead if their lanes are free. Immediately after insertion, one Undo removes the entire scene.
3. To keep your own design, choose **Scenes → My scenes → Save layers at playhead** and select whole graphics and solid clips. When reused in another Timeline project, the scene adapts to the destination FPS. Bundles include motion, blend modes and track mattes between selected layers. Media, effect stacks, node graphs, transitions and painted clip masks stay in the original edit. Presets are local to the device.
4. **Graphics** now includes 112 designs. The 80 additions cover kinetic text, particles, backgrounds, symbols, instruments, audio visualizers, drawn lines, charts, captions and projected 3D. Search in English or Russian and long-press a card to mark a favorite. Charts accept 2 to 24 space-separated values. Audio graphics respond to bass, mid and high bands on audible tracks.
5. In **Motion → Path**, draw a path or use one of 16 presets. **Edit points** supports dragging, inserting and removing points, smoothing and closing contours. **Create stroke layer** draws an independent copy of the path using any of eight brushes. To move another clip along a line, choose **Use a drawn line as path** on that clip.
6. Try 24 motion loops, animated in/out cards, 26 key interpolation options and two-axis Bézier handles. Use **Motion presets** to save motion, keyframes and audio bindings or copy them from another clip. Timing adapts to the new duration.
7. To fill text with a video, put a title on another track at the same time. On the video, open **Blend & track matte** and choose the title track. Alpha, luma and their inverses are available. The artwork mask is hidden during the overlap. There are twelve blend modes in addition to normal compositing.

[Project authoring guide](SKILL.md) · [Russian edition](SKILL.ru.md) · [Device checklist in Russian](tools/export-check/PHONE-CHECKS.md) · [Host checks and gallery generation](tools/export-check/README.md)

## Motion graphics in 1.3

Open **Projects → Examples → Kinetic**. [Kinetic](examples/kinetic.touchsensor.json) has six editable shots in 12 seconds. The third marker shows a path with a trailing arrow. The fifth uses one rectangle to make a rotating ring of 24 ticks. No media downloads are needed.

1. Tap **Graphics** or **＋ → Motion graphics**. Tap a thumbnail to place a four-second transparent clip above overlapping footage at the playhead. The editor seeks ahead to preview the result. Tap **Play from start** to replay it or **＋ Layer at same start** to align the next graphic.
2. Browse 32 templates across **Titles**, **Shapes**, **Patterns** and **Data**. Animate letters or words, draw an arrow or a ring, create sparkles and sound bars, or make a lower third, countdown, gauge or callout.
3. Select **Edit graphic** to set typography, shape, color, timing and easing. **Repeater** arranges 2–24 copies in a row, grid, ring or spiral with staggered starts, rotation and scale. Use **Save as template** to reuse a layer under **Graphics → Saved**. Hold a saved card to remove it.
4. Open **Motion → Position** for video, photos or graphics. Drag with one finger. Pinch or twist with two. Enable guides and **Auto key** for gesture edits at the playhead. Open **Path** and draw a route or start with an arc, circle or figure eight. Set tangent rotation and repeat mode.
5. Choose from 17 entrance and exit styles and 12 motion loops. Adjust the pivot, stretch each axis independently or add up to eight copies of the current image at earlier positions. More copies can increase render time.

## Timeline in 1.2

Open **Projects → Examples → Focus Lab** for [six generated shots](examples/focus-lab.touchsensor.json) with 14 effects and six markers. No external files are needed.

The library now contains 100 presets. The 36 additions appear first under **Effects**.

| Category | Tools |
| --- | --- |
| Region | Blur, mosaic, opaque cover, spotlight, magnifier, background defocus, outline and selective color. |
| Repair | Auto levels and white balance, shadow and highlight controls, luma and chroma denoise, hue isolation and replacement. |
| Blur | Directional, zoom, spin and tilt-shift effects. |
| Framing | Portrait backdrop, rounded corners, photo border, picture in picture, cinema bars and caption shade. Use an upper track to reveal video behind the inset. |
| Camera | Handheld, impact, push-in, pan and bass-driven zoom. Add an audible music track for reactive zoom. |

**To cover a moving detail**, select **Redaction bar → Position on frame**, tap its center and drag the orange handle. On video, choose **Pick a detail**, tap a high-contrast feature and use **Track forward**. Tracking follows translation only. Placement is manual. For opaque cover, leave strength and opacity at 100%, cover a generous area and inspect every frame including transitions before sharing.

Each new preset has quick controls and **All node settings**. Moving a slider with an existing animation edits the key at the playhead. Copied effects and presets saved in 1.2 adapt their key timing to the destination clip.

### Timeline basics

Start with **Projects → Examples → Signal Bloom**. The [sample](examples/signal-bloom.touchsensor.json) generates all 486 frames of nine clips and eight new transitions without external files. Tap the badge at a cut to edit its transition graph.

In **Effects**, search by name, browse categories or star your favorites. Press and hold a tile to preview it on the current frame. Release to return to the original view. Tap to apply.

Tracks show source thumbnails and waveforms. Tap a track icon to hide video or mute sound for both playback and export. Drag a trimmed edge back to recover frames. Snapping includes beat markers. The editor remembers panel sizes and History describes saved changes.

Choose **Projects → Timeline** for a multitrack edit or **Nodes** for a standalone graph. **New montage** still builds a Montage TOP graph. Open **Projects → Examples → Tidal Shift** to explore a [six-second animation](examples/tidal-shift.touchsensor.json) with three generated clips, two node transitions and an adjustment layer. No media files are needed.

1. Set the dimensions and frame rate. Tap **＋** to add video, a photo, a graphic, a solid or audio. The last clip determines the duration. Video starts silent. Choose **Extract audio** or add an audio track from a music or video file. Select the audio clip and tap **Auto beats** to place or update beat markers for that clip.
2. Drag clips between tracks, trim the edges or hold for quick edits. Pinch to zoom, drag dividers to resize panels and double-tap the monitor for full screen. Enable snapping under **Settings** if needed. Use **Marker** to add a colored marker.
3. Place two clips next to each other on one video track. Select the second, open **Transition → Nodes · A → B**, scrub the blend, add a TOP and adjust its values. **Clip nodes** opens the graph for one clip. An adjustment layer processes the tracks below it.
4. Tap one of 100 effect thumbnails, adjust strength, edit its graph, drag to reorder, copy or save a preset. Cost labels are estimates. **Color** offers four primary wheels, five-point RGB curves, selective grading, 3D `.cube` LUTs and three scopes. Draw a mask and select a high-contrast point to track translation forward. Rotation and scale are not tracked.
5. Set motion presets for the start and end of each clip. Use **Keys** to add and move keys, choose interpolation and paste curves fitted to another clip. Orange Bézier handles set the slope. Use **Audio** for bass, midrange or treble modulation with adjustable gain.
6. **Settings → Proxy** caches preview frames on demand at a long edge of 360, 540 or 720 pixels, or turns proxies off. Background MP4 export uses the originals, AVC or HEVC on supported devices, and a 44.1 kHz stereo mix. Tap the progress in the top bar for a rendered frame or cancellation.
7. **History** keeps up to 40 saved states per project including the current one. Use the home project menu to save readable JSON. Media and LUTs stay on the device. Relink files and import LUTs again after moving the project to another phone.

The dark Timeline editor offers 65 TOPs and two MATH nodes to add to clip graphs. Version 1.6 supports speed curves, a group mixer and one queue for three aspect ratios of the same edit.

## Montage in 0.9

Choose **Projects → New montage** and pick one to six MP4, MOV, JPEG or PNG files. TouchSensor builds a connected project containing the sources, a Montage TOP and an output. Keep the originals available. The graph stores file references. The first source sets the aspect ratio, with even dimensions and a maximum long edge of 1920 pixels. New montages start at 30 FPS. Video lengths come from metadata and each still starts at three seconds.

Open **Projects → Examples → Prism Cut** for a built-in, eight-second sequence with no external media. Tap Play to watch it.

1. Scrub the two-lane strip or tap the frame counter to jump. Use −1 and +1 for single frames. Expand the monitor to inspect transitions.
2. Choose **Split**, **Set in** or **Set out** at the playhead. Edit the clip duration, source offset and playback speed. Zero freezes the source. **Reverse this clip** plays the selected range backwards.
3. Use **+ Clip** to insert after the selection. Reuse a source, reorder clips or select a different branch. Choose the outgoing transition on the earlier clip. Hatching marks the overlap. Transitions include a straight cut, dissolve, dip to black, flash, two wipes, push and iris.
4. Review **Match project length to montage**. Turning it off keeps the existing export length. **Apply** commits the edit and any matched duration as one undo step.
5. Connect an **Audio File In → Audio Out** route for a separate soundtrack. Montage only sequences pictures. It does not automatically cut audio from source movies.

In any existing graph, use **+ → TOP → Montage → Edit montage**. Connect any TOP branches to A–F, including Render 3D or effect chains. Tapping a clip's source selects a compatible node and can wire it automatically. Connect Montage to more effects or send it to the output, then use **Menu → Export video**.

## What changed in 0.8.9

- Projects appear above the examples. Home, the editor, pickers, confirmation cards and Credits share a new design. Turn off transitions in **Settings → App settings → Interface animations**.
- Search for a node in **+** and tap **?** to expand its description directly below its name. Tap again to collapse it. **Delete** is the first action under each node inspector title. Use Undo to restore a deleted node.
- Open **Settings → Export folder** and grant access to a writable folder. The choice applies to all projects on this device. Each MP4 export or live recording gets a new file named after the output node and a timestamp. Recording names also include `-rec-`.
- Revisit **Export folder** to select **Change folder** or **Ask each time**. If the folder is temporarily unavailable, pick a file for that save. Revoking the permission clears the preference on the next save. Project and plugin JSON files still use individual file pickers.

## Features

TouchSensor includes 162 node types. You can edit two node inspectors at once, preview the graph on node cards and in a dedicated output window, scrub the timeline by frame, and undo graph changes.

| Category | Includes |
| --- | --- |
| TOP · 104 types | Impact FX, Data View, Region FX, Image Balance, Detail Repair, Hue Range, Lens Blur, Picture Frame, Frame Matte, Camera Move, Montage, image and video I/O, Render 3D, depth and projection, particles, shapes and patterns, transforms and compositing, filters, masks, frame history, and GLSL. |
| MATH · 19 types | XY Pad, Table, Gyroscope, Constant, Null, Math, Range, LFO, Clamp, Quantize, Logic, Compare, Trig, Mix, Random, Timeline, Animation, Beat, and Step Sequencer. |
| AUDIO · 8 types | Audio Band, file and microphone input, analysis, pass-through channels, counting, LFOs, and audio output. |
| GEO · 31 types | GLB, Field, primitives, scene switching and duplication, mirroring and alignment, mesh edits, and deformations. |

MATH and AUDIO nodes can drive image and geometry parameters. For example, `0.8 + 0.18 * Wave.chan1` varies scale with an LFO, and `min(30, Analysis.rms * 45)` links rotation to audio level. Each binding has its own gain and offset.

### Rhythm and particles in 0.8.8

Open **Projects → Examples → Pulse Garden · particles** to create a copy of the [example](examples/pulse-garden.touchsensor.json). Toggle a few pads on **Steps1**. The outer vortex follows your pattern while the gold center keeps its own rhythm.

- **MATH → Beat** generates six signals from the project clock. Enter BPM or tap the tempo. Use `Beat1.accent` for a flash and `Beat1.phase` for a repeating ramp.
- **MATH → Step Sequencer** plays up to 16 levels. Tap a pad to toggle it, hold it to enter a precise value or binding, then try swing, transitions and playback directions.
- **TOP → Particles** paints dots and curved trails with alpha. Start from Vortex, Fireworks, Snow or Fountain. Use a MATH or AUDIO input to control brightness and size.
- **Duplicate node** at the bottom of the inspector copies incoming connections, settings, bindings and keys into an independent branch. The original keeps its downstream connections. One Undo removes the copy.

Build your own graph with **Beat → Step Sequencer → Particles → Output**. These control signals are silent. Route **Audio File In → Audio Out** separately for sound. The example uses no external media.

### Keyframe animation in 0.8.7

Open **Projects → Examples → Orbit · keyframes** to create a copy of [Orbit](examples/keyframe-orbit.touchsensor.json). This four-second scene needs no media files. Open **Tilt → Edit keyframes**, drag the highest diamond and watch the ring change its angle in the output thumbnail. Enable node previews to see it.

1. Pick an unbound parameter such as Transform's scale. Tap **ƒ → Animate with keys**. TouchSensor creates an Animation node and keys the current value at the playhead.
2. Tap an empty spot on the graph, tap **Value** and enter a new number. Press **▶** to play. Drag a diamond to adjust its timing and value, or tap the numbers for precise changes.
3. Select the key at the start of a segment to choose Linear, Ease in/out, Ease in, Ease out, Auto spline or Hold. Close the editor to undo and redo changes.

Use **+ → MATH → Animation** for a standalone curve. Bind its `chan1` to several parameters, or connect a MATH or AUDIO signal to control the position on the curve. The [JSON guide](SKILL.md#math_animation) covers input units and looping options.

### Export improvements in 0.8.6

- Optimized and Turbo exports skip hidden blend branches when the output size is known. Compatible adjacent filters share an intermediate buffer.
- Faster opaque box blur and fisheye projection. Simple effect chains can reuse the previous picture when the decoder returns the same source frame. Project timing and frame count stay intact.
- Compatible MP4 and MOV clips up to UHD can use indexed access. On small heaps the reader can request scaled frames at validated timestamps. Logcat reports export timings under `TouchSensorExport`.
- [Host checks and two comparison projects](tools/export-check/README.md).

### Fixes in 0.8.5

Subtract and Difference preserve expected coverage. Bypass in Switch and Composite passes through the first input. CHOP to uses the channels exposed by the connected signal. Depth honors the near and far clipping planes. Node previews follow the project's aspect ratio. Returning a slider to its initial value removes the redundant Undo step. Video Stream In reconnects after repeated MJPEG interruptions when frames arrive between interruptions.

### New TOPs in 0.8.4

The 35 new TOPs include channel math, tone mapping, dedicated blend modes, image filters, normal maps, depth, a luminance spectrum, and conversion between panoramas and cubemaps. CHOP to turns a MATH or AUDIO signal into a texture. GLSL Multi accepts up to eight texture inputs.

Video Stream In accepts MJPEG or a periodically refreshed JPEG over HTTP(S). Video Stream Out serves an MJPEG stream on the same phone while the editor is visible. Web Render turns an HTTPS page into a texture. Screen Grab captures a single frame with Android permission, and Movie File Out opens MP4 export for the connected branch. NDI In and NDI Out require a compatible NDI runtime and are pending.

Find the exact parameter slots, port types, and limits in the [new TOP catalog](SKILL.md#top--additions-in-084).

## Quick start

1. Install the APK on a phone running Android 7.0 or later.
2. Open **Projects**, create a project, and set the resolution, frame rate, and duration.
3. Tap **+**, add `Movie File In`, `Transform`, and `Output`, and choose a video in the first node. Connect them in that order.
4. Open the `Output` inspector and tap **Show in output**. Change the scale or rotation in `Transform`. Preview settings let you set separate render resolutions and frame-rate limits for node cards and the output window.

To hear a soundtrack, choose the media file in `Audio File In` and connect it to `Audio Out`. To drive a parameter with sound, connect the same source to `Audio Analyze` and select a channel such as `rms`, `peak`, or a frequency band via the parameter’s **ƒ** button. `Movie File In` provides the picture. `Audio File In` can read a separate audio file or a track from a supported video file.

For a 3D project, connect **Box GEO → Transform 3D GEO → Render 3D TOP → Output**. Render 3D offers perspective and orthographic cameras, shaded and wireframe views, a directional light, and a transparent or colored background. The resulting texture can go through TOP effects or to MP4 export.

Version 0.8.1 fixes depth ordering, thumbnails after seeking, and expression persistence when nodes are renamed. Typing a search query finds nodes across categories.

## Projects and GLSL plugins

Save projects as `.touchsensor.json` from the project menu. You can edit the UTF-8 file or generate it in a script and import it through **Projects → Open project JSON…**. It stores resolution, frame rate, duration, node positions, wires, values, and expressions.

- The outer format is `TouchSensorProject`, currently version `2`. Each entry in `graph.nodes` has an `id` and a node type from the [catalog](SKILL.md#8-node-and-parameter-catalog).
- Wires in `graph.connections` use `from`, `to`, and the zero-based `input` port. Expressions refer to node names. Wires refer to node IDs.
- Media is referenced by Android file links. You may need to select the media again on another device.

### Examples

- [Prism Cut](examples/prism-cut.touchsensor.json) combines four clips, three animated TOP branches and three transitions in 240 frames.

- [Gradient and circle](examples/gradient-composite.touchsensor.json) demonstrates image compositing.
- [LFO-driven transform](examples/audio-reactive-touchsensor.touchsensor.json) demonstrates parameter bindings and runs without external media.
- [Geometry Studio](examples/geometry-scene.touchsensor.json) combines a rotating torus, a sphere, and a plane, with no external media. In **Projects**, choose **Save 3D sample JSON…**, then open that file using **Open project JSON…**.
- [Luma Tint](examples/luma-tint.plugin.json) is a GLSL plugin that tints by luminance while preserving alpha. Import the JSON from the **Plugins** tab.

The **Plugins** tab includes templates for a generator, a one-input effect, and a two-input mixer. The JSON manifest defines ports and parameters, and the shader receives parameter values as uniforms. [SKILL.md](SKILL.md) covers the project and plugin formats, node parameters, and how to add a Java node.

## Export, recording, and screen output

- **MP4 export** renders the project timeline at the chosen resolution, frame rate, and duration. You can select H.264 or H.265, set a bitrate, and include audio. Codec support depends on the device.
- The result fills the export canvas with a centered crop when aspect ratios differ. A wide source in a 1080×1080 project fills the square file. Any background or padding you compose in the graph stays part of the image.
- **Turbo export** enables optimized processing, pauses the editor's output preview, and reduces the frequency and size of export thumbnails. The export frame counter and time estimate stay live. Project resolution, frame rate, duration, codec, and audio settings are preserved.
- **Optimized export** reuses static parts of the graph and reduces repeated reads when the source format supports it. Both optimization and pausing node-card previews are enabled by default. The export panel shows the current frame, latest preview, and estimated time remaining as the app measures render or file-write speed. The background notification includes the estimate and offers cancellation when notifications are allowed.
- **Live output recording** saves the preview between **Start** and **Stop**. It supports graphs that use a camera, microphone, or `Screen In`. Recording has independent resolution and frame-rate settings. Its MP4 audio track comes from the active file-based audio route.

`Screen In` captures the display after you approve Android’s capture prompt. `Screen Out` draws a touch-through overlay on Android 8.0 or later after you grant permission to display over other apps. The inspector’s opacity slider updates the active overlay.

For `Screen In → effect → Screen Out`, a live overlay uses **single-app capture** on compatible Android versions. Start it in the `Screen Out` inspector. On Android 14 QPR2 through Android 16, open the selected app, return briefly to TouchSensor, then reopen the selected app so TouchSensor can verify the capture scope. To process a frame of the **whole display**, choose **Show processed screenshot**. You have three seconds after approval to open the desired screen. Some protected windows block capture or overlays. Stop the session from the inspector, menu, or notification. [Android screen capture documentation](https://developer.android.com/media/grow/media-projection)

## Build from source

The project uses Java 17, Android Gradle Plugin 8.8.2, Gradle Wrapper 8.11.1, and AndroidX Media3. Open the repository root in Android Studio, select JDK 17 for Gradle, and install Android SDK Platform 35 and Build-Tools 35.0.0. For a command-line build, point `ANDROID_HOME` to the SDK. Gradle downloads dependencies on its first run.

Linux and macOS

```sh
./gradlew assembleDebug lintDebug
```

Windows PowerShell

```powershell
.\gradlew.bat assembleDebug lintDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. A physical phone is needed to verify device-specific camera, capture, and overlay behavior.

## Source layout

The app’s Java code is under [`app/src/main/java/com/nodeframe/mobile/`](app/src/main/java/com/nodeframe/mobile/).

| Subsystem | Main classes |
| --- | --- |
| Editor, projects, and history | `MainActivity`, `GraphEditor`, `GraphDocument`, `ProjectStore`, `TextProject`, `GraphHistory` |
| Timeline and Cut Edit | `TimelineActivity`, `TimelineStrip`, `TimelineRenderer`, `CutWorkspace`, `CutDeck`, `CutOps`, `CutCue`, `ImpactRaster` |
| Graph rendering and bindings | `TopProgram`, `TopRaster`, `TopGlEffects`, `ValueSignals`, `ChannelExpression` |
| TOP operators | `TopColorOperators`, `TopFilterOperators`, `TopSpatialOperators`, `TopProjectionOperators`, `TopSignalTexture` |
| 3D geometry | `GeoScene`, `GeoRenderer` |
| Preview and MP4 | `VideoPreview`, `NodePreviews`, `VideoExporter`, `AdvancedExport`, `ExportService`, `LiveRecording` |
| Plugins | `NodePlugin`, `PluginStore`, `TopShader` |
| Capture, overlay, and network video | `LiveInputs`, `ScreenFrames`, `ScreenStillFrames`, `ScreenSessionService`, `TopHttpSources`, `TopMjpegOutput` |

## License

The TouchSensor source code is available under the [MIT License](LICENSE). Third-party dependencies retain their own licenses, including [FFmpeg under LGPL 2.1 or later](app/src/main/assets/licenses/NOTICE.txt).
