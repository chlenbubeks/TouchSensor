package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionArt.*;
import static com.nodeframe.mobile.Timeline.clamp;
import static com.nodeframe.mobile.TopRaster.mix;

import java.util.*;

/** Perspective projection of generated geometry into the current 2D layer. */
final class MotionSpace {
    private final MotionStudio a;
    private final float scale, pen, focal, cx, sx, cy, sy, quality;

    private record Vertex(float x, float y, float z, float k) {}

    private MotionSpace(MotionStudio frame) {
        a = frame;
        float rate = a.phase * .117f;
        boolean sky = a.id.equals("galaxy3") || a.id.equals("terrain3");
        float pitch = a.v("tilt", sky ? -25 : 18, -3600, 3600) / 360 + sin(rate) * .044f * a.amount;
        float yaw = a.v("yaw", 20, -3600, 3600) / 360 + (sky ? .24f : 1) * rate * a.amount;
        cx = cos(pitch);
        sx = sin(pitch);
        cy = cos(yaw);
        sy = sin(yaw);
        scale = a.r;
        pen = Math.max(.42f, a.r * .016f * a.weight);
        focal = a.v("perspective", 4, 2.7f, 15);
        quality = a.v("detail", 1, .3f, 2);
    }

    static void draw(MotionStudio a) {
        new MotionSpace(a).render();
    }

    private Vertex project(float x, float y, float z) {
        float u = x * cy - z * sy, w = x * sy + z * cy;
        float v = y * cx - w * sx, d = y * sx + w * cx;
        float k = focal / Math.max(.5f, focal - d);
        return new Vertex(u * k * scale, v * k * scale, d, k);
    }

    private int shade(float z) {
        return mix(a.ink, a.accent, clamp(.5f + .45f * z));
    }

    private void link(Vertex x, Vertex y, float strength) {
        float d = (x.z + y.z) * .5f;
        a.line(
                x.x,
                x.y,
                y.x,
                y.y,
                alpha(shade(d), strength * clamp(.72f + .32f * d)),
                pen * (x.k + y.k) * .5f);
    }

    private void spot(Vertex x, float size) {
        a.dot(x.x, x.y, size * pen * x.k, alpha(shade(x.z), clamp(.76f + .24f * x.z)), 0);
    }

