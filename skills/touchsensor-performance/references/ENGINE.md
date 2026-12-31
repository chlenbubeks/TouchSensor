# TouchSensor 1.71.5 rendering engine

## Rendering in 1.71.5

Build the installable performance variant with `./gradlew :app:assemblePerformance`. This is a local test build signed with the same local debug certificate as `assembleDebug`. It allows normal runtime optimization with the Android debugger disabled. Both versions have the in-app diagnostic menu. Keep the same keystore to update in place. Use your own release signing configuration for redistribution.

Streaming preview keeps the hardware codec and source texture alive across adaptive size changes. The EGL readback viewport follows the requested size. A repeated PTS can reuse the latched image after verifying its timestamp. A missing HEVC profile can be resolved from Annex B SPS headers in csd-0. Explicit unsupported profiles, non-SDR color, ambiguous sequence headers and high bit depths retain the fallback.

CPU image kernels pull disjoint strips from a shared counter. On an eight-core device at 640 × 360 or larger, up to four persistent helpers share one frame with the calling thread. ARM64 uses NEON for opaque interpolation. Zoom and directional blur tabulate horizontal positions once per frame. Color balance, shake, RGB displacement, slit bands, flash, the clamped box filter and Bloom use the same native path during preview and export. The Java reference remains available in Compatibility mode. No keyframes or samples are dropped. See `tools/export-check/RasterEffectCheck.java`, `stream/WindowCheck.java` and `stream/DecoderColorCheck.java` for the pixel and timestamp comparisons.

## Frame benchmark in 1.71.4

The optional picker uses a session read grant. A 30 fps timeline starts at the selected in point for up to 120 frames. SOURCE/0 and /1 measure precompute from original and temporary storage. SOURCE/3 and /2 measure export render in reverse order. Optional SOURCE/4 and /5 measure the same export render with a real silent H.264 or HEVC segment. The encoder has its own EGL thread and at most one upload in flight. Its setup and drain are outside the frame timer. mp4WallMs includes both. DeliveryMux checks timestamps and frame count before the private file is deleted. This exercises the bitmap and segment paths. Surface playback, smart copy, external destination writes and audio require a separate trace. The 15 s sample budget for user video permits longer seeks. The fixed 90 s load deadline includes any copy. Quick and Video have a 120 s guard.

Copy uses 256 KiB blocks, a disk reserve and the app-only provider. Seven frame copies at most are retained as effect inputs from one preview pass. For the layered video case the local copy takes precedence if available. Android and the provider may cache reads during the trim dialog or prior tests. Do not infer a storage speedup from one warm run.

Auto and Precision can run Tile, Displace, byte-channel Lookup, Emboss, non-overlay Edge and standard-exponent Noise through libtsraster. Opaque RGB split can combine two clamp tiles with two channel shuffles when their graph and evaluated parameters match. Alpha, modified graphs and other controls retain the original graph where required. The host checks compare ARGB output against Compatible. No new resolution reduction is used.

### Standard scenes

BenchPlan enumerates built-in recipes, node types and motion libraries. Each case owns its render resources. BenchScene builds an isolated graph or timeline on the worker. It feeds fixed chart frames through the editor effect stack, transitions, TopProgram and MotionRig. The two silent AVC and HEVC clips exercise TimelineRenderer.precompute at 30 fps, including source decoding, scaling and placement. The bitmap path exposes streamed frames, indexed fallback and video load time. Direct display through an Android Surface and encoder throughput require a separate playback or export trace. The GLB has 4,096 triangles and an embedded UV texture. GEO uses the CPU. GLSL uses the app's OpenGL implementation.

BenchRunner times the synchronous frame operation with System.nanoTime. Reported setup excludes render work. First-frame timing includes lazy resources such as shaders. The mean, throughput, p50, p95, maximum and budget misses exclude the first frame and UI snapshots. The budget is configurable independently of the scene clock. With five samples the nearest-rank p95 is the maximum. GPU, native, software and cache deltas are process counters. The benchmark can also emit bench rows to an already active RenderTrace session. A 3 s sample budget or an initial frame over 8 s can shorten a case. Limits are checked between calls. Quick and All FX have respective wall-time guards of 2 and 30 minutes. Stress repeats up to 90 seconds. Android thermal status of SEVERE or higher stops the worker.

