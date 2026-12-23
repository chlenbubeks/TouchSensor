package com.nodeframe.mobile;

final class NativeRaster {
    private static final boolean ready = load();
    private static boolean load() {
        try { System.loadLibrary("tsraster"); return true; }
        catch (UnsatisfiedLinkError unavailable) { return false; }
    }
    static boolean apply(int[] from, int[] to, int lines, int length, boolean vertical,
                         int[] offsets, float[] weights, float total, int mode) {
        if (!ready || !axisNative(from, to, vertical ? lines : length, vertical ? length : lines,
                vertical, offsets, weights, total, mode)) return false;
        EngineOptions.nativePasses.incrementAndGet();
        return true;
    }
    static boolean grade(int[] pixels, int count, int[] curves, float[] domain, TimelineGrade.Cube cube, float mix) {
        return ready && gradeNative(pixels, count, curves, domain, cube == null ? null : cube.data,
                cube == null ? 0 : cube.size, mix);
    }

    private static native boolean gradeNative(int[] pixels, int count, int[] curves, float[] domain,
                                               float[] lut, int size, float mix);
    private static native boolean axisNative(int[] input, int[] output, int w, int h, boolean vertical,
                                             int[] offsets, float[] weights, float sum, int mode);
}
