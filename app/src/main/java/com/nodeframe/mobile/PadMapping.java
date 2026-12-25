package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.util.*;

/**
 * The project stores one XY recording per clip. The index is local to each decoded JSON snapshot.
 */
final class PadMapping {
    private static final Map<JSONObject, JSONObject> pads =
            Collections.synchronizedMap(new WeakHashMap<>());

    private PadMapping() {}

    static void index(JSONObject clip) {
        JSONObject pad = clip.optJSONObject("xyPad");
        if (pad == null) return;
        register(clip, pad);
        for (String key :
                new String[] {"art", "nodes", "transition", "loop", "path", "stabilize", "grade"}) {
            JSONObject item = clip.optJSONObject(key);
            register(item, pad);
            if (item != null) register(item.optJSONObject("repeater"), pad);
        }
        JSONArray fx = clip.optJSONArray("fx");
        for (int i = 0; fx != null && i < fx.length(); i++) register(fx.optJSONObject(i), pad);
    }

    private static void register(JSONObject owner, JSONObject pad) {
        if (owner != null && owner.has("xyRoutes")) pads.put(owner, pad);
    }

    static float read(JSONObject pad, String key, float time, float[] bands) {
        JSONObject live = pad.optJSONObject("live");
        return live == null ? clamp(value(pad, key, .5f, time, bands)) : f(live, key, .5f);
    }

    static float route(JSONObject owner, String key, float base, float time, float[] bands) {
        JSONObject routes = owner.optJSONObject("xyRoutes");
        JSONObject r = routes == null ? null : routes.optJSONObject(key);
        if (r == null) return base;
        JSONObject pad = pads.get(owner);
        if (pad == null || pad == owner || pad.optBoolean("off")) return base;
        float control = read(pad, r.optInt("axis") == 0 ? "x" : "y", time, bands);
        float lo = f(r, "min", 0), hi = f(r, "max", 1);
        return (r.optBoolean("add") ? base : 0) + lo + (hi - lo) * control;
    }
}
