package com.nodeframe.mobile;

import static com.nodeframe.mobile.TopEdit.*;

import android.graphics.Bitmap;

/** Per-frame corrections. Hidden RGB is ignored in metering and local filtering. */
final class EditColor {
    private EditColor() {}

    private static final class Meter {
        final long[] histogram = new long[256];
        long count, r, g, b;

        private void read(TopEdit f) {
            int stride = Math.max(1, Math.max(f.w, f.h) / 512);
            int[] line = new int[f.w];
            for (int y = 0; y < f.h; y += stride) {
                f.src.getPixels(line, 0, f.w, 0, y, f.w, 1);
                for (int x = 0; x < f.w; x += stride) {
                    int p = line[x], a = p >>> 24;
                    if (a == 0) continue;
                    histogram[luma(p)] += a;
                    r += red(p) * a;
                    g += green(p) * a;
                    b += blue(p) * a;
                    count += a;
                }
            }
        }

        int percentile(float p) {
            long left = (long) ((count - 1) * p);
            for (int j = 0; j < 255; j++) if ((left -= histogram[j]) < 0) return j;
            return 255;
        }

        float wb(long channel, float power) {
            if (count == 0 || channel == 0 || power == 0) return 1;
            float target = (r + g + b) / 3f;
            return 1 + power * (clamp(target / channel, .62f, 1.65f) - 1);
        }
    }

    static Bitmap balance(TopEdit f) {
        Meter meter = new Meter();
        float exposure = (float) Math.pow(2, f.v(0, -3, 3));
        float low = f.v(1, -1, 1), high = f.v(2, -1, 1), vibrance = f.v(3, -1, 1);
        float temp = f.v(4, -1, 1),
                tint = f.v(5, -1, 1),
                auto = f.v(6),
                wb = f.v(7),
                tail = f.v(8, 0, 10) * .01f;
        if (auto != 0 || wb != 0) meter.read(f);
        int start = meter.percentile(tail), stop = meter.percentile(1 - tail);
        // Keep narrow or nearly solid shots from exploding into black and white.
        float stretch = stop - start < 18 ? 0 : auto * Math.min(1, (stop - start) / 72f);
        float contrast = 1 + stretch * (Math.min(3, 255f / Math.max(1, stop - start)) - 1);
        float offset =
                stretch
                        * (127.5f
                                - (start + stop)
                                        * .5f
                                        * Math.min(3, 255f / Math.max(1, stop - start)));
        float rm = exposure * meter.wb(meter.r, wb) * (1 + temp * .36f + tint * .16f);
        float gm = exposure * meter.wb(meter.g, wb) * (1 - tint * .33f);
        float bm = exposure * meter.wb(meter.b, wb) * (1 - temp * .38f + tint * .16f);
        // Compress or open one end of the tone curve while preserving the other.
        float[] tone = new float[256];
        for (int i = 0; i < tone.length; i++) {
            float y = i / 255f;
            tone[i] =
                    offset
                            + low * 90 * (1 - y) * (1 - y) * (.5f + 2 * y)
                            + high * 90 * y * y * (2.5f - 2 * y);
        }
        if (NativeRaster.canFilter(f.w * f.h)) {
            int[] img = TopRaster.pixels(f.src);
            float[] coefficients = java.util.Arrays.copyOf(tone, 261);
            coefficients[256] = rm;
            coefficients[257] = gm;
            coefficients[258] = bm;
            coefficients[259] = contrast;
            coefficients[260] = vibrance;
            if (NativeRaster.filter(NativeRaster.BALANCE, img, img, f.w, f.h, null, coefficients))
                return TopRaster.bitmap(img, f.w, f.h);
        }
        return ImpactRows.render(f,
                true,
                (row, j, y) -> {
                    for (int x = 0; x < f.w; x++) {
                        int p = row[j + x];
                        if ((p >>> 24) == 0) continue;
                        float shift = tone[luma(p)];
                        float r = red(p) * rm * contrast + shift,
                                g = green(p) * gm * contrast + shift,
                                b = blue(p) * bm * contrast + shift;
                        if (vibrance != 0) {
                            float chroma =
                                    unit(
                                            (Math.max(r, Math.max(g, b))
                                                            - Math.min(r, Math.min(g, b)))
                                                    / 255);
                            float m = (54 * r + 183 * g + 19 * b) / 256;
                            float lift = vibrance * (1 - .82f * chroma);
                            r += (r - m) * lift;
                            g += (g - m) * lift;
                            b += (b - m) * lift;
                        }
                        row[j + x] = rgb(p, r, g, b);
                    }
                });
    }