BenchJournal appends a marker before opening a scene and a row on completion. The final report replaces the last private file after sync. An incomplete journal takes precedence on the next visit. This identifies the last scene reached, without attributing process termination to that scene.

## Playback and pixel processing in 1.71.2

The window and sequential texture readers validate the input profile and SDR metadata before decoding. A later format change can report unspecified depth, an empty HDR field or a zeroed 25-byte static descriptor. Other HDR payloads, P010, 10-bit depth, HLG, PQ, BT.2020 and unknown transfer or color standards leave the SDR path. A color rejection is shared within the renderer, so the same source need not open another surface decoder. Transient GL errors remain specific to that surface. The project file and original media are untouched.

The indexed retriever can stage one adjacent block per reader during streaming. The worker owns the next block independently of the active window. A miss, pause or release takes or discards the outstanding job before reusing the retriever. The consumer can claim queued work on demand. A failed speculative read retries on demand. Each staged pair is budgeted against one sixth of the process heap and 64 MiB, with a maximum of 12 frames per block and two readers.

Auto preview measures picture work after disk and surface probes. A source stall alone leaves the tier unchanged. A composition costing six frame budgets or more can skip intermediate tiers down to a 320-pixel long edge. Pausing restores the requested preview size. Fixed divisors and exported frame sizes are independent.

The native raster backend processes lens distortion, directional/zoom/spin blur, camera movement, detail repair, sharpening, HSV and the two axes of the soft blur used by several effects. It preserves straight ARGB, interpolates with the original alpha rules and uses no fast-math transformations. At most two shared helpers join the caller on large jobs. Compatible mode and small tiles keep the reference kernels. Run `ANDROID_NDK_HOME=/path/to/android-ndk-r27c bash tools/native/build.sh raster` to rebuild just libtsraster for all four ABIs.

## Reading a TouchSensor 1.71.2 diagnostic report

The Debug menu records a local opt-in session. Capture a short reproducible comparison on the phone. Keep the project, decoder settings, timeline position, display mode, playback speed, output dimensions, frame rate, cache policy and battery conditions consistent. Compare the same clip before and after enabling one effect. A route change from direct video to compositing may introduce a texture readback as well as the effect. Check both. The instrumentation itself consumes some CPU. Disable it for final throughput runs.

| Field | Meaning |
| --- | --- |
| play, seek, precompute | Interactive playback, paused requests and background generation have independent timing groups. Cached and repeated pictures have their own routes. |
| graphOut, card, graphExport, export, delivery | Picture output, node thumbnail, graph job, Timeline MP4 and separate renditions. A packet copy has no per-frame drawing. A run can supply one picture to multiple timestamps. |
| +time, #, n, avg, p95, max, over | Milliseconds since first start, zero-based frame when known, group count, arithmetic mean, nearest-rank 95th percentile of up to 256 recent samples, peak and count exceeding the frame budget. Stage timing is the sum of calls on a picture, averaged across pictures where that stage ran. Intervals have one sample per interval. |
| queue, ui, requestToUI | Waiting for a worker, time from finishing work to handing off to the UI, and their sum with frame work. Export bitmap queue also includes the wait for producer capacity. UI acceptance precedes display scanout. Stale pictures did not reach the active monitor. Timeline gaps count missed project indices between increasing accepted frames within a playback segment. |
| source, decoderOpen, readerWait, decodeWait, textureWait, textureReadback | Source retrieval, codec startup, contention for an indexed reader, sample selection and decoding, waiting for the external texture, then copying a texture to a bitmap when needed. Direct frames can bypass the bitmap stage. |
| Play | The last eight playback runs with accepted frames, target fps, UI handoff cadence, accepted, direct and cached counts, and forward gaps. The headline covers the entire session. |
| decoder.output | Numeric transfer, standard, depth, pixel format, HDR presence and decision. Payload bytes are never logged. |
| batchRead, batchWait, batchHit, batchMiss | Synchronous read time, time acquiring a staged batch (including an inline fetch), and whether the requested frame was available in that batch. |
| native.* | Time inside each native filter, including array transfers and helper synchronization. Included in node and effect times. Worker CPU excludes helper threads. |
| workerCPU, fx, node, step, gpu | CPU time of the sampled worker only, effect including mixing, node with recursive picture inputs excluded, a pixel step, and execution of a fused group. Stages nest. Never add these columns to obtain frame time. GPU submission and buffer swaps can include waiting. They do not measure isolated GPU execution or utilization percentages. |
| no-FX, cached, reuse, run | No timed effect ran on that picture, a prepared monitor picture was used, the previous output was repeated, or one source picture covers a run of timestamps. A clip can contain inactive effects. Check layer, source and cache flags. |
| encoderQueue, swap, export.phase, export.muxed, export.write | Encoder input backpressure, window submission, lifecycle changes, cumulative time to mux and final destination transfer. Asynchronous hardware encoding can overlap frame creation. |
| thermal, powerSave, heapMiB, cacheMiB | Android thermal category when available, power saver, managed heap and image LRU. The device section also shows process-lifetime engine counters. Resource snapshots are collected every five seconds. |

