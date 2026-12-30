# MicroPython for TouchSensor 1.7

The interpreter runs in an Android service with its own isolated UID. The embedded port uses bytecode, double precision floats, big integers, Unicode, math and JSON.

## Source

* [MicroPython v1.29.0](https://github.com/micropython/micropython/tree/v1.29.0) at commit 0fd6c573ea815774668bbb16b8e197c8822368b2
* GitHub tag tarball SHA-256 8072f6ad42c0e3bbfca88ed09bf8f1106ce207a39129af920f70081b8f2fe286
* Bundled build subset SHA-256 cbbfd2619037e93704bd120c51a1212ce293914a0229ef5dc80342f71b62f089
* The subset includes the core, embedded port, required shared files, JSON implementation and [license](LICENSE). The APK contains the notice at assets/licenses/MicroPython.txt.
* The build script enables the private string reader for the JSON parser in the extracted tree. External imports and the Python I/O module remain disabled. The JNI wrapper and port configuration are under tools/python.

## Rebuild

Use Linux x86-64 with Bash, tar, xz, GCC, make, Python 3 and a JDK. From the repository root run the following commands with JDK 17 and NDK r27c.

~~~sh
export JAVA_HOME=/path/to/jdk-17
export ANDROID_NDK_HOME=/path/to/android-ndk-r27c
bash tools/python/build.sh android
./gradlew assembleDebug
~~~

This builds libtspython.so for arm64-v8a, armeabi-v7a, x86 and x86_64 with API 24 and 16 KiB page alignment. Set ABIS to a space-separated subset for local development. Prebuilt libraries are included for Gradle-only builds. The desktop JNI checks use the same C implementation. Use a separate working directory for a host build.

~~~sh
PY_WORK="$PWD/build/python-host" bash tools/python/build.sh host
~~~
