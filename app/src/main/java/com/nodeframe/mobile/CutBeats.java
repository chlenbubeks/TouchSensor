package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;

/**
 * Cut Edit markers. Timeline positions are absolute frames, samplePoint is a source-frame
 * coordinate.
 */
final class CutBeats {
    private CutBeats() {}

    enum Band {
        FULL("Full mix", "Весь спектр"),
        BASS("Bass & kicks", "Бас и бочка"),
        HIGH("Snare & hats", "Снейр и хэты");
        private final String en, ru;

        Band(String en, String ru) {
            this.en = en;
            this.ru = ru;
        }

        String label() {
            return tr(en, ru);
        }
    }

    /** Available even before decoding. A freeze frame has no source time progression. */
    static boolean isMusic(JSONObject c) {
        return c != null
                && !c.has("freeze")
                && (track(c) < 0
                        || "video".equals(c.optString("kind")) && c.optBoolean("hasAudio", true));
    }

    /**
     * Prefer the selected music, then an audible track under the cursor, then a video soundtrack.
     */
    static JSONObject sourceAt(Timeline t, JSONObject preferred, int frame) {
        JSONObject audio = null, video = null;
        JSONObject mixer = t.data.optJSONObject("mixer");
        for (int i = t.clips.length() - 1; i >= 0; i--) {
            JSONObject c = t.clips.optJSONObject(i);
            if (!active(c, frame) || !isMusic(c) || !t.enabled(track(c))) continue;
            if (track(c) < 0) {
                if (f(c, "gain", 1) <= 0 || MixBus.gain(mixer, MixBus.group(mixer, c)) <= 0)
                    continue;
                if (c == preferred) return c;
                if (audio == null || track(c) > track(audio)) audio = c;
            } else if (video == null
                    || c == preferred
                    || video != preferred && track(c) > track(video)) {
                video = c;
            }
        }
        return audio != null ? audio : video;
    }

    static boolean matches(JSONObject marker, JSONObject c) {
        return marker != null
                && marker.optBoolean("beat")
                && (c == null || c.optString("id").equals(marker.optString("source")));
    }

    static JSONObject nearest(Timeline t, JSONObject c, int frame, int radiusFrames) {
        long distance = radiusFrames;
        JSONObject selected = null;
        for (int i = 0; i < t.markers.length(); i++) {
            JSONObject m = t.markers.optJSONObject(i);
            if (!matches(m, c)) continue;
            long d = Math.abs((long) m.optInt("at") - frame);
            if (d > distance) continue;
            if (d == distance && selected != null) {
                if (m.optBoolean("cutTap") != selected.optBoolean("cutTap")) {
                    if (!m.optBoolean("cutTap")) continue;
                } else if (m.optInt("at") >= selected.optInt("at")) continue;
            }
            selected = m;
            distance = d;
        }
        return selected;
    }

    // Use the center of the selected output frame. A slow ramp can place many
    // taps on one integer source frame, so storing sampleFrame alone loses data.
    private static double anchor(JSONObject c, int frame) {
        Retime map = Retime.of(c);
        return map == null ? source(c, frame) + .5 : map.boundary(c, frame - start(c) + .5);
    }

    /** Reproject a continuous sample coordinate after changing speed, direction or trim. */
    static int offset(JSONObject c, double point) {
        if (!Double.isFinite(point)) return -1;
        Retime map = Retime.of(c);
        double value =
                map != null
                        ? map.offset(c, point)
                        : c.optBoolean("reverse")
                                ? c.optInt("in") + len(c) - point
                                : point - c.optInt("in");
        return (int) Math.floor(value + 1e-8);
    }

    private static void place(JSONObject m, JSONObject c, int at, double point) {
        put(m, "at", at);
        if (c != null) {
            put(m, "source", c.optString("id"));
            put(m, "sampleFrame", Math.max(0, (int) Math.floor(point)));
            put(m, "samplePoint", point);
        }
    }

    static void relink(Timeline t, JSONObject c) {
        for (int i = 0; i < t.markers.length(); i++) {
            JSONObject m = t.markers.optJSONObject(i);
            if (!matches(m, c)) continue;
            int at = m.optInt("at");
            if (isMusic(c) && active(c, at)) place(m, c, at, anchor(c, at));
            else {
                m.remove("samplePoint");
                m.remove("sampleFrame");
                m.remove("source");
            }
        }
    }

