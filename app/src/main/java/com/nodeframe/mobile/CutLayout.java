package com.nodeframe.mobile;

/** Size cut mode from the real window, including split-screen and a visible keyboard. Units: dp. */
record CutLayout(boolean bottom, int inspector, int tracks, int deck, int transport) {
    static final int HEADER = 48, HANDLE = 12, TAB = 54;
    static final float DEFAULT = .24f;

    static CutLayout plan(int width, int height, float ratio, boolean panel) {
        int h = Math.max(0, height), w = Math.max(0, width);
        boolean bottom = w < 600 || h >= w * .88f;
        int tools = panel ? 0 : h >= 525 ? 136 : h >= 385 ? 124 : 108;
        int transport = h < 345 ? 39 : 46;
        int inspector = 0;
        if (panel) {
            if (bottom) {
                inspector =
                        h < 340
                                ? Math.max(0, h - transport - 36)
                                : Math.min(Math.max(222, Math.round(h * .46f)), h - 156);
            } else {
                inspector = Math.max(240, Math.min(w - 310, Math.round(w * .43f)));
            }
        }
        int left = h - tools - transport - (bottom ? inspector : 0);
        int minimum = left >= 280 ? 98 : 54;
        int ceiling = left - HANDLE - Math.max(58, Math.round(left * .38f));
        int size =
                Math.min(
                        ceiling,
                        Math.max(minimum, Math.round(h * Math.max(.1f, Math.min(.6f, ratio)))));
        if (panel && bottom) size = Math.min(size, Math.round(left * .35f));
        return new CutLayout(bottom, inspector, size < 52 ? 0 : size, tools, transport);
    }

    /**
     * The fixed cursor is centered over the portion of the ruler to the right of track controls.
     */
    static float scroll(int at, float zoom, float available) {
        return at * zoom - Math.max(0, available) * .5f;
    }

    static int drag(int start, float dx, float zoom, int totalFrames) {
        long proposed = start - Math.round(dx / (double) Math.max(.00001f, zoom));
        return (int) Math.max(0, Math.min(totalFrames - 1L, proposed));
    }
}
