package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionArt.*;
import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

/**
 * Stored in project coordinates. Distance sampling keeps reveal speed independent of touch rate.
 */
final class MotionStroke {
    static final int LIMIT = 24;
    private static final JSONArray SAMPLE = sample();

    private static JSONArray sample() {
        JSONArray a = new JSONArray();
        for (int i = 0; i <= 112; i++) {
            float u = i / 112f;
            a.put((Object) (.117f + .766f * u + .096f * sin(u * 2.6f)));
            a.put((Object) (.54f + .182f * cos(u * 2.6f) - .15f * u));
        }
        return a;
    }

    static float[] fromScreen(
            JSONObject clip, int frame, MotionRig.Pose p, int width, int height, float x, float y) {
        float size =
                Math.max(
                        .005f,
                        Math.min(3, value(clip.optJSONObject("art"), "size", 1, frame, null)));
        float dx = (x - p.ax - p.x) * width, dy = (y - p.ay - p.y) * height;
        float co = cos(p.angle / 360), si = sin(p.angle / 360);
        return new float[] {
            .5f + (p.ax - .5f + (dx * co + dy * si) / (p.sx * width)) / size,
            .5f + (p.ay - .5f + (-dx * si + dy * co) / (p.sy * height)) / size
        };
    }

    static void validate(JSONObject art) {
        if (!art.has("lines")) return;
        JSONArray lines = art.optJSONArray("lines");
        if (lines == null || lines.length() > LIMIT) throw invalid();
        for (int i = 0; i < lines.length(); i++) {
            JSONArray row = lines.optJSONArray(i);
            if (row == null || row.length() < 4 || row.length() > 1024 || row.length() % 2 != 0)
                throw invalid();
            for (int j = 0; j < row.length(); j++)
                if (!Double.isFinite(row.optDouble(j)) || Math.abs(row.optDouble(j)) > 8)
                    throw invalid();
        }
    }

    static void draw(MotionStudio a) {
        JSONArray lines = a.art.optJSONArray("lines");
        if (lines == null || lines.length() == 0) {
            trace(a, SAMPLE, clamp(a.progress));
            return;
        }
        int n = lines.length();
        for (int i = 0; i < n; i++) {
            float t = clamp(a.art.optBoolean("together") ? a.progress : a.progress * n - i);
            if (t > 0) trace(a, lines.optJSONArray(i), t);
        }
    }

    static JSONArray stroke(JSONObject art, int which) {
        JSONArray lines = art.optJSONArray("lines");
        if (lines == null || lines.length() == 0) return SAMPLE;
        return lines.optJSONArray(which);
    }

    /** Draw a strip as one path. Neon compositing once per pass avoids dots at segment joins. */
    private static void vector(
            MotionStudio a, float[] x, float[] y, float[] dist, float start, float end, float pen) {
        float firstX = 0, firstY = 0, lastX = 0, lastY = 0;
        boolean began = false;
        a.path.reset();
        for (int i = 1; i < dist.length; i++) {
            float step = dist[i] - dist[i - 1];
            if (step < .0001f || dist[i] < start) continue;
            if (dist[i - 1] > end) break;
            float dx = x[i] - x[i - 1], dy = y[i] - y[i - 1];
            if (!began) {
                float p = clamp((start - dist[i - 1]) / step);
                firstX = x[i - 1] + dx * p;
                firstY = y[i - 1] + dy * p;
                a.path.moveTo(firstX, firstY);
                began = true;
            }
            float q = clamp((end - dist[i - 1]) / step);
            lastX = x[i - 1] + dx * q;
            lastY = y[i - 1] + dy * q;
            a.path.lineTo(lastX, lastY);
        }
        if (!began) return;
        if (a.id.equals("neon")) {
            a.brush(alpha(a.ink, .09f), pen * 5);
            a.cv.drawPath(a.path, a.p);
            a.brush(alpha(a.ink, .27f), pen * 2.7f);
            a.cv.drawPath(a.path, a.p);
            a.brush(a.ink, pen * 1.6f);
            a.cv.drawPath(a.path, a.p);
            a.brush(a.accent, pen * .54f);
            a.cv.drawPath(a.path, a.p);
        } else if (a.id.equals("route")) {
            a.brush(a.ink, pen * .67f);
            a.cv.drawPath(a.path, a.p);
            a.dot(firstX, firstY, pen * 1.76f, a.accent, 0);
            a.dot(firstX, firstY, pen * .92f, a.ink, 0);
            a.dot(lastX, lastY, pen * 1.76f, a.accent, 0);
            a.dot(lastX, lastY, pen * .92f, a.ink, 0);
        } else {
            a.brush(a.ink, pen);
            a.cv.drawPath(a.path, a.p);
        }
    }

