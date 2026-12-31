---
name: touchsensor-android
description: Develop and verify the TouchSensor Android codebase. Use when adding a built-in TOP, MATH, AUDIO or GEO operator, fixing render paths, preserving project compatibility or preparing an APK with matching source.
---

# Change the Android application

Start at the [TouchSensor repository](https://github.com/chlenbubeks/TouchSensor). Check the target version in `app/build.gradle` and read the [source map and verification matrix](references/development.md) for the 1.71.5 baseline. Inspect git status and preserve local edits. When the request is a creative effect, consider whether an importable plugin or existing graph already satisfies it.

## Implement a built-in node

1. Trace an adjacent working operator from the inspector to serialization and playback. Search for `MATH_CLAMP` for a numeric example. Follow `GraphDocument.Type`, port categories, channel metadata, `NodeHelp`, `NodeReference` and `ValueSignals`. Code lives under `app/src/main/java/com/nodeframe/mobile`. Keep stable enum keys and parameter order. Append controls with compatible defaults. Preserve old binding indices.
2. For a clamped value test a missing input, reversed bounds, equal bounds, negatives and all six channels. For TOP, compare CPU reference, accelerated render and fallback on odd content bounds, transparent borders and mixed sizes. Ensure `TopProgram` traverses every dependency. Preserve state on repeated timestamps and reset at seeks where required. Keep preview resolution independent of exported dimensions.
3. For any schema change test a previous file and round-trip the new file through `TextProject.read` and `TextProject.write` or `Timeline`. Check duplicate inputs, wrong port categories, cycles and missing IDs. Compare English and Russian help, catalog entries and defaults. Refresh the relevant guide, examples and catalog checks under `tools/export-check`.
4. Keep cache keys sensitive to animation, source time, bindings and output dimensions. For a decoder change inspect both stream and fallback paths, startup, repeated PTS, seeks, end of stream, HDR rejection and lifecycle cancellation. See `ENGINE.md` and the **touchsensor-performance** skill for measurements.

## Run checks from the repository root

Use JDK 17, Android SDK 35, Build Tools 35.0.0 and the Gradle wrapper. Read `tools/export-check/README.md` for host dependencies. The optional splice checks use FFmpeg. Use the device testing policy from the request.

~~~sh
./gradlew assembleDebug :app:lintDebug :app:assembleDebugAndroidTest
./gradlew :app:assemblePerformance
SPLICE_CHECK=1 bash tools/export-check/run.sh
~~~

`assembleDebugAndroidTest` compiles the test package. Record physical-device verification separately. For raster C++ changes set `ANDROID_NDK_HOME` to NDK r27c and run `bash tools/native/build.sh raster` before rebuilding. Confirm all four shipped ABIs match source.

[CheckAssets.java](scripts/CheckAssets.java) parses a list of project and plugin files with the real app readers and round-trips the projects. Run after building debug, with `JSON_JAR` pointing to the host org.json implementation used by the export checks. Put that implementation before android.jar. From a checkout containing these skills on Linux or macOS run the following.

~~~sh
classes=app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes
cp="$JSON_JAR:$classes:$ANDROID_HOME/platforms/android-35/android.jar"
out=$(mktemp -d)
javac -cp "$cp" -d "$out" skills/touchsensor-android/scripts/CheckAssets.java
java -cp "$out:$cp" com.nodeframe.mobile.CheckAssets skills/*/assets/*json
~~~

## Hand off an update

Use `app/build/outputs/apk/performance/app-performance.apk` for local performance comparisons. ART optimizations are enabled and the in-app Debug menu remains available. This variant uses the local debug certificate. Compare the signer with an older install before advising an update. Preserve projects before any uninstall. Verify package ID, version, min SDK, ABIs, signature and checksums. Pair the APK with its matching source, wrapper, license and rebuild instructions. Check the archive for keys, credentials, device reports and local paths. Report host results, phone results and untested paths distinctly. Publish only to the destination authorized by the user.
