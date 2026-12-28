package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONObject;

import java.util.Locale;

/** Template endpoints are half-open. Convert only once when entering an integer-frame timeline. */
record TemplateRange(long from, long to) {
    TemplateRange {
        if (from < 0 || from >= to || to > Integer.MAX_VALUE) throw new IllegalArgumentException();
    }

    static String clock(long millis) {
        long seconds = millis / 1000;
        return String.format(
                Locale.ROOT, "%02d:%02d.%03d", seconds / 60, seconds % 60, millis % 1000);
    }

    static long parse(String text) {
        String[] parts = text.trim().replace(',', '.').split(":", -1);
        if (parts.length < 1 || parts.length > 3) throw new IllegalArgumentException();
        double total = 0;
        for (int i = 0; i < parts.length; i++) {
            boolean last = i == parts.length - 1;
            if (!parts[i].matches(last ? "[0-9]+([.][0-9]{1,3})?" : "[0-9]+"))
                throw new IllegalArgumentException();
            double n = Double.parseDouble(parts[i]);
            if (i > 0 && n >= 60) throw new IllegalArgumentException();
            total = total * 60 + n;
        }
        if (total > Integer.MAX_VALUE / 1000.) throw new IllegalArgumentException();
        return Math.round(total * 1000);
    }

    int startFrame(int fps) {
        return (int) Math.min(MAX - 1, (from * fps + 500) / 1000);
    }

    int frames(int fps) {
        return Math.max(1, (int) Math.min(MAX, (to * fps + 500) / 1000) - startFrame(fps));
    }

    static boolean fits(int span, int slot) {
        return slot <= 0 || span >= slot * ClipSpeed.MIN && span <= slot * ClipSpeed.MAX_RATE;
    }

    /** Keep the slot's position, length, effects, transitions, animation and reverse direction. */
    void apply(JSONObject c, int fps, int total) {
        int begin = Math.min(total - 1, startFrame(fps)),
                span = Math.min(total - begin, frames(fps));
        int slot = len(c);
        boolean reverse = c.optBoolean("reverse");
        if (total < 1 || slot <= 0 || span < 1 || !fits(span, slot))
            throw new IllegalArgumentException();
        Retime map = Retime.of(c);
        if (c.has("freeze")) {
            put(c, "freeze", begin);
        } else if (map != null
                && Math.abs(Math.abs(map.boundary(c, slot) - map.boundary(c, 0)) - span) < .0001) {
            JSONObject m = c.optJSONObject(Retime.FIELD);
            put(m, "base", map.base + (reverse ? begin + span : begin) - map.boundary(c, 0));
            Retime.dirty(c);
        } else {
            Retime.dirty(c);
            if (span == slot) c.remove(Retime.FIELD);
            else
                put(
                        c,
                        Retime.FIELD,
                        obj(
                                "base",
                                reverse ? begin + span : begin,
                                "origin",
                                c.optInt("timeOffset"),
                                "rate",
                                span / (double) slot,
                                ClipSpeed.SPAN,
                                span));
        }
        put(c, "sourceFrames", total);
        put(c, "in", begin);
    }
}