The trace covers app gestures, instrumented actions, lifecycle and render paths. Generic entries include source method and line for the matching build. Only code-owned identifiers, timing, numeric settings, device and performance information belong in the trace. Never pass filenames, user labels, credentials, project data, typed strings, scripts, URLs or exception messages to RenderTrace. There is no device-wide logging, accessibility service or telemetry upload.

The current process retains the latest 420 detailed picture samples and 480 events, the worst picture, and bounded aggregate series for the session. Stop freezes them and Resume continues. Copy produces a compact report capped at about 92,000 characters with the most recent details. Save .txt exports all retained rows of the current session. A single compact report in Android's private no-backup directory is refreshed about every 20 seconds, when leaving an activity, and on stop. After process death only this snapshot may be available. Clear removes it and resets the session. A new session in a fresh process replaces the previous one. System clipboard history and manually saved documents are separate.

## Ordinary playback and MP4 in 1.71

The Auto engine with Android decoding enables direct video on API 28 and newer. The switch is independent of the experimental node effects path. Device support, a single local content video, SDR, square pixels and valid timestamps are required. The normal Timeline MP4 path uses the parallel setting. A plain Movie File In graph can use optimized export. HDR, PNG and checkpoint delivery keep their own output pipelines.

WindowDecoder streams access units, keeps one future output and compares timestamps against the submitted packets. It selects the closest presentation time on the existing millisecond clock, choosing the later picture on ties. Seeking back or across a gap of over one second starts from the previous sync sample. Only a new winning picture is latched. Missing samples, unsupported profiles and clock inconsistencies cause a fallback. A compositing reader can use the same clock with a bitmap target and defer building the full sample table. The ordinary paused retriever skips the initial index scan.

VideoLane checks the immutable schedule for each frame, including both sides of a transition. WindowBridge applies orientation and project framing in GL. A TextureView beneath the existing monitor handles live playback. Prepared playback keeps its spool. Ordinary playback checks resident pictures before the GPU and retains the disk spool for fallback. Interactive editing and scopes keep a bitmap monitor. Matching opaque preview pictures can be borrowed read-only. Consumer-owned output images are always separate.

The Media3 loader registers every project PTS and limits pending input. The EGL window connects after the processor has its buffer geometry and surface ready. An overlay or effect can upload a full composited picture at the same clock. Occasional small progress thumbnails are read back. A failed surface export can retry once with a reset compositor and the retained audio mix. For compressed reuse, the exporter separately verifies timestamps, dimensions, sample aspect, rotation, codec, duration and first sync sample. A manual Timeline bitrate disables reuse. Node projects require automatic bitrate. A silent export of plain clips can skip audio decoding. An unmodified unity stereo block is copied directly, preserving all PCM values.

Logcat under TouchSensorExport reports the encoder, frames and mux time. Look for path=original-packets or path=video-window with directFrames and bitmapUploads. Check the encoder field when confirming passthrough. Compare complete jobs with identical source, resolution, project FPS, sound, output folder and thermal state.

## Playback and export in 1.64

