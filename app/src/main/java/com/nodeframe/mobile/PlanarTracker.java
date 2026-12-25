package com.nodeframe.mobile;

import static com.nodeframe.mobile.LayerWarp.*;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.Bitmap;

import org.json.*;

import java.util.*;

/**
 * Feature tracking at preview resolution. No network, no native dependencies. The local model is a
 * projective plane. Camera motion is a similarity in square pixels.
 */
final class PlanarTracker {
    private PlanarTracker() {}

    static final class Frame {
        final int w, h;
        final int[] y;
        Frame small;

        Frame(Bitmap src) {
            this(src.getWidth(), src.getHeight(), read(src), true);
        }

        Frame(int w, int h, int[] luma, boolean rgb) {
            this.w = w;
            this.h = h;
            y = luma;
            if (rgb)
                for (int i = 0; i < y.length; i++) {
                    int v = y[i];
                    y[i] = (54 * (v >> 16 & 255) + 183 * (v >> 8 & 255) + 19 * (v & 255)) >> 8;
                }
            if (w >= 70 && h >= 70) {
                int[] mip = new int[(w / 2) * (h / 2)];
                for (int j = 0, p = 0; j < h / 2; j++)
                    for (int i = 0; i < w / 2; i++) {
                        int q = j * 2 * w + i * 2;
                        mip[p++] = (y[q] + y[q + 1] + y[q + w] + y[q + w + 1] + 2) / 4;
                    }
                small = new Frame(w / 2, h / 2, mip, false);
            }
        }

        int feature(int x, int v) {
            int xx = 0, yy = 0, xy = 0;
            for (int j = v - 2; j <= v + 2; j++)
                for (int i = x - 2, k = j * w + i; i <= x + 2; i++, k++) {
                    int dx = y[k + 1] - y[k - 1], dy = y[k + w] - y[k - w];
                    xx += dx * dx;
                    yy += dy * dy;
                    xy += dx * dy;
                }
            return (int) (((double) xx * yy - (double) xy * xy) / (xx + yy + 1));
        }

        float get(float x, float v) {
            int i = (int) x, j = (int) v, a = j * w + i;
            x -= i;
            v -= j;
            return (1 - v) * (y[a] * (1 - x) + y[a + 1] * x)
                    + v * (y[a + w] * (1 - x) + y[a + w + 1] * x);
        }

        static final int R = 4, P = (2 * R + 1) * (2 * R + 1);

        int error(Frame b, int x, int v, int u, int t) {
            int sum = 0, ssd = 0;
            for (int j = -R; j <= R; j++) {
                int k = (v + j) * w + x - R, m = (t + j) * w + u - R;
                for (int i = 0; i <= 2 * R; i++) {
                    int d = y[k++] - b.y[m++];
                    sum += d;
                    ssd += d * d;
                }
            }
            return ssd - sum * sum / P;
        }

        int find(Frame b, int x, int v, int u, int t, int radius) {
            int best = Integer.MAX_VALUE, match = -1;
            for (int j = Math.max(R, t - radius); j <= Math.min(h - 1 - R, t + radius); j++) {
                for (int i = Math.max(R, u - radius); i <= Math.min(w - 1 - R, u + radius); i++) {
                    int e = error(b, x, v, i, j) + 2 * ((i - u) * (i - u) + (j - t) * (j - t));
                    if (e < best) {
                        best = e;
                        match = j * w + i;
                    }
                }
            }
            return match;
        }

        int search(Frame b, int x, int v, int level) {
            int u = x, t = v, r = 7;
            if (level > 0
                    && small != null
                    && x / 2 >= R
                    && v / 2 >= R
                    && x / 2 < small.w - R
                    && v / 2 < small.h - R) {
                int p = small.search(b.small, x / 2, v / 2, level - 1);
                if (p >= 0) {
                    u += 2 * (p % small.w - x / 2);
                    t += 2 * (p / small.w - v / 2);
                    r = 3;
                }
            }
            return find(b, x, v, u, t, r);
        }

