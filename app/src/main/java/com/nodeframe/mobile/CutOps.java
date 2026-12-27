package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** Frame-domain commands shared by the portrait deck and project tests. All ends are exclusive. */
final class CutOps {
    private CutOps() {}

    static IllegalArgumentException issue(String en, String ru) {
        return new IllegalArgumentException(tr(en, ru));
    }

    static boolean picture(JSONObject c) {
        return c != null && track(c) >= 0;
    }

    static boolean media(JSONObject c) {
        return c != null
                && ("video".equals(c.optString("kind")) || "audio".equals(c.optString("kind")));
    }

    static JSONObject under(Timeline t, int lane, int at) {
        for (int i = t.clips.length() - 1; i >= 0; i--) {
            JSONObject c = t.clips.optJSONObject(i);
            if (track(c) == lane && active(c, at)) return c;
        }
        return null;
    }

    static JSONObject atPicture(Timeline t, int lane, int at) {
        JSONObject best = null;
        for (int i = t.clips.length() - 1; i >= 0; i--) {
            JSONObject c = t.clips.optJSONObject(i);
            if (!picture(c) || !active(c, at) || !t.enabled(track(c))) continue;
            if (track(c) == lane) return c;
            if (best == null || track(c) < track(best)) best = c;
        }
        return best;
    }

    /** Choose the nearer adjoining cut of the selected shot. Never reach across a gap. */
    static JSONObject joint(Timeline t, JSONObject c, int at) {
        if (!picture(c) || "adjust".equals(c.optString("kind"))) return null;
        JSONObject prev = t.before(c);
        boolean left = prev != null && !"adjust".equals(prev.optString("kind"));
        JSONObject next = under(t, track(c), end(c));
        if (next == null || start(next) != end(c) || "adjust".equals(next.optString("kind")))
            return left ? c : null;
        return left && (long) at - start(c) <= (long) end(c) - at ? c : next;
    }

    enum Targets {
        BEATS("Beats", "Биты"),
        MARKERS("All markers", "Все метки"),
        GRID("Tempo grid", "Сетка");
        final String en, ru;

        Targets(String en, String ru) {
            this.en = en;
            this.ru = ru;
        }

        String label() {
            return tr(en, ru);
        }
    }

    static final int CUE_LIMIT = 1024;
    private static final int CUT_LIMIT = 128;

    static int[] points(
            Timeline t, JSONObject c, Targets targets, int stride, int gap, boolean split) {
        int begin = start(c), finish = end(c);
        TreeSet<Integer> set = new TreeSet<>();
        if (targets == Targets.GRID) {
            new BeatGrid(t)
                    .visit(
                            begin,
                            finish - 1,
                            0,
                            (f, weight) -> {
                                if (set.size() >= 16384) throw tooMany();
                                set.add(f);
                            });
        } else {
            for (int i = 0; i < t.markers.length(); i++) {
                JSONObject m = t.markers.optJSONObject(i);
                if (targets == Targets.BEATS && !m.optBoolean("beat")) continue;
                int at = m.optInt("at", -1);
                if (at >= begin && at < finish) set.add(at);
                if (set.size() > 16384) throw tooMany();
            }
        }
        int[] out = new int[Math.min(set.size(), CUE_LIMIT)];
        int n = 0, index = 0;
        for (int at : set) {
            // Stride counts downbeats at the left edge, even if a split there is a no-op.
            if (index++ % Math.max(1, stride) != 0) continue;
            if (split && (at - begin < Math.max(1, gap) || finish - at < Math.max(1, gap)))
                continue;
            if (n > 0 && at - out[n - 1] < gap) continue;
            if (n == out.length || split && n >= CUT_LIMIT) throw tooMany();
            out[n++] = at;
        }
        return Arrays.copyOf(out, n);
    }

    static IllegalArgumentException tooMany() {
        return issue(
                "Too many cuts or hits. Increase spacing or trim the clip first.",
                "Слишком много разрезов или акцентов. Увеличь шаг или укороти клип.");
    }

    static void checkSplits(JSONObject c, int n) {
        // Split copies the graph and its animation. Bound each batch, especially for embedded data.
        if (n > CUT_LIMIT || n > 1 && (long) c.toString().length() * n > (6L << 20))
            throw tooMany();
    }

    static JSONObject slice(Timeline t, JSONObject c, int[] at, int cursor) {
        if (at.length == 0) throw issue("No points inside this clip", "Внутри клипа нет меток");
        checkSplits(c, at.length);
        int last = start(c);
        for (int p : at) {
            if (p <= last || p >= end(c)) throw invalid();
            last = p;
        }
        JSONObject piece = c, selected = c;
        for (int p : at) {
            piece = t.split(piece, p);
            if (cursor >= p) selected = piece;
        }
        return selected;
    }

    static int nearest(Timeline t, int at, int dir, boolean marks, int lane) {
        int best = dir < 0 ? 0 : t.duration() - 1;
        if (marks) {
            for (int i = 0; i < t.markers.length(); i++) {
                int f = t.markers.optJSONObject(i).optInt("at");
                if (dir < 0 ? f < at && f > best : f > at && f < best) best = f;
            }
        } else {
            for (int i = 0; i < t.clips.length(); i++) {
                JSONObject c = t.clips.optJSONObject(i);
                if (track(c) != lane) continue;
                for (int f : new int[] {start(c), end(c)}) {
                    if (dir < 0 ? f < at && f > best : f > at && f < best) best = f;
                }
            }
        }
        return best;
    }

