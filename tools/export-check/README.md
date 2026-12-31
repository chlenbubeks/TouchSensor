# Export checks on the host JVM

Run the debug build first. Use Bash, JDK 17, Android SDK 35, the Gradle dependencies cached by this project and the desktop JSON implementation from Maven Central, `com.vaadin.external.google:android-json:0.0.20131108.vaadin1`. Set `ANDROID_HOME` and `JSON_JAR` (absolute path to that jar), then run `bash tools/export-check/run.sh` from the project root. This check uses Gradle offline. It does not install an application.

The harness loads the Android application's compiled Java classes. Test doubles provide array-backed bitmaps, simplified scaling, a simulated media timeline and an artificial Media3 consumer. It checks matching frames, binding/feedback history, precise presentation timestamps, source-frame reuse, queue retries, aspect ratios and cache limits. The two JSON files in `projects` are ordinary TouchSensor documents with visually identical animated output.

Treat times as comparisons of CPU algorithms on the same host. The core checks use substitutes for Android graphics, EGL, codecs, media decoding, audio playback and MP4 storage. The graphics doubles only implement the operations needed by these fixtures. Check transparency and codec compatibility on hardware before publishing a release.

## Version 1.71.3 coverage

BenchCheck runs all CPU-testable scene paths through the host graphics doubles with a 256 MiB heap. It also checks the textured model, frame statistics, error isolation, recovery journal, thermal guard and cancellation. The separate Android test APK includes an opt-in TimelineDeviceCheck mode named benchmark for the six hardware paths. These comprise the two clips, a layered video, the GLB through the Android provider and two GLSL programs. The debug menu in the main APK needs no test APK. Recreate the fixtures with Python 3 and FFmpeg with libx264 and libx265 via python3 tools/export-check/bench-assets.py.

## Version 1.71.2 coverage

BatchCheck holds an indexed request open and verifies that the current block remains readable. It also covers failed speculation, jumps, pause and EOF. DecoderColorCheck injects AVC and HEVC format changes, real and empty HDR fields, P010 and invalid values. Studio162Check includes source-limited playback and a multi-second composite. TraceCheck separates Play segments and editor cancellation.

The host suite builds libtsraster with g++ and JDK headers. RasterEffectCheck compares Java and native output on 175 render cases, including concurrent work, odd sizes, partial transparency and resampling. RasterChainMeasure takes one output filename for raw ARGB frames and prints an optional six-effect CPU benchmark. Run it with the same classpath as RasterEffectCheck and use a fresh path for each version. Compare files byte for byte. This benchmark excludes codec, GL, audio, UI and muxing.

## Version 1.71.1 coverage

TraceCheck exercises opt-in recording, concurrent workers, stop/resume, redaction, lifetime limits, approximate latency, p95 and clipboard bounds. TraceCompositorCheck compares all 60 rendered frames of a Timeline fixture with logging off and on. WindowFeed and PlainMonitor check the renderer and decoder instrumentation with deterministic doubles. See the physical-phone checklist for Android clipboard, file destination, SoC, thermal and playback checks.

## Version 1.71 coverage

WindowCheck compares 74,736 requests against the indexed selector, including VFR, resampling, repeated times, jumps, EOS and ties. It checks missing pictures, cuts, transitions and reuse guards. The simulated codec and texture boundaries count packets and full RGBA transfers. WindowFeed drives the application loader through a mixed timeline with backpressure and checks all output timestamps. PlainMonitor counts bitmap allocations for 120 opaque 1080p frames. WindowAudio checks all bytes of a minute of stereo PCM and reports host preparation time.

Run python3 tools/export-check/window-gl.py on a Linux system with Mesa EGL and OES external image support for the separate real shader test. The Android test APK has an optional movie mode for physical hardware. It uses a temporary AVC fixture to check compressed reuse when applicable, frame-rate conversion and a short overlay. Device tests require Auto and working hardware acceleration.

## Version 1.7 coverage

The Python checks also need Linux with GCC, GNU make, Python 3, tar, xz, sha256sum and a JDK containing the JNI headers. The wrapper builds the bundled MicroPython source into a temporary directory. No Python packages or separate interpreter installation on the phone are required.

`ScriptingCheck` executes all twelve templates through the host JNI build. It checks failure recovery, access decisions, multi-command rollback, editor snapshots, graph and clip bake, reverse seeks, audio mapping, cancel and saved projects. Java2D supplies the motion graphics surfaces. See [the runtime guide](../../third_party/micropython/README.md) for Android ABI rebuilds. Android Binder isolation, keyboard behavior and real codec output need device testing.

