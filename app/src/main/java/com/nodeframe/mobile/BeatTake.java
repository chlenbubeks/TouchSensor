package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineAudio.RATE;

import org.json.JSONObject;

import java.util.ArrayList;

/** A take is private to the pad until accepted. Undo is one project operation. */
final class BeatTake {
    final int first, limit, fps;
    private final ArrayList<Integer> stamps = new ArrayList<>();
    private int shift;

    BeatTake(JSONObject clip, int at, int fps) {
        this.fps = fps;
        first = active(clip, at) && at + 1 < end(clip) ? at : start(clip);
        limit = end(clip);
    }

    // The audio head is in sample frames relative to playback start. Compensate
    // for both timestamp age and input queue delay before rounding to a frame.
    static int position(int first, int fps, long head, long ageNs, long queueMs) {
        long delayNs = ageNs - Math.max(0, queueMs) * 1_000_000L;
        double seconds = head / (double) RATE + delayNs * 1.e-9;
        return first + (int) Math.max(0, Math.round(seconds * fps));
    }

    int size() {
        return stamps.size();
    }

    int get(int i) {
        return stamps.get(i) + shift;
    }

    int shift() {
        return shift;
    }

    boolean tap(int frame) {
        if (frame < first
                || frame >= limit
                || size() >= 16384
                || size() > 0 && frame <= get(size() - 1)) return false;
        stamps.add(frame);
        return true;
    }

    boolean back() {
        if (size() == 0) return false;
        stamps.remove(size() - 1);
        return true;
    }

    boolean offset(int delta, int floor) {
        if (size() == 0 || get(0) + delta < floor || get(size() - 1) + delta >= limit) return false;
        shift += delta;
        return true;
    }

    int commit(Timeline t, JSONObject c) {
        if (t.index(c) < 0 || !CutBeats.isMusic(c)) return 0;
        int n = 0;
        for (int i = 0; i < size(); i++) {
            int frame = get(i);
            JSONObject m = CutBeats.nearest(t, c, frame, 0);
            if (m != null) {
                if (!m.optBoolean("cutTap")) {
                    CutBeats.keep(m);
                    n++;
                }
            } else if (CutBeats.tap(t, c, frame)) n++;
        }
        return n;
    }
}
