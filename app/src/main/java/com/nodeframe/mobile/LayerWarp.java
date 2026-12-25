package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.graphics.Bitmap;

import org.json.*;

import java.util.Arrays;

/**
 * Clip-local timing and normalized coordinates keep pins independent of proxy and output
 * resolution.
 */
final class LayerWarp {
    private LayerWarp() {}

    static final float[] UNIT = {0, 0, 1, 0, 1, 1, 0, 1};

    static float[] base(int side) {
        if (side == 0) return UNIT.clone();
        side = Math.max(2, Math.min(12, side));
        float[] xy = new float[side * side * 2];
        for (int i = 0; i < side * side; i++) {
            xy[2 * i] = (i % side) / (side - 1f);
            xy[2 * i + 1] = (i / side) / (side - 1f);
        }
        return xy;
    }

    static JSONObject point(int clock, float[] xy) {
        JSONArray p = new JSONArray();
        for (float v : xy) p.put((Object) v);
        return obj("frame", clock, "xy", p);
    }

    static float[] at(JSONObject field, float clock, int side) {
        float[] xy = base(side);
        if (field == null) return xy;
        JSONObject[] pair = around(field.optJSONArray("keys"), clock);
        JSONObject left = pair[0] == null ? pair[1] : pair[0],
                right = pair[1] == null ? left : pair[1];
        if (left == null) return xy;
        JSONArray a = left.optJSONArray("xy"), b = right.optJSONArray("xy");
        if (a == null || a.length() != xy.length) return xy;
        if (b == null || b.length() != xy.length) b = a;
        float p =
                ease(
                        field.optString("ease", "Linear"),
                        (clock - left.optInt("frame"))
                                / (float)
                                        Math.max(1, right.optInt("frame") - left.optInt("frame")));
        for (int i = 0; i < xy.length; i++) {
            double v = a.optDouble(i, xy[i]);
            double n = v + (b.optDouble(i, v) - v) * p;
            if (Double.isFinite(n)) xy[i] = (float) Math.max(-32, Math.min(32, n));
        }
        return xy;
    }

    /** Least squares for normalized correspondences. h[8] is constrained to one. */
    static double[] fit(float[] from, float[] to, int[] selected, int n) {
        if (n < 4) return null;
        double[][] g = new double[8][9];
        double[] row = new double[9];
        for (int i = 0; i < n; i++) {
            int k = 2 * (selected == null ? i : selected[i]);
            double x = from[k], y = from[k + 1];
            for (int axis = 0; axis < 2; axis++) {
                double v = to[k + axis];
                Arrays.fill(row, 0);
                row[3 * axis] = x;
                row[3 * axis + 1] = y;
                row[3 * axis + 2] = 1;
                row[6] = -v * x;
                row[7] = -v * y;
                row[8] = v;
                for (int j = 0; j < 8; j++)
                    if (row[j] != 0) for (int q = 0; q < 9; q++) g[j][q] += row[j] * row[q];
            }
        }
        for (int j = 0; j < 8; j++) {
            int best = j;
            for (int r = j + 1; r < 8; r++) if (Math.abs(g[r][j]) > Math.abs(g[best][j])) best = r;
            double[] swap = g[j];
            g[j] = g[best];
            g[best] = swap;
            double d = g[j][j];
            if (Math.abs(d) < 1e-12) return null;
            for (int k = j; k < 9; k++) g[j][k] /= d;
            for (int r = 0; r < 8; r++)
                if (r != j) {
                    d = g[r][j];
                    for (int k = j; k < 9; k++) g[r][k] -= d * g[j][k];
                }
        }
        double[] h = new double[9];
        h[8] = 1;
        for (int k = 0; k < 8; k++) {
            h[k] = g[k][8];
            if (!Double.isFinite(h[k])) return null;
        }
        return h;
    }

    static float[] transform(double[] h, float[] xy) {
        float[] out = xy.clone();
        for (int i = 0; i < xy.length; i += 2) {
            double x = xy[i], y = xy[i + 1], d = h[6] * x + h[7] * y + h[8];
            out[i] = (float) ((h[0] * x + h[1] * y + h[2]) / d);
            out[i + 1] = (float) ((h[3] * x + h[4] * y + h[5]) / d);
        }
        return out;
    }

    static float zoom(float[] xy) {
        double[] inv = fit(xy, UNIT, null, 4);
        if (inv == null) return 1;
        float[] center = transform(inv, new float[] {.5f, .5f}), corners = transform(inv, UNIT);
        float factor = 1;
        for (int i = 0; i < 8; i++) {
            float x = center[i % 2], u = corners[i];
            float extent = u < x ? x : 1 - x;
            factor = Math.max(factor, Math.abs(u - x) / Math.max(.001f, extent));
        }
        return Float.isFinite(factor) ? Math.min(8, factor) : 1;
    }

