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

Reuse a finished image only when the decoder returned the same frame object and the path to output is a verified linear chain with no temporal dependencies. Avoid merging frames by rounded FPS. Evaluate Feedback, Cache, Optical Flow, Texture 3D, Blob Track, GLSL and animated bindings at each required step. Run the [JVM export tests](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/tools/export-check/README.md). The test fixtures `projects/A-mix-zero.touchsensor.json` and `projects/B-direct.touchsensor.json` must match for all 60 frames.

To diagnose slow export, find the two `TouchSensorExport` entries in Logcat after saving the MP4. `untilMuxedMs` measures elapsed time until the temporary file is ready. `renderMs` includes `movieReadMs`, node work and bitmap preparation. `queueAndLoopMs` includes waiting for queue space. `thumbnailMs` measures progress thumbnails and `saveMs` measures copying to the destination. Rendering and encoding overlap. `encoder` names the encoder. On Android 9+, `indexedSources`, `scaledPtsSources` and `fallbackSources` count optimized video read strategies. `reusedPictures` counts reused final images in a linear graph.

At the export boundary, the image fills the canvas with an aspect-preserving center crop. Test wide content at 1080×1080, square content at 1920×1080 and wide content at 1080×1920. Every file must match project dimensions. Borders introduced by Fit or compositing are part of the image.

`ExportTimeEstimate` smooths frame throughput. When saving to a file provider it estimates progress by bytes written. In `ExportService.Snapshot.estimatedRemainingMs`, `-1` means there is no reliable estimate for this stage yet.

`Movie File In` supplies video only. For its soundtrack, load the same file into `Audio File In`. Test mixed layer sizes, translucent edges, port 0 and missing inputs. Compare preview, card and export wherever the operation is supported.

### Screen capture and overlays

**Screen In TOP** delivers full-display frames after Android grants `MediaProjection` consent. Tap **Capture the entire screen**. In this mode Android disables the single-app option. For a live overlay start from Screen Out so it requests the appropriate capture scope. Permission lasts for one session. The foreground service notification can stop it. Android may hide protected content.

**Screen Out TOP** displays a texture over other apps. Connect an input and tap **Show over other apps**. This requires Android 8.0 or later and separate permission to display over other apps. The inspector shows 0–100% opacity and JSON stores 0–1. Changes update the current window’s alpha. Zero hides the layer until the value changes. The maximum observes Android touch pass-through limits. System restrictions apply to apps and protected windows.

On API 37+ the Screen In → Screen Out route requests single-app capture when the platform supports it. On Android 14 QPR2 through 16, select one app, return to full-screen TouchSensor and reopen that app. `ScreenOutScope` waits for the source visibility sequence while the display is on and unlocked. `ScreenSessionService` shows the overlay after receiving a frame and hides it when the source disappears. If scope cannot be confirmed, output stays in the preview panel. The editor window is excluded from capture to avoid feedback. The overlay covers the available display. **Show processed screenshot** works from Android 8.0. After permission you have three seconds to switch screens. Capture stops before the overlay appears. The static graph renders at display size and animated operations keep running. **Test overlay** shows a floating card for seven seconds without a graph or screen capture.

Distinguish denial, revoked permission, notification stop, resize and app exit. Show a status message until the source has a frame. Preserve the export requirement for sources that can render by timeline position. Verify system permissions and overlays on a physical device and state explicitly when those tests were skipped.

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
