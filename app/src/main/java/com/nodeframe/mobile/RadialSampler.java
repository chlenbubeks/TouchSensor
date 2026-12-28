package com.nodeframe.mobile;

import android.graphics.Bitmap;

/**
 * Exact eight-tap Impact zoom for opaque input. Alpha footprints keep the premultiplied sampler.
 * Each tap is an axis-aligned scale. Retain the two horizontally interpolated scanlines so that
 * adjacent output rows don't resample the same source neighbourhood.
 */
final class RadialSampler {
    private final TopEdit.Plane source;
    private final int w, h;
    private final float cy;
    private final float[] offsets = new float[7];
    private final int[][] columns = new int[7][];
    private final float[][] fractions = new float[7][];

    static boolean opaque(int[] pixels) {
        for (int p : pixels) if ((p >>> 24) != 255) return false;
        return true;
    }

    RadialSampler(TopEdit.Plane src, float cx, float cy, float focal) {
        source = src;
        w = src.width;
        h = src.height;
        this.cy = cy;
        for (int k = 0; k < 7; k++) {
            float d = offsets[k] = focal * (k + 1) / 7f;
            int[] ix = columns[k] = new int[w];
            float[] fraction = fractions[k] = new float[w];
            for (int x = 0; x < w; x++) {
                float sx = x - (x - cx) * d;
                ix[x] = (int) sx;
                fraction[x] = sx - ix[x];
            }
        }
    }

    // When all 16 fractional bits fit, the byte products and sums have at most 24 significant
    // bits and the original float interpolation is exact. Use floats everywhere else, including
    // near the image origin. Keep the two original rounding stages.
    static int rgb(int a, int b, float f) {
        float scaled = f * 65536;
        int u = (int) scaled;
        if (u != scaled) return ImpactRaster.opaqueMix(a, b, f);
        int v = 65536 - u;
        int r = ((a >> 16) & 255) * v + ((b >> 16) & 255) * u + 32768;
        int g = ((a >> 8) & 255) * v + ((b >> 8) & 255) * u + 32768;
        int blue = (a & 255) * v + (b & 255) * u + 32768;
        return 0xff000000 | (r & 0xff0000) | ((g >>> 8) & 0xff00) | (blue >>> 16);
    }

    private void horizontal(int[] row, int tap, int y) {
        int[] ix = columns[tap], src = source.pixels;
        float[] fx = fractions[tap];
        int base = w * y;
        for (int x = 0; x < w; x++) {
            int i = base + ix[x];
            row[x] = fx[x] == 0 ? src[i] : rgb(src[i], src[i + 1], fx[x]);
        }
    }

    Bitmap render() {
        Bitmap out = TimelineRenderer.blank(w, h);
        int stripe = Math.min(h, Math.max(1, 320 * 1024 / w));
        int[] rb = new int[stripe * w], green = new int[stripe * w];
        for (int start = 0; start < h; start += stripe) {
            int y = start, rows = Math.min(stripe, h - y);
            ImpactRows.ranges(rows, w * rows, (first, end) -> sample(rb, green, y, first, end));
            out.setPixels(rb, 0, w, 0, y, w, rows);
        }
        return out;
    }

    private void sample(int[] rb, int[] green, int y0, int first, int end) {
        int[] high = new int[w], low = new int[w];
        for (int i = first * w; i < end * w; i++) {
            int p = source.pixels[y0 * w + i];
            rb[i] = p & 0xff00ff;
            green[i] = p & 0xff00;
        }
        for (int k = 0; k < 7; k++) {
            int cached = -2;
            for (int row = first; row < end; row++) {
                int y = y0 + row;
                float sy = y - (y - cy) * offsets[k];
                int j = (int) sy;
                if (j != cached) {
                    if (j == cached + 1) {
                        int[] tmp = high;
                        high = low;
                        low = tmp;
                    } else horizontal(high, k, j);
                    horizontal(low, k, Math.min(h - 1, j + 1));
                    cached = j;
                }
                float t = sy - j;
                int i = row * w;
                for (int x = 0; x < w; x++, i++) {
                    int q = rgb(high[x], low[x], t);
                    rb[i] += q & 0xff00ff;
                    green[i] += q & 0xff00;
                }
            }
        }
        for (int i = first * w; i < end * w; i++)
            rb[i] =
                    0xff000000
                            | (((rb[i] + 0x40004) >>> 3) & 0xff00ff)
                            | (((green[i] + 1024) >>> 3) & 0xff00);
    }
}
