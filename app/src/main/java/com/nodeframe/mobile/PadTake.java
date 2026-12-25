package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.util.*;
import java.util.function.*;

/**
 * Frame-addressed recording. Revisiting a frame overwrites it instead of creating duplicate keys.
 */
final class PadTake {
    final int start, limit;
    private final TreeMap<Integer, float[]> samples = new TreeMap<>();

    PadTake(int first, int exclusive) {
        start = first;
        limit = Math.max(first + 1, exclusive);
    }

    static int[] measure(int cursor, int origin, double tempo, double fps, int first, int end) {
        double width = 240 * fps / Math.max(1, Math.min(400, tempo));
        int i = (int) Math.floor((cursor - origin + .499999) / width);
        int a = (int) Math.round(origin + i * width),
                b = (int) Math.round(origin + (i + 1) * width);
        return new int[] {Math.max(first, a), Math.min(end, b)};
    }

    void sample(int frame, float x, float y) {
        if (frame < start) return;
        samples.put(Math.min(limit - 1, frame), new float[] {clamp(x), clamp(y)});
    }

    int size() {
        return samples.size();
    }

    int first() {
        return samples.firstKey();
    }

    int last() {
        return samples.lastKey();
    }

    private boolean retain(int frame) {
        return frame < first() || frame > last();
    }

    // Elide stationary samples and exact straight lines. Each new interval
    // has to satisfy all measured slopes since its anchor on both axes.
    private void paths(int channel, BiConsumer<Integer, Float> write) {
        int anchor = first(), prev = anchor;
        float base = samples.get(anchor)[channel];
        write.accept(anchor, base);
        double low = Double.NEGATIVE_INFINITY, high = Double.POSITIVE_INFINITY;
        for (Map.Entry<Integer, float[]> pair : samples.tailMap(first(), false).entrySet()) {
            int frame = pair.getKey();
            double value = pair.getValue()[channel];
            double slope = (value - base) / (frame - anchor);
            if (slope < low || slope > high) {
                anchor = prev;
                base = samples.get(prev)[channel];
                write.accept(prev, base);
                low = Double.NEGATIVE_INFINITY;
                high = Double.POSITIVE_INFINITY;
            }
            double gap = frame - anchor;
            high = Math.min(high, (value - base + 1.e-6) / gap);
            low = Math.max(low, (value - base - 1.e-6) / gap);
            prev = frame;
        }
        if (last() != first()) write.accept(last(), samples.get(last())[channel]);
    }

    // A guard key alone changes the duration of an ease. Bake the fragment that
    // crosses the punch edge. Long, sparse spans are subdivided only where curved.
    private static void fragment(
            int from, int to, IntToDoubleFunction sample, BiConsumer<Integer, Float> write) {
        if (to < from) return;
        double a = sample.applyAsDouble(from), b = sample.applyAsDouble(to);
        write.accept(from, (float) a);
        write.accept(to, (float) b);
        if (to - from <= 1) return;
        if (to - from <= 16) {
            for (int i = from + 1; i < to; i++) write.accept(i, (float) sample.applyAsDouble(i));
            return;
        }
        int span = to - from;
        for (int k = 1; k < 8; k++) {
            int j = (int) (k * (long) span / 8);
            if (Math.abs(sample.applyAsDouble(from + j) - (a + (b - a) * j / span)) > 0.000002) {
                int mid = from + span / 2;
                fragment(from, mid, sample, write);
                fragment(mid, to, sample, write);
                return;
            }
        }
    }

    AnimationCurve splice(AnimationCurve previous, int channel, int end, boolean guard) {
        if (samples.isEmpty()) return previous;
        TreeMap<Integer, AnimationCurve.Key> keys = new TreeMap<>();
        for (int i = 0; i < previous.size(); i++) {
            AnimationCurve.Key k = previous.key(i);
            if (retain(k.frame())) keys.put(k.frame(), k);
        }
        BiConsumer<Integer, Float> emit =
                (frame, val) ->
                        keys.put(
                                frame,
                                new AnimationCurve.Key(frame, val, AnimationCurve.Shape.LINEAR));
        if (guard) {
            int left = first() - 1, right = last() + 1;
            for (int frame : new int[] {left, right})
                if (frame >= 0 && frame < end && !keys.containsKey(frame))
                    emit.accept(frame, previous.sample(frame, 0, 0));
            // A cubic tangent depends on its immediate neighbours. Preserve adjacent
            // cubic spans too, including chains of automatically smoothed keys.
            int i = previous.floor(left);
            while (i > 0 && previous.key(i - 1).shape() == AnimationCurve.Shape.CUBIC) i--;
            IntToDoubleFunction original = f -> previous.sample(f, 0, 0);
            for (; i >= 0 && i + 1 < previous.size() && previous.key(i).frame() < left; i++) {
                int a = previous.key(i).frame(), b = Math.min(left, previous.key(i + 1).frame());
                if (previous.key(i).shape() != AnimationCurve.Shape.LINEAR)
                    fragment(a, b, original, emit);
            }
            if (right < end) {
                int j = Math.max(0, previous.floor(right));
                for (; j + 1 < previous.size(); j++) {
                    AnimationCurve.Key item = previous.key(j), next = previous.key(j + 1);
                    if (item.frame() >= right && item.shape() != AnimationCurve.Shape.CUBIC) break;
                    if (item.shape() != AnimationCurve.Shape.LINEAR) {
                        fragment(Math.max(right, item.frame()), next.frame(), original, emit);
                        keys.put(next.frame(), next);
                    }
                }
            }
        }
        paths(channel, emit);
        return AnimationCurve.ordered(keys.values());
    }

    JSONArray splice(JSONArray previous, float base, int channel, int end, boolean guard) {
        if (samples.isEmpty()) return previous;
        TreeMap<Integer, JSONObject> keys = new TreeMap<>();
        for (int i = 0; previous != null && i < previous.length(); i++) {
            JSONObject k = previous.optJSONObject(i);
            if (retain(k.optInt("frame"))) keys.put(k.optInt("frame"), k);
        }
        BiConsumer<Integer, Float> emit =
                (frame, val) ->
                        keys.put(frame, obj("frame", frame, "value", val, "shape", "Linear"));
        if (guard)
            for (int edge : new int[] {first() - 1, last() + 1})
                if (edge >= 0 && edge < end && !keys.containsKey(edge)) {
                    JSONObject[] pair = around(previous, edge);
                    emit.accept(edge, curve(previous, edge, base));
                    if (pair[0] == null
                            || pair[1] == null
                            || "Linear".equals(pair[0].optString("shape"))) continue;
                    JSONArray points = new JSONArray().put(pair[0]).put(pair[1]);
                    int a = pair[0].optInt("frame"), b = pair[1].optInt("frame");
                    if (edge < first()) {
                        fragment(a, edge, f -> curve(points, f, base), emit);
                        // Incoming Bezier controls belong to the intact segment before a.
                        JSONObject head = parse(pair[0].toString());
                        keys.put(a, put(head, "shape", "Linear"));
                    } else {
                        fragment(edge, b, f -> curve(points, f, base), emit);
                        keys.put(b, pair[1]);
                    }
                }
        paths(channel, emit);
        JSONArray result = new JSONArray();
        for (JSONObject k : keys.values()) result.put(k);
        return result;
    }
}