        /** Subpixel translation with mean offset removed, bounded to the best block. */
        void refine(Frame b, int x, int v, int u, int t, float[] dst, int n) {
            float cx = u, cy = t;
            for (int k = 0; k < 4; k++) {
                if (cx < R + 1 || cy < R + 1 || cx >= w - R - 2 || cy >= h - R - 2) break;
                double xx = 0, yy = 0, xy = 0, dx = 0, dy = 0, sx = 0, sy = 0, sum = 0;
                for (int j = -R; j <= R; j++)
                    for (int i = -R; i <= R; i++) {
                        float a = cx + i, q = cy + j;
                        float err = y[(v + j) * w + x + i] - b.get(a, q);
                        float gx = (b.get(a + 1, q) - b.get(a - 1, q)) * .5f,
                                gy = (b.get(a, q + 1) - b.get(a, q - 1)) * .5f;
                        xx += gx * gx;
                        yy += gy * gy;
                        xy += gx * gy;
                        sx += gx;
                        sy += gy;
                        sum += err;
                        dx += err * gx;
                        dy += err * gy;
                    }
                dx -= sum * sx / P;
                dy -= sum * sy / P;
                xx -= sx * sx / P;
                yy -= sy * sy / P;
                xy -= sx * sy / P;
                double det = xx * yy - xy * xy;
                if (det < 1e-4) break;
                float mx = (float) ((yy * dx - xy * dy) / det),
                        my = (float) ((xx * dy - xy * dx) / det);
                if (Math.abs(cx + mx - u) > 1.25 || Math.abs(cy + my - t) > 1.25) break;
                cx += mx;
                cy += my;
                if (mx * mx + my * my < .0001f) break;
            }
            dst[n] = (cx + .5f) / w;
            dst[n + 1] = (cy + .5f) / h;
        }
    }

    static boolean convex(float[] poly) {
        for (int i = 0; i < 8; i += 2) {
            int j = (i + 2) % 8, k = (i + 4) % 8;
            float z =
                    (poly[j] - poly[i]) * (poly[k + 1] - poly[j + 1])
                            - (poly[j + 1] - poly[i + 1]) * (poly[k] - poly[j]);
            if (!Float.isFinite(z) || z < .0001f) return false;
        }
        return true;
    }

    static boolean contains(float[] poly, float x, float y) {
        for (int i = 0; i < 8; i += 2) {
            int j = (i + 2) % 8;
            if ((x - poly[i]) * (poly[j + 1] - poly[i + 1])
                    > (y - poly[i + 1]) * (poly[j] - poly[i])) return false;
        }
        return true;
    }

    static double[] estimate(Frame a, Frame b, float[] quad, boolean camera) {
        if (!convex(quad) || a.w != b.w || a.h != b.h) return null;
        int w = a.w, h = a.h, step = Math.max(9, (int) (Math.sqrt((double) w * h) / 11));
        float xmin = 1, ymin = 1, xmax = 0, ymax = 0;
        for (int i = 0; i < 8; i += 2) {
            xmin = Math.min(xmin, quad[i]);
            ymin = Math.min(ymin, quad[i + 1]);
            xmax = Math.max(xmax, quad[i]);
            ymax = Math.max(ymax, quad[i + 1]);
        }
        int x0 = Math.max(6, (int) (xmin * w)), y0 = Math.max(6, (int) (ymin * h));
        int x1 = Math.min(w - 6, (int) (xmax * w)), y1 = Math.min(h - 6, (int) (ymax * h));
        if (x1 <= x0 || y1 <= y0) return null;
        step = Math.min(step, Math.max(8, (int) Math.sqrt((x1 - x0) * (y1 - y0) / 95.)));
        float[] from = new float[2 * ((x1 - x0) / step + 1) * ((y1 - y0) / step + 1)],
                to = new float[from.length];
        int n = 0;
        for (int j = y0; j < y1; j += step)
            for (int i = x0; i < x1; i += step) {
                int x = 0, y = 0, best = 600;
                for (int py = j; py < Math.min(y1, j + step); py += 2)
                    for (int px = i; px < Math.min(x1, i + step); px += 2) {
                        if (!camera && !contains(quad, (px + .5f) / w, (py + .5f) / h)) continue;
                        int score = a.feature(px, py);
                        if (score > best) {
                            best = score;
                            x = px;
                            y = py;
                        }
                    }
                if (x == 0) continue;
                int match = a.search(b, x, y, 2);
                if (match < 0) continue;
                int u = match % w, v = match / w;
                if (a.error(b, x, y, u, v) > Frame.P * 35 * 35) continue;
                int check = b.find(a, u, v, x, y, 3);
                if (check < 0 || Math.abs(check % w - x) > 1 || Math.abs(check / w - y) > 1)
                    continue;
                from[2 * n] = (x + .5f) / w;
                from[2 * n + 1] = (y + .5f) / h;
                a.refine(b, x, y, u, v, to, 2 * n);
                n++;
            }
        return robust(from, to, n, w, h, camera);
    }

    static double[] similarity(float[] a, float[] b, int[] good, int count, int w, int h) {
        double x = 0, y = 0, u = 0, v = 0;
        for (int k = 0; k < count; k++) {
            int i = 2 * good[k];
            x += a[i] * w;
            y += a[i + 1] * h;
            u += b[i] * w;
            v += b[i + 1] * h;
        }
        x /= count;
        y /= count;
        u /= count;
        v /= count;
        double dot = 0, cross = 0, norm = 0;
        for (int k = 0; k < count; k++) {
            int i = 2 * good[k];
            double px = a[i] * w - x,
                    py = a[i + 1] * h - y,
                    qx = b[i] * w - u,
                    qy = b[i + 1] * h - v;
            dot += px * qx + py * qy;
            cross += px * qy - py * qx;
            norm += px * px + py * py;
        }
        if (norm < 1e-5) return null;
        double c = dot / norm, s = cross / norm;
        return new double[] {
            c, -s * h / w, (u - c * x + s * y) / w, s * w / h, c, (v - s * x - c * y) / h, 0, 0, 1
        };
    }

