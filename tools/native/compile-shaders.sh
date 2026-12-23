#!/usr/bin/env bash
# An offline-specialized kernel for each FP16 operation keeps register usage
# independent of unrelated effects. Primary and secondary sources share a kernel.
set -euo pipefail
src=$1
work=$2
mkdir -p "$work"
{
    for op in {0..20}; do
        if ((op==2)); then
            file=filter8
        else
            file=filter
        fi
        glslc --target-env=vulkan1.0 -O -DTS_OP="$op" "$src/$file.comp" -o "$work/pass-$op.spv"
        spirv-val --target-env vulkan1.0 "$work/pass-$op.spv"
        echo "static const uint32_t kernel$op[] = {"
        od -An -v -tx4 "$work/pass-$op.spv" | sed -E 's/([0-9a-f]{8})/0x\1,/g'
        echo "};"
    done
    echo 'struct ShaderCode {const uint32_t* words; size_t size;};'
    echo 'static const ShaderCode kernels[] = {'
    for op in {0..20}; do echo "{kernel$op, sizeof(kernel$op)},"; done
    echo '};'
} > "$work/filter.inc.tmp"
mv "$work/filter.inc.tmp" "$work/filter.inc"