## Version 1.67 coverage

`PreviewRunCheck` covers monitor sizes, memory limits, random cache spans, replay from disk, JPEG seek, low storage and isolation from the MP4 renderer. The JPEG test uses ImageIO on the host. `PreviewScheduleCheck` runs the compiled preview scheduler with a deterministic main queue, worker queue and simulated lifecycle. The harness is isolated from the other Android doubles. See PHONE-CHECKS.md for real device playback and audio checks.

## Version 1.66 coverage

BeatTrackerCheck exercises spectral detection and tempo estimation against synthesized PCM with known onsets, quiet attacks, offbeat decoys, a tempo change and silence. It checks reverse playback, trim, spacing, cancellation, delayed input events and single-take marker edits. PulseCut checks the spectral modes against the included project's 16 reference positions. AudioTrack timing and Android gestures require a phone.

## Version 1.65 coverage

Studio165Check covers gallery filtering and ordering, layout calculations, missing-media snapshots, template copies, movie trim, time input, A/V sync at six rates, reverse timing, marker anchors, selected PCM samples, cancellation and the Match Cut sample. Platform permission dialogs, gallery providers and native playback require a phone. See PHONE-CHECKS.md.

## Version 1.64 coverage

`FastPathCheck` exercises active-layer indexing, reverse and random access, static-run guards, real frame loader timestamps with a retrying consumer, replay invalidation, exact RGB interpolation, opaque composite modes and video format eligibility. `StreamCheck` runs the app's decoder loop with packet and GL doubles, including missing frames and release. `ExportCacheAudit` covers graph monitor caching and dynamic branches. The device checklist covers actual codec output and crop, color and thermal behavior.

Set `MEASURE_PLAYBACK=1` to print one first pass and three warmed passes of a 40-picture 360 × 640 A–B loop plus five stereo resampling timings. The fixture uses synthetic numbered pictures, a 64 MiB cache and a seeded PCM buffer. It reads every completed picture and hashes its pixels. These timings exclude real Android decoding and display.

## Version 1.63 coverage

ClipSpeedCheck covers numeric entry, 616 rate changes, source boundaries, reversed trims, repeat edits, linked audio, marker positions and atomic failure. It checks stereo resampling and compares 122 frames through the preview and export code paths using indexed decoder test doubles.

## Version 1.62 coverage

The host suite checks sparse layer allocation and reload, shot detection, music transients and marker anchoring, timed FX, viewport constraints, parallel pixel work, sequential decode requests and reverse reads. The indexed reader tests use a decoder double. Time real decoding, preview and hardware encoding on a phone using [the device checklist](PHONE-CHECKS.md).

For the eight-second Pulse Cut video and editable project set `PULSE_OUT` to an absolute output directory and run the suite. Use `PULSE_CHECK=1` to render the bundled archive or leave it unset to regenerate the archive. FFmpeg needs libx264 and AAC. Allow about 1 GiB of temporary space. Each of 240 exported frames is compared to the reverse-seek preview. Audio is a synthetic 120 BPM click track for onset tests.

## Version 1.61 coverage

To rebuild the editable Sunset Line sample and silent preview, set `SUNSET_OUT` to an absolute output directory when running the host suite. This option needs FFmpeg with libx264, a desktop JDK and about 1 GiB of temporary space. `motion/SunsetArt.java` draws four original camera plates. `motion/SunsetLine.java` packs one video into the project, reopens it, renders 240 frames using the Timeline renderer and checks every frame against reverse-seek preview. Without the option, the suite still checks the packaged MP4, shot ranges, retiming, cue metadata and relinking.


Run from the root after `./gradlew assembleDebug`. Supply a local `JSON_JAR` as described above. For the optional splice test install Python 3, FFmpeg and ffprobe with libx264, libx265 and AAC. `RIDGE_OUT` enables the slower example renderer, which also needs FFmpeg with libx264, room for 180 raw 720p frames and a fresh output directory.

```bash
SPLICE_CHECK=1 bash tools/export-check/run.sh
RIDGE_OUT="$PWD/build/landscapes" bash tools/export-check/run.sh
```

