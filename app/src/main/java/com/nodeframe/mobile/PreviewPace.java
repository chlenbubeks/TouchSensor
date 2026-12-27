package com.nodeframe.mobile;

/**
 * Uses rendering time rather than wall time between callbacks. Never changes project or export
 * settings.
 */
final class PreviewPace {
    private final int[] edges = {320, 420, 540, 640, 850, 1080};
    private int level = 3, slow, fast;
    private double avg;

    int edge(int requested, boolean playing) {
        return playing ? Math.min(requested, edges[level]) : requested;
    }

    void reset(int width) {
        level = 0;
        while (level < edges.length - 1 && edges[level + 1] <= width) level++;
        avg = 0;
        slow = fast = 0;
    }

    void rendered(int requested, int fps, long nanos) {
        if (nanos <= 0) return;
        double value = Math.min(8, nanos * Math.min(90, Math.max(1, fps)) / 1e9);
        avg = avg == 0 ? value : avg * .75 + value * .25;
        slow = avg > 1.13 ? slow + 1 : 0;
        fast = avg < .54 ? fast + 1 : 0;
        if (slow >= 3 && level > 0) {
            level--;
            fast = slow = 0;
            avg = 0;
        } else if (fast >= 20 && level + 1 < edges.length && edges[level + 1] <= requested) {
            level++;
            fast = slow = 0;
            avg = 0;
        }
    }
}
