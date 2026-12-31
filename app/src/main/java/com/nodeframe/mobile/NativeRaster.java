package com.nodeframe.mobile;

final class NativeRaster {
    private static final boolean ready = load();
    private static boolean load() {
        try { System.loadLibrary("tsraster"); return true; }
        catch (UnsatisfiedLinkError unavailable) { return false; }
    }
    // These IDs and the float parameter layouts are private to raster_effects.h.
    static final int LENS = 1, MOTION = 2, CAMERA = 3, HSV = 4, CLEANUP = 5, SHARPEN = 6, SWEEP = 7;
    static final int TILE = 8, DISPLACE = 9, LOOKUP = 10, EMBOSS = 11, EDGE = 12, NOISE = 13, SPLIT = 14;
    static final int BALANCE = 15, BLOOM = 16, SLITS = 17, SHAKE = 18, IMPACT_RGB = 19, EXPOSURE = 20;
    static final int BOX = 21, GLOW_MIX = 22, GLOW_THRESHOLD = 23;
    private static final String[] timing = {"", "native.lens", "native.motionBlur", "native.camera",
            "native.hsv", "native.cleanup", "native.sharpen", "native.blurAxis", "native.tile",
            "native.displace", "native.lookup", "native.emboss", "native.edge", "native.noise", "native.rgbSplit",
            "native.balance", "native.bloom", "native.slits", "native.shake", "native.impactRGB", "native.exposure",
            "native.box", "native.bloomLevels", "native.bloomThreshold"};

    static boolean canFilter(int pixels) {
        // The reference implementation can work in small stripes on a low-memory device.
        return ready && EngineOptions.effective().mode != EngineOptions.COMPATIBLE
                && pixels >= 16384 && 4L * pixels <= Runtime.getRuntime().maxMemory() / 12;
    }

    static boolean filter(int op, int[] src, int[] dst, int w, int h, int[] extra, float... args) {
        if (!canFilter(src.length)) return false;
        long start = RenderTrace.tick();
        if (!filterNative(op, src, dst, w, h, extra, args)) return false;
        EngineOptions.nativePasses.incrementAndGet();
        RenderTrace.span(timing[op], start);
        return true;
    }

    private static native boolean filterNative(int op, int[] src, int[] dst, int w, int h,
                                               int[] extra, float[] parameters);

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
