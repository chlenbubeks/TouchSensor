package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Editable handles for a sampled path. The renderer only needs xy, including in older projects. */
final class MotionCurvePath {
    private MotionCurvePath() {}

    static final int CAP = 48;

    static boolean safe(JSONArray pts, int limit) {
        if (pts == null || pts.length() < 4 || pts.length() > limit * 2 || pts.length() % 2 != 0)
            return false;
        for (int i = 0; i < pts.length(); i++) {
            double v = pts.optDouble(i);
            if (!Double.isFinite(v) || Math.abs(v) > 8) return false;
        }
        return true;
    }

    private static double distanceSquared(
            JSONArray pts, int from, int to, double x, double y, double w, double h) {
        double x0 = pts.optDouble(from * 2), y0 = pts.optDouble(from * 2 + 1);
        double dx = (pts.optDouble(to * 2) - x0) * w, dy = (pts.optDouble(to * 2 + 1) - y0) * h;
        double px = (x - x0) * w, py = (y - y0) * h;
        double u =
                Math.max(0, Math.min(1, (px * dx + py * dy) / Math.max(1e-12, dx * dx + dy * dy)));
        double a = px - u * dx, b = py - u * dy;
        return a * a + b * b;
    }

    // Add points at the largest geometric deviation. Keep corners and avoid hundreds of
    // overlapping handles on a touch-sized preview.
    static JSONArray controls(JSONObject route, int w, int h) {
        JSONArray handles = route.optJSONArray("knots");
        if (safe(handles, CAP)) return handles;
        JSONArray xy = route.optJSONArray("xy");
        int count = xy.length() / 2;
        if (count <= 12) return xy;
        double tol = .013 * Math.min(w, h);
        List<Integer> keep = new ArrayList<>();
        keep.add(0);
        keep.add(count - 1);
        while (keep.size() < 24) {
            int best = -1, insert = -1;
            double error = tol * tol;
            for (int j = 1; j < keep.size(); j++) {
                int a = keep.get(j - 1), b = keep.get(j);
                for (int i = a + 1; i < b; i++) {
                    double d =
                            distanceSquared(
                                    xy, a, b, xy.optDouble(i * 2), xy.optDouble(i * 2 + 1), w, h);
                    if (d > error) {
                        best = i;
                        insert = j;
                        error = d;
                    }
                }
            }
            if (best < 0) break;
            keep.add(insert, best);
        }
        JSONArray result = new JSONArray();
        for (int i : keep) {
            result.put(xy.opt(2 * i));
            result.put(xy.opt(2 * i + 1));
        }
        return result;
    }

    static int nearest(JSONArray pts, float x, float y, float width, float height, float radius) {
        int found = -1;
        double best = radius * radius;
        for (int i = 0; i < pts.length() / 2; i++) {
            double dist = distanceSquared(pts, i, i, x, y, width, height);
            if (dist < best) {
                best = dist;
                found = i;
            }
        }
        return found;
    }

    static int insertion(JSONArray pts, float x, float y, int width, int height, boolean closed) {
        int found = 1;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 1; i < pts.length() / 2; i++) {
            double d = distanceSquared(pts, i - 1, i, x, y, width, height);
            if (d < best) {
                best = d;
                found = i;
            }
        }
        if (closed && distanceSquared(pts, pts.length() / 2 - 1, 0, x, y, width, height) < best)
            return pts.length() / 2;
        return found;
    }

    static JSONArray edit(
            JSONArray pts, int index, float x, float y, boolean insert, boolean remove) {
        if (index < 0
                || index >= pts.length() / 2 + (insert ? 1 : 0)
                || insert && pts.length() >= 2 * CAP
                || remove && pts.length() <= 4) return pts;
        JSONArray out = new JSONArray();
        for (int i = 0; i < pts.length() / 2; i++) {
            if (i == index) {
                if (!remove) {
                    out.put((Object) Math.max(-8, Math.min(8, x)));
                    out.put((Object) Math.max(-8, Math.min(8, y)));
                }
                if (!insert) continue;
            }
            out.put(pts.opt(2 * i));
            out.put(pts.opt(2 * i + 1));
        }
        if (insert && index == pts.length() / 2) {
            out.put((Object) Math.max(-8, Math.min(8, x)));
            out.put((Object) Math.max(-8, Math.min(8, y)));
        }
        return out;
    }

    static JSONArray reverse(JSONArray points) {
        JSONArray out = new JSONArray();
        for (int i = points.length() - 2; i >= 0; i -= 2) {
            out.put(points.opt(i));
            out.put(points.opt(i + 1));
        }
        return out;
    }

    static void reverse(JSONObject route) {
        put(route, "xy", reverse(route.optJSONArray("xy")));
        JSONArray knots = route.optJSONArray("knots");
        if (knots == null) return;
        if (!route.optBoolean("closed")) put(route, "knots", reverse(knots));
        else {
            // The first point stays the start of a closed path, even after its next edit.
            JSONArray out = new JSONArray().put(knots.opt(0)).put(knots.opt(1));
            for (int i = knots.length() - 2; i >= 2; i -= 2)
                out.put(knots.opt(i)).put(knots.opt(i + 1));
            put(route, "knots", out);
        }
    }

    private static float point(JSONArray pts, int i, int axis, boolean closed) {
        int n = pts.length() / 2;
        int k = closed ? Math.floorMod(i, n) : Math.max(0, Math.min(n - 1, i));
        return (float) pts.optDouble(2 * k + axis);
    }

    static boolean closes(JSONArray xy) {
        int n = xy.length();
        return n > 6
                && Math.hypot(
                                xy.optDouble(0) - xy.optDouble(n - 2),
                                xy.optDouble(1) - xy.optDouble(n - 1))
                        < .0005;
    }

    static JSONArray handles(JSONObject route, int w, int h) {
        JSONArray raw = controls(route, w, h);
        if (route.has("knots") || !closes(raw)) return raw;
        JSONArray out = new JSONArray();
        for (int i = 0; i < raw.length() - 2; i++) out.put(raw.opt(i));
        return out;
    }

    static void store(JSONObject route, JSONArray pts, boolean smooth, boolean closed) {
        if (!safe(pts, CAP)) throw invalid();
        int n = pts.length() / 2;
        closed = closed && n >= 3;
        int steps = smooth ? Math.min(12, 511 / n) : 1;
        JSONArray out = new JSONArray();
        for (int i = 0; i < (closed ? n : n - 1); i++) {
            for (int k = 0; k < steps; k++) {
                float s = k / (float) steps;
                for (int axis = 0; axis < 2; axis++) {
                    float a = point(pts, i - 1, axis, closed),
                            b = point(pts, i, axis, closed),
                            c = point(pts, i + 1, axis, closed),
                            d = point(pts, i + 2, axis, closed);
                    float v =
                            b
                                    + .5f
                                            * s
                                            * ((c - a)
                                                    + s
                                                            * ((2 * a - 5 * b + 4 * c - d)
                                                                    + s
                                                                            * (-a + 3 * b - 3 * c
                                                                                    + d)));
                    out.put((Object) Math.max(-8, Math.min(8, v)));
                }
            }
        }
        int last = closed ? 0 : n - 1;
        out.put(pts.opt(last * 2));
        out.put(pts.opt(last * 2 + 1));
        put(route, "knots", pts);
        put(route, "smooth", smooth);
        put(route, "closed", closed);
        put(route, "xy", out);
    }
}