- Auto can keep an Android hardware decoder open for forward playback of indexed local MP4 and MOV clips on API 28+. AVC and 8-bit HEVC Main are eligible within the decoder and heap limits. The existing indexed clock still selects each timestamp, including VFR, B frames and ties. Decode intermediate packets in order and send only the selected sample to the external OES texture. Verify both the codec timestamp and the texture timestamp before reading RGBA. Reverse motion, unsupported formats and missed timestamps use the indexed or existing fallback routes. A stream failure disables that route for this reader. Android only, FFmpeg and Compatibility allow comparisons without the new hardware reader. SDR device decoders can differ in color conversion and scaling. HDR delivery has a separate path.
- A serial worker owns each reader. A prefetch borrows it under its lock. Disabling streaming invalidates prefetch tickets and releases the hardware stream. Indexed batches also handle stable strides of 2, 3 and 4, bounded by source pixels, heap and a 12-picture ceiling.
- An immutable Timeline snapshot has a bidirectional start/end event list. Picture layers stay in track order and audio analysis retains document order. Transitions still see original neighbours. The preview uses a shared bounded LRU for completed monitor frames and independent static layers. A new snapshot, audio becoming ready or a resolution change prevents stale reuse. A loop larger than the budget keeps its first window. Source views, mask editing and tracking use separate requests. The export worker owns its output and never receives a cached monitor bitmap.
- The Timeline frame loader groups exact holds for up to one second. It preserves every absolute project timestamp and releases one queue credit per completed upload. The checkpoint encoder reuses GL storage and redraws the same texture at each PTS inside a part. It uploads again at the next part. Time-dependent layers, animated controls, transitions, mattes with moving sources, motion blur and unknown graphs force individual frames. The PNG sequence still writes every file.
- Node cards and the main graph monitor reuse invariant branches with separate limits. Dynamic signals still evaluate each tick. Clip graphs with external image ports and parameter overrides use their own sessions. CPU interpolation keeps both byte rounding stages, with a separate premultiplied path for alpha. The PCM resampler caches only exactly matching phase, cutoff and radius. It preserves the original filter width and stereo math.
- Logs for a completed bitmap export include `streamFrames`, `streamFallbacks` and Timeline `timelineUploads` for the active readers. They count work and contain no source URI. For end-to-end rates, run the same project on the same device and time from start to file completion.


The Android editor uses its own C++17 Vulkan compute engine, a native CPU rasterizer, local FFmpeg readers and the existing Java and OpenGL renderers. All three JNI libraries ship for arm64-v8a, armeabi-v7a, x86 and x86_64. No account, cloud renderer or model download is needed.

## Choose a renderer

Open **Settings → Rendering engine** on the home screen. The editor also exposes it from app settings. Tap **Apply** to restart the editor. Wait for recording or export to finish before switching.

| Effects mode | Useful for | How it works |
| --- | --- | --- |
| Auto · Vulkan + CPU | Existing SDR projects | Keeps 8-bit rounding. Eligible opaque runs use integer Vulkan kernels and channel tables built with the Java reference math. Smaller or unsupported runs use standard processing. |
| High precision · Vulkan FP16 | Repeated color corrections, gradients, transparency, transformed images and generator graphs | Keeps RGBA16F working images between compatible passes. Source generators can start directly in compute. Small changes can accumulate before the final 8-bit conversion. |
| Compatibility · CPU | Checking a result on a new device or working around a driver problem | Skips the new compute and native raster paths. Media3, codec surfaces, plugin shaders and the video decoder selector operate independently. |

The frame, audio and shader clocks still come from the project. Engine preferences live on the device. They do not modify imported project JSON. In particular, there is no `"renderer"` field to add to a project.

Try **Projects → Examples → Chroma Drift · Nodes**. This six-second square scene is [editable JSON](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/examples/chroma-drift.touchsensor.json) and needs no media files. In FP16 it uses eight GPU operations per picture on a supported device. `Drift.chan1` drives the noise position, palette phase and hue. Change `Palette`'s two endpoint colors or `Flow`'s seed to create a variation.

