package com.nodeframe.mobile;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/** UI-thread-only cache of waveform peaks, keyed by timeline frame after retiming. */
final class WavePeaks {
    private static final int SIZE = 4096;

    private static final class Row {
        final int[] tags = new int[SIZE];
        final float[] values = new float[SIZE];
    }

    private final LinkedHashMap<JSONObject, Row> rows =
            new LinkedHashMap<JSONObject, Row>(8, .75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<JSONObject, Row> e) {
                    return size() > 8;
                }
            };
    private int revision;
    private Row row;
    private int fps;
    private TimelineAudio.Sound source;
    private JSONObject clip;

    void bind(TimelineAudio.Sound sound, JSONObject c, int rate, int version, boolean playing) {
        if (version != revision || fps != rate || !playing) {
            revision = version;
            fps = rate;
            rows.clear();
        }
        source = sound;
        clip = c;
        row = playing ? rows.computeIfAbsent(c, key -> new Row()) : null;
    }

    float at(int frame) {
        int i = frame & (SIZE - 1);
        if (row != null && row.tags[i] == frame + 1) return row.values[i];
        float level = source.peak(0, Timeline.source(clip, frame), fps);
        if (row != null) {
            row.tags[i] = frame + 1;
            row.values[i] = level;
        }
        return level;
    }
}
