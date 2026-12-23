#!/usr/bin/env bash
# Host Vulkan 1.0 driver. Set VK_ICD_FILENAMES to select a particular driver.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
ndk=${ANDROID_NDK_HOME:?Point ANDROID_NDK_HOME at Android NDK r27c}
work=${WORK:-$root/build/native}
tc="$ndk/toolchains/llvm/prebuilt/linux-x86_64"
export PATH="$ndk/shader-tools/linux-x86_64:$PATH"
src="$root/app/src/main/cpp"
mkdir -p "$work/include"
ln -sfn "$tc/sysroot/usr/include/vulkan" "$work/include/vulkan"
ln -sfn "$tc/sysroot/usr/include/vk_video" "$work/include/vk_video"
bash "$root/tools/native/compile-shaders.sh" "$src" "$work"
g++ -std=c++17 -O2 -I"$work" -I"$work/include" -I"$src" "$root/tools/native/vulkan-check.cpp" -l:libvulkan.so.1 -o "$work/vktest"
"$work/vktest" "$@"
