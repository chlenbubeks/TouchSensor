package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

/**
 * Non-destructive conversion between drawn paths and motion. The result is a snapshot, not a
 * reference.
 */
final class MotionTrace {
    private MotionTrace() {}

    private static double offset(JSONObject c, int frame, boolean x) {
        int clock = local(c, frame) + c.optInt("timeOffset");
        return value(c, x ? "x" : "y", 0, clock, null)
                + value(c, x ? "anchorX" : "anchorY", .5f, clock, null)
                - .5;
    }

    private static void point(JSONArray list, double x, double y) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) throw invalid();
        list.put((Object) Math.min(8, Math.max(-8, x)));
        list.put((Object) Math.min(8, Math.max(-8, y)));
    }

    /** Bake spatial position at the cursor. Preserve the path's timing and progress envelope. */
    static JSONObject draw(Timeline project, JSONObject clip, int frame, int brush) {
        JSONObject path = clip.optJSONObject("path");
        if (path == null || brush < 0 || brush > 7) throw invalid();
        JSONArray input = path.optJSONArray("xy"), out = new JSONArray();
        double dx = offset(clip, frame, true), dy = offset(clip, frame, false);
        for (int i = 0; i < input.length(); i += 2)
            point(out, input.optDouble(i) + dx, input.optDouble(i + 1) + dy);
        MotionClip.Template spec = MotionClip.LIBRARY[MotionClip.INK_PATH * 8 + brush];
        JSONObject art = MotionClip.settings(spec, project.fps);
        put(art, "size", 1);
        put(art, "lines", new JSONArray().put(out));
        put(art, "intro", path.optInt("frames"));
        int origin = path.optInt("start"), adjust = Math.max(0, -origin);
        put(art, "delay", Math.max(0, origin));
        put(art, "ease", path.optString("ease", "Linear"));
        put(art, "repeat", path.optInt("repeat"));
        if (path.has("progress")) put(art, "progress", path.opt("progress"));
        for (String key : new String[] {"curves", "bands"}) {
            JSONObject q = path.optJSONObject(key);
            if (q != null && q.has("progress"))
                put(art, key, parse(obj("progress", q.opt("progress")).toString()));
        }
        if (adjust > 0) MotionTransfer.keys(art, 1, 0, adjust);
        MotionStroke.validate(art);
        JSONObject layer = MotionClip.add(project, spec, start(clip), len(clip));
        put(layer, "art", art);
        put(layer, "timeOffset", clip.optInt("timeOffset") + adjust);
        if (clip.has("sceneId")) {
            put(layer, "sceneId", clip.optString("sceneId"));
            put(layer, "sceneName", clip.optString("sceneName"));
        }
        return layer;
    }

    /**
     * Use a static sample of the visible line, including size, trim, direction, transform and
     * pivot.
     */
    static JSONObject follow(
            Timeline project, JSONObject target, JSONObject drawing, int which, int frame) {
        JSONObject art = drawing.optJSONObject("art");
        if (art == null || MotionClip.group(art) != MotionClip.INK_PATH || drawing == target)
            throw invalid();
        JSONArray points = MotionStroke.stroke(art, which);
        if (points == null) throw invalid();
        if (art.optBoolean("backward")) points = MotionCurvePath.reverse(points);
        int width = project.data.optInt("width"), height = project.data.optInt("height");
        int local = local(drawing, frame), clock = local + drawing.optInt("timeOffset");
        MotionRig.Pose p = MotionRig.at(drawing, local, project.fps, width, height, null);
        double size = Math.min(3, Math.max(.005, value(art, "size", 1, clock, null)));
        double cos = Math.cos(Math.toRadians(p.angle)), sin = Math.sin(Math.toRadians(p.angle));
        double dx = p.x + p.ax - offset(target, frame, true),
                dy = p.y + p.ay - offset(target, frame, false);
        int count = points.length() / 2;
        double[] x = new double[count], y = new double[count], distance = new double[count];
        for (int i = 0; i < count; i++) {
            double u = ((points.optDouble(i * 2) - .5) * size + .5 - p.ax) * p.sx * width;
            double v = ((points.optDouble(i * 2 + 1) - .5) * size + .5 - p.ay) * p.sy * height;
            x[i] = dx + (u * cos - v * sin) / width;
            y[i] = dy + (u * sin + v * cos) / height;
            // Trim is evaluated in the original line's space before the layer transform.
            if (i > 0)
                distance[i] =
                        distance[i - 1]
                                + Math.hypot(
                                        (points.optDouble(i * 2) - points.optDouble(2 * i - 2))
                                                * width,
                                        (points.optDouble(i * 2 + 1) - points.optDouble(i * 2 - 1))
                                                * height);
        }
        double first = clamp(value(art, "trimStart", 0, clock, null)) * distance[count - 1];
        double last = clamp(value(art, "trim", 1, clock, null)) * distance[count - 1];
        if (last <= first || Math.abs(p.sx) + Math.abs(p.sy) < .00001) throw invalid();
        JSONArray out = new JSONArray();
        for (int i = 1; i < count; i++) {
            double d = distance[i] - distance[i - 1];
            if (d <= 0 || distance[i] <= first || distance[i - 1] >= last) continue;
            double step = Math.max(0, (first - distance[i - 1]) / d),
                    end = Math.min(1, (last - distance[i - 1]) / d);
            if (out.length() == 0)
                point(
                        out,
                        x[i - 1] + step * (x[i] - x[i - 1]),
                        y[i - 1] + step * (y[i] - y[i - 1]));
            point(out, x[i - 1] + end * (x[i] - x[i - 1]), y[i - 1] + end * (y[i] - y[i - 1]));
        }
        if (!MotionCurvePath.safe(out, 512)) throw invalid();
        return obj(
                "xy",
                out,
                "frames",
                len(target),
                "start",
                target.optInt("timeOffset"),
                "ease",
                "Linear");
    }
}
