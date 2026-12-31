# TouchSensor 1.71.5 · Hands-on guide

[Русский](Guide-1.6.ru.md) · [Node and JSON reference](../SKILL.md) · [Host checks](../tools/export-check/README.md)

The app opens in English. You can change the language under **Settings → App settings**. Back up important work with **Pack with media…**. Installing over a previous Android build requires a matching signing certificate. Save copies outside the app before uninstalling it.

For portrait editing, open [Pulse Cut](../examples/pulse-cut.touchsensor.zip) and follow the [Cut Edit steps](#cut-edit--portrait-workflow).

## A quick first edit

Go to **Projects → Examples → North Ridge · Timeline**. Play the clip. The mountains come from one video file. The graph on that clip supplies the title and chart.

1. Select the clip, open **Nodes**, tap `Ascent` and choose **Open CSV / JSON**. [Download the original CSV](north-ridge.csv). Keep its five headers and change a few values first.
2. Select `Trail` and choose **Apply & edit parameters**. Set a manual Y range to match your data. Use the last-point marker and reveal mode. Check the first, middle and last frames.
3. In **Speed curve**, move the playhead to a marker. The readout shows the edit frame and the corresponding source frame. The graph runs on the edit clock, so a change in playback rate only affects the camera plate.
4. For the title alone, open **Ridge Line · Nodes** and choose **Export video → More export options → PNG**. To change the mountains or the camera, open **First Light · Nodes**.

| Project | Try this |
| --- | --- |
| [Pulse Cut](../examples/pulse-cut.touchsensor.zip) | **Cut Edit** · 720 × 1280, 30 FPS. Six shots, three joins and a 16-hit test track. Try a shake on the beats or a Jugg or Drag combo. |
| [Sunset Line](../examples/sunset-line.touchsensor.zip) | **Cut Edit** · 720 × 1280, 30 FPS. Eight seconds with four shots, seven effects and three transitions. Inspect the hit at frame 30 and the first cut at frame 60. |
| [Phase Array](../examples/phase-array.touchsensor.json) | Select `FieldPad` and replace just one bar of the recorded move. |
| [Gyro Knot](../examples/gyro-knot.touchsensor.zip) | Pick an object by name in `Knot`. Turn on the sensor in `Tilt`, then set zero. |
| [Signal Relay](../examples/signal-relay.touchsensor.json) | Explore the letter animation, parented layers and three warped titles. |
| [First Light](../examples/first-light.touchsensor.zip) | Edit `Camera` and the `Sky` colors. The imported GLB uses almost the entire triangle budget. |
| [Ridge Line](../examples/ridge-line.touchsensor.json) | Six views read the same table over a transparent background. |
| [Python · Phase](../examples/python-phase.touchsensor.json) | **Nodes** · edit the frequency in Python, test the signal, then switch to Live to change cube rotation. |
| [Python · Pulse](../examples/python-pulse.touchsensor.json) | **Timeline** · select the PULSE title and test auto zoom on the beat markers in Scripting · Python. |
| [North Ridge](../examples/north-ridge.touchsensor.zip) | Change the clip timing and the overlay independently. Transfer the package together with its footage. |

When using the external example bundle, extract the outer ZIP once. Open each `.touchsensor.zip` intact through **Projects → Open project archive**. Use **Open project JSON** for a `.touchsensor.json` file. The MP4 previews show example results.

## Core workflows

| # | Task | Steps |
| ---: | --- | --- |
| 1 | Map one pad to several controls | Add **MATH → XY Pad**. Try `Pad.x * 360` on rotation and `0.5 + Pad.y * 1.5` on scale, replacing `Pad` with the actual node name. In Timeline, open **Motion → XY pad → Add parameter**. Choose an axis, both endpoints and whether to add to existing animation. |
| 2 | Move a complete project | Use **Pack with media…** on the project. Open the ZIP on another phone. TouchSensor copies the media and LUTs to private storage, assigns fresh links and retains embedded plugin definitions. Keep an external backup. **Settings → Archive storage** checks for unused copies. |
| 3 | Resume an interrupted render | Choose **Export → More export options → Resume**. Pause in the editor or notification, then open **Projects → Paused exports**. Continue the saved job. Cancel discards its unfinished parts. |
| 4 | Export transparency | Choose **PNG**. The ZIP starts at `frames/000001.png` and includes `sequence.json` with FPS. The sequence uses RGBA8, straight alpha and sRGB, without audio. Remove opaque backgrounds first. |
| 5 | Time a speed ramp | On a video or audio clip, choose **Speed curve → Create speed curve**. Add keys, choose their shape and use **Align source frame here** at a beat. **Fit to media end** needs enough free space on the track. Use **Apply to audio** on a matching audio clip. |
| 6 | Inherit movement | On a child layer open **Motion → Parent layer**. Choose the moving layer. The child retains its own keys and follows both pieces of a split parent. Cycles are rejected. |
| 7 | Link an effect across clips | On the effect card choose **Linked copies** and select other clips. Graph edits and static defaults propagate. Strength, keyframes, bypass and signal bindings can vary per clip. Choose **Make this copy independent** to detach. |
| 8 | Animate with data | **MATH → Table** reads up to six consecutive numeric columns. **TOP → Data View** draws text, numbers, bars or lines. Connect one Table to several views. Adding Data View over an image inside a clip graph inserts Composite automatically. Timeline text and chart graphics also read tables. |
| 9 | Mark tempo changes | In **Markers → Beat grid · Tap BPM**, tap or enter the tempo and choose **Set downbeat here**. Choose quarters or eighths. Each change starts a new 4/4 section. Enable key snapping when needed. |

## Motion, output and sound

| # | Task | Steps |
| ---: | --- | --- |
| 10 | Record a performance | Choose **Record gesture** on the pad and hold while dragging. Release to finish. Use **Punch one bar** to replace a single bar. Edit the two Animation nodes in Nodes, or the clip’s X/Y curves in Timeline. |
| 11 | Export multiple formats | In **Formats**, choose a short edge, enable any of 9:16, 1:1 and 16:9, then drag and pinch each composition independently. Scrub several frames before starting the queue. Fill framing can crop edges. |
| 12 | Preserve HDR or tone-map it | Choose **HDR**, then HEVC Main 10, GL tone mapping or codec tone mapping. Check the hardware and source requirements below. |
| 13 | Track a plane | Place a graphic above a video. Open **Motion → Corner pin · planar track** on the graphic. Select the source clip. Set the handles clockwise from the top left around a textured region. Track forward or backward. Correct the pins after occlusion. Parent the overlay to a transformed background if needed. |
| 14 | Stabilize video | On a video clip choose **Motion → Stabilize video**. Set a smoothing radius and run **Analyze motion**. Review the crop percentage and the number of cuts or lost tracks. Choose automatic or manual zoom. Reanalyze after trimming or changing speed. |
| 15 | Warp a mesh | Choose **Motion → Mesh warp**. Set grid size before keyframing. Lock the corners and move points at different frames. Changing grid size resets its keys. |
| 16 | Blur fast movement | In **Motion blur**, start with 180° and eight samples. For fast rotation try 270° and 16. A 180° shutter covers half a frame. The renderer samples the layer’s poses, parent motion and animated warps. More samples take longer. |
| 17 | Animate individual letters | On a text layer open **Motion → Text · range animator**. Use Auto sweep or keyframe Center manually. Set radius and falloff, then adjust lift, slide, horizontal and vertical scale, rotation, opacity and tint. |
| 18 | Inspect a signal | Tap a wire. For numbers, select a channel and inspect the last two seconds of live values. For a TOP, switch between the picture and its alpha. History builds while previews are running. |
| 19 | Apply a field to geometry | Connect **Copy → Field → Render 3D**. Optionally connect a sphere to Field input 2. Adjust radius, inner fraction, falloff, translation, rotation, scale and tint. Each mesh responds independently. |
| 20 | Bring in GLB | In **GEO → GLB** choose a file and an object by name. Connect it to Render 3D. An expression such as `Bass.chan1 * 120` can drive rotation. See model limits below. |
| 21 | Bind a frequency range | Connect Audio File In or Audio In to Audio Band. On Timeline, open a parameter’s Audio control and choose F1–F4. Try 45–85 Hz for scale and 6–10 kHz for fine details. Each band has its own attack and release. Bindings have separate gains. |
| 22 | Mix tracks | Open **Tracks → Audio mixer**. Assign Main, Voice, Music and Effects. Set group gain, balance, solo and mute. Route speech to Voice and the bed to Music, then set threshold, reduction, attack and release. |
| 23 | Control a scene by tilting | In **MATH → Gyroscope** enable the sensor, hold a neutral position and zero all gyros. Bind `pitch`, `roll` or `yaw`. The 3D camera shortcut needs free camera X/Y parameters. Freeze angles for offline export. Fixed angular velocities are zero. |

## Cut Edit · portrait workflow

| # | Task | Steps |
| ---: | --- | --- |
| 24 | Open Cut Edit | Open **Projects → Examples → Sunset Line · Cut Edit** or tap **Rotate** in a Timeline project. The phone turns upright. The project retains its size, undo history and selected clip. Swipe the strip below the playhead. Pinch to zoom. The top-left arrow returns to landscape. |
| 25 | Place an Impact FX hit | Go to frame 30 of **Sunset Line**. Open **FX → FX stack → Speed lines** on Westbound. Adjust the strength or change the 14-frame duration. **Hits** lets you move one hit or add another. Choose **Loop hit** to check it. Timing edits regenerate Envelope and Phase. For layered accents, try **FX → Combos**. Each of the ten combinations adds two or three separately editable effects. |
| 26 | Cut to the beat | **Sunset Line** has 16 beat markers at 120 BPM and no soundtrack. On your own footage, add audio under **Beats**, then tap **Auto beats** or mark beats with **Tap** during playback. Select a picture clip. Choose **Auto cut** for splits or **Beat FX** for keys. Pick beats, markers or a tempo grid. Set Step and Gap, check the count and apply. One Undo reverses the batch. |
| 27 | Change clip speed | Select a video or audio clip. Under **Speed** tap **2×**, **3×** or **4×**. Try **0.5×** to slow it down. In **Custom**, enter `1.25` or `1,25`. The end of the clip and later clips on the same track will move. Choose **1×** for normal speed. Open **Speed settings** to exclude extracted audio. Use Undo to restore a previous curve. The ten curve presets keep the cuts in place. |
| 28 | Try a transition | At frame 120 of **Sunset Line**, open **Joins → Edit join** and loop the zoom blur between Golden hour and Window seat. To build your own, place two shots side by side on one video track, each at least three frames long. Select a tile near the cut. Open **Nodes** for the editable A → B graph. |
| 29 | Follow a subject in a vertical crop | On wide footage, tap the aspect ratio and choose **9:16**. This resizes the whole project. Select **Fill → Reframe on preview**, drag the picture and tap **Key this position**. Move to a later frame and drag again. Only the overflowing axis moves. **Fit** centers the full image. Use standard SDR export for animated crops and Impact FX. |
| 30 | Review a short section | In **Cut Edit** hold Loop. Set A on the first frame, scrub to the last frame to include and set B. Tap the picture to play or pause. Double-tap for full screen. Hold either frame arrow to jump to a cut. Tap Loop to stop looping. Export still uses the full timeline. |
| 31 | Shake on beats | Open **Pulse Cut**. Choose **Beats → Beat shake**, then tap **Kick shake** in Shake. The hits go on a separate layer. In **FX stack** lower the strength, play through the edit and undo the batch with one tap. |
| 32 | Keep favorite effects | In FX, hold a Jugg or Drag card, then open ★. Tap **Here** to switch from the playhead to clip beats, alternating beats, the whole edit or an A–B loop. Select the timing before tapping the card. Each effect in a combo has separate controls. |
| 33 | Correct music markers | In **Beats → Track**, select A1. Choose **Auto beats** and compare Pulse with Accents. Use **Tap 3·2·1** to mark beats after the countdown. Tap Stop, adjust the offset and apply. Drag a marker to move it or hold to edit. |
| 34 | Split a slow-motion pack | Select a rendered compilation and open **Speed → Twixtor**. To scan part of a clip set a loop first. Adjust sensitivity, minimum shot length and gap detection. Review candidates, move or skip unwanted cuts and add markers or split. The tool preserves the original frames without synthesizing motion. |
| 35 | Layer multiple shots | Set the playhead. Open **Clip → Layers → Stack photos or videos** and select multiple files. Their starts align on separate tracks. Try **Duplicate above** to work on a copy. Use **Jump to layer** to navigate directly to V1, V4 or A1. |
| 36 | Smooth playback | Tap **Auto** at the top and choose **1/4**. Watch the green line fill above the tracks or hold ▶ to cache and play. With A–B enabled, only the loop needs to be ready. Compare **1/2**. Cached frames are temporary. Export resolution stays unchanged. |

## Before exporting

- Select a writable folder in Android’s system picker for the extra modes. Allow notifications to see progress outside the editor.
- Resumable MP4 and format queues keep completed parts of up to four seconds or 240 frames. The incomplete part is rendered again. Leave space for the parts and the finished file. Resume reopens the saved snapshot. Later changes require a new export.
- The job is saved before scanning. Pausing during the first scan restarts that scan on resume. The job retains its original renderer mode and decoder. The exporter reads complete connected files before the first part and again on resume. This can take time with large or remote files. Keep the originals and their permissions. Stateful effects may replay earlier frames to restore history before encoding more parts.
- Movie File In supplies the picture. Add Audio File In or a separate Timeline audio track for sound. Segmented MP4 uses a continuous 44.1 kHz stereo AAC track. Time-mapping an audio clip affects pitch.
- Regular MP4 and PNG use 8-bit output. The HDR path requires compatible 10-bit BT.2020 PQ or HLG video with a constant frame rate matching the project. Retaining HDR requires Android 13+ and a device supporting HEVC Main 10 HDR editing. GL tone mapping needs a compatible Android 10+ device, codec tone mapping Android 12+. Use single-source linear graphs or adjacent cuts with the supported transforms and effects. Arbitrary composites, masks, transitions and ramps cannot enter this pipeline. Pause and resume are available for the standard segmented MP4 and format queue.
- Use static binary glTF 2.0 triangle meshes with embedded PNG/JPEG. Supported attributes include base color, vertex colors, UVs and alpha modes. Stay within 60,000 vertices, 90,000 triangles, 128 meshes and the phone’s texture memory budget. Convert external assets, Draco, Meshopt or KTX and bake the desired pose before importing.
- Tables use UTF-8. Stay within 1 MiB, 128 columns and 100,000 cells. CSV needs a header row. A JSON array such as `[{"x":0.2,"label":"A"},{"x":0.7,"label":"B"}]` also works.
- Recorded curves and fixed angles travel between phones. Camera, screen and microphone input require local permissions. Use local files to make a repeatable, portable project.

## Plain video in 1.71

- On Android 9 or newer, open **Settings → Rendering engine**. Auto enables **Direct video · preview and export** by default. Leave **Parallel video export** on for regular MP4 delivery. With compatible hardware, Timeline and Cut Edit send SDR AVC and HEVC Main frames through the GPU to the viewer or encoder. Trimming, speed, framing and project FPS still apply. Transitions and overlays use the full compositor.
- When one unmodified clip matches the codec, dimensions, duration and exact presentation clock, **Reuse unchanged video · original bitrate** lets the exporter keep its original compressed pictures. Audio follows the project mix. Entering a bitrate disables reuse. Open export details to check the active route. If colors or rotation look wrong, turn direct video off and repeat the same project.

## Rendering in 1.71.5

In Auto mode the streaming decoder stays open when preview quality changes. If two requests map to the same video timestamp, the preview can redraw the original texture at the new size. When the extractor omits the HEVC profile, the app checks the sequence headers for 8-bit Main 4:2:0. Existing HDR and high-bit-depth checks still apply.

Preview and export share updated blur, color balance, Bloom and Impact FX paths, including shake, flash, RGB Split and Slit Cut. Frame dimensions and sample counts are unchanged. Compare the same range of a clip at the same resolution in **Settings → Debug**. Check first frame time, p95 and frames over budget. For export, also compare MP4 wall time.

## On-device benchmark in 1.71.4

Open **Settings → Debug menu → Benchmark** and tap **Run test**. Debug recording is optional. With built-in media, **All FX** runs 495 checks covering two silent videos, a textured 3D model, heavy effect stacks, Timeline presets, transitions, Cut Edit, TOP, GEO, graphics and animation. **Quick** runs 22 examples. **Stress** repeats eight scenes for 90 seconds. Hide moving previews before starting if you are sensitive to flashing images.

**Use your own video.** Tap **+ Choose video** and select a range in the gallery. Choose **Video → Compare → 720p → 30 FPS** for a short storage test. Optionally select **H.264** or **H.265** to measure writing a file. Tap **Run test**, then **Copy for chat**. Tests use up to four seconds from the start of the selection at a fixed 30 fps. The FPS target sets the frame budget. With no selection, **Video** tests the bundled AVC and HEVC clips.

**Compare** tests both the original and a temporary copy. The app streams the entire compressed file to private disk storage in small blocks. Cloud providers may download the file. Check free space first. **Original** skips copying. **Built-in clips** restores the standard scenes. In **All FX**, effects reuse up to seven decoded frames from your selection. The multilayer scene reads the video directly. Generators and geometry retain their own inputs.

Compare **first**, **avg**, **p95** and **over** within each SOURCE pair. Preview reads the original first and export frame rendering reads the copy first. **copyMs** measures copying separately. Optional **mp4WallMs** includes encoder startup, rendering, preview updates and finalization. **verifiedFrames** appears after MP4 validation. Repeat with identical settings because Android may cache reads. Temporary files are removed. Tests leave the project untouched and omit file names and paths from reports.

Auto accelerates Lookup, Tile, Displace, Emboss, edge detection and noise. RGB Split can combine channel shifts in one pass for opaque frames. These paths also run in the editor.

Compare builds with the same resolution, FPS target, engine settings and live preview setting. The first frame is timed separately. The mean and p95 cover subsequent frames. FPS measures render throughput. The target sets a per-frame budget of 33.33 ms at 30 FPS. Setup, preview updates and pauses between scenes count towards elapsed time only.

**Copy for chat** includes the summary and slowest cases. **Copy all** and **Save .txt** include individual frame times. The last report stays on the device. If the app exits unexpectedly, the last line starting with > identifies the most recently started scene. Severe thermal status, leaving the activity or tapping Stop ends the run. An in-flight operation may need to return first.

The benchmark uses temporary projects. It excludes camera and screen capture, external plug-ins, standalone MATH and AUDIO nodes and personal graphs. GEO uses the TouchSensor software rasterizer.

## Playback and profiling in 1.71.2

Version 1.71.2 checks decoder output color separately from the file metadata. Empty HDR placeholders on a validated SDR stream no longer trigger fallback. Indexed playback can read the next block while displaying the current block. In Auto, a slow seek alone no longer shrinks a lightweight scene. Manual preview quality and export dimensions are preserved.

Compare individual `Play` entries for the same project and settings in a new debug recording. `decoder.output` gives the color decision. `batchWait` measures the wait for the next indexed block. `native.*` measures C++ filter time within the corresponding effect. These timings overlap.

Open **Settings → Debug menu → Start log**. You can also use the graph menu or tap the project title in Timeline or Cut Edit. Close the panel and play a short clip twice with matching resolution and FPS. Start with the effect disabled and enable it for the second pass. Use **Mark** between passes. For a raw test, turn off automatic preparation, clear prepared frames and check the route in the report. Stop recording and use **Copy report** or **Save .txt**.

Compare the rows for the same operation, output size and frame rate. The summary separates direct video, compositing, cached playback, seeking, node cards, precomputation and export. The budget is 16.67 ms at 60 FPS or 33.33 ms at 30 FPS. Each group shows the average, p95, worst time and project frame number. See [ENGINE.md](../ENGINE.md) for timing boundaries and retention. Recording is off by default. Review the report before sharing it. **Clear** removes the in-app record. Clipboard and exported files remain under your control.
