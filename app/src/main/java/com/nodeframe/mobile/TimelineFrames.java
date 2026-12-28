package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/**
 * Frame schedule for one immutable editor snapshot. Composition is in layer order, audio sums in
 * document order. Keep the original neighbours even when the other side of a cut isn't active yet.
 */
final class TimelineFrames {
    final List<JSONObject> ordered;
    final List<JSONObject> visible = new ArrayList<>(), audio = new ArrayList<>();
    private final IdentityHashMap<JSONObject, Integer> indices = new IdentityHashMap<>();
    private final IdentityHashMap<JSONObject, Boolean> invariant = new IdentityHashMap<>();
    private final TreeSet<Integer> layers = new TreeSet<>(), sounds = new TreeSet<>();
    private final Timeline project;
    private final long[] events;
    private int cursor, eventCount;
    private boolean ready;

    TimelineFrames(Timeline t, List<JSONObject> sorted) {
        project = t;
        ordered = sorted;
        events = new long[2 * sorted.size()];
        for (int i = 0; i < sorted.size(); i++) {
            JSONObject c = sorted.get(i);
            indices.put(c, i);
            if (track(c) >= 0 && t.enabled(track(c))) add(c, i);
            JSONObject sound = t.clips.optJSONObject(i);
            if (track(sound) < 0 && t.enabled(track(sound))) add(sound, ~i);
        }
        Arrays.sort(events, 0, eventCount);
    }

    private void add(JSONObject c, int index) {
        // Edges toggle set membership. Walking backwards undoes the same toggles.
        events[eventCount++] = ((long) start(c) << 32) | (index & 0xffffffffL);
        events[eventCount++] = ((long) end(c) << 32) | (index & 0xffffffffL);
    }

    private void toggle(long event) {
        int index = (int) event;
        TreeSet<Integer> set = index < 0 ? sounds : layers;
        if (index < 0) index = ~index;
        if (!set.add(index)) set.remove(index);
    }

    void seek(int at) {
        int before = cursor;
        while (cursor < eventCount && events[cursor] >> 32 <= at) toggle(events[cursor++]);
        while (cursor > 0 && events[cursor - 1] >> 32 > at) toggle(events[--cursor]);
        if (ready && cursor == before) return;
        visible.clear();
        audio.clear();
        for (int index : layers) visible.add(ordered.get(index));
        for (int index : sounds) audio.add(project.clips.optJSONObject(index));
        ready = true;
    }

    int index(JSONObject c) {
        return indices.get(c);
    }

    // Only collapse a run if every visible layer is constant until its last sample. No comparison
    // of thumbnails, pixel hashes, floating point parameter tolerances or approximated PTS.
    int run(int at, int limit) {
        seek(at);
        if (cursor < eventCount) limit = Math.min(limit, (int) (events[cursor] >> 32));
        if (limit <= at + 1) return 1;
        for (JSONObject c : visible) {
            int i = index(c);
            JSONObject prev = i == 0 ? null : ordered.get(i - 1);
            JSONObject next = i + 1 == ordered.size() ? null : ordered.get(i + 1);
            if (TimelineRenderer.join(prev, c, at) || TimelineRenderer.join(c, next, at)) return 1;
            if (next != null && TimelineRenderer.join(c, next, end(c) - 1)) {
                limit = Math.min(limit, end(c) - TimelineRenderer.span(c, next) / 2);
            }
            if (!fixed(c)) return 1;
            if ("video".equals(c.optString("kind")) && c.optInt("freeze", -1) < 0) {
                int sample = source(c, at);
                int j = at + 1;
                while (j < limit && source(c, j) == sample) j++;
                limit = j;
            }
            if (limit <= at + 1) return 1;
        }
        return limit - at;
    }

    private boolean fixed(JSONObject c) {
        return invariant.computeIfAbsent(c, TimelineFrames::fixedLayer);
    }

    // Adjustment layers read the composite below. These independent plates can survive movement
    // of other tracks without ever becoming an encoder-owned or writable image.
    boolean plate(JSONObject c) {
        String kind = c.optString("kind");
        return (kind.equals("image")
                        || kind.equals("solid")
                        || (kind.equals("video") && c.optInt("freeze", -1) >= 0))
                && fixed(c);
    }

    private static boolean driven(JSONObject o) {
        return o.has("curves") || o.has("xyRoutes") || o.has("bands");
    }

    private static boolean fixedLayer(JSONObject c) {
        if (MotionClip.graphic(c)
                || LayerMotion.extra(c)
                || driven(c)
                || c.has("enter")
                || c.has("exit")
                || c.has("loop")
                || c.has("path")
                || c.has("masks")
                || c.optDouble("trail", 0) != 0) return false;
        if (!fixedEffect(c.optJSONObject("nodes"))) return false;
        JSONArray fx = c.optJSONArray("fx");
        for (int i = 0; fx != null && i < fx.length(); i++) {
            if (!fixedEffect(fx.optJSONObject(i))) return false;
        }
        return true;
    }

    private static boolean fixedEffect(JSONObject fx) {
        if (fx == null || fx.optBoolean("off")) return true;
        if (driven(fx) || fx.has("cutNode")) return false;
        // A clip graph can contain clocked generators, expressions and animated camera controls.
        // Accept only effects whose pixels are a pure function of their clip and constant settings.
        try {
            GraphDocument doc = GraphDocument.fromJson(fx.optString("graph"));
            TopProgram program = TopProgram.compile(doc, doc.outputId());
            if (program == null || !program.root.frameInvariant) return false;
            for (GraphDocument.Node n : doc.nodes()) {
                switch (n.type) {
                    case IMAGE,
                            OUTPUT,
                            NULL,
                            LEVEL,
                            BLUR,
                            BLOOM,
                            MONOCHROME,
                            EDGE_DETECT,
                            PIXELATE,
                            POSTERIZE,
                            INVERT,
                            LENS_DISTORT,
                            HSV_ADJUST,
                            SHARPEN,
                            TOP_EMBOSS,
                            TOP_TONE_MAP,
                            TILE,
                            FLIP,
                            CHROMA_KEY,
                            TRANSFORM,
                            COMPOSITE,
                            CONSTANT,
                            RAMP,
                            CIRCLE,
                            RECTANGLE,
                            RGB_KEY,
                            MATTE,
                            DISPLACE,
                            LOOKUP,
                            TOP_OVER,
                            TOP_SCREEN,
                            TOP_DIFFERENCE,
                            TOP_ADD,
                            TOP_MULTIPLY,
                            MIRROR,
                            THRESHOLD,
                            KALEIDOSCOPE,
                            CHANNEL_SHUFFLE,
                            TOP_CHANNEL_MIX,
                            TOP_LIMIT,
                            TOP_FUNCTION,
                            TOP_LUMA_LEVEL,
                            TOP_CONVOLVE,
                            TOP_NORMAL_MAP,
                            SLOPE,
                            TOP_ANTI_ALIAS,
                            TOP_REORDER,
                            ALPHA_LEVELS,
                            CORNER_PIN,
                            TOP_SUBTRACT,
                            TOP_BALANCE,
                            TOP_HUE_RANGE -> {}
                    default -> {
                        return false;
                    }
                }
            }
            return true;
        } catch (RuntimeException invalid) {
            return false; // ordinary evaluation reports the original error
        }
    }
}