| Tests | What they verify |
| --- | --- |
| CatalogCheck, GuideCheck | English and Russian JSON catalogs, 163 node IDs, 986 fixed slots including 18 named Transform fields, defaults, at least eight projects per guide and two example renders per language. |
| CutEditCheck, ImpactCheck | Portrait layout arithmetic, fixed cursor, loop boundaries, beat cuts, ripple edits, repeated and reversed frames, ten speed curves, crop anchors, 24 impact styles, transparency, cue timing and frame comparisons across cuts. |
| ControlCheck, EnvelopeCheck, StudioCheck, BandCheck | Channel routing, wire history, recorded gestures, interpolation outside a punch, tempo sections, speed integration and source alignment, clip splits, linked effects, mixer groups, stereo, envelopes and multiple sample formats. |
| ArchiveCheck, Geometry16Check | Actual ZIP streams, duplicate references, LUT and plugin round trips, storage ownership, corrupt input and rollback. Binary GLB, materials, texture mapping, named objects and fields. |
| WarpCheck, Studio16Examples, RidgeFilm | Homography, tracking, smoothing, crop, mesh deformation, parent transforms, shutter sampling, text ranges and editable scenes. The optional generator builds the original mountain GLB, a portable video project and an RGBA sequence. |
| DeliverySignalCheck, DeliveryCheck | Actual HEVC SPS bit-depth parsing, HDR eligibility, clocks, input fingerprints, pause during the first scan, renderer and decoder policy, cache identity, corruption, resume, effect history, format framing and decoded transparent PNG pixels. |
| SpliceCheck | Production packet scheduling through a host adapter and a Java Media3 MP4 writer. FFmpeg compares the decoded frames and packet payloads on both sides of two joins including a one-frame last part. The adapter verifies presentation timestamps before conversion to Media3's 48,000-tick track clock. |

