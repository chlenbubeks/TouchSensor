package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineAudio.*;

import org.json.JSONObject;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.RandomAccess;

/**
 * Transient picker on the cached 10 ms source clock. No codec, seek, FFT or PCM read per
 * adjustment.
 */
final class CutOnsets {
    private CutOnsets() {}

    // Keep exact anchor points when the caller passes the result directly to CutBeats.install.
    // The public positions stay usable by older callers as a list of timeline frames.
    private record Hit(int frame, double point, int bin, float score) {}

    static final class Hits extends AbstractList<Integer> implements RandomAccess {
        private final ArrayList<Hit> values = new ArrayList<>();

        @Override
        public int size() {
            return values.size();
        }

        @Override
        public Integer get(int index) {
            return values.get(index).frame;
        }

        double point(int index) {
            return values.get(index).point;
        }

        void offer(int frame, double point, int bin, float score, int spacing) {
            if (!values.isEmpty()) {
                int i = size() - 1;
                Hit last = values.get(i);
                if (frame - last.frame < spacing) {
                    // A single attack often builds over 2–3 bins. Keep its onset, not the peak.
                    if (Math.abs(bin - last.bin) <= 2) {
                        if (score > last.score)
                            values.set(i, new Hit(last.frame, last.point, last.bin, score));
                    } else if (score > last.score * 1.2f) {
                        values.set(i, new Hit(frame, point, bin, score));
                    }
                    return;
                }
            }
            if (size() >= 16384) throw CutOps.tooMany();
            values.add(new Hit(frame, point, bin, score));
        }
    }

    /** Positive spectral flux with a fast-release envelope and a slower local noise estimate. */
    private static final class Rise {
        float envelope, noise;

        float push(float value, float gate, float ratio) {
            float rise = Math.max(0, value - envelope);
            float needed = gate + ratio * envelope + noise * (1.3f + 4f * ratio);
            // Decay quickly during real gaps. A short quiet kick following a
            // loud one should stay detectable when the user narrows spacing.
            envelope = Math.max(value, envelope * (value < gate ? .37f : .92f));
            noise += (value < gate ? .15f : .045f) * (rise - noise);
            return rise - needed;
        }
    }

    static List<Integer> detect(
            Sound sound,
            JSONObject c,
            int fps,
            CutBeats.Band band,
            int sensitivity,
            int spacingMs) {
        Hits result = new Hits();
        if (sound.count == 0 || fps <= 0 || c.has("freeze")) return result;
        boolean reverse = c.optBoolean("reverse");
        Retime map = Retime.of(c);
        double lo = c.optInt("in"), hi = lo + len(c);
        if (map != null) {
            lo = map.boundary(c, reverse ? len(c) : 0);
            hi = map.boundary(c, reverse ? 0 : len(c));
        }
        lo = Math.max(lo, 0);
        hi = Math.min(hi, sound.count * (double) fps / RATE);
        if (!(hi > lo)) return result;
        int from = Math.max(0, (int) Math.floor(lo * RATE / (STEP * fps)));
        int until = Math.min(sound.levels[0].length, (int) Math.ceil(hi * RATE / (STEP * fps)));
        int spacing = (Math.max(40, Math.min(2000, spacingMs)) * fps + 999) / 1000;
        float reserve = 1 - Math.max(0, Math.min(100, sensitivity)) / 100f;
        float gate = .003f + .12f * reserve * reserve;
        float ratio = .08f + .48f * reserve;
        Rise low = new Rise(), high = new Rise(), mixed = new Rise();
        for (int step = 0; step < until - from; step++) {
            int bin = reverse ? until - 1 - step : from + step;
            float peak = sound.levels[0][bin];
            // The one-pole filters may ring in a silent bin after a hard cut. In
            // reverse, accepting that tail would move the attack one bin too early.
            float bass = peak == 0 ? 0 : sound.levels[1][bin];
            float mid = peak == 0 ? 0 : sound.levels[2][bin];
            float treble = peak == 0 ? 0 : sound.levels[3][bin];
            // Adjacent bands overlap. Suppress leakage before computing attacks so a loud
            // hi-hat alone cannot pass the kick filter, or a bass sustain the snare filter.
            float kick = low.push(Math.max(0, bass - mid * .36f - treble * .23f), gate, ratio);
            float snare = high.push(Math.max(0, treble - mid * .21f - bass * .05f), gate, ratio);
            float score =
                    switch (band) {
                        case BASS -> kick;
                        case HIGH -> snare;
                        case FULL ->
                                Math.max(
                                        Math.max(kick, snare),
                                        mixed.push(
                                                (bass + mid + treble) * .55f + peak * .26f,
                                                gate,
                                                ratio));
                    };
            if (score <= 0) continue;
            // Silence-to-hit transitions have a sub-bin sample edge. Measure the opposite
            // edge when travelling backwards and leave the bucket's trailing silence out.
            long first = (long) bin * STEP;
            long end = Math.min(first + STEP, sound.count);
            int edges = sound.edges[bin];
            int inset = 2 * (reverse ? (edges >>> 8) & 255 : edges & 255);
            double sample =
                    reverse
                            ? Math.max(first + .5, end - inset - 1.5)
                            : Math.min(end - .5, first + inset + 1.5);
            double point = sample * fps / RATE;
            if (point < lo || point >= hi) {
                // A bin touching the cut can contain audio entirely outside the retained range.
                if (end - 2 * ((edges >>> 8) & 255) <= lo * RATE / fps
                        || first + 2 * (edges & 255) >= hi * RATE / fps) continue;
                point = Math.max(lo, Math.min(hi - Math.min(1.e-5, (hi - lo) * .5), point));
            }
            int offset = CutBeats.offset(c, point);
            if (offset >= 0 && offset < len(c))
                result.offer(start(c) + offset, point, bin, score, spacing);
        }
        return result;
    }
}