**Compare CPU and Vulkan** uses a generated opaque 960 × 540 pattern, then Level, Invert and two-axis Blur. It warms up once, alternates the order of the two runs and reports median milliseconds for five samples including transfers. The comparison also reads back every pixel. A mismatch in the Auto test disables the strict GPU path for the current process. FP16 gives a maximum channel difference because it deliberately keeps fractional values. A synthetic comparison does not predict an entire export. Decode, compositing, CPU-only effects, thermal throttling, audio, encoding and storage can all change the result.

Refresh **This session** to see the device name, compute passes, direct Surface frames, C++ blur passes, C++ color frames, software video frames, cache hits and cache occupancy. Counts refer to processing work. The built-in comparison keeps its GPU submissions out of the project counter.

## GPU execution

`TopProgram.Session` and `ExportGraphPlan` find single-use, compatible runs while keeping references, static reuse and temporal operations valid. The planner resolves expressions and Timeline overrides at the current frame. Independent one-input Timeline effect cards can share a submission when enabled at full strength. Partial mixes, mattes, size changes, history, feedback, shared dependencies and unsupported effects keep their normal evaluation boundaries.

| Path | Eligible operations |
| --- | --- |
| Auto | Level, Invert, RGB Posterize, full Pixelate, Flip without transpose and box Blur with Hold, Repeat or Mirror. Same-size opaque Composite and Over, Add, Multiply, Screen, Difference and Subtract can use a channel-pair table if output coverage stays opaque. |
| FP16 | The Auto operations, Gaussian and Triangle Blur, transparent borders, blended Pixelate, luminance Posterize, Alpha Levels, Transform, Edge Detect, Monochrome, Threshold, HSV Adjust, Chroma Key and Lookup. |
| FP16 sources | Constant, Ramp (linear, radial, angular or diamond) and Noise (smooth value, Perlin, white or cell). Noise evaluates on the requested grid. Auto and Compatibility keep the previous reduced noise grid for existing projects. |

For a two-input operation the first texture is the foreground. Composite can swap the order. All 21 blend modes use the reference alpha rules. The FP16 merge handles equal-size input 0 and input 1 without a layer transform. Extra layers, legacy blend, input selection and incompatible transforms stay on the standard path. A second procedural source can reuse scratch storage directly on the GPU. An uploaded auxiliary texture occupies one input slot. Subsequent procedural branches can reuse that slot after the merge.

`GpuChain` encodes at most 24 operators and 48 passes in one command buffer. Auto uses two packed 8-bit buffers, checks actual coverage before submitting, combines consecutive color tables and reuses up to six 64 KiB blend tables. FP16 uses two alternating RGBA16F storage images. Alpha-aware filtering interpolates premultiplied samples. Intermediate passes have no CPU readback. The driver builds only kernels used by a graph. Vulkan execution has explicit memory barriers and a completion fence. Source bitmaps are unlocked before submitting. Resize, trim and library unload release scratch allocations.

The default path needs Vulkan 1.0 compute with suitable storage. FP16 also needs RGBA16F storage images. The planner checks dimensions, the device storage range, a maximum of 8,388,608 pixels and an estimated scratch budget no larger than half the application heap limit. Nominal scratch cost is 8 bytes per pixel for Auto and 20 for FP16, plus 4 for a two-input merge. Actual driver allocations can be larger. Unsupported input, driver failure or oversized work falls back to the standard renderer. In Auto, short runs below 65,536 pixels remain on the standard path. Media3 can still play simple video graphs directly.

FP16 applies to working textures. Android bitmaps, software video output and the current SDR export boundary are still 8-bit. For a supported 10-bit project, select the dedicated HDR pipeline described below. Full-grid Noise and preserved fractions can change the appearance of an existing graph, especially around a hard Threshold or a steep Lookup curve. Auto is the default.

## Media and export