    static float[] stabilize(JSONObject field, float clock, float[] bands) {
        float[] xy = at(field, clock, 0);
        float k = clamp(value(field, "amount", 1, clock, bands));
        float crop =
                field.optBoolean("auto", true)
                        ? 1 + k * (f(field, "crop", 1) - 1)
                        : value(field, "zoom", 1, clock, bands);
        for (int i = 0; i < 8; i++) xy[i] = .5f + (UNIT[i] + (xy[i] - UNIT[i]) * k - .5f) * crop;
        return xy;
    }

    static Bitmap apply(JSONObject c, int clock, Bitmap src, float[] bands) {
        JSONObject mesh = c.optJSONObject("mesh"),
                plane = c.optJSONObject("plane"),
                steady = c.optJSONObject("stabilize");
        if (mesh == null && plane == null && steady == null) return src;
        int w = src.getWidth(), h = src.getHeight();
        int[] pixels = null;
        if (steady != null && !steady.optBoolean("off")) {
            float[] xy = stabilize(steady, clock, bands);
            if (!Arrays.equals(xy, UNIT)) pixels = project(read(src), w, h, xy);
        }
        if (mesh != null && !mesh.optBoolean("off")) {
            int side = Math.max(2, Math.min(12, mesh.optInt("side", 3)));
            float[] xy = at(mesh, clock, side), uv = base(side);
            if (!Arrays.equals(xy, uv))
                pixels = warp(pixels == null ? read(src) : pixels, w, h, side, xy, uv);
        }
        if (plane != null && !plane.optBoolean("off")) {
            float[] xy = at(plane, clock, 0);
            if (!Arrays.equals(xy, UNIT))
                pixels = project(pixels == null ? read(src) : pixels, w, h, xy);
        }
        if (pixels == null) return src;
        Bitmap out = TimelineRenderer.blank(w, h);
        out.setPixels(pixels, 0, w, 0, 0, w, h);
        return out;
    }

    static int[] read(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int[] data = new int[w * h];
        src.getPixels(data, 0, w, 0, 0, w, h);
        return data;
    }

    static int[] project(int[] data, int w, int h, float[] dest) {
        double[] inv = fit(dest, UNIT, null, 4);
        int[] out = new int[w * h];
        if (inv == null) return out;
        double dx = inv[0] / w, dy = inv[3] / w, dz = inv[6] / w;
        for (int j = 0, k = 0; j < h; j++) {
            double py = (j + .5) / h;
            double x = dx * .5 + inv[1] * py + inv[2],
                    y = dy * .5 + inv[4] * py + inv[5],
                    z = dz * .5 + inv[7] * py + 1;
            for (int i = 0; i < w; i++, k++, x += dx, y += dy, z += dz) {
                if (Math.abs(z) > 1e-8)
                    out[k] =
                            TopRaster.sample(data, w, h, (float) (x / z), (float) (y / z), 2, true);
            }
        }
        return out;
    }

    static int[] warp(int[] pixels, int w, int h, int side, float[] xy, float[] uv) {
        int[] out = new int[pixels.length];
        for (int r = 0; r < side - 1; r++)
            for (int col = 0; col < side - 1; col++) {
                int a = 2 * (r * side + col), b = a + 2, d = a + 2 * side, c = d + 2;
                tri(pixels, out, w, h, xy, uv, a, b, c);
                tri(pixels, out, w, h, xy, uv, a, c, d);
            }
        return out;
    }

    private static void tri(
            int[] src, int[] dst, int w, int h, float[] xy, float[] uv, int a, int b, int c) {
        float x = xy[a] * w,
                y = xy[a + 1] * h,
                u = xy[b] * w,
                v = xy[b + 1] * h,
                s = xy[c] * w,
                t = xy[c + 1] * h;
        int l = Math.max(0, (int) Math.min(x, Math.min(u, s))),
                r = Math.min(w, (int) Math.ceil(Math.max(x, Math.max(u, s))));
        int top = Math.max(0, (int) Math.min(y, Math.min(v, t))),
                bottom = Math.min(h, (int) Math.ceil(Math.max(y, Math.max(v, t))));
        u -= x;
        v -= y;
        s -= x;
        t -= y;
        float det = u * t - v * s;
        if (Math.abs(det) < 1e-6f) return;
        float du = uv[b] - uv[a],
                dv = uv[b + 1] - uv[a + 1],
                ds = uv[c] - uv[a],
                dt = uv[c + 1] - uv[a + 1];
        for (int j = top; j < bottom; j++)
            for (int i = l; i < r; i++) {
                float px = i + .5f - x, py = j + .5f - y;
                float f = (px * t - py * s) / det, g = (py * u - px * v) / det;
                if (f < -.00001f || g < -.00001f || f + g > 1.00001f) continue;
                dst[j * w + i] =
                        TopRaster.sample(
                                src,
                                w,
                                h,
                                uv[a] + du * f + ds * g,
                                uv[a + 1] + dv * f + dt * g,
                                0,
                                true);
            }
    }
}
