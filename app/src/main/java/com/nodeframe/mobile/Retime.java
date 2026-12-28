package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/**
 * Integrate the authored rate envelope once, then use the same clock for video, audio and markers.
 * Coordinates are source-frame boundaries. A reversed clip starts at the upper exclusive boundary.
 * Offsets live in the original edit clock so cutting a clip never restarts a ramp.
 */
final class Retime {
    static final int MAX_KEYS = 16384;
    static final String FIELD = "speedMap";
    private static final Map<JSONObject, Retime> cache = new WeakHashMap<>();

    static synchronized Retime of(JSONObject c) {
        JSONObject o = c.optJSONObject(FIELD);
        if (o == null) return null;
        Retime result = cache.get(o);
        if (result == null) {
            result = new Retime(o);
            cache.put(o, result);
        }
        return result;
    }

    static synchronized void dirty(JSONObject c) {
        if (c != null) cache.remove(c.optJSONObject(FIELD));
    }

    static float safe(float x) {
        return Float.isFinite(x) ? Math.max(.05f, Math.min(16, x)) : 1;
    }

    final double base;
    final int origin;
    private final int[] frames;
    private final double[] integrals;
    private final Interval[] intervals;
    private final double firstRate, lastRate;
    final double zero;
    private final ClipSpeed.Clock fixed;

    // Closed-form integrals avoid lookup-table drift on long shots. Only
    // curves which can cross playback limits need per-segment clamping.
    private static final class Interval {
        final double a, delta;
        final String shape;
        final int width;
        final BoundedRate bounded;

        Interval(JSONObject left, JSONObject right) {
            a = safe(f(left, "value", 1));
            delta = safe(f(right, "value", 1)) - a;
            shape = left.optString("shape", "Smooth");
            width = right.optInt("frame") - left.optInt("frame");
            bounded =
                    switch (shape) {
                        case "Bezier", "BackIn", "BackOut", "BackInOut", "Elastic" ->
                                new BoundedRate(left, right, a, delta, shape);
                        default -> null;
                    };
        }

        private static final double LOG = 10 * Math.log(2);

        private static double expo(double x) {
            return (Math.expm1(LOG * x) / LOG - x) / 1023;
        }

        private static double circ(double x) {
            return x - .5 * (x * Math.sqrt(Math.max(0, 1 - x * x)) + Math.asin(x));
        }

        private static double positive2(double x) {
            return x > 0 ? x * x : 0;
        }

        private static double stairs(double x, int steps) {
            double pos = x * steps, k = Math.floor(pos);
            return k * (pos - (k + 1) * .5) / (steps * steps);
        }

        double area(double distance) {
            double x = distance / width;
            if (bounded != null) return width * bounded.area(x);
            double b = 1 - x, x2 = x * x;
            double e =
                    switch (shape) {
                        case "Hold" -> 0;
                        case "Ease" -> x2 * x / 3;
                        case "Out" -> x2 * (1 - x / 3);
                        case "Smooth" -> x2 * x * (1 - .5 * x);
                        case "Smooth5" -> x2 * x2 * (2.5 + x * (x - 3));
                        case "CubicIn" -> x2 * x2 * .25;
                        case "CubicOut" -> x - .25 + b * b * b * b * .25;
                        case "CubicInOut" -> x < .5 ? x2 * x2 : x - .5 + b * b * b * b;
                        case "SineIn" -> x - 2 * Math.sin(Math.PI * x * .5) / Math.PI;
                        case "SineOut" -> 2 * (1 - Math.cos(Math.PI * x * .5)) / Math.PI;
                        case "SineInOut" -> .5 * (x - Math.sin(Math.PI * x) / Math.PI);
                        case "ExpoIn" -> expo(x);
                        case "ExpoOut" -> x - expo(1) + expo(b);
                        case "ExpoInOut" -> x < .5 ? .25 * expo(2 * x) : x - .5 + .25 * expo(2 * b);
                        case "CircIn" -> circ(x);
                        case "CircOut" -> x - circ(1) + circ(b);
                        case "CircInOut" -> x < .5 ? .25 * circ(2 * x) : x - .5 + .25 * circ(2 * b);
                        case "Bounce" ->
                                x * x2 * 121 / 48
                                        - 4.125 * positive2(x - 4. / 11)
                                        - 2.0625 * positive2(x - 8. / 11)
                                        - 1.03125 * positive2(x - 10. / 11);
                        case "Steps4" -> stairs(x, 4);
                        case "Steps8" -> stairs(x, 8);
                        default -> x2 * .5;
                    };
            return a * distance + delta * width * e;
        }
    }

    private Retime(JSONObject o) {
        fixed = ClipSpeed.clock(o);
        base = o.optDouble("base", 0);
        origin = o.optInt("origin");
        if (!Double.isFinite(base) || Math.abs(base) > 2. * MAX || Math.abs((long) origin) > MAX)
            throw invalid();
        JSONArray keys = childKeys(o);
        TreeMap<Integer, JSONObject> ordered = new TreeMap<>();
        if (keys != null && keys.length() > MAX_KEYS) throw invalid();
        for (int i = 0; keys != null && i < keys.length(); i++) {
            JSONObject k = keys.optJSONObject(i);
            if (k == null || Math.abs((long) k.optInt("frame")) > MAX) throw invalid();
            ordered.put(k.optInt("frame"), k);
        }
        if (ordered.isEmpty()) ordered.put(0, obj("frame", 0, "value", safe(f(o, "rate", 1))));
        int n = ordered.size();
        frames = new int[n];
        integrals = new double[n];
        intervals = new Interval[n - 1];
        firstRate = safe(f(ordered.firstEntry().getValue(), "value", 1));
        lastRate = safe(f(ordered.lastEntry().getValue(), "value", 1));
        JSONObject previous = null;
        int i = 0;
        for (JSONObject key : ordered.values()) {
            frames[i] = key.optInt("frame");
            if (previous != null) {
                Interval segment = intervals[i - 1] = new Interval(previous, key);
                integrals[i] = integrals[i - 1] + segment.area(segment.width);
            }
            previous = key;
            i++;
        }
        zero = area(origin);
    }

