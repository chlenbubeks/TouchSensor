package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type.TOP_IMPACT;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * The output is an ordinary editable effect graph. Playback reads its envelope and phase curves,
 * not these editor hints. All cue times are in the same unsplit clock as other effect keys.
 */
final class CutCue {
    private CutCue() {}

    enum Shape {
        HIT("Hit", "Удар"),
        PULSE("Pulse", "Пульс"),
        RISE("Build", "Разгон"),
        HOLD("Hold", "Ровно");
        final String en, ru;

        Shape(String en, String ru) {
            this.en = en;
            this.ru = ru;
        }

        String label() {
            return tr(en, ru);
        }
    }

    static Shape shape(JSONObject effect) {
        try {
            return Shape.valueOf(effect.optString("cutShape"));
        } catch (IllegalArgumentException ex) {
            return Shape.HIT;
        }
    }

    static JSONObject make(
            CutStyle style, JSONObject clip, int[] frames, int duration, Shape shape) {
        JSONObject effect = TimelineGraph.make(TOP_IMPACT, false);
        GraphDocument g = GraphDocument.fromJson(effect.optString("graph"));
        GraphDocument.Node node = null;
        for (GraphDocument.Node n : g.nodes()) if (n.type == TOP_IMPACT) node = n;
        if (node == null) throw invalid();
        put(effect, "cutNode", node.id);
        configure(effect, style);
        int[] clocks = new int[frames.length];
        for (int i = 0; i < frames.length; i++) {
            if (!active(clip, frames[i])) throw invalid();
            clocks[i] = clip.optInt("timeOffset") + frames[i] - start(clip);
        }
        timing(effect, clocks, duration, shape);
        return effect;
    }

    static void configure(JSONObject effect, CutStyle style) {
        String prefix = effect.optString("cutNode") + ".";
        put(effect, "name", style.en);
        put(effect, prefix + "0", style.ordinal());
        put(effect, prefix + "1", style.strength);
        put(effect, prefix + "6", style.angle);
        put(effect, prefix + "7", 1);
        color(effect, style.tint);
    }

    static void color(JSONObject effect, int argb) {
        String prefix = effect.optString("cutNode") + ".";
        for (int i = 0; i < 3; i++)
            put(effect, prefix + (9 + i), (argb >>> (16 - 8 * i) & 255) / 255f);
    }

    static boolean editable(JSONObject effect) {
        if (effect == null || !effect.has("cutNode")) return false;
        String id = effect.optString("cutNode");
        JSONObject graph = effect.optJSONObject("graph");
        JSONArray nodes = graph == null ? null : graph.optJSONArray("nodes");
        for (int i = 0; nodes != null && i < nodes.length(); i++) {
            JSONObject n = nodes.optJSONObject(i);
            if (n != null
                    && id.equals(n.optString("id"))
                    && TOP_IMPACT.name().equals(n.optString("type"))) return true;
        }
        return false;
    }

    static CutStyle style(JSONObject effect) {
        int idx = Math.round(f(effect, effect.optString("cutNode") + ".0", 0));
        return CutStyle.ALL[Math.max(0, Math.min(CutStyle.ALL.length - 1, idx))];
    }

    static int[] clocks(JSONObject effect) {
        JSONArray array = effect.optJSONArray("cutHits");
        int[] result = new int[array == null ? 0 : Math.min(array.length(), CutOps.CUE_LIMIT)];
        for (int i = 0; i < result.length; i++) result[i] = array.optInt(i);
        return result;
    }

    static int clock(JSONObject clip, int frame) {
        return clip.optInt("timeOffset") + local(clip, frame);
    }

    static int closest(JSONObject effect, JSONObject clip, int frame) {
        int when = clock(clip, frame);
        int best = -1, d = Integer.MAX_VALUE;
        int offset = clip.optInt("timeOffset");
        for (int v : clocks(effect)) {
            if (v < offset || v >= offset + len(clip)) continue;
            if (Math.abs(when - v) < d) {
                d = Math.abs(when - v);
                best = start(clip) + v - offset;
            }
        }
        return best;
    }

    private static void point(JSONArray list, int at, float value, String shape) {
        if (list.length() > 0 && list.optJSONObject(list.length() - 1).optInt("frame") == at)
            list.remove(list.length() - 1);
        list.put(obj("frame", at, "value", value, "shape", shape));
    }