    private static void trace(MotionStudio a, JSONArray points, float progress) {
        int n = points.length() / 2;
        float[] x = new float[n], y = new float[n], dist = new float[n];
        float ratio = a.size / a.unit;
        boolean reverse = a.art.optBoolean("backward");
        for (int i = 0; i < n; i++) {
            int k = 2 * (reverse ? n - 1 - i : i);
            x[i] = ((float) points.optDouble(k) - .5f) * a.w * ratio;
            y[i] = ((float) points.optDouble(k + 1) - .5f) * a.h * ratio;
            if (i > 0) dist[i] = dist[i - 1] + (float) Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]);
        }
        float length = dist[n - 1];
        if (length < .01f) return;
        float pen = Math.max(.56f, a.unit * a.stroke);
        float start = a.v("trimStart", 0, 0, 1), finish = a.v("trim", 1, 0, 1);
        if (finish <= start) return;
        float end = start + (finish - start) * progress;
        if (a.id.equals("ink") || a.id.equals("neon") || a.id.equals("route")) {
            vector(a, x, y, dist, start * length, end * length, pen);
            return;
        }
        int copies = Math.round(a.v("count", 20, 3, 100));
        int segments = Math.max(copies * 5, Math.min(512, Math.max(120, n)));
        float previousX = 0, previousY = 0, lastDot = -1;
        int cursor = 1;
        for (int j = 0; j <= segments; j++) {
            float u = start + Math.min(end - start, (finish - start) * j / segments);
            float d = u * length;
            while (cursor < n - 1 && dist[cursor] < d) cursor++;
            float t =
                    clamp(
                            (d - dist[cursor - 1])
                                    / Math.max(.0001f, dist[cursor] - dist[cursor - 1]));
            float dx = x[cursor] - x[cursor - 1], dy = y[cursor] - y[cursor - 1];
            float px = x[cursor - 1] + dx * t, py = y[cursor - 1] + dy * t;
            float phase = fract(u * copies - a.phase * .68f);
            float pulse = fract(u - a.phase * .46f);
            float energy = (float) Math.exp(-pulse * 12);
            int color = TopRaster.mix(a.ink, a.accent, u);
            if (j > 0)
                switch (a.id) {
                    case "dash" -> {
                        if (phase < .56f) a.line(previousX, previousY, px, py, color, pen);
                    }
                    case "brush" ->
                            a.line(
                                    previousX,
                                    previousY,
                                    px,
                                    py,
                                    color,
                                    pen * (.08f + 2.68f * sin(u * .5f)));
                    case "pulseLine" ->
                            a.line(
                                    previousX,
                                    previousY,
                                    px,
                                    py,
                                    TopRaster.mix(a.ink, a.accent, energy),
                                    pen * (.5f + 3 * energy));
                }
            if (d - lastDot >= length / copies || j == 0) {
                lastDot = d;
                switch (a.id) {
                    case "pearls" ->
                            a.dot(px, py, pen * (1.14f + .53f * sin(u * 3 - a.phase)), color, 0);
                    case "stitches" -> {
                        float r = pen * 1.6f / Math.max(.001f, (float) Math.hypot(dx, dy));
                        a.line(
                                px - dy * r,
                                py + dx * r,
                                px + dy * r,
                                py - dx * r,
                                color,
                                pen * .74f);
                    }
                }
            }
            if (u >= end) break;
            previousX = px;
            previousY = py;
        }
    }
}