    static Bitmap hue(TopEdit f) {
        float target = f.v(0, 0, 360),
                width = f.v(1, 0, 180),
                fade = Math.max(.01f, f.v(2, 0, 180));
        float rotate = f.v(3, -180, 180),
                inside = f.v(4, 0, 2),
                outside = f.v(5, 0, 2),
                threshold = f.v(6);
        return ImpactRows.render(f,
                true,
                (row, j, y) -> {
                    for (int x = 0; x < f.w; x++) {
                        int p = row[j + x];
                        int r = red(p),
                                g = green(p),
                                b = blue(p),
                                hi = Math.max(r, Math.max(g, b)),
                                lo = Math.min(r, Math.min(g, b));
                        float delta = hi - lo;
                        if (delta == 0 || (p >>> 24) == 0) continue;
                        float sector =
                                hi == r
                                        ? (g - b) / delta
                                        : hi == g ? 2 + (b - r) / delta : 4 + (r - g) / delta;
                        if (sector < 0) sector += 6;
                        float d = Math.abs(60 * sector - target);
                        float mask = ramp(1 - (Math.min(d, 360 - d) - width) / fade);
                        if (threshold > 0) mask *= ramp((delta / hi - threshold + .05f) / .1f);
                        float sat = outside + mask * (inside - outside);
                        float u = r, v = g, z = b;
                        if (rotate != 0 && mask > 0) {
                            float t = sector + rotate * mask / 60;
                            if (t < 0) t += 6;
                            if (t >= 6) t -= 6;
                            u = lo + delta * unit(Math.abs(t - 3) - 1);
                            v = lo + delta * unit(2 - Math.abs(t - 2));
                            z = lo + delta * unit(2 - Math.abs(t - 4));
                        }
                        float m = (54 * u + 183 * v + 19 * z) / 256;
                        row[j + x] =
                                rgb(p, m + (u - m) * sat, m + (v - m) * sat, m + (z - m) * sat);
                    }
                });
    }

    static Bitmap cleanup(TopEdit f) {
        float lum = f.v(0), chrom = f.v(1), threshold = f.v(2, .01f, 1) * 255;
        float clarity = f.v(3, -1, 1), radius = f.v(4);
        if (lum == 0 && chrom == 0 && clarity == 0) return f.src;
        Plane base = clarity == 0 ? null : f.blur(.025f + radius * .31f);
        int step = Math.max(1, Math.round(radius * f.edge / 360f));
        int[] up = new int[f.w], down = new int[f.w], mid = new int[f.w];
        int[] weights = new int[256];
        for (int i = 0; i < 256; i++) weights[i] = Math.round(128 * ramp(1 - i / threshold));
        if (NativeRaster.canFilter(f.w * f.h)) {
            float[] params = new float[6 + 256];
            params[0] = lum;
            params[1] = chrom;
            params[2] = clarity;
            params[3] = step;
            params[4] = base == null ? 0 : base.width;
            params[5] = base == null ? 0 : base.height;
            for (int i = 0; i < weights.length; i++) params[6 + i] = weights[i];
            Bitmap fast = f.filtered(NativeRaster.CLEANUP, new Plane(f.src), base, params);
            if (fast != null) return fast;
        }
        return f.rows(
                true,
                (row, j, y) -> {
                    boolean denoise = lum > 0 || chrom > 0;
                    if (denoise) {
                        f.src.getPixels(up, 0, f.w, 0, Math.max(0, y - step), f.w, 1);
                        f.src.getPixels(down, 0, f.w, 0, Math.min(f.h - 1, y + step), f.w, 1);
                        System.arraycopy(row, j, mid, 0, f.w);
                    }
                    for (int x = 0; x < f.w; x++) {
                        int p = row[j + x], light = luma(p);
                        if ((p >>> 24) == 0) continue;
                        float r = red(p), g = green(p), b = blue(p);
                        if (denoise) {
                            int sum = 0, sr = 0, sg = 0, sb = 0;
                            for (int i = -1; i <= 1; i++) {
                                int[] line = i < 0 ? up : i > 0 ? down : mid;
                                for (int k = -1; k <= 1; k++) {
                                    int q = line[clip(x + k * step, f.w - 1)];
                                    int w = weights[Math.abs(light - luma(q))] * (q >>> 24);
                                    sum += w;
                                    sr += w * red(q);
                                    sg += w * green(q);
                                    sb += w * blue(q);
                                }
                            }
                            float dr = sr / (float) sum - r,
                                    dg = sg / (float) sum - g,
                                    db = sb / (float) sum - b;
                            float diff = (54 * dr + 183 * dg + 19 * db) / 256 * (lum - chrom);
                            r += dr * chrom + diff;
                            g += dg * chrom + diff;
                            b += db * chrom + diff;
                        }
                        if (clarity != 0) {
                            float m = 1 - Math.abs(light - 127.5f) / 127.5f;
                            float change =
                                    clamp(light - luma(f.soft(base, x, y)), -46, 46) * m * clarity;
                            r += change;
                            g += change;
                            b += change;
                        }
                        row[j + x] = rgb(p, r, g, b);
                    }
                });
    }
}
