package com.nodeframe.mobile;

/** Decode enough of the short axis for a center crop. A 1920x1080 source
 * filling a 1080 square needs the whole 1920-pixel edge, not 1080x608. */
final class DecodeSize {
    private DecodeSize() {}

    static int cover(int sw, int sh, int width, int height, boolean splitAlpha) {
        return cover(sw, sh, width, height, splitAlpha, Runtime.getRuntime().maxMemory());
    }

    static int cover(int sw, int sh, int width, int height, boolean splitAlpha, long heap) {
        int base = Math.max(1, Math.max(width, height));
        if (sw < 1 || sh < 1 || width < 1 || height < 1) return base;
        int longest = Math.max(sw, sh);
        if (longest <= base) return base;
        int visibleHeight = splitAlpha ? Math.max(1, sh / 2) : sh;
        double zoom = Math.max(width / (double)sw, height / (double)visibleHeight);
        // Limit only the incremental work, without shrinking the existing output.
        // Leave room for both clip inputs, effect scratch, cache and the encoder.
        long pixels = Math.min(8_388_608L, Math.max(0, heap) / 32L);
        double cap = Math.sqrt(pixels / ((double)sw * sh));
        int needed = (int)Math.ceil(longest * Math.min(zoom, 1.0) - 1e-7);
        int available = (int)Math.floor(longest * Math.min(cap, 1.0) + 1e-7);
        return Math.max(base, Math.min(8192, Math.min(needed, available)));
    }
}
