package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.util.*;

/**
 * A reusable motion preset deliberately carries no artwork, media IDs, effects or track references.
 */
final class MotionTransfer {
    private static final String[] VALUES = {
        "x",
        "y",
        "zoom",
        "angle",
        "opacity",
        "anchorX",
        "anchorY",
        "scaleX",
        "scaleY",
        "trail",
        "trailLag",
        "trailFade"
    };
    private static final String[] OBJECTS = {"loop", "path", "enter", "exit"};
    private static final String[] MAPS = {"curves", "bands"};

    private static void assign(JSONObject out, JSONObject from, String field) {
        if (from.has(field)) put(out, field, from.opt(field));
        else out.remove(field);
    }

    static void copy(JSONObject dest, JSONObject src) {
        for (String name : VALUES) assign(dest, src, name);
        for (String name : OBJECTS) assign(dest, src, name);
        for (String name : MAPS) {
            JSONObject map = src.optJSONObject(name);
            if (map == null && !dest.has(name)) continue;
            JSONObject out = child(dest, name);
            for (String field : VALUES) {
                if (map == null) out.remove(field);
                else assign(out, map, field);
            }
            if (out.length() == 0) dest.remove(name);
        }
    }

    static void reset(JSONObject dest) {
        copy(dest, new JSONObject());
    }

    static JSONObject capture(JSONObject c, int fps) {
        JSONObject sample = obj("frames", len(c), "timeOffset", c.optInt("timeOffset"), "fps", fps);
        copy(sample, c);
        return parse(sample.toString());
    }

    private static int frame(int n, double scale, int start, int target) {
        return (int)
                Math.round(Math.max(-MAX, Math.min(MAX, target + (n - (double) start) * scale)));
    }

    static void keys(JSONObject obj, double scale, int from, int to) {
        JSONObject curves = obj.optJSONObject("curves");
        if (curves == null) return;
        for (Iterator<String> it = curves.keys(); it.hasNext(); ) {
            String prop = it.next();
            JSONArray old = curves.optJSONArray(prop);
            if (old == null) throw invalid();
            TreeMap<Integer, JSONObject> byFrame = new TreeMap<>();
            for (int i = 0; i < old.length(); i++) {
                JSONObject k = old.optJSONObject(i);
                if (k == null) throw invalid();
                int at = frame(k.optInt("frame"), scale, from, to);
                byFrame.put(at, put(k, "frame", at));
            }
            JSONArray result = new JSONArray();
            for (JSONObject k : byFrame.values()) result.put(k);
            put(curves, prop, result);
        }
    }

    static void paste(JSONObject c, JSONObject source, int fps) {
        JSONObject sample = parse(source.toString());
        if (len(sample) < 1 || sample.optInt("fps") < 1) throw invalid();
        MotionRig.validate(sample);
        int from = sample.optInt("timeOffset"), to = c.optInt("timeOffset");
        double scale = Math.max(1, len(c) - 1) / (double) Math.max(1, len(sample) - 1);
        keys(sample, scale, from, to);
        for (String name : OBJECTS) {
            JSONObject object = sample.optJSONObject(name);
            if (object == null) continue;
            keys(object, scale, from, to);
            if (name.equals("path"))
                put(object, "start", frame(object.optInt("start"), scale, from, to));
            if (name.equals("loop")) {
                put(object, "origin", frame(object.optInt("origin"), scale, from, to));
                // Preserve visible cycle count, including animated rate and audio modulation.
                double ratio = fps / (scale * sample.optInt("fps"));
                put(object, "rate", f(object, "rate", .65f) * ratio);
                JSONObject curves = object.optJSONObject("curves"),
                        bands = object.optJSONObject("bands");
                JSONArray speed = curves == null ? null : curves.optJSONArray("rate");
                for (int i = 0; speed != null && i < speed.length(); i++) {
                    JSONObject k = speed.optJSONObject(i);
                    for (String field : new String[] {"value", "in", "out"})
                        if (k.has(field)) put(k, field, k.optDouble(field, 0) * ratio);
                }
                if (bands != null && bands.optJSONObject("rate") != null) {
                    JSONObject rate = bands.optJSONObject("rate");
                    put(rate, "gain", f(rate, "gain", 1) * ratio);
                }
            } else {
                if (object.has("splitOffset"))
                    put(object, "splitOffset", frame(object.optInt("splitOffset"), scale, 0, 0));
                put(object, "frames", Math.max(1, frame(object.optInt("frames", 12), scale, 1, 1)));
            }
        }
        if (sample.has("trail") || sample.has("trailLag"))
            put(
                    sample,
                    "trailLag",
                    Math.max(1, Math.min(60, frame(sample.optInt("trailLag", 2), scale, 0, 0))));
        copy(c, sample);
    }
}
