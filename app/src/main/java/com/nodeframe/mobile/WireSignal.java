package com.nodeframe.mobile;

import java.util.*;

/** Bounded monitor for the latest previews, never a second audio or video decoder. */
final class WireSignal {
    record Sample(long time, float[] values) {}

    final ArrayDeque<Sample> history = new ArrayDeque<>();

    void append(long time, float[] values) {
        if (values == null || values.length == 0) return;
        if (!history.isEmpty()
                && (time < history.getLast().time()
                        || values.length != history.getLast().values().length)) history.clear();
        if (!history.isEmpty() && time == history.getLast().time()) history.removeLast();
        while (!history.isEmpty()
                && (time - history.getFirst().time() > 2000 || history.size() >= 512))
            history.removeFirst();
        float[] finite = values.clone();
        for (int i = 0; i < finite.length; i++) if (!Float.isFinite(finite[i])) finite[i] = 0;
        history.addLast(new Sample(time, finite));
    }

    static float control(float gap) {
        float d = Math.min(112, Math.abs(gap) * .58f);
        return gap < 0 ? Math.max(26, d) : d;
    }

    static float distance(float x1, float y1, float x2, float y2, float px, float py) {
        float d = control(x2 - x1), x = x1, y = y1, best = Float.MAX_VALUE;
        int steps =
                Math.max(16, Math.min(112, (int) ((Math.abs(x1 - x2) + Math.abs(y1 - y2)) / 5)));
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps, s = 1 - t;
            float u =
                    s * s * s * x1
                            + 3 * s * s * t * (x1 + d)
                            + 3 * s * t * t * (x2 - d)
                            + t * t * t * x2;
            float v = (s * s * s + 3 * s * s * t) * y1 + (3 * s * t * t + t * t * t) * y2;
            float dx = u - x, dy = v - y;
            float k =
                    Timeline.clamp(
                            ((px - x) * dx + (py - y) * dy) / Math.max(1e-8f, dx * dx + dy * dy));
            float a = px - x - k * dx, b = py - y - k * dy;
            best = Math.min(best, a * a + b * b);
            x = u;
            y = v;
        }
        return (float) Math.sqrt(best);
    }
}
