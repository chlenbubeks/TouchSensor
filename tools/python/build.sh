#!/bin/bash
# API 24, NDK r27c. Run from the checkout, using host JDK 17 for host tests.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
work=${PY_WORK:-"$root/build/python"}
mkdir -p "$work/upstream"
cd "$work"
echo "cbbfd2619037e93704bd120c51a1212ce293914a0229ef5dc80342f71b62f089  $root/third_party/micropython/core-1.29.0.tar.xz" | sha256sum -c -
tar xJf "$root/third_party/micropython/core-1.29.0.tar.xz" -C upstream
cp "$root/tools/python/"{mpconfigport.h,tsruntime.c,embed.mk} .
# JSON loads uses the internal string reader. Do not register io or open.
sed -i "s/^#if MICROPY_PY_IO$/#if MICROPY_PY_IO || MICROPY_PY_JSON/" "upstream/py/objstringio.c"
make -f embed.mk -j2 > gen.log 2>&1 || { tail -36 gen.log;exit 1; }
mp=micropython_embed
src=(tsruntime.c "$mp"/py/*.c "$mp"/shared/runtime/*.c "$mp"/port/embed_util.c upstream/extmod/modjson.c)
flags=(-std=gnu11 -DNDEBUG -fPIC -fvisibility=hidden -ffunction-sections -fdata-sections -Os -I. -I"$mp" -I"$mp/port" -shared -Wl,--gc-sections,-z,relro,-z,now,--no-undefined)
if [[ ${1:-android} == host ]];then
  gcc "${flags[@]}" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" "${src[@]}" -lm -o libtspython.so
  exit 0
fi
bin=${ANDROID_NDK_HOME:?}/toolchains/llvm/prebuilt/linux-x86_64/bin
for abi in ${ABIS:-arm64-v8a armeabi-v7a x86 x86_64};do
  case "$abi" in
    arm64-v8a) target=aarch64-linux-android;;
    armeabi-v7a) target=armv7a-linux-androideabi;;
    x86) target=i686-linux-android;;
    x86_64) target=x86_64-linux-android;;
  esac
  echo "MicroPython for $abi"
  out="$root/app/src/main/jniLibs/$abi"
  mkdir -p "$out"
  "$bin/${target}24-clang" "${flags[@]}" "${src[@]}" -lm -latomic -Wl,-z,max-page-size=16384,-soname,libtspython.so -o "$abi.so"
  "$bin/llvm-strip" --strip-unneeded "$abi.so" -o "$out/libtspython.so"
done