    static boolean tap(Timeline t, JSONObject c, int frame) {
        if (c != null && (!isMusic(c) || t.index(c) < 0 || !active(c, frame))) return false;
        if (frame < 0 || frame >= t.duration() || nearest(t, c, frame, 0) != null) return false;
        JSONObject mark =
                obj("at", frame, "name", "Tap", "color", 0xffffa76b, "beat", true, "cutTap", true);
        place(mark, c, frame, c == null ? 0 : anchor(c, frame));
        t.markers.put(mark);
        return true;
    }

    /**
     * Replace only automatic beats belonging to this clip, preserving hand taps and named markers.
     */
    static int install(Timeline t, JSONObject c, List<Integer> positions) {
        if (!isMusic(c) || t.index(c) < 0) return 0;
        HashSet<Integer> used = new HashSet<>();
        TreeSet<Integer> manual = new TreeSet<>();
        for (int i = 0; i < t.markers.length(); i++) {
            JSONObject m = t.markers.optJSONObject(i);
            if (matches(m, c) && m.optBoolean("cutTap")) manual.add(m.optInt("at"));
        }
        List<JSONObject> pending = new ArrayList<>();
        int index = 0;
        for (Integer frame : positions) {
            int i = index++;
            if (frame == null || !active(c, frame) || !used.add(frame)) continue;
            // A corrected attack must not acquire a second marker a frame away.
            int margin = Math.max(1, Math.round(t.fps * .032f));
            Integer near = manual.ceiling(frame - margin);
            if (near != null && near <= frame + margin) continue;
            JSONObject mark = obj("name", "Beat", "beat", true, "color", 0xffbbadff);
            double point = positions instanceof CutOnsets.Hits hits ? hits.point(i) : Double.NaN;
            if (offset(c, point) != frame - start(c)) point = anchor(c, frame);
            place(mark, c, frame, point);
            pending.add(mark);
        }
        clear(t, c, false, true);
        for (JSONObject mark : pending) t.markers.put(mark);
        return pending.size();
    }

    private static int index(Timeline t, JSONObject marker) {
        if (!matches(marker, null)) return -1;
        for (int i = t.markers.length() - 1; i >= 0; i--) {
            if (t.markers.optJSONObject(i) == marker) return i;
        }
        return -1;
    }

    /** Move one beat only. Never slide it outside its source or silently merge two marks. */
    static boolean move(Timeline t, JSONObject marker, int frame) {
        if (index(t, marker) < 0
                || frame == marker.optInt("at")
                || frame < 0
                || frame >= t.duration()) return false;
        JSONObject c = null;
        if (marker.has("source")) {
            c = t.byId(marker.optString("source"));
            if (!isMusic(c) || !active(c, frame)) return false;
        }
        if (nearest(t, c, frame, 0) != null) return false;
        place(marker, c, frame, c == null ? 0 : anchor(c, frame));
        keep(marker);
        return true;
    }

    /** A manual correction or annotation must survive analysis without losing its music anchor. */
    static void keep(JSONObject marker) {
        if (!marker.optBoolean("beat")) return;
        put(marker, "cutTap", true);
        if (marker.optInt("color") == 0xffbbadff) put(marker, "color", 0xffffa76b);
    }

    static boolean reposition(Timeline t, JSONObject m, int frame) {
        if (m.optBoolean("beat")) return move(t, m, frame);
        if (frame < 0 || frame >= t.duration()) return false;
        for (int i = 0; i < t.markers.length(); i++) {
            if (t.markers.optJSONObject(i) == m) {
                put(m, "at", frame);
                return true;
            }
        }
        return false;
    }

    static boolean remove(Timeline t, JSONObject marker) {
        int i = index(t, marker);
        if (i < 0) return false;
        t.markers.remove(i);
        return true;
    }

    static int clear(Timeline t, JSONObject c, boolean manual, boolean auto) {
        if (c != null && t.index(c) < 0) return 0;
        int n = 0;
        for (int i = t.markers.length() - 1; i >= 0; i--) {
            JSONObject m = t.markers.optJSONObject(i);
            if (matches(m, c) && (m.optBoolean("cutTap") ? manual : auto)) {
                t.markers.remove(i);
                n++;
            }
        }
        return n;
    }
}
