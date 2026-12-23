# Export checks on the host JVM

Run the debug build first. Use Bash, JDK 17, Android SDK 35, the Gradle dependencies cached by this project and the desktop JSON implementation from Maven Central, `com.vaadin.external.google:android-json:0.0.20131108.vaadin1`. Set `ANDROID_HOME` and `JSON_JAR` (absolute path to that jar), then run `bash tools/export-check/run.sh` from the project root. This check uses Gradle offline. It does not install an application.

The harness loads the Android application's compiled Java classes. Test doubles provide array-backed bitmaps, simplified scaling, a simulated media timeline and an artificial Media3 consumer. It checks matching frames, binding/feedback history, precise presentation timestamps, source-frame reuse, queue retries, aspect ratios and cache limits. The two JSON files in `projects` are ordinary TouchSensor documents with visually identical animated output.

Treat times as comparisons of CPU algorithms on the same host. These checks do not execute Android graphics, EGL, codecs, real media decoding, audio playback or MP4 storage. The graphics doubles only implement the operations needed by these fixtures. Check transparency and codec compatibility on hardware before publishing a release.

## Multitrack Timeline

`TimelineCheck` verifies cuts, reverse playback timing, beat markers, graph parameters, the 16 original effects, a two-source node transition, an adjustment layer, key interpolation, grades, mask tracking, waveform analysis, sample placement and WAV mixing. The history fixture covers a 40-version cap, recovery after a corrupt latest file, preset storage and restoration. It compares all 180 frames of [Tidal Shift](../../examples/tidal-shift.touchsensor.json) at 96 × 54 using the preview and production export frame entry points with simplified host graphics. It also compares all 486 frames of [Signal Bloom](../../examples/signal-bloom.touchsensor.json) at the same size and checks track visibility, muting and trim recovery. The standalone `TimelineExample` utility can regenerate the projects and RGB frames.

`TimelineEditCheck` compares all 288 frames of [Focus Lab](../../examples/focus-lab.touchsensor.json) and a 108-frame sequence covering the 36 new recipes through preview and export. It checks 1×1, portrait and square inputs, alpha, cover and inset behavior, tracking keys, trim timing, preset transfer, random seeks, audio zoom, bypass and strength. Run `TimelineExample project.json preview.rgb focus` from the harness to regenerate the sample and raw RGB preview at 640×360.

`TimelineLookCheck` renders the 100 gallery presets on a shared fixture, checks for duplicate and unchanged results and exercises eight node transitions at the start, midpoint and end.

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

The 1.41 source includes a small independent test runner. Use an isolated Android emulator or a test device with a compatible debug signing key. Set `ANDROID_SERIAL` when multiple devices are connected. Start the emulator separately. The commands below install the two debug packages and run the tests on that device.

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e mode all com.nodeframe.mobile.test/com.nodeframe.mobile.TimelineDeviceCheck
```

Look for `PASS TimelineDeviceCheck all` and `INSTRUMENTATION_CODE: -1`. To isolate a failure, replace `all` with `ui`, `art`, `video` or `audio`. The UI test opens a temporary Timeline, inserts a scene, splits it, checks undo, redo, full screen, reload, fade phase, template timing and the keyframed value after a seek. The graphics test draws each graphic at frame 40 on Android Canvas and compares scene midpoints at 160 × 90 using the preview and export renderers. Each MP4 check runs the production VideoExporter directly into a temporary cache file and reads its tracks and timestamps with MediaExtractor. The audio fixture uses decoded mono PCM from a 440 Hz tone and exercises reverse, split, mixing and AAC encoding. These checks do not exercise the system picker, foreground service lifecycle, real audio input or hardware-specific encoders. The test APK is separate from the application.

The host suite now also runs `EditTimingCheck` for repeated splits, one-frame cuts, in/out animation, trails, graphic template timing, reverse trims, mask and effect keys, trimmed curve boundaries and a transient in the final 10 ms of a source frame.
