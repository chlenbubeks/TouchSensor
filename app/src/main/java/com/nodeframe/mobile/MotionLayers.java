package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.graphics.Bitmap;

import org.json.JSONObject;

import java.util.*;

/** Post-transform track mattes. The matte supplies raw clip alpha/luma before layer blending. */
final class MotionLayers {
    static final String[] MODES = {
        "Normal",
        "Add",
        "Screen",
        "Multiply",
        "Overlay",
        "SoftLight",
        "HardLight",
        "Darken",
        "Lighten",
        "Difference",
        "Exclusion",
        "Subtract",
        "Divide"
    };
    static final String[] MATTES = {"Alpha", "InverseAlpha", "Luma", "InverseLuma"};
    private final Map<Integer, JSONObject> masks = new HashMap<>();
    private boolean usesMattes;
    private int[] bottom = new int[0], top = new int[0], matte = new int[0];

    static int trackOfMask(JSONObject c) {
        int n = c.optInt("matteTrack", -1);
        return n == track(c) || "adjust".equals(c.optString("kind")) ? -1 : n;
    }

    void begin(Timeline project, List<JSONObject> ordered, int frame) {
        masks.clear();
        usesMattes = false;
        for (JSONObject c : ordered) {
            if (!c.has("matteTrack")
                    || track(c) < 0
                    || !active(c, frame)
                    || !project.enabled(track(c))) continue;
            int n = trackOfMask(c);
            if (n >= 0) {
                masks.put(n, null);
                usesMattes = true;
            }
        }
        if (!usesMattes) return;
        for (JSONObject c : ordered) {
            int n = track(c);
            if (MotionClip.graphic(c)
                    && masks.containsKey(n)
                    && project.enabled(n)
                    && active(c, frame)) masks.put(n, c);
        }
    }

    boolean hidden(JSONObject clip) {
        // A file edited by hand may contain mutual matte references. Keep both targets
        // visible, sampling each source once as unmasked artwork with no recursion.
        return usesMattes && trackOfMask(clip) < 0 && masks.get(track(clip)) == clip;
    }

    JSONObject mask(JSONObject clip) {
        return masks.get(trackOfMask(clip));
    }

    static boolean enabled(JSONObject clip) {
        return trackOfMask(clip) >= 0 || !"Normal".equals(clip.optString("blend", "Normal"));
    }

    private static final float[] SOFT = new float[256];

    static {
        for (int i = 0; i < SOFT.length; i++) {
            float x = i / 255f;
            SOFT[i] = x <= .25f ? ((16 * x - 12) * x + 4) * x : (float) Math.sqrt(x);
        }
    }

    static int channel(int x, int y, int mode) {
        return switch (mode) {
            case 1 -> Math.min(255, x + y);
            case 2 -> 255 - ((255 - x) * (255 - y) + 127) / 255;
            case 3 -> (x * y + 127) / 255;
            case 4 ->
                    x < 128
                            ? (2 * x * y + 127) / 255
                            : 255 - (2 * (255 - x) * (255 - y) + 127) / 255;
            case 5 ->
                    y < 128
                            ? x - Math.round((255 - 2 * y) * x * (255 - x) / 65025f)
                            : x + Math.round((2 * y - 255) * (SOFT[x] - x / 255f));
            case 6 ->
                    y < 128
                            ? (2 * x * y + 127) / 255
                            : 255 - (2 * (255 - x) * (255 - y) + 127) / 255;
            case 7 -> Math.min(x, y);
            case 8 -> Math.max(x, y);
            case 9 -> Math.abs(x - y);
            case 10 -> x + y - (2 * x * y + 127) / 255;
            case 11 -> Math.max(x - y, 0);
            case 12 -> y == 0 ? 255 : Math.min(255, x * 255 / y);
            default -> y;
        };
    }

    private static int composite(int back, int src, int alpha, int mode) {
        if (alpha == 0) return back;
        int out = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int x = (back >> shift) & 255, y = (src >> shift) & 255;
            int c = channel(x, y, mode);
            out |= ((x * (255 - alpha) + c * alpha + 127) / 255) << shift;
        }
        return out;
    }

    void blend(JSONObject c, Bitmap result, Bitmap image, Bitmap mask) {
        int w = result.getWidth(), h = result.getHeight();
        int n = Math.min(32, h);
        if (bottom.length < w * n) {
            bottom = new int[w * n];
            top = new int[w * n];
            matte = new int[w * n];
        }
        int mode = Arrays.asList(MODES).indexOf(c.optString("blend", "Normal"));
        int type = Arrays.asList(MATTES).indexOf(c.optString("matteMode", "Alpha"));
        boolean masked = trackOfMask(c) >= 0;
        for (int y = 0; y < h; y += n) {
            int rows = Math.min(n, h - y);
            result.getPixels(bottom, 0, w, 0, y, w, rows);
            image.getPixels(top, 0, w, 0, y, w, rows);
            if (mask != null) mask.getPixels(matte, 0, w, 0, y, w, rows);
            for (int i = 0; i < rows * w; i++) {
                int alpha = top[i] >>> 24;
                if (alpha == 0) continue;
                if (masked) {
                    int pixel = mask == null ? 0 : matte[i];
                    int coverage = pixel >>> 24;
                    if (type >= 2) {
                        int light =
                                (54 * ((pixel >> 16) & 255)
                                                + 183 * ((pixel >> 8) & 255)
                                                + 19 * (pixel & 255)
                                                + 128)
                                        >> 8;
                        coverage = (coverage * light + 127) / 255;
                    }
                    if (type == 1 || type == 3) coverage = 255 - coverage;
                    alpha = (alpha * coverage + 127) / 255;
                }
                bottom[i] = composite(bottom[i], top[i], alpha, mode);
            }
            result.setPixels(bottom, 0, w, 0, y, w, rows);
        }
    }

    /** Put the new layer beneath the edit. Preserve all existing track relationships and mutes. */
    static void behind(Timeline t, JSONObject c) {
        boolean shift = !t.enabled(0);
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject row = t.clips.optJSONObject(i);
            if (row != c && track(row) == 0 && start(row) < end(c) && end(row) > start(c))
                shift = true;
        }
        if (shift) {
            int highest = 0;
            for (int i = 0; i < t.clips.length(); i++) {
                JSONObject row = t.clips.optJSONObject(i);
                if (c == row || track(row) < 0) continue;
                put(row, "track", track(row) + 1);
                highest = Math.max(highest, track(row));
                if (row.has("matteTrack")) put(row, "matteTrack", row.optInt("matteTrack") + 1);
            }
            JSONObject disabled = t.data.optJSONObject("disabledTracks");
            if (disabled != null) {
                JSONObject moved = new JSONObject();
                for (Iterator<String> it = disabled.keys(); it.hasNext(); ) {
                    String key = it.next();
                    int lane;
                    try {
                        lane = Integer.parseInt(key);
                    } catch (NumberFormatException ignored) {
                        continue;
                    }
                    int next = lane >= 0 ? lane + 1 : lane;
                    highest = Math.max(highest, next);
                    put(moved, Integer.toString(next), disabled.opt(key));
                }
                put(t.data, "disabledTracks", moved);
            }
            put(t.data, "videoTracks", Math.max(t.video(), highest + 1));
        }
        put(c, "track", 0);
    }
}
