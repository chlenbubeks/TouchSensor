package com.nodeframe.mobile;

import static com.nodeframe.mobile.LayerWarp.*;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.Bitmap;

import org.json.JSONObject;

import java.util.*;

/**
 * Inverse map for an animated warp with an open shutter. Keep each sample's camera, corner pin,
 * mesh and parent poses together. A sample reads the original texture only once, even with several
 * deformations. The caller integrates the output a strip at a time.
 */
final class WarpExposure {
    private final int width, height;
    private final int[] pixels;
    private final Bitmap adjustment;
    private final List<Pass>[] exposures;

    static boolean active(JSONObject c) {
        return enabled(c.optJSONObject("plane"))
                || enabled(c.optJSONObject("mesh"))
                || enabled(c.optJSONObject("stabilize"));
    }

    private static boolean enabled(JSONObject field) {
        return field != null && !field.optBoolean("off");
    }

    @SuppressWarnings("unchecked")
    WarpExposure(
            Timeline t,
            JSONObject c,
            Bitmap src,
            Bitmap back,
            int offset,
            float[] bands,
            int count,
            float duration) {
        width = src.getWidth();
        height = src.getHeight();
        pixels = read(src);
        adjustment = "adjust".equals(c.optString("kind")) ? back : null;
        exposures = (List<Pass>[]) new List<?>[count];
        int lag = Math.max(1, Math.min(60, c.optInt("trailLag", 2)));
        float fade = Math.min(.95f, clamp(f(c, "trailFade", .68f)));
        for (int i = 0; i < count; i++) {
            float local = offset + ((i + .5f) / count - .5f) * duration;
            float clock = local + c.optInt("timeOffset");
            int trails = Math.min(8, Math.max(0, Math.round(value(c, "trail", 0, clock, bands))));
            List<Pass> poses = exposures[i] = new ArrayList<>(trails + 1);
            for (int j = trails; j >= 0; j--) {
                if (j > 0 && clock < lag * j) continue;
                poses.add(new Pass(t, c, local - lag * j, bands, (float) Math.pow(fade, j)));
            }
        }
    }

    void sample(int index, int[] out, int y, int rows) {
        if (adjustment != null) adjustment.getPixels(out, 0, width, 0, y, width, rows);
        else Arrays.fill(out, 0, rows * width, 0);
        for (Pass p : exposures[index]) if (p.opacity > 0) p.draw(out, y, rows);
    }

    private final class Pass {
        final double[] inverse;
        final double[] pins, steady;
        final Mesh mesh;
        float opacity;

        Pass(Timeline t, JSONObject c, float local, float[] bands, float strength) {
            List<MotionRig.Pose> stack = LayerMotion.stack(t, c, local, width, height, bands);
            double[] basis = {0, 0, 1, 0, 0, 1};
            opacity = strength;
            for (MotionRig.Pose pose : stack) {
                if (pose.sx == 0 || pose.sy == 0) opacity = 0;
                if (pose == stack.get(stack.size() - 1) || c.optBoolean("inheritOpacity"))
                    opacity *= pose.opacity;
                double theta = Math.toRadians(pose.angle),
                        cos = Math.cos(theta),
                        sin = Math.sin(theta);
                for (int i = 0; i < 6; i += 2) {
                    double x = (basis[i] - pose.x - pose.ax) * width,
                            y = (basis[i + 1] - pose.y - pose.ay) * height;
                    basis[i] = pose.ax + (cos * x + sin * y) / (pose.sx * width);
                    basis[i + 1] = pose.ay + (cos * y - sin * x) / (pose.sy * height);
                }
            }
            for (int i = 2; i < 6; i++)
                basis[i] = (basis[i] - basis[i % 2]) / (i < 4 ? width : height);
            inverse = basis;
            float clock = local + c.optInt("timeOffset");
            JSONObject a = c.optJSONObject("plane"),
                    b = c.optJSONObject("mesh"),
                    s = c.optJSONObject("stabilize");
            pins = enabled(a) ? fit(at(a, clock, 0), UNIT, null, 4) : null;
            steady = enabled(s) ? fit(stabilize(s, clock, bands), UNIT, null, 4) : null;
            if (enabled(a) && pins == null || enabled(s) && steady == null) opacity = 0;
            mesh = enabled(b) ? new Mesh(b, clock) : null;
        }

