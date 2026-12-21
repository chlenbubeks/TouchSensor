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

## Motion graphics in 1.3

The last stage of `run.sh` compiles the Java2D stand-ins in `motion/android/graphics` into their own classpath ahead of the other test doubles. They are never packaged in the Android app. `MotionCheck` tests all 32 templates, layer placement and copying, timing, transparency, the four repeater layouts, animated parameters, freeze, reverse, all motion loops and transitions, trail continuity and path distance. It renders all 360 frames of Kinetic through the monitor and export frame paths at 96 × 54. This exercises the app's drawing code on the host. Android fonts, rasterization, hardware encoding, touch input and frame rate on a device can differ.

To regenerate the example and optional offline gallery, run the following from this directory in the same shell as the final stage of `run.sh`, before its temporary directory is removed. Use JDK 17, FFmpeg with libwebp and libx264, and Python 3 with Pillow.

```bash
export CLASSPATH="$out/motion:$out/check:$cp"
java -Djava.awt.headless=true -Xmx512m com.nodeframe.mobile.MotionExample ../../examples/kinetic.touchsensor.json "$out/kinetic.rgb"
ffmpeg -f rawvideo -s 640x360 -r 30 -pix_fmt rgb24 -i "$out/kinetic.rgb" -c:v libx264 -preset fast -crf 18 -pix_fmt yuv420p -movflags +faststart Kinetic.mp4
java -Djava.awt.headless=true -Xmx512m com.nodeframe.mobile.MotionCatalog "$out/cards"
for file in "$out"/cards/*.rgb
do
  ffmpeg -loglevel error -f rawvideo -s 320x180 -r 10 -pix_fmt rgb24 -i "$file" -c:v libwebp_anim -compression_level 3 -quality 83 -loop 0 "${file%.rgb}.webp"
done
python3 motion/catalog.py "$out/cards" Motion.html
```