    static void timing(JSONObject effect, int[] times, int length, Shape shape) {
        if (times.length < 1)
            throw CutOps.issue("No hits in this clip", "В этом клипе нет акцентов");
        if (times.length > CutOps.CUE_LIMIT) throw CutOps.tooMany();
        if (length < 1 || length > MAX) throw invalid();
        TreeSet<Integer> unique = new TreeSet<>();
        for (int at : times) {
            if (at < -MAX || at > MAX) throw invalid();
            unique.add(at);
        }
        List<Integer> sorted = new ArrayList<>(unique);
        JSONArray env = new JSONArray(), phase = new JSONArray(), hits = new JSONArray();
        point(env, sorted.get(0) - 1, 0, "Hold");
        for (int i = 0; i < sorted.size(); i++) {
            int at = sorted.get(i);
            int next = i + 1 < sorted.size() ? sorted.get(i + 1) : Integer.MAX_VALUE;
            hits.put(at);
            // Adjacent triggers restart the attack. Keep the final key of the earlier
            // envelope a frame before the new trigger so that it cannot interpolate into it.
            int span = Math.min(next - at, length);
            int last = at + span - 1;
            point(phase, at, 0, "Linear");
            if (span > 1) point(phase, last, 1, "Hold");
            if (span == 1 || shape == Shape.HOLD) point(env, at, 1, "Hold");
            else if (shape == Shape.HIT) {
                point(env, at, 1, "Out");
                if (span > 2) point(env, last, 0, "Hold");
                else point(env, last, .26f, "Hold");
            } else if (shape == Shape.RISE) {
                point(env, at, .08f, "Ease");
                point(env, last, 1, "Hold");
            } else {
                int middle = at + span / 2;
                point(env, at, .12f, "Smooth");
                point(env, middle, 1, "Smooth");
                if (middle < last) point(env, last, 0, "Hold");
            }
            if (next > last + 1) point(env, last + 1, 0, "Hold");
        }
        put(effect, "cutHits", hits);
        put(effect, "cutFrames", length);
        put(effect, "cutShape", shape.name());
        JSONObject curves = child(effect, "curves");
        String prefix = effect.optString("cutNode") + ".";
        put(curves, prefix + "2", env);
        put(curves, prefix + "3", phase);
    }

    static boolean generated(JSONObject effect, int start) {
        if (!editable(effect)) return false;
        int[] clocks = clocks(effect);
        int length = effect.optInt("cutFrames");
        if (clocks.length == 0 || length < 1 || length > MAX) return false;
        for (int at : clocks) {
            if (at < -MAX || at > MAX || at < start && at + length > start) return false;
        }
        JSONObject reference = obj("cutNode", effect.optString("cutNode"));
        timing(reference, clocks, length, shape(effect));
        JSONObject raw = effect.optJSONObject("curves");
        if (raw == null) return false;
        for (int i = 2; i <= 3; i++) {
            String key = effect.optString("cutNode") + "." + i;
            JSONArray original = raw.optJSONArray(key),
                    generated = reference.optJSONObject("curves").optJSONArray(key);
            if (original == null || original.length() != generated.length()) return false;
            for (int k = 0; k < original.length(); k++) {
                JSONObject a = original.optJSONObject(k), b = generated.optJSONObject(k);
                if (a == null
                        || a.length() != b.length()
                        || a.optInt("frame") != b.optInt("frame")
                        || !a.optString("shape").equals(b.optString("shape"))
                        || f(a, "value", -1) != f(b, "value", -1)) return false;
            }
        }
        return true;
    }

    /** Keep hints aligned on preset paste, without overwriting hand-edited curves. */
    static void scaleHints(JSONObject fx, int from, int n, int offset, int length) {
        if (!fx.has("cutHits")) return;
        double scale = (length - 1.) / Math.max(1, n - 1);
        TreeSet<Integer> unique = new TreeSet<>();
        for (int hit : clocks(fx))
            if (hit >= from && hit < from + n)
                unique.add(offset + (int) Math.round((hit - (double) from) * scale));
        JSONArray result = new JSONArray();
        for (int hit : unique) result.put(hit);
        put(fx, "cutHits", result);
        put(
                fx,
                "cutFrames",
                Math.min(
                        length,
                        Math.max(1, 1 + Math.round((fx.optInt("cutFrames", 1) - 1) * scale))));
    }
}
