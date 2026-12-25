package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.util.*;

/** A tempo change starts a new measure. Always round from that origin, never from the last tick. */
final class BeatGrid {
    final int fps, sub;
    final boolean snap;
    final NavigableMap<Integer, Double> tempos = new TreeMap<>();

    BeatGrid(Timeline t) {
        fps = t.fps;
        JSONObject g = t.data.optJSONObject("beatGrid");
        sub = g != null && g.optInt("sub") == 2 ? 2 : 1;
        snap = g != null && g.optBoolean("snap");
        JSONArray points = g == null ? null : g.optJSONArray("tempo");
        if (points != null && points.length() > 4096) throw invalid();
        for (int i = 0; points != null && i < points.length(); i++) {
            JSONObject o = points.optJSONObject(i);
            if (o == null || o.optInt("frame", -1) < 0 || o.optInt("frame") > MAX) throw invalid();
            double bpm = o.optDouble("bpm", Double.NaN);
            if (!(bpm >= 20 && bpm <= 400)) throw invalid();
            tempos.put(o.optInt("frame"), bpm);
        }
    }

    static void set(Timeline t, int at, double bpm) {
        if (at < 0 || at > MAX || !(bpm >= 20 && bpm <= 400)) throw invalid();
        JSONObject grid = child(t.data, "beatGrid");
        if (!grid.has("snap")) put(grid, "snap", true);
        key(list(grid, "tempo"), obj("frame", at, "bpm", bpm));
    }

    int nearest(int frame) {
        Map.Entry<Integer, Double> e = tempos.floorEntry(frame);
        if (e == null) return frame;
        double step = fps * 60. / (sub * e.getValue());
        long k = Math.round((frame - e.getKey()) / step);
        int result = (int) Math.round(e.getKey() + step * k);
        Integer stop = tempos.higherKey(e.getKey());
        if (stop != null) {
            if (result >= stop) result = (int) Math.round(e.getKey() + step * Math.max(0, k - 1));
            if (stop - frame <= Math.abs(result - frame)) result = stop;
        }
        return Math.max(0, Math.min(MAX, result));
    }

    static int snapKey(Timeline t, JSONObject clip, int clock) {
        if (clip == null || !t.data.has("beatGrid")) return clock;
        BeatGrid g = new BeatGrid(t);
        if (!g.snap) return clock;
        int origin = clip.optInt("timeOffset");
        return origin + local(clip, g.nearest(start(clip) + clock - origin));
    }

    interface Visitor {
        void tick(int frame, int weight);
    }

    void visit(int first, int last, float minSpacing, Visitor v) {
        for (Map.Entry<Integer, Double> p : tempos.entrySet()) {
            int start = p.getKey();
            Integer next = tempos.higherKey(start);
            int end = next == null ? last : Math.min(last, next - 1);
            if (start > last) break;
            if (end < first) continue;
            double step = fps * 60. / (sub * p.getValue());
            int stride = 1;
            while (step * stride < Math.max(1, minSpacing) && stride < (1 << 28)) stride *= 2;
            long k = (long) Math.max(0, Math.floor((first - start) / (step * stride))) * stride;
            for (; start + step * k <= end + .49; k += stride) {
                int frame = (int) Math.round(start + step * k);
                if (frame >= first && frame <= end)
                    v.tick(frame, k % (4 * sub) == 0 ? 2 : k % sub == 0 ? 1 : 0);
            }
        }
    }

    static final class Tap {
        final ArrayDeque<Long> times = new ArrayDeque<>();

        double pulse(long now) {
            if (!times.isEmpty() && (now <= times.getLast() || now - times.getLast() > 3100))
                times.clear();
            if (!times.isEmpty() && now - times.getLast() < 140) return 0;
            times.addLast(now);
            if (times.size() > 9) times.removeFirst();
            if (times.size() < 2) return 0;
            return Math.round(
                            Math.max(
                                            20,
                                            Math.min(
                                                    400,
                                                    60000.
                                                            * (times.size() - 1)
                                                            / (now - times.getFirst())))
                                    * 10)
                    / 10.;
        }
    }
}