- **Video and Timeline audio → Auto** tries Android video readers first, with FFmpeg as a local fallback. For Timeline audio it prefers FFmpeg's stereo resampler and falls back to Android. **Android only** disables the software readers. **FFmpeg 7.1.6** explicitly selects them for supported frame reads and Timeline audio.
- `Movie File In` stays silent. Audio in Nodes still uses the separate `Audio File In → Audio Out` route and Android playback and analysis. In Timeline, add an audio clip or use **Extract audio**. The new Timeline cache keeps interleaved 16-bit stereo at 44.1 kHz. Mono is duplicated at unity gain. Surround input is downmixed. Waveform and band energy are calculated per channel, so inverted stereo signals remain visible. A reverse edit swaps sample frames in time and preserves channel order. Playback and export use the same mixer. Old mono cache files are ignored.
- The software reader accepts seekable local file descriptors obtained through Android's picker. It respects the provider's offset and length. Non-seekable pipes, protected content and network URLs are outside this path. The bundled demuxers cover MOV/MP4, AVI, Matroska/WebM, MXF, WAV, AIFF, AAC, FLAC, Ogg and MP3. Container names alone do not guarantee a decodable track.
- Video decoders include ProRes, DNxHD/DNxHR, FFV1, HuffYUV, FFVHuff, QuickTime Animation, raw video, MJPEG, PNG video, VP9, H.264 and HEVC. The reader handles rotated frames, selected alpha formats, Lanczos scaling, matrix and range conversion, repeated pictures and seeks by presentation time. Audio support includes AAC, ALAC, FLAC, MP3, Opus, Vorbis and selected PCM formats.
- For a center crop the decoder considers both axes. A 3840 × 2160 video covering a 1080 × 1080 project can be decoded at 1920 × 1080 before cropping. Extra decode area is bounded by source size, memory and dimensions. Contain and Timeline proxy choices remain available. Preview proxies never become export input.
- **Frame cache limit** controls a shared LRU budget of Off, 16, 32, 64 or 128 MiB, capped at one sixth of the heap limit. Entries include the reader, media, timestamp and dimensions. Aliases of one bitmap count once. Dedicated still-image and static render caches have separate limits. **Clear frame cache** empties the shared seek cache. Session close and memory pressure also release cached work.
- MP4 creation remains in the Android foreground export service with Media3 and MediaCodec. C++ raster operations accelerate eligible weighted blurs and Timeline curves or 3D LUTs. The software FFmpeg build contains no encoders.
- **Direct GPU export · beta** is opt-in and disabled by default. It is a separate Android Surface and OpenGL path for Auto and optimized or Turbo Nodes export. A single unedited AVC/HEVC SDR BT.709 source must match the project dimensions, orientation, pixel aspect, duration and complete presentation clock. It accepts eligible Level, Invert, Blur and Pixelate operations. Metadata uncertainty, HDR, VFR, missing or duplicate samples, nontrivial crop, an incompatible effect or a long scan selects ordinary rendering. The scan is limited to 216,000 samples and two seconds of sample traversal.
- On the direct path no full-resolution Bitmap is read back for encoding. A small preview is rendered separately for progress. Hardware color rounding may differ. If the direct encoder rejects the job or its output fails the frame-count, codec or size checks, the exporter retries the graph through the regular route before copying the final output. Timeline and complex graphs keep their regular frame-based export.

## Cut Edit in 1.61

`CutWorkspace` switches the existing `TimelineActivity` between landscape and portrait. `CutLayout` sizes the monitor, track strip and inspector from the available window. Rotation leaves the project dimensions, FPS and graph unchanged. `CutLoop` defines a preview interval `[first, end)` shared by the video clock and audio mixer. The displayed B frame is included. Export takes the project duration.

- **Frame selection.** `CutOps` collects beat, marker or tempo-grid positions, filters spacing and applies splits in ascending order. A stutter repeats source samples while motion and effects follow the original layer clock. `CutVelocity` fits the integrated rate to the clip’s existing source span. A boundary key at the exclusive end keeps the next cut fixed.
- **Effect timing.** `CutCue` builds an editable `TOP_IMPACT` graph. The Timeline samples its Envelope and Phase on the clip clock `timeOffset + local frame`. `ImpactRaster` runs a Java CPU pass. It has no frame history and returns the source unchanged when the strength times the envelope is zero. `TimelineLooks` uses `Progress` for both the A/B blend and new transition envelopes. No extra time is inserted at the join.
- **Framing.** `CutFraming` maps source pixels to the canvas. Fill aligns the crop on the overflowing axis. Fit preserves the complete image and centers it. `TimelineRenderer` evaluates `cropX` and `cropY` before the effect stack. The standard SDR path supports curves and audio bindings. The dedicated wide-color path supports static framing and rejects animated crops and unsupported effects. Queue framing is a separate operation on the rendered project.

