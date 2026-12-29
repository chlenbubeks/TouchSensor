package com.nodeframe.mobile;

/** Session-local dimensions. Never serialize this into the project or a delivery plan. */
record PreviewProfile(int revision, int audio, int width, int height, int length, int divisor,
                      long budget, boolean limited) {
    static final int[] DIVISORS = {0, 1, 2, 3, 4, 8};
    static final int[] LIMITS = {128, 512, 1024, 2048};
    static final long MB = 1L << 20;

    static int divisor(int value) {
        for (int d : DIVISORS) if (value == d) return value;
        return 0;
    }

    static int limit(int value) {
        for (int mb : LIMITS) if (mb == value) return value;
        return 512;
    }

    static PreviewProfile make(ProjectSettings project, int revision, int audio, int choice,
                               int mb, long heap) {
        int d = divisor(choice);
        int longest = Math.max(project.width, project.height);
        double scale = d == 0 ? Math.min(1, 640d / longest) : 1d / d;
        // A composite can hold source, two transition plates, effects and the result at once.
        double pixels = Math.min(16777216L, Math.max(524288L, heap / 64));
        double safe = Math.min(8192d / longest,
                Math.sqrt(pixels / ((double) project.width * project.height)));
        double actual = Math.min(scale, safe);
        return new PreviewProfile(revision, audio,
                Math.max(1, (int) Math.round(project.width * actual)),
                Math.max(1, (int) Math.round(project.height * actual)),
                (int) project.durationFrames(), d, limit(mb) * MB, actual < scale);
    }

    /** Graph viewer has a separate limit for the GPU and raster backends. */
    static int[] output(int width, int height, int divisor) {
        double scale = Math.min(1d / Math.max(1, divisor), 1920d / Math.max(width, height));
        return new int[]{Math.max(1, (int) Math.round(width * scale)),
                Math.max(1, (int) Math.round(height * scale))};
    }

    int edge() {
        return Math.max(width, height);
    }
}