    static double[] robust(float[] a, float[] b, int n, int w, int h, boolean camera) {
        int min = camera ? 2 : 4;
        if (n < min + 2) return null;
        int[] current = new int[n], best = new int[n], samples = new int[min];
        int highest = 0;
        double loss = Double.MAX_VALUE;
        Random random = new Random(0x160);
        for (int k = 0; k < (camera ? 48 : 128); k++) {
            for (int j = 0; j < min; j++) {
                int p = random.nextInt(n);
                for (int q = 0; q < j; q++)
                    if (samples[q] == p) {
                        p = random.nextInt(n);
                        q = -1;
                    }
                samples[j] = p;
            }
            double[] m = camera ? similarity(a, b, samples, min, w, h) : fit(a, b, samples, min);
            if (m == null) continue;
            int count = 0;
            double sum = 0;
            for (int i = 0; i < 2 * n; i += 2) {
                double x = a[i], y = a[i + 1], z = m[6] * x + m[7] * y + 1;
                double dx = ((m[0] * x + m[1] * y + m[2]) / z - b[i]) * w,
                        dy = ((m[3] * x + m[4] * y + m[5]) / z - b[i + 1]) * h;
                double err = dx * dx + dy * dy;
                if (err < 3.24) {
                    current[count++] = i / 2;
                    sum += err;
                }
            }
            if (count > highest || (count == highest && sum < loss)) {
                highest = count;
                loss = sum;
                int[] tmp = best;
                best = current;
                current = tmp;
                if (count == n && sum < n * .1) break;
            }
        }
        if (highest < Math.max(min + 2, n * .38)) return null;
        return camera ? similarity(a, b, best, highest, w, h) : fit(a, b, best, highest);
    }

    static float[] follow(Frame a, Frame b, float[] xy) {
        double[] m = estimate(a, b, xy, false);
        if (m == null) return null;
        float[] result = transform(m, xy);
        if (!convex(result)) return null;
        for (int i = 0; i < 8; i++) if (Math.abs(result[i] - xy[i]) > .38f) return null;
        return result;
    }

    /** Global camera path parameterized by normalized center, unwrapped angle and log zoom. */
    static final class Camera {
        double x = .5, y = .5, angle, scale;
        int scene;

        Camera() {}

        Camera(Camera prev, double[] step, int w, int h) {
            scene = prev.scene;
            if (step == null) {
                scene++;
                return;
            }
            double c = step[0], s = step[3] * h / w;
            double zoom = Math.hypot(c, s), theta = Math.atan2(s, c);
            if (zoom < .8 || zoom > 1.25 || Math.abs(theta) > .38) {
                scene++;
                return;
            }
            x = step[0] * prev.x + step[1] * prev.y + step[2];
            y = step[3] * prev.x + step[4] * prev.y + step[5];
            angle = prev.angle + theta;
            scale = prev.scale + Math.log(zoom);
        }
    }

    static JSONObject smooth(Camera[] path, int radius, int w, int h, int clock) {
        JSONArray keys = new JSONArray();
        float crop = 1;
        radius = Math.max(1, Math.min(120, radius));
        int lost = 0;
        for (int i = 0; i < path.length; i++) {
            Camera p = path[i];
            double sx = 0, sy = 0, rot = 0, log = 0, weight = 0;
            if (i > 0 && p.scene != path[i - 1].scene) lost++;
            for (int j = Math.max(0, i - radius); j <= Math.min(i + radius, path.length - 1); j++) {
                Camera t = path[j];
                if (t.scene != p.scene) continue;
                double dt = (j - i) / (double) radius, k = Math.exp(-3 * dt * dt);
                sx += t.x * k;
                sy += t.y * k;
                rot += t.angle * k;
                log += t.scale * k;
                weight += k;
            }
            double theta = rot / weight - p.angle, s = Math.exp(log / weight - p.scale);
            double c = s * Math.cos(theta), q = s * Math.sin(theta);
            float[] quad = UNIT.clone();
            for (int n = 0; n < 8; n += 2) {
                double x = quad[n] - p.x, y = quad[n + 1] - p.y;
                quad[n] = (float) (sx / weight + c * x - q * y * h / w);
                quad[n + 1] = (float) (sy / weight + q * x * w / h + c * y);
            }
            crop = Math.max(crop, zoom(quad));
            keys.put(point(clock + i, quad));
        }
        return obj("keys", keys, "radius", radius, "crop", crop, "auto", true, "cuts", lost);
    }
}
