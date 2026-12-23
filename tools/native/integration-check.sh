#!/usr/bin/env bash
# Linux JDK + C++ checks, run after vulkan-check.sh and video-check.sh.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
cd "$root"
work=${WORK:-$root/build/native}
src="$root/app/src/main/cpp"
out="$work/integration"
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
: "${JAVA_HOME:?Set JAVA_HOME to the JDK path}"
: "${JSON_JAR:?Set JSON_JAR to the path of android-json-0.0.20131108.vaadin1.jar}"
test -s "$work/filter.inc"
test -s "$work/host/sample.mov"
mkdir -p "$out"
base=(-DTS_HOST_JNI -fPIC -shared -ffp-contract=off -O3 -std=c++17 -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -I"$root/tools/native")
g++ "${base[@]}" -I"$work" -I"$work/include" "$src/engine.cpp" -l:libvulkan.so.1 -o "$out/libtsengine.so"
g++ "${base[@]}" "$src/raster.cpp" -o "$out/libtsraster.so"
(cd "$work/host"
 g++ "${base[@]}" -I. -I"$work/ffmpeg-7.1.6" "$src/decoder.cpp" -Wl,--start-group libavformat/libavformat.a libavcodec/libavcodec.a libswscale/libswscale.a libswresample/libswresample.a libavutil/libavutil.a -Wl,--end-group -lz -lpthread -lm -o "$out/libtscodec.so")
./gradlew --offline -q -I "$root/tools/export-check/test-classpath.gradle" :app:exportTestClasspath > "$out/classpath"
compiled=$(sed -n 's/^EXPORT_CP=//p' "$out/classpath")
test -n "$compiled"
cp="$JSON_JAR:$sdk/platforms/android-35/android.jar:$compiled"
mapfile -t files < <(find tools/export-check/stubs tools/export-check/decode -name '*.java' -print)
javac -cp "$cp" -d "$out" "${files[@]}" tools/export-check/EngineCheck.java tools/native/IntegrationCheck.java tools/native/ChromaCheck.java tools/native/StereoCheck.java
java -XX:ErrorFile="$out/hs_err_pid%p.log" -Xms64m -Xmx512m --add-opens=java.base/java.io=ALL-UNNAMED -Djava.library.path="$out" -cp "$out:$cp" com.nodeframe.mobile.IntegrationCheck "$work/host"
