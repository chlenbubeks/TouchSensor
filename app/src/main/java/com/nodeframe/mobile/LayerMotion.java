package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;

import org.json.*;

import java.util.*;

/** Compose local poses from ancestor to child before resampling the layer texture. */
final class LayerMotion {
    private LayerMotion() {}

    static final int MAX_DEPTH = 48;

    static boolean extra(JSONObject clip) {
        return clip.has("parentId")
                || clip.has("mesh")
                || clip.has("plane")
                || clip.has("stabilize")
                || clip.optInt("shutterSamples") > 1;
    }

    static String root(JSONObject c) {
        return c.optString("motionRoot", c.optString("id"));
    }

    static JSONObject resolve(Timeline t, String id, int frame) {
        if (id.isEmpty()) return null;
        JSONObject best = null;
        int distance = Integer.MAX_VALUE;
        for (int j = 0; j < t.clips.length(); j++) {
            JSONObject c = t.clips.optJSONObject(j);
            if (track(c) < 0 || !(id.equals(c.optString("id")) || id.equals(root(c)))) continue;
            int d = Math.max(0, Math.max(start(c) - frame, frame - end(c) + 1));
            if (d < distance) {
                best = c;
                distance = d;
            }
            if (d == 0) break;
        }
        return best;
    }

    static void parent(Timeline t, JSONObject c, JSONObject parent) {
        if (parent == null) {
            c.remove("parentId");
            return;
        }
        if (track(parent) < 0 || track(c) < 0) throw invalid();
        HashSet<String> seen = new HashSet<>();
        ArrayDeque<String> todo = new ArrayDeque<>();
        todo.add(root(parent));
        while (!todo.isEmpty()) {
            String id = todo.removeFirst();
            if (root(c).equals(id) || c.optString("id").equals(id) || seen.size() > MAX_DEPTH)
                throw new IllegalArgumentException(
                        tr("A layer cannot follow itself", "Недопустимая циклическая связь"));
            if (!seen.add(id)) continue;
            for (int i = 0; i < t.clips.length(); i++) {
                JSONObject q = t.clips.optJSONObject(i);
                if (root(q).equals(id) && q.has("parentId")) todo.add(q.optString("parentId"));
            }
        }
        String old = c.optString("parentId");
        put(c, "parentId", root(parent));
        try {
            validate(t);
        } catch (IllegalArgumentException ex) {
            if (old.isEmpty()) c.remove("parentId");
            else put(c, "parentId", old);
            throw ex;
        }
    }