    /** Manual taps coexist with detected beats. Tapping the same frame never adds duplicates. */
    static boolean tap(Timeline t, int frame) {
        if (frame < 0 || frame >= t.duration()) return false;
        for (int i = 0; i < t.markers.length(); i++) {
            JSONObject m = t.markers.optJSONObject(i);
            if (m.optBoolean("beat") && m.optInt("at") == frame) return false;
        }
        t.markers.put(
                obj("at", frame, "name", "Tap", "color", 0xffffa76b, "beat", true, "cutTap", true));
        return true;
    }

    static int clearTaps(Timeline t) {
        int removed = 0;
        for (int i = t.markers.length() - 1; i >= 0; i--) {
            if (t.markers.optJSONObject(i).optBoolean("cutTap")) {
                t.markers.remove(i);
                removed++;
            }
        }
        return removed;
    }

    private static List<JSONObject> tail(Timeline t, JSONObject c, int delta) {
        List<JSONObject> after = new ArrayList<>();
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject q = t.clips.optJSONObject(i);
            if (track(q) != track(c) || q == c || end(q) <= start(c)) continue;
            if (start(q) < end(c))
                throw issue("Separate overlapping clips first", "Сначала раздели наложенные клипы");
            if (end(q) + (long) delta > MAX || start(q) + delta < 0) throw invalid();
            after.add(q);
        }
        return after;
    }

    /** Ripple on one lane only. Music and overlays on other tracks stay at their own times. */
    static JSONObject remove(Timeline t, JSONObject c, boolean ripple) {
        List<JSONObject> later = ripple ? tail(t, c, -len(c)) : new ArrayList<>();
        int index = t.index(c);
        if (index < 0) throw invalid();
        t.clips.remove(index);
        for (JSONObject q : later) put(q, "start", start(q) - len(c));
        return under(t, track(c), start(c));
    }

    static JSONObject insertCopy(Timeline t, JSONObject c) {
        int duration = len(c);
        if (end(c) > MAX - duration) throw invalid();
        List<JSONObject> later = tail(t, c, duration);
        JSONObject copy = t.duplicate(c, end(c));
        copy.remove("transition");
        for (JSONObject q : later) put(q, "start", start(q) + duration);
        return copy;
    }

    /** Fit the kept range to the old left edge and move later clips by the discarded duration. */
    static void trimAt(Timeline t, JSONObject c, int at, boolean left, boolean ripple) {
        if (!active(c, at)) throw issue("Move inside the clip", "Поставь курсор внутри клипа");
        int a = start(c), b = end(c), removed = left ? at - a : b - at - 1;
        if (removed == 0) throw issue("Already at the edge", "Курсор уже на краю клипа");
        List<JSONObject> later = ripple ? tail(t, c, -removed) : new ArrayList<>();
        trim(c, left ? at : a, left ? b : at + 1);
        if (ripple) put(c, "start", a);
        for (JSONObject q : later) put(q, "start", start(q) - removed);
    }

    /** Replace a short span with repeated or held frames without shifting any later content. */
    static JSONObject repeat(
            Timeline t, JSONObject c, int cursor, int frames, int copies, boolean freeze) {
        if (!"video".equals(c.optString("kind")) || c.has("freeze") || !active(c, cursor))
            throw issue(
                    "Place the playhead on a moving video",
                    "Поставь курсор внутри видео без стоп-кадра");
        if (frames < 1 || copies < 1 || copies > 16) throw invalid();
        int remaining = end(c) - cursor;
        int n = Math.min(frames, remaining / copies);
        if (n < 1 || n * copies < 2)
            throw issue("Move the playhead a little earlier", "Сдвинь курсор чуть раньше");
        int stop = cursor + n * copies;
        checkSplits(c, copies + 1);
        JSONObject head = cursor == start(c) ? c : t.split(c, cursor);
        if (stop < end(head)) t.split(head, stop);
        int sample = source(head, cursor);
        if (freeze) {
            put(head, "freeze", sample);
            return head;
        }
        // Split first. Each reverse split moves the left clip's source in-point, so copying
        // the in-point to a still-unsplit remainder would shift its content a second time.
        List<JSONObject> repeats = new ArrayList<>(copies - 1);
        JSONObject last = head;
        for (int i = 1; i < copies; i++) {
            last = t.split(last, cursor + n * i);
            repeats.add(last);
        }
        for (JSONObject part : repeats) {
            // Keep the layer clock (motion, grade, opacity, effects) running across every replay.
            if (head.has(Retime.FIELD)) {
                JSONObject original = head.optJSONObject(Retime.FIELD);
                JSONObject map = parse(original.toString());
                put(part, Retime.FIELD, map);
                int shift = part.optInt("timeOffset") - head.optInt("timeOffset");
                put(map, "origin", original.optInt("origin") + shift);
                JSONArray keys = Retime.childKeys(map);
                for (int j = 0; keys != null && j < keys.length(); j++) {
                    JSONObject key = keys.optJSONObject(j);
                    put(key, "frame", key.optInt("frame") + shift);
                }
                Retime.dirty(part);
            }
            put(part, "in", head.optInt("in"));
        }
        return head;
    }
}