    private void render() {
        switch (a.id) {
            case "cube3" -> {
                Vertex[] corners = new Vertex[8];
                for (int i = 0; i < 8; i++) {
                    Vertex p =
                            corners[i] =
                                    project(
                                            (i & 1) == 0 ? -.63f : .63f,
                                            (i & 2) == 0 ? -.63f : .63f,
                                            (i & 4) == 0 ? -.63f : .63f);
                    for (int bit = 1; bit < 8; bit *= 2)
                        if ((i & bit) != 0) link(p, corners[i ^ bit], 1);
                    spot(p, 2.6f);
                }
            }
            case "globe3" -> {
                int n = (int) (520 * quality);
                for (int i = 0; i < n; i++) {
                    float y = 2 * i / (n - 1f) - 1, d = (float) Math.sqrt(Math.max(0, 1 - y * y));
                    Vertex p = project(d * cos(i * .618034f), y, d * sin(i * .618034f));
                    if (p.z > -.3f) spot(p, .88f + .5f * p.z);
                }
            }
            case "torus3" -> {
                int n = Math.round(32 * quality);
                for (int i = 0; i < n; i++) {
                    float u = i / (float) n;
                    Vertex prev = null;
                    for (int j = 0; j <= 16; j++) {
                        float v = j / 16f + u * .5f, d = .77f + .29f * cos(v);
                        Vertex p = project(d * cos(u), d * sin(u), .29f * sin(v));
                        if (prev != null) link(prev, p, .94f);
                        prev = p;
                    }
                }
            }
            case "terrain3" -> {
                int n = Math.round(18 * quality);
                Vertex[] last = new Vertex[n + 1];
                for (int j = 0; j <= n; j++) {
                    Vertex left = null;
                    for (int i = 0; i <= n; i++) {
                        float u = i / (float) n, v = j / (float) n;
                        float z =
                                .176f * sin(2 * u + a.phase * .56f)
                                        + .134f * cos(1.46f * v - u - a.phase * .33f)
                                        + .09f * sin(2 * u + v);
                        Vertex p = project(2.1f * (u - .5f), z, 1.76f * (v - .5f));
                        if (left != null) link(left, p, 1);
                        if (last[i] != null) link(last[i], p, .73f);
                        left = last[i] = p;
                    }
                }
            }
            case "helix3" -> {
                Vertex p = null, b = null;
                int n = Math.round(34 * quality);
                for (int i = 0; i <= n; i++) {
                    float u = i / (float) n, k = 1.6f * u;
                    Vertex cur = project(.48f * cos(k), 1.96f * (u - .5f), .48f * sin(k));
                    Vertex other = project(-.48f * cos(k), 1.96f * (u - .5f), -.48f * sin(k));
                    if (p != null) {
                        link(p, cur, 1);
                        link(b, other, 1);
                    }
                    if (i % 2 == 0) {
                        link(cur, other, .59f);
                        spot(cur, 2.29f);
                        spot(other, 2.29f);
                    }
                    p = cur;
                    b = other;
                }
            }
            case "tunnel3" -> {
                int n = Math.round(12 * quality);
                float turns = a.v("yaw", 20, -3600, 3600) / 360;
                for (int i = 0; i < n; i++) {
                    float z = fract(i / (float) n - a.phase * .46f);
                    float radius = scale * 1.12f / (.45f + z * focal);
                    for (int j = 0; j < 6; j++) {
                        float u = j / 6f + turns + z * .44f + a.phase * .07f;
                        a.vertex(
                                j,
                                cos(u) * radius + scale * z * .27f * sin(a.phase * .28f),
                                sin(u) * radius);
                    }
                    a.path.close();
                    a.paintPath(alpha(mix(a.ink, a.accent, z), clamp(5 * z) * (1 - z)), pen * 2);
                }
            }
            case "crystal3" -> {
                Vertex top = project(0, -1.15f, 0), bottom = project(0, 1.15f, 0);
                List<Vertex[]> faces = new ArrayList<>();
                int n = Math.max(3, Math.round(6 * quality));
                for (int i = 0; i < n; i++) {
                    float u = i / (float) n, v = (i + 1f) / n;
                    Vertex p = project(.77f * cos(u), 0, .77f * sin(u)),
                            b = project(.77f * cos(v), 0, .77f * sin(v));
                    faces.add(new Vertex[] {p, b, top});
                    faces.add(new Vertex[] {b, p, bottom});
                }
                faces.sort(Comparator.comparingDouble(f -> f[0].z + f[1].z + f[2].z));
                for (Vertex[] f : faces) {
                    for (int i = 0; i < 3; i++) a.vertex(i, f[i].x, f[i].y);
                    a.path.close();
                    float light =
                            .48f
                                    + .26f * (f[1].x - f[0].x) / scale
                                    + .23f * (f[1].z - f[0].z)
                                    - .18f * f[2].y / scale;
                    a.paintPath(mix(a.ink, a.accent, clamp(light)), 0);
                    a.paintPath(alpha(0xffffffff, .36f), pen * .64f);
                }
            }
            case "galaxy3" -> {
                for (int i = 0; i < (int) (690 * quality); i++) {
                    float z = random(i), d = z * 1.23f;
                    float k = i % 3 / 3f + z * .57f + a.phase * .16f + random(i + 810) * .101f;
                    Vertex p = project(d * cos(k), .136f * (random(i + 345) - .5f), d * sin(k));
                    spot(p, .3f + 1.12f * random(i + 281));
                }
            }
        }
    }
}