Use [the physical device checklist](PHONE-CHECKS.md) for foreground notification actions, real MediaCodec and MediaMuxer behavior, project storage permissions, gestures, sensors, texture memory and HDR playback. Native Vulkan and FFmpeg integration tests have separate [instructions](../../ENGINE.md#host-checks).

## Multitrack Timeline

`TimelineCheck` verifies cuts, reverse playback timing, beat markers, graph parameters, the 16 original effects, a two-source node transition, an adjustment layer, key interpolation, grades, mask tracking, waveform analysis, sample placement and WAV mixing. The history fixture covers a 40-version cap, recovery after a corrupt latest file, preset storage and restoration. It compares all 180 frames of [Tidal Shift](../../examples/tidal-shift.touchsensor.json) at 96 × 54 using the preview and production export frame entry points with simplified host graphics. It also compares all 486 frames of [Signal Bloom](../../examples/signal-bloom.touchsensor.json) at the same size and checks track visibility, muting and trim recovery. The standalone `TimelineExample` utility can regenerate the projects and RGB frames.

`TimelineEditCheck` compares all 288 frames of [Focus Lab](../../examples/focus-lab.touchsensor.json) and a 108-frame sequence covering the 36 new recipes through preview and export. It checks 1×1, portrait and square inputs, alpha, cover and inset behavior, tracking keys, trim timing, preset transfer, random seeks, audio zoom, bypass and strength. Run `TimelineExample project.json preview.rgb focus` from the harness to regenerate the sample and raw RGB preview at 640×360.

`TimelineLookCheck` renders the 100 gallery presets on a shared fixture, checks for duplicate and unchanged results and exercises 20 node transitions at the start, midpoint and end.

## Animation and keyframes

`AnimationCheck` exercises all six interpolation shapes, end modes, short timelines, fractional input positions, parameter binding, graph history, project validation and compiled snapshot invalidation. It renders all 120 frames of [Orbit](../../examples/keyframe-orbit.touchsensor.json) at 160 × 160 through the standard and Turbo sessions, compares pixels after a project round trip and seeks out of order. A separate color test uses a 120 FPS clock. The checks run on the host JVM and do not test touch gestures, Android drawing, codecs or device speed.

## Beat, sequence and particles

`RhythmCheck` checks tap-tempo timing, 24–120 FPS transport, named channels, sequencing, interpolation, swing, signal routing, duplication, history, four particle presets, five emitter shapes and alpha compositing. It compares all 120 frames of [Pulse Garden](../../examples/pulse-garden.touchsensor.json) at 192 × 192 after a JSON round trip, then tests out-of-order seeking and the loop boundary. The checks use real Java graph and particle code with host bitmap doubles. They do not measure phone performance.

## MP4 destination

`FolderCheck` runs the compiled `ExportFolder` class with an isolated in-memory document provider and preferences. It covers reuse across instances, distinct Unicode file names, recording and export, rejection of read-only or temporary permissions, transient creation failure, replacing a directory, revocation, and preservation of previously held access. The Android picker, external storage providers and UI still require device testing.

## Montage

`MontageCheck` exercises frame selection, split and trim continuity, reversible edits, duration history, all eight transitions, alpha handling and invalid JSON. It renders both sides of a transition from one simulated movie at different offsets and tests six source changes with a return to the first reader. It also round-trips [Prism Cut](../../examples/prism-cut.touchsensor.json) and compares preview, normal export and optimized frames at 112 × 112 across all 240 frames. The Android file picker, codecs and gestures still require device testing.

## Motion design in 1.4

The last stage of `run.sh` compiles the Java2D stand-ins in `motion/android/graphics` into their own classpath ahead of the other test doubles. They never enter the Android app. `MotionCheck` and `SceneCheck` exercise all 112 templates, 24 layered scenes, 24 loops, 17 in/out poses, 26 key interpolation options, 16 paths, 12 additional blends and four track mattes. They test stored projects, mixed FPS, path controls, trace conversion, strokes, deterministic graphics and a runnable sample in SKILL.md. The tests compare the monitor and AdvancedExport frame paths for all 360 Kinetic and 720 Motion Lab frames at 96 × 54. See [the phone checklist](PHONE-CHECKS.md) for gestures, real audio and video, codec output and other device checks.

To regenerate the standalone preview, projects, gallery and ZIP in a separate directory, run the following from the repository root with the usual test environment set. The optional generator needs FFmpeg with libwebp_anim and libx264, Python 3, Pillow with animated WebP support, and roughly 1 GB of temporary space. Select a fresh output directory to keep previous copies.

```bash
export MOTION_OUT="$PWD/build/motion-1.4"
bash tools/export-check/run.sh
```

The optional generator renders original project frames on the JVM. It encodes the silent Motion Lab demo at 640 × 360 and 30 FPS, and gallery previews at 320 × 180 and 10 FPS. Projects are editable 1280 × 720 Timelines at 30 FPS. `CheckCatalog` opens all 136 projects directly from the final ZIP. The generator assigns fresh clip IDs on each run. Android font metrics and rasterization may differ.

## Android instrumentation

The test APK contains a separate instrumentation runner. Use a physical test phone with USB debugging and a matching debug certificate. Set `ANDROID_SERIAL` if more than one device is connected. The commands below install both debug packages and run the tests on that phone. The editor test creates a temporary project. Save any open edits first.

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e mode all com.nodeframe.mobile.test/com.nodeframe.mobile.TimelineDeviceCheck
```

Look for `PASS TimelineDeviceCheck all` and `INSTRUMENTATION_CODE: -1`. To isolate a failure, replace `all` with `ui`, `cut`, `art`, `video`, `audio` or `delivery`. The UI test opens a temporary Timeline, inserts a scene, splits it, checks undo, redo, full screen, reload, fade phase, template timing and the keyframed value after a seek. The graphics test draws each graphic at frame 40 on Android Canvas and compares scene midpoints at 160 × 90 using the preview and export renderers. Each MP4 check runs the production VideoExporter directly into a temporary cache file and reads its tracks and timestamps with MediaExtractor. The audio fixture uses the current stereo PCM cache with opposite polarity across channels and exercises reverse, split, mixing and AAC encoding.

Run `cut` or `all` full screen on a phone that honors app orientation requests. The Cut Edit test waits up to 15 seconds per layout or preview change. It clicks controls in a temporary Timeline, checks the centered playhead and the preview pixels with Flash enabled and bypassed, exercises undo, redo and a clip loop, returns to landscape and verifies the saved graph, dimensions, FPS and duration. Check gestures and audio playback separately using [the phone checklist](PHONE-CHECKS.md).

The `delivery` test uses private, temporary copies of Gyro Knot and North Ridge to check the asset provider, texture loading, source decoding and the Timeline graph. It decodes three transparent PNGs using Android, restarts a private job before its source check and after 96 encoded frames, writes one final blue frame and muxes a silent stereo AAC track. It inspects the MP4 timestamps and decodes both boundary colors. It uses the phone's available encoders and does not require a user-selected folder. It does not call the system picker or run a foreground service. Verify those and HDR editing separately using [the device checklist](PHONE-CHECKS.md).

The host suite now also runs `EditTimingCheck` for repeated splits, one-frame cuts, in/out animation, trails, graphic template timing, reverse trims, mask and effect keys, trimmed curve boundaries and a transient in the final 10 ms of a source frame.