    static JSONArray childKeys(JSONObject o) {
        JSONObject curves = o.optJSONObject("curves");
        return curves == null ? null : curves.optJSONArray("rate");
    }

    private double area(double time) {
        if (time <= frames[0]) return (time - frames[0]) * firstRate;
        int last = frames.length - 1;
        if (time >= frames[last]) return integrals[last] + (time - frames[last]) * lastRate;
        int i = Arrays.binarySearch(frames, (int) Math.floor(time));
        if (i < 0) i = -i - 2;
        return integrals[i] + intervals[i].area(time - frames[i]);
    }

    /** Fractional boundary before time t (relative to this piece of the clip). */
    double boundary(JSONObject c, double t) {
        return boundary(c.optInt("timeOffset"), c.optBoolean("reverse"), t);
    }

    double boundary(int offset, boolean reverse, double t) {
        double span = fixed == null ? area(offset + t) - zero : fixed.advance(offset - origin + t);
        return base + (reverse ? -span : span);
    }

    double position(JSONObject c, double t) {
        double point = boundary(c, t);
        if (c.optBoolean("reverse")) point = Math.ceil(point - 1e-8) - 1;
        else point = Math.floor(point + 1e-8);
        return Math.max(0, Math.min(Math.max(0, c.optInt("sourceFrames", len(c)) - 1), point));
    }

    double offset(JSONObject c, double sourceBoundary) {
        double distance = (sourceBoundary - base) * (c.optBoolean("reverse") ? -1 : 1);
        if (fixed != null) return fixed.offset(distance) + origin - c.optInt("timeOffset");
        double area = zero + distance;
        int shift = c.optInt("timeOffset"), last = frames.length - 1;
        if (area <= 0) return frames[0] + area / firstRate - shift;
        if (area >= integrals[last])
            return frames[last] + (area - integrals[last]) / lastRate - shift;
        int i = Arrays.binarySearch(integrals, area);
        if (i >= 0) return frames[i] - shift;
        i = -i - 2;
        Interval interval = intervals[i];
        double l = 0, r = interval.width, v = area - integrals[i];
        for (int n = 0; n < 52 && r - l > 1e-9; n++) {
            double mid = (l + r) * .5;
            if (interval.area(mid) < v) l = mid;
            else r = mid;
        }
        return frames[i] + (l + r) * .5 - shift;
    }

    int beatOffset(JSONObject c, int sample) {
        if (fixed != null) return (int) Math.floor(offset(c, sample + .5) + 1e-8);
        return (int) Math.round(offset(c, sample + (c.optBoolean("reverse") ? 1. : 0)));
    }

    int duration(JSONObject c) {
        return (int)
                Math.min(
                        MAX,
                        Math.max(
                                1,
                                Math.ceil(
                                        offset(
                                                        c,
                                                        c.optBoolean("reverse")
                                                                ? 0
                                                                : c.optInt("sourceFrames", len(c)))
                                                - 1e-7)));
    }

    static JSONObject create(JSONObject c) {
        JSONObject m = c.optJSONObject(FIELD);
        if (m == null) {
            int origin = c.optInt("timeOffset");
            m =
                    obj(
                            "base",
                            c.optInt("in") + (c.optBoolean("reverse") ? len(c) : 0),
                            "origin",
                            origin,
                            "rate",
                            1);
            JSONArray keys = list(child(m, "curves"), "rate");
            keys.put(obj("frame", origin, "value", 1, "shape", "Smooth"));
            if (len(c) > 1)
                keys.put(obj("frame", origin + len(c) - 1, "value", 1, "shape", "Smooth"));
            put(c, FIELD, m);
        }
        return m;
    }

    static void reverse(JSONObject c) {
        Retime map = of(c);
        if (map != null) {
            JSONObject m = c.optJSONObject(FIELD);
            double last = map.boundary(c, len(c));
            if (map.fixed != null) put(m, ClipSpeed.SPAN, Math.abs(last - map.boundary(c, 0)));
            put(m, "base", last);
            put(m, "origin", c.optInt("timeOffset"));
            dirty(c);
        }
        put(c, "reverse", !c.optBoolean("reverse"));
    }

    static void align(JSONObject c, int edit, int source) {
        if (source < 0 || source >= c.optInt("sourceFrames", len(c))) throw invalid();
        JSONObject map = create(c);
        Retime curve = of(c);
        double desired = source + (c.optBoolean("reverse") ? 1. : 0);
        put(map, "base", curve.base + desired - curve.boundary(c, local(c, edit)));
        dirty(c);
    }

    static void reset(JSONObject c) {
        Retime map = of(c);
        if (map == null) return;
        int in = (int) Math.floor(Math.min(map.boundary(c, 0), map.boundary(c, len(c))) + 1e-7);
        int available = Math.max(1, c.optInt("sourceFrames", len(c)));
        put(c, "frames", Math.min(available, len(c)));
        put(c, "in", Math.min(available - len(c), Math.max(0, in)));
        c.remove(FIELD);
    }
}
