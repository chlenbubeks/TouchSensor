package com.nodeframe.mobile;

/** Preview-only range. An out-point on the UI includes the frame under the playhead. */
record CutLoop(int first, int end) {
    CutLoop {
        if (first < 0 || first >= end || end > Timeline.MAX) throw Timeline.invalid();
    }

    boolean contains(int frame) {
        return frame >= first && frame < end;
    }

    int frame(int start, long elapsedFrames) {
        return first + (int) ((start - first + Math.max(0, elapsedFrames)) % (end - first));
    }

    CutLoop within(int duration) {
        if (first >= duration) return null;
        return end <= duration ? this : new CutLoop(first, duration);
    }
}
