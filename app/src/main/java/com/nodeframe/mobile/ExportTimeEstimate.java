package com.nodeframe.mobile;

/** Learns the speed of one measurable export phase from successive progress samples. */
final class ExportTimeEstimate {
    static final long UNKNOWN = -1L;
    private static final long SAMPLE_MS = 1_000L;
    private static final long MIN_STALL_MS = 5_000L;
    private static final long MAX_STALL_MS = 30_000L;
    private static final long MAX_ESTIMATE_MS = 7 * 24 * 60 * 60 * 1_000L;
    private static final double RECENT_SAMPLE_WEIGHT = .3;

    private long anchorTime;
    private long anchorWork;
    private long lastAdvance = UNKNOWN;
    private long lastWork;
    private long total;
    private double millisPerUnit;

    long remaining(long now, long work, long totalWork) {
        if (totalWork <= 0 || work <= 0 || work >= totalWork) {
            lastAdvance = UNKNOWN;
            return UNKNOWN;
        }
        if (totalWork != total || lastAdvance == UNKNOWN || work < lastWork || now < lastAdvance) {
            restart(now, work, totalWork);
            return UNKNOWN;
        }
        long stallLimit = (long) Math.max(MIN_STALL_MS, Math.min(MAX_STALL_MS, millisPerUnit * 4));
        if (millisPerUnit > 0 && now - lastAdvance >= stallLimit) {
            if (work > lastWork) restart(now, work, totalWork);
            return UNKNOWN;
        }
        if (work > lastWork) {
            lastWork = work;
            lastAdvance = now;
            long elapsed = now - anchorTime;
            if (elapsed >= SAMPLE_MS) {
                double recentRate = (double) elapsed / (work - anchorWork);
                millisPerUnit = millisPerUnit == 0 ? recentRate
                        : millisPerUnit + RECENT_SAMPLE_WEIGHT * (recentRate - millisPerUnit);
                anchorTime = now;
                anchorWork = work;
            }
        }
        double estimate = (totalWork - work) * millisPerUnit;
        return estimate > 0 && estimate <= MAX_ESTIMATE_MS ? (long) Math.ceil(estimate) : UNKNOWN;
    }

    private void restart(long now, long work, long totalWork) {
        anchorTime = lastAdvance = now;
        anchorWork = lastWork = work;
        total = totalWork;
        millisPerUnit = 0;
    }
}
