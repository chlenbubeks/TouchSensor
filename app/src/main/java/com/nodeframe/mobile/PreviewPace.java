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

    void rendered(int requested, int fps, long elapsed, long sourceWait) {
        // Shrinking a picture cannot make a keyframe seek or a busy retriever faster.
        // Ignore such stalls for both downgrade and recovery. Reopening a decoder at
        // a different edge in response to a stall can cause another stall.
        long work = Math.max(0, elapsed - sourceWait);
        long budget = 1_000_000_000L / Math.max(1, fps);
        if (work <= budget && sourceWait > budget) return;
        rendered(requested, fps, work);
    }

    void rendered(int requested, int fps, long nanos) {
        if (nanos <= 0) return;
        double cost = nanos * Math.min(90, Math.max(1, fps)) / 1e9;
        // A single multi-second composition can already cover a whole shot. Estimate
        // a useful edge from area instead of waiting three slow frames at each tier.
        if (cost >= 6 && level > 0) {
            double target = edges[level] / Math.sqrt(cost);
            while (level > 0 && edges[level] > target) level--;
            fast = slow = 0;
            avg = 0;
            return;
        }
        double value = Math.min(8, cost);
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