Run `CutEditCheck` and `ImpactCheck` through the [host test suite](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/tools/export-check/README.md). Compare output before and after a cut inside a hit, including reverse playback and a seek back to the first frame. Device-specific rotation, touch targets and hardware encoding need a phone check.

## Delivery in 1.6

**More export options** snapshots the editor into `DeliveryPlan`. The plan holds the source document, target node or Timeline, project rate, full duration, codec and framing. The renderer evaluates each project frame once per rendition at the project size. The crop uses a cover transform with a per-format offset and zoom. This preserves project-space coordinates and takes away pixels outside the output. A larger output cannot recover detail beyond the source render. The ordinary MP4 path remains available separately.

### Resumable MP4 and format queues

1. The project snapshot is committed before the first source scan. It records the rendering mode and decoder, so a change to preview settings between sessions cannot switch the working precision mid-render. The worker uses a local policy while the UI retains its current settings and memory budget. `DeliveryInputs` fingerprints all bytes of the active sources and LUTs on the service thread. A pause during the first scan keeps the job at zero completed frames and restarts the incomplete scan on resume. Once the source identities have been committed, missing or modified data blocks a resume. Verified PCM and GLB caches include those identities in their keys. Keep originals unchanged and accessible while a job runs.
2. `RenderJournal` stores a private manifest, parts and checksums below `getNoBackupFilesDir()/render-v1`. Its replacement file is synced before rename. Each part spans up to four seconds or 240 frames. Completed copies move the format index forward. A previous fully published file with a pending journal entry can be recognized by size and checksum after interruption.
3. `DeliveryFrames` owns the scene and history across part boundaries. Recovery verifies the contiguous prefix of parts. Effects that depend on history replay earlier frames to restore their state. The EGL encoder has its own thread and admits one pending picture. This keeps the GLSL scene context independent.
4. `DeliveryAudio` mixes at 44,100 Hz stereo and encodes AAC once for the full program. `DeliveryMux` validates segment headers and frame counts, places video on the global frame clock and interleaves continuous audio. Each part starts with an independent keyframe. The final MP4 is reopened for timing checks before copying through Android's document provider. Reserve free space for both parts and the final copy.
5. Pause keeps the completed prefix. Stop and discard removes the unfinished job. Published formats remain available. **Projects → Paused exports** starts recovery with the saved snapshot. Android notification permission controls visibility of the progress actions.

### Image sequences and wide color

`PngSequence` streams numbered RGBA8 PNGs and a rate manifest inside one ZIP. Pixel rows are straight alpha, sRGB. Removing an opaque layer in the edit is necessary to expose transparency. Audio-driven motion can still use the project audio.

`WideSource` accepts one linear TOP source or adjacent trimmed Timeline shots. Source and edit rates must match with one sample per expected frame. One project uses one transfer, BT.2020 PQ or HLG, and compatible ten-bit HEVC, AV1 or VP9 input. Supported static operators include selected Transform settings, Blur, Level, Pixelate, Mirror, Invert, Chroma Key, HSV Adjust, Threshold and Edge Detect. Effect options and edit structure undergo validation before rendering.

`WideColorExport` uses a separate Media3 GPU path with three explicit choices. Retaining HDR needs Android 13+ and a compatible HEVC Main 10 HDR editing encoder. Tone mapping to SDR requires compatible OpenGL processing on Android 10+ or codec processing on Android 12+. The output is reopened to verify size, frame clock, color tags, audio presence and, for retained HDR, coded Main 10 bit depth. Unsupported edits and encoder downgrades raise an error. PNG and HDR jobs run in one pass. Segmented recovery belongs to the SDR MP4 modes.

## Build and verify

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. The source archive includes prebuilt JNI libraries, so a standard Gradle build does not need a local NDK. Set `ANDROID_HOME` and `JAVA_HOME`. On the first build allow Gradle to obtain its wrapper, plugins and Media3 dependencies.

