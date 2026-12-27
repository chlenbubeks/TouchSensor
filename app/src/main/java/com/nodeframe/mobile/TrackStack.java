package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONObject;

/** Sparse layers: the project stores tracks as numbers, not fixed arrays of render targets. */
final class TrackStack {
    private TrackStack() {}

    static int above(Timeline t, int start, int length, boolean audio) {
        if (start < 0 || length < 1 || start > MAX - length) throw invalid();
        int layer = audio ? 1 : 0;
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject c = t.clips.optJSONObject(i);
            if ((track(c) < 0) != audio || end(c) <= start || start(c) >= start + length) continue;
            layer = Math.max(layer, Math.abs(track(c)) + 1);
        }
        while (layer < MAX / 100 && !t.enabled(audio ? -layer : layer)) layer++;
        if (layer >= MAX / 100) throw invalid();
        if (audio) put(t.data, "audioTracks", Math.max(t.audio(), layer));
        else put(t.data, "videoTracks", Math.max(t.video(), layer + 1));
        return audio ? -layer : layer;
    }

    static JSONObject lift(Timeline t, JSONObject clip, boolean duplicate) {
        if (clip == null || t.index(clip) < 0) throw invalid();
        int layer = above(t, start(clip), len(clip), track(clip) < 0);
        JSONObject next = duplicate ? t.duplicate(clip, start(clip)) : clip;
        next.remove("transition");
        put(next, "track", layer);
        return next;
    }

    static JSONObject adjustment(Timeline t, int from, int until) {
        int layer = above(t, from, until - from, false);
        return t.add(
                "adjust",
                com.nodeframe.mobile.AppLanguage.tr("Adjustment", "Коррекция"),
                "",
                layer,
                from,
                until - from);
    }
}
