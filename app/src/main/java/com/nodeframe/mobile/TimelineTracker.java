package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.Bitmap;

import org.json.*;

import java.util.function.*;

/**
 * Translation tracking for a mask or a region center. Stop when the selected patch loses contrast.
 */
final class TimelineTracker {
    private static final int R = 6, D = 13;
    private final int width, height;
    private final int[] luma, patch = new int[(R * 2 + 1) * (R * 2 + 1)];
    int x, y;

    TimelineTracker(int w, int h, int cx, int cy) {
        width = w;
        height = h;
        luma = new int[w * h];
        x = Math.max(R, Math.min(w - R - 1, cx));
        y = Math.max(R, Math.min(h - R - 1, cy));
    }

    void frame(Bitmap source) {
        source.getPixels(luma, 0, width, 0, 0, width, height);
        for (int i = 0; i < luma.length; i++) {
            int v = luma[i];
            luma[i] = (54 * (v >> 16 & 255) + 183 * (v >> 8 & 255) + 19 * (v & 255)) >> 8;
        }
    }

    void seed() {
        int k = 0, max = 0, min = 255;
        for (int j = -R; j <= R; j++)
            for (int i = -R; i <= R; i++) {
                int v = luma[(y + j) * width + x + i];
                patch[k++] = v;
                max = Math.max(max, v);
                min = Math.min(min, v);
            }
        if (max - min < 12)
            throw new IllegalArgumentException(
                    tr("Pick a higher contrast detail", "Выбери более контрастную деталь"));
    }

    boolean advance() {
        int best = Integer.MAX_VALUE, nx = x, ny = y;
        for (int j = Math.max(R, y - D); j <= Math.min(height - 1 - R, y + D); j++)
            for (int i = Math.max(R, x - D); i <= Math.min(width - 1 - R, x + D); i++) {
                int score = (Math.abs(i - x) + Math.abs(j - y)) * 18, k = 0;
                for (int py = -R; py <= R && score < best; py++) {
                    int base = (j + py) * width + i - R;
                    for (int px = 0; px <= 2 * R; px++)
                        score += Math.abs(luma[base + px] - patch[k++]);
                }
                if (score < best) {
                    best = score;
                    nx = i;
                    ny = j;
                }
            }
        if (best > patch.length * 42) return false;
        x = nx;
        y = ny;
        return true;
    }

    static JSONArray run(
            TimelineRenderer renderer,
            Timeline data,
            JSONObject c,
            int at,
            float x,
            float y,
            BooleanSupplier cancel,
            IntConsumer progress)
            throws Exception {
        return run(renderer, data, c, at, x, y, cancel, progress, -1, null);
    }

    static JSONArray run(
            TimelineRenderer renderer,
            Timeline data,
            JSONObject c,
            int at,
            float x,
            float y,
            BooleanSupplier cancel,
            IntConsumer progress,
            int effect,
            float[] position)
            throws Exception {
        int[] size = data.settings().previewSize(224);
        int w = Math.max(18, size[0]), h = Math.max(18, size[1]);
        int local = local(c, at) + c.optInt("timeOffset");
        float[] points = position == null ? polygon(c, local) : position;
        if (points == null)
            throw new IllegalArgumentException(tr("Draw a mask first", "Сначала нарисуй маску"));
        TimelineTracker trk = new TimelineTracker(w, h, (int) (x * w), (int) (y * h));
        int sx = trk.x, sy = trk.y;
        JSONArray keys = new JSONArray();
        for (int frame = at; frame < end(c); frame++) {
            if (cancel.getAsBoolean()) return null;
            renderer.video.beginPicture();
            trk.frame(
                    effect < 0
                            ? renderer.sourceFrame(c, frame, data.fps, w, h, 0)
                            : renderer.effectInput(data, c, frame, effect, w, h));
            if (frame == at) trk.seed();
            else if (!trk.advance()) break;
            JSONArray result = new JSONArray();
            for (int i = 0; i < points.length; i += 2) {
                result.put((Object) (points[i] + (trk.x - sx) / (float) w));
                result.put((Object) (points[i + 1] + (trk.y - sy) / (float) h));
            }
            keys.put(obj("frame", local + frame - at, "points", result));
            if ((frame - at) % 6 == 0) progress.accept(frame - at + 1);
        }
        return keys;
    }

    // Merge X/Y keys by frame. Do not remove any key outside the range actually tracked.
    static void applyRegion(JSONObject owner, String id, JSONArray positions) {
        if (positions.length() < 2) return;
        int first = positions.optJSONObject(0).optInt("frame");
        int last = positions.optJSONObject(positions.length() - 1).optInt("frame");
        JSONObject curves = child(owner, "curves");
        for (int axis = 0; axis < 2; axis++) {
            String name = id + "." + (axis + 1);
            JSONArray old = curves.optJSONArray(name), merged = new JSONArray();
            for (int j = 0; old != null && j < old.length(); j++) {
                JSONObject k = old.optJSONObject(j);
                if (k.optInt("frame") < first || k.optInt("frame") > last) merged.put(k);
            }
            for (int j = 0; j < positions.length(); j++) {
                JSONObject k = positions.optJSONObject(j);
                float point = (float) k.optJSONArray("points").optDouble(axis);
                merged.put(
                        obj("frame", k.optInt("frame"), "value", clamp(point), "shape", "Linear"));
            }
            put(curves, name, merged);
        }
    }
}