```sh
./gradlew assembleDebug :app:lintDebug
```

To rebuild or modify the native code, use Linux x86-64, the full Android NDK r27c, GNU Make, GNU coreutils, sed, tar and xz. Use a writable executable directory with free space. The NDK provides Clang, headers, `glslc` and `spirv-val`.

```sh
export ANDROID_NDK_HOME=/path/to/android-ndk-r27c
export WORK="$PWD/build/native"
JOBS=2 bash tools/native/build.sh
./gradlew assembleDebug
```

`build.sh engine` rebuilds the shaders and CPU rasterizer. `build.sh codec` builds the local media readers. `deps` only builds the configured FFmpeg archives. A complete build updates all four ABIs in `app/src/main/jniLibs`. An `ABIS` override, for example `ABIS=arm64-v8a`, is useful for local iteration. Rebuild all four before distribution. Use a new empty `WORK` after changing FFmpeg sources, configure flags or NDK versions. The build script verifies the upstream tarball on extraction. Rebuild modified sources by editing the extracted tree in `$WORK/ffmpeg-7.1.6` before running `build.sh codec` in that workspace. This relinks the component into `libtscodec.so`. Repackage with Gradle and sign with your own Android key. Gradle debug builds use the machine's local debug certificate.

### Host checks

These commands run without any Android runtime. Supply the real `android-json-0.0.20131108.vaadin1.jar` from Maven Central as `JSON_JAR`. Use a Linux C++17 compiler, zlib development headers, a Vulkan loader with a working ICD and the desktop FFmpeg 7 CLI for fixture generation. The host CLI needs x264, x265, libvpx, MP3, Opus and Vorbis encoders. A software Vulkan ICD is suitable for functional checks. Set `VK_ICD_FILENAMES` if your system needs an explicit driver selection.

```sh
export JSON_JAR=/path/to/android-json-0.0.20131108.vaadin1.jar
bash tools/export-check/run.sh
bash tools/native/vulkan-check.sh
bash tools/native/video-check.sh
bash tools/native/integration-check.sh
bash tools/native/render-example.sh "$PWD/build/chroma-drift.mp4"
```

- The host tests use the Android app classes, real JNI functions, generated fixtures and small substitutes for Android framework I/O. They check planner eligibility, color and opacity, transformed edges, alpha fallback, repeated seeks, rate conversion, stereo channels, frame durations, cache limits, timeline edits and export coordination.
- `render-example.sh` is optional and requires a new output filename. It renders all 180 frames of Chroma Drift with the app's FP16 graph and sends BGRA pixels to the host encoder. The script checks for repeated pictures and unexpected fallback. The video demonstrates the graph renderer. Android MediaCodec requires separate device measurements.
- Hardware-only checks remain important. On a phone, compare Auto and FP16, seek a rotated clip, export a square Timeline mix with different left and right tones, cancel a job, test a low-memory project and compare direct Surface export to standard MP4 with the same SDR source. Check frame count, colors, audio timing and thermal behavior.

## Source and licensing

The app's own sources are covered by the [MIT license](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/LICENSE). FFmpeg 7.1.6 is a separate LGPL 2.1-or-later component. The build links selected libavformat, libavcodec, libavutil, libswscale and libswresample components into `libtscodec.so`. Network protocols, external libraries, GPL components, encoders and command-line programs are disabled in this build. The Linux test encoders are separate system tools.

- [Complete upstream archive](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/third_party/ffmpeg/ffmpeg-7.1.6.tar.xz) · [Original distribution](https://ffmpeg.org/releases/ffmpeg-7.1.6.tar.xz)
- SHA-256 `d1406dea139dba8b99409d78222272fe25fe30cc5dad7e11c70874f45e4ed17f`
- [Native build recipe](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/tools/native/build.sh) · [Notices](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/app/src/main/assets/licenses/NOTICE.txt) · [LGPL v2.1](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/app/src/main/assets/licenses/FFmpeg-LGPL-2.1.txt)
- Native sources live in `app/src/main/cpp`. Distribute the complete corresponding source and build scripts with the APK, including the unmodified archive and relinking instructions.
