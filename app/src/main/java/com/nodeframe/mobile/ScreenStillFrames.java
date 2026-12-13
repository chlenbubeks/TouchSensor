package com.nodeframe.mobile;

import android.graphics.Bitmap;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** The current project's one-frame captures. The graph receives read-only bitmaps. */
final class ScreenStillFrames {
    private static final Map<String, Bitmap> frames = new HashMap<>();
    private static long generation;

    private ScreenStillFrames() { }

    static synchronized Bitmap frame(String id) { return frames.get(id); }

    static synchronized Map<String, Bitmap> snapshot() { return new HashMap<>(frames); }

    static synchronized long generation() { return generation; }

    static synchronized void publish(String id, Bitmap bitmap) {
        bitmap.setDensity(Bitmap.DENSITY_NONE);
        frames.put(id, bitmap);
        generation++;
    }

    static synchronized void clear(String id) {
        if (frames.remove(id) != null) generation++;
    }

    static synchronized void retain(Set<String> ids) {
        if (frames.keySet().retainAll(ids)) generation++;
    }

    static void clearAll() { retain(java.util.Collections.emptySet()); }
}
