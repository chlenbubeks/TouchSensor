#!/usr/bin/env bash
# Host JVM only. No Android device, emulator or SDK installation actions.
set -euo pipefail
cd "$(dirname "$0")"
here=$PWD
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
json=${JSON_JAR:?Set JSON_JAR to the absolute path of android-json-0.0.20131108.vaadin1.jar}
test -r "$json"
test -r "$sdk/platforms/android-35/android.jar"
(cd ../.. && ./gradlew --offline -q -I "$here/test-classpath.gradle" :app:exportTestClasspath) > "$out/gradle"
compiled=$(sed -n 's/^EXPORT_CP=//p' "$out/gradle")
test -n "$compiled"
cp="$json:$sdk/platforms/android-35/android.jar:$compiled"
mapfile -t folder < <(find folder -name '*.java' -print)
javac -cp "$cp" -d "$out/folder" "${folder[@]}" stubs/android/content/Context.java stubs/android/net/Uri.java
java -cp "$out/folder:$cp" com.nodeframe.mobile.FolderCheck
mapfile -t graphics < <(find stubs decode -name '*.java' -print)
javac -cp "$cp" -d "$out/check" "${graphics[@]}" ./*.java
for test in TraceCheck BatchCheck BeatTrackerCheck Studio165Check CatalogCheck BandCheck EnvelopeCheck DeliverySignalCheck StudioCheck ControlCheck Geometry16Check ArchiveCheck EngineCheck TimelineLookCheck CutEditCheck BeatEditCheck SceneCutCheck Studio162Check ClipSpeedCheck TimelineEditCheck TimelineCheck MontageCheck RhythmCheck AnimationCheck ExportRegression ProjectionCheck MovieCheck ExportCacheAudit ProjectsAudit DecodeAudit IndexedFrameProbe CompareAudit
do
  java -Xms512m -Xmx512m -cp "$out/check:$cp" "com.nodeframe.mobile.$test" pts.txt
done
# Test the streaming loop with deterministic packet and GL doubles, separate from other fixtures.
javac -cp "$out/check:$cp" -d "$out/stream" stream/android/media/*.java stream/*.java
java -Xmx512m -cp "$out/stream:$out/check:$cp" com.nodeframe.mobile.StreamCheck
java -Xmx512m -cp "$out/stream:$out/check:$cp" com.nodeframe.mobile.WindowCheck
java -Xmx256m -cp "$out/stream:$out/check:$cp" com.nodeframe.mobile.DecoderColorCheck
java -Xmx512m -Djava.io.tmpdir="$out" -cp "$out/stream:$out/check:$cp" com.nodeframe.mobile.GraphVideoProbe
java -Xmx512m -Djava.io.tmpdir="$out" -cp "$out/stream:$out/check:$cp" com.nodeframe.mobile.WindowAudio
java -Xmx512m -Djava.io.tmpdir="$out" -cp "$out/stream:$out/check:$cp" com.nodeframe.mobile.PlainMonitor
java -Xms128m -Xmx128m -cp "$out/check:$cp" com.nodeframe.mobile.DecodeAudit > "$out/small.tsv"
awk -F '\t' '$1=="4K" && $9==30 && $11==30 {pass=1} END{exit !pass}' "$out/small.tsv"
mapfile -t queue < <(find queue -name '*.java' -print)
javac -cp "$cp" -d "$out/queue" "${queue[@]}"
java -Dtouchsensor.probeQueue=true -Dtouchsensor.probeCover=true -cp "$out/queue:$cp" com.nodeframe.mobile.TurboCadenceProbe

# Keep the Java2D Canvas implementation isolated from the other test doubles.
javac -cp "$out/check:$cp" -d "$out/motion" motion/android/*/*.java motion/*.java
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
g++ -DTS_HOST_JNI -O3 -ffp-contract=off -pthread -fPIC -shared -std=c++17 \
    -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
    ../../app/src/main/cpp/raster.cpp -o "$out/libtsraster.so"
java -Xcheck:jni -Xmx256m -Djava.library.path="$out" -cp "$out/check:$cp" com.nodeframe.mobile.RasterEffectCheck
PY_WORK="$out/native-python" bash ../python/build.sh host
java -Djava.awt.headless=true -Xmx512m -Djava.library.path="$out/native-python" -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.ScriptingCheck
java -Djava.awt.headless=true -Xmx256m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.EditTimingCheck
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.ImpactCheck
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.ImpactSpeed --concurrent
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.TimelineSpeed
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.FastPathCheck
java -Djava.awt.headless=true -Xmx256m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.TraceCompositorCheck
java -Djava.awt.headless=true -Xmx256m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.BenchCheck
java -Djava.awt.headless=true -Xmx384m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.PreviewRunCheck
javac -cp "$out/motion:$out/check:$cp" -d "$out/preview" preview/android/os/*.java preview/*.java
java -Djava.awt.headless=true -Xmx256m -cp "$out/preview:$out/motion:$out/check:$cp" com.nodeframe.mobile.PreviewScheduleCheck
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.WarpCheck
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.DeliveryCheck
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.Studio16Examples
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.RidgeFilm
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.SunsetLine
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.PulseCut
if [[ ${MEASURE_PLAYBACK:-0} == 1 ]]; then
    java -XX:ActiveProcessorCount=2 -Xms256m -Xmx640m -Djava.awt.headless=true -Djava.io.tmpdir="$out" -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.PlaybackMeasure
fi
if [[ -n ${PULSE_OUT:-} ]]; then
    CLASSPATH="$out/motion:$out/check:$cp" bash motion/pulse.sh "$PULSE_OUT"
fi
if [[ -n ${SUNSET_OUT:-} ]]; then
    CLASSPATH="$out/motion:$out/check:$cp" bash motion/sunset.sh "$SUNSET_OUT"
fi
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.GuideCheck
if [[ -n ${RIDGE_OUT:-} ]]; then
    CLASSPATH="$out/motion:$out/check:$cp" bash motion/ridge.sh "$RIDGE_OUT"
fi
java -Djava.awt.headless=true -Xmx512m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.MotionCheck

if [[ -n ${MOTION_OUT:-} ]]; then
    CLASSPATH="$out/motion:$out/check:$cp" bash motion/generate.sh "$out" "$MOTION_OUT"
fi

# Uses real FFmpeg video and AAC packets and AndroidX's pure-Java MP4 writer.
if [[ ${SPLICE_CHECK:-0} == 1 ]]; then
    mkdir -p "$out/splice"
    javac -cp "$out/check:$cp" -d "$out/splice" $(find splice -name '*.java')
    CLASSPATH="$out/splice:$out/check:$cp" python3 splice/check.py "$out/splice"
fi