    static void validate(Timeline t) {
        // An imported parent can name any piece of a split layer. Resolve it
        // to the motion root before checking cycles, including hidden cycles
        // that only become visible after seeking across the cut.
        Map<String, String> aliases = new HashMap<>();
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject layer = t.clips.optJSONObject(i);
            if (track(layer) < 0) continue;
            String group = root(layer);
            if (group.isEmpty()) throw invalid();
            for (String alias : new String[] {group, layer.optString("id")}) {
                String other = aliases.put(alias, group);
                if (other != null && !other.equals(group)) throw invalid();
            }
        }
        Map<String, Set<String>> edges = new HashMap<>();
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject c = t.clips.optJSONObject(i);
            if (c.has("parentId")) {
                String target = aliases.get(c.optString("parentId"));
                if (track(c) < 0 || target == null) throw invalid();
                edges.computeIfAbsent(root(c), k -> new HashSet<>()).add(target);
            }
            for (String name : new String[] {"mesh", "plane", "stabilize"}) {
                if (!c.has(name)) continue;
                JSONObject field = c.optJSONObject(name);
                if (field == null) throw invalid();
                int side = field.optInt("side", 3);
                if (side < 2 || side > 12) throw invalid();
                int size = name.equals("mesh") ? side * side * 2 : 8;
                JSONArray frames = field.optJSONArray("keys");
                if (frames == null) throw invalid();
                for (int k = 0; k < frames.length(); k++) {
                    JSONObject key = frames.optJSONObject(k);
                    JSONArray xy = key == null ? null : key.optJSONArray("xy");
                    if (xy == null || xy.length() != size || !key.has("frame")) throw invalid();
                    for (int j = 0; j < size; j++)
                        if (!Double.isFinite(xy.optDouble(j, Double.NaN))) throw invalid();
                }
            }
        }
        Map<String, Integer> heights = new HashMap<>();
        for (String node : edges.keySet()) validateDepth(edges, heights, node, 0);
    }

    private static int validateDepth(
            Map<String, Set<String>> edges, Map<String, Integer> heights, String node, int depth) {
        if (depth > MAX_DEPTH) throw invalid();
        Integer h = heights.get(node);
        if (h != null) {
            if (h < 0 || depth + h > MAX_DEPTH) throw invalid();
            return h;
        }
        heights.put(node, -1);
        int height = 0;
        for (String target : edges.getOrDefault(node, Collections.emptySet()))
            height = Math.max(height, 1 + validateDepth(edges, heights, target, depth + 1));
        heights.put(node, height);
        return height;
    }

    static void cleanup(Timeline t) {
        HashSet<String> ids = new HashSet<>();
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject c = t.clips.optJSONObject(i);
            ids.add(root(c));
            ids.add(c.optString("id"));
        }
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject c = t.clips.optJSONObject(i);
            if (c.has("parentId") && !ids.contains(c.optString("parentId"))) c.remove("parentId");
        }
    }

    static List<MotionRig.Pose> stack(
            Timeline t, JSONObject c, float offset, int w, int h, float[] bands) {
        ArrayList<MotionRig.Pose> poses = new ArrayList<>();
        float wall = start(c) + offset;
        JSONObject layer = c;
        Set<JSONObject> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; layer != null; i++) {
            if (i > MAX_DEPTH || !seen.add(layer)) throw invalid();
            float local = offset;
            if (layer != c) {
                float limit = len(layer) - 1;
                // A shutter may straddle a cut. Let the original motion continue up to
                // the edit boundary if the next piece still uses the same local clock.
                if (wall > end(layer) - 1 && wall < end(layer)) {
                    JSONObject tail = resolve(t, root(layer), end(layer));
                    if (tail != null
                            && tail != layer
                            && start(tail) == end(layer)
                            && tail.optInt("timeOffset") == layer.optInt("timeOffset") + len(layer))
                        limit++;
                }
                local = Math.max(0, Math.min(limit, wall - start(layer)));
            }
            poses.add(MotionRig.at(layer, local, t.fps, w, h, bands));
            layer = resolve(t, layer.optString("parentId"), (int) Math.floor(wall));
        }
        Collections.reverse(poses);
        return poses;
    }

    static void draw(
            Timeline t,
            JSONObject c,
            Canvas cv,
            Bitmap src,
            float off,
            float[] bands,
            Paint p,
            float strength) {
        int w = src.getWidth(), h = src.getHeight();
        cv.save();
        List<MotionRig.Pose> poses = stack(t, c, off, w, h, bands);
        for (int i = 0; i < poses.size(); i++) {
            MotionRig.Pose pose = poses.get(i);
            pose.transform(cv, w, h);
            if (i == poses.size() - 1 || c.optBoolean("inheritOpacity")) strength *= pose.opacity;
        }
        p.setAlpha(Math.round(255 * clamp(strength)));
        cv.drawBitmap(src, 0, 0, p);
        cv.restore();
        p.setAlpha(255);
    }

    static void expose(
            Timeline t,
            JSONObject c,
            Canvas cv,
            Bitmap src,
            Bitmap back,
            float offset,
            float[] bands,
            Paint p) {
        if ("adjust".equals(c.optString("kind"))) cv.drawBitmap(back, 0, 0, null);
        int trails =
                Math.min(
                        8,
                        Math.round(value(c, "trail", 0, offset + c.optInt("timeOffset"), bands)));
        int lag = Math.max(1, Math.min(60, c.optInt("trailLag", 2)));
        float fade = Math.min(.95f, clamp(f(c, "trailFade", .68f)));
        for (int i = trails; i > 0; i--) {
            float at = offset - lag * i;
            if (at + c.optInt("timeOffset") >= 0)
                draw(t, c, cv, src, at, bands, p, (float) Math.pow(fade, i));
        }
        draw(t, c, cv, src, offset, bands, p, 1);
    }

    static Bitmap render(
            Timeline t, JSONObject c, Bitmap src, Bitmap back, int offset, float[] bands, Paint p) {
        int clock = offset + c.optInt("timeOffset"), w = src.getWidth(), h = src.getHeight();
        int samples = Math.min(32, Math.max(1, c.optInt("shutterSamples", 1)));
        float duration = Math.max(0, Math.min(720, value(c, "shutter", 180, clock, bands))) / 360;
        if (samples == 1 || duration == 0) {
            src = LayerWarp.apply(c, clock, src, bands);
            if (!c.has("parentId"))
                return MotionRig.render(
                        c,
                        src,
                        back,
                        "adjust".equals(c.optString("kind")),
                        offset,
                        t.fps,
                        bands,
                        p);
            Bitmap result = TimelineRenderer.blank(w, h);
            expose(t, c, new Canvas(result), src, back, offset, bands, p);
            return result;
        }
        // Bounded bands keep the accumulator under 6 MiB even at 4K. Sum premultiplied color
        // and alpha independently, then unpremultiply once to avoid dark translucent edges.
        int rows = Math.max(1, Math.min(h, 262144 / w));
        int[] scan = new int[rows * w], sum = new int[rows * w * 4];
        WarpExposure projected =
                WarpExposure.active(c)
                        ? new WarpExposure(t, c, src, back, offset, bands, samples, duration)
                        : null;
        Bitmap result = TimelineRenderer.blank(w, h),
                tmp = projected == null ? TimelineRenderer.blank(w, rows) : null;
        Canvas cv = tmp == null ? null : new Canvas(tmp);
        for (int y = 0; y < h; y += rows) {
            int bh = Math.min(rows, h - y);
            Arrays.fill(sum, 0);
            for (int j = 0; j < samples; j++) {
                if (projected != null) projected.sample(j, scan, y, bh);
                else {
                    float dt = ((j + .5f) / samples - .5f) * duration;
                    tmp.eraseColor(0);
                    cv.save();
                    cv.translate(0, -y);
                    expose(t, c, cv, src, back, offset + dt, bands, p);
                    cv.restore();
                    tmp.getPixels(scan, 0, w, 0, 0, w, bh);
                }
                for (int k = 0, idx = 0; k < bh * w; k++, idx += 4) {
                    int color = scan[k], alpha = color >>> 24;
                    sum[idx] += alpha;
                    sum[idx + 1] += alpha * (color >> 16 & 255);
                    sum[idx + 2] += alpha * (color >> 8 & 255);
                    sum[idx + 3] += alpha * (color & 255);
                }
            }
            for (int k = 0, i = 0; k < bh * w; k++, i += 4) {
                int alpha = sum[i], half = alpha / 2;
                scan[k] =
                        alpha == 0
                                ? 0
                                : ((alpha + samples / 2) / samples) << 24
                                        | ((sum[i + 1] + half) / alpha) << 16
                                        | ((sum[i + 2] + half) / alpha) << 8
                                        | ((sum[i + 3] + half) / alpha);
            }
            result.setPixels(scan, 0, w, 0, y, w, bh);
        }
        if (tmp != null) tmp.recycle();
        return result;
    }
}