        void draw(int[] out, int top, int rows) {
            double[] m = inverse;
            int dest = 0;
            for (int j = top; j < top + rows; j++) {
                double x = m[0] + m[2] * .5 + (j + .5) * m[4],
                        y = m[1] + m[3] * .5 + (j + .5) * m[5];
                for (int i = 0; i < width; i++, x += m[2], y += m[3], dest++) {
                    if (!(x >= 0 && y >= 0 && x <= 1 && y <= 1)) continue;
                    double u = x, v = y;
                    if (pins != null) {
                        double z = pins[6] * x + pins[7] * y + 1;
                        u = (pins[0] * x + pins[1] * y + pins[2]) / z;
                        v = (pins[3] * x + pins[4] * y + pins[5]) / z;
                        if (!(u >= 0 && u <= 1 && v >= 0 && v <= 1)) continue;
                    }
                    if (mesh != null) {
                        if (!mesh.map(u, v)) continue;
                        u = mesh.u;
                        v = mesh.v;
                    }
                    if (steady != null) {
                        double z = steady[6] * u + steady[7] * v + 1;
                        double a = (steady[0] * u + steady[1] * v + steady[2]) / z;
                        v = (steady[3] * u + steady[4] * v + steady[5]) / z;
                        u = a;
                        if (!(u >= 0 && v >= 0 && u <= 1 && v <= 1)) continue;
                    }
                    int color =
                            TopRaster.sample(pixels, width, height, (float) u, (float) v, 0, true);
                    out[dest] =
                            (opacity >= 1 && color >>> 24 == 255)
                                    ? color
                                    : TopRaster.over(out[dest], color, opacity, 0);
                }
            }
        }
    }

    /** Bin triangles in deformed space. Visit overlapping faces in reverse painter's order. */
    private static final class Mesh {
        static final int GRID = 10;
        double u, v;

        private static int cell(double x) {
            return Math.max(0, Math.min(GRID - 1, (int) (x * GRID)));
        }

        Mesh(JSONObject field, float clock) {
            int side = Math.max(2, Math.min(12, field.optInt("side", 3)));
            float[] xy = at(field, clock, side), st = base(side);
            for (int y = 0; y < side - 1; y++)
                for (int x = 0; x < side - 1; x++) {
                    int a = (y * side + x) * 2, b = a + 2, d = a + side * 2, c = d + 2;
                    add(xy, st, a, b, c);
                    add(xy, st, a, c, d);
                }
        }

        private record Triangle(
                double x,
                double y,
                double ix,
                double iy,
                double jx,
                double jy,
                double u,
                double v,
                double du,
                double dv,
                double eu,
                double ev) {}

        private record Chain(Triangle face, Chain next) {}

        final Chain[] bins = new Chain[GRID * GRID];

        void add(float[] xy, float[] st, int a, int b, int c) {
            double x = xy[a], y = xy[a + 1], s = xy[b], t = xy[b + 1], m = xy[c], n = xy[c + 1];
            double d = (s - x) * (n - y) - (t - y) * (m - x);
            if (Math.abs(d) < 1e-12) return;
            Triangle tri =
                    new Triangle(
                            x,
                            y,
                            (n - y) / d,
                            (x - m) / d,
                            (y - t) / d,
                            (s - x) / d,
                            st[a],
                            st[a + 1],
                            st[b] - st[a],
                            st[b + 1] - st[a + 1],
                            st[c] - st[a],
                            st[c + 1] - st[a + 1]);
            int l = cell(Math.min(x, Math.min(s, m))), r = cell(Math.max(x, Math.max(s, m)));
            int top = cell(Math.min(y, Math.min(t, n))), bottom = cell(Math.max(y, Math.max(t, n)));
            for (int j = top; j <= bottom; j++)
                for (int i = l; i <= r; i++) {
                    int k = j * GRID + i;
                    bins[k] = new Chain(tri, bins[k]);
                }
        }

        boolean map(double x, double y) {
            for (Chain c = bins[cell(y) * GRID + cell(x)]; c != null; c = c.next) {
                Triangle t = c.face;
                double a = x - t.x, b = y - t.y, i = a * t.ix + b * t.iy, j = a * t.jx + b * t.jy;
                if (i < -1e-6 || j < -1e-6 || i + j > 1.000001) continue;
                u = t.u + i * t.du + j * t.eu;
                v = t.v + i * t.dv + j * t.ev;
                return true;
            }
            return false;
        }
    }
}
