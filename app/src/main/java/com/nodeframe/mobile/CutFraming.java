package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.clamp;

/** Destination in output pixels. Anchor 0 keeps the left/top edge, 1 keeps the right/bottom. */
record CutFraming(float left, float top, float width, float height) {
    static CutFraming place(int sw, int sh, int w, int h, boolean contain, float x, float y) {
        if (sw < 1 || sh < 1 || w < 1 || h < 1) throw Timeline.invalid();
        boolean wider = (long) sw * h > (long) sh * w;
        boolean fillHeight = contain ? !wider : wider;
        float width = fillHeight ? (float) ((double) sw * h / sh) : w;
        float height = fillHeight ? h : (float) ((double) sh * w / sw);
        return new CutFraming(
                (w - width) * (contain ? .5f : clamp(x)),
                (h - height) * (contain ? .5f : clamp(y)),
                width,
                height);
    }

    /** Delta is measured in fractions of the preview frame. */
    static float drag(float start, float delta, float overflow) {
        return overflow < .0001f ? start : clamp(start - delta / overflow);
    }

    float glX(int stage) {
        return (2 * left + width - stage) / stage;
    }

    float glY(int stage) {
        return -(2 * top + height - stage) / stage;
    }
}
