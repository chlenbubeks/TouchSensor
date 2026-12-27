package com.nodeframe.mobile;

import static com.nodeframe.mobile.CutOps.issue;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.List;

/** Fixed media rate. All times are frame boundaries, including the exclusive out-point. */
final class ClipSpeed {
    static final String SPAN = "sourceSpan";
    static final double MIN = .05, MAX_RATE = 16;

    private ClipSpeed() {}

    static boolean supported(JSONObject clip) {
        return CutOps.media(clip) && !clip.has("freeze");
    }

    static String number(double rate) {
        return BigDecimal.valueOf(rate).stripTrailingZeros().toPlainString();
    }

    static double parseRate(String text) {
        String s = text.trim().replace(',', '.');
        if (!s.isEmpty() && "xXхХ×".indexOf(s.charAt(0)) >= 0) s = s.substring(1).trim();
        else if (!s.isEmpty() && "xXхХ×".indexOf(s.charAt(s.length() - 1)) >= 0)
            s = s.substring(0, s.length() - 1).trim();
        if (!s.matches("(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)")) throw badRate();
        double rate = Double.parseDouble(s);
        check(rate);
        return rate;
    }

    private static IllegalArgumentException badRate() {
        return issue("Enter a speed from 0.05× to 16×", "Введи скорость от 0,05× до 16×");
    }

    private static void check(double rate) {
        if (!Double.isFinite(rate) || rate < MIN || rate > MAX_RATE) throw badRate();
    }

    /**
     * Keep each full frame at the requested rate. Only the last, partial frame fits the remainder.
     * This keeps e.g. 100 frames at 3× inside [0, 100), with no accumulated drift on a second edit.
     */
    static final class Clock {
        final double span, rate, remainder;
        final int frames;

        Clock(double span, double rate) {
            check(rate);
            if (!Double.isFinite(span) || span <= 0 || span > MAX || span / rate > MAX)
                throw issue(
                        "The clip is too long at this speed",
                        "Клип слишком длинный для этой скорости");
            this.span = span;
            this.rate = rate;
            frames = (int) Math.max(1, Math.ceil(span / rate - 1e-7));
            remainder = span - (frames - 1) * rate;
        }

        double advance(double frame) {
            if (frame <= frames - 1) return frame * rate;
            if (frame >= frames) return span + (frame - frames) * rate;
            return span - (frames - frame) * remainder;
        }

        double offset(double distance) {
            if (distance <= (frames - 1) * rate) return distance / rate;
            if (distance >= span) return frames + (distance - span) / rate;
            return frames - (span - distance) / remainder;
        }
    }

    static Clock clock(JSONObject map) {
        if (map == null || !map.has(SPAN)) return null;
        JSONArray keys = Retime.childKeys(map);
        if (keys != null && keys.length() > 0) return null;
        return new Clock(map.optDouble(SPAN, Double.NaN), map.optDouble("rate", Double.NaN));
    }

    /** Zero denotes a keyframed rate, not a stopped video. */
    static double rate(JSONObject c) {
        if (c == null) return 0;
        JSONObject map = c.optJSONObject(Retime.FIELD);
        if (map == null) return 1;
        JSONArray keys = Retime.childKeys(map);
        if (keys != null && keys.length() > 0) return 0;
        double value = map.optDouble("rate", 1);
        return Double.isFinite(value) ? Math.max(MIN, Math.min(MAX_RATE, value)) : 1;
    }

    private static double bound(JSONObject c, int local) {
        Retime r = Retime.of(c);
        if (r == null) return c.optInt("in") + (c.optBoolean("reverse") ? len(c) - local : local);
        double value = r.boundary(c, local);
        // A float envelope integrated over the shot may land just beyond an integer boundary.
        if (Math.abs(value - Math.rint(value)) < .00005) value = Math.rint(value);
        return Math.max(0, Math.min(value, c.optInt("sourceFrames", len(c))));
    }

    /** Only automatically pair a single, still-aligned soundtrack from the same video. */
    static JSONObject soundtrack(Timeline t, JSONObject c) {
        if (!supported(c) || track(c) < 0 || c.optString("uri").isEmpty()) return null;
        JSONObject match = null;
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject q = t.clips.optJSONObject(i);
            if (track(q) >= 0
                    || !supported(q)
                    || !c.optString("uri").equals(q.optString("uri"))
                    || start(q) != start(c)
                    || len(q) != len(c)
                    || q.optBoolean("reverse") != c.optBoolean("reverse")
                    || !q.optString(Retime.FIELD, "").equals(c.optString(Retime.FIELD, ""))
                    || bound(c, 0) != bound(q, 0)
                    || bound(c, len(c)) != bound(q, len(q))) continue;
            if (match != null) return null;
            match = q;
        }
        return match;
    }

    private record Change(
            JSONObject clip, int in, int duration, JSONObject map, List<JSONObject> later) {
        void commit() {
            int delta = duration - len(clip);
            Retime.dirty(clip);
            if (map == null) clip.remove(Retime.FIELD);
            else put(clip, Retime.FIELD, map);
            if (!clip.has("sourceFrames"))
                put(clip, "sourceFrames", Math.min(MAX, clip.optInt("in") + len(clip)));
            put(clip, "in", in);
            put(clip, "frames", duration);
            for (JSONObject item : later) put(item, "start", start(item) + delta);
        }
    }

    private static Change prepare(Timeline t, JSONObject c, double rate) {
        double first = bound(c, 0), last = bound(c, len(c));
        double span = Math.abs(first - last);
        if (span <= 0)
            throw issue("No moving media in this range", "В этом участке нет доступных кадров");
        Clock clock = new Clock(span, rate);
        int offset = c.optInt("timeOffset");
        if (clock.frames > MAX - start(c) || (long) offset + clock.frames > MAX || offset < -MAX)
            throw issue("The edit would be too long", "Превышена длительность монтажа");
        int in = (int) Math.floor(Math.min(first, last));
        boolean normal = rate == 1 && Math.min(first, last) == in && span == clock.frames;
        JSONObject map =
                normal ? null : obj("base", first, "origin", offset, "rate", rate, SPAN, span);
        int delta = clock.frames - len(c);
        return new Change(c, in, clock.frames, map, CutOps.tail(t, c, delta));
    }

    /** Validate both lanes before mutation. Return the new playhead on the same source position. */
    static int apply(Timeline t, JSONObject c, double rate, int at, boolean includeSound) {
        check(rate);
        if (!supported(c) || t.index(c) < 0)
            throw issue(
                    "Select video or audio without a freeze",
                    "Выбери видео или звук без стоп-кадра");
        JSONObject audio = includeSound ? soundtrack(t, c) : null;
        Change main = prepare(t, c, rate);
        Change paired = audio == null ? null : prepare(t, audio, rate);
        int cursor;
        if (active(c, at)) {
            double elapsed = Math.abs(bound(c, at - start(c)) - bound(c, 0));
            cursor =
                    start(c) + Math.min(main.duration - 1, (int) Math.floor(elapsed / rate + 1e-8));
        } else cursor = start(c);
        main.commit();
        if (paired != null) paired.commit();
        t.updateBeats();
        return cursor;
    }
}
