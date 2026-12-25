package com.nodeframe.mobile;

import java.nio.ByteBuffer;
import java.util.*;

/** A bounded, shared PCM window. Preserve filter and envelope history between adjacent windows. */
final class BandWindow {
    final int rate;
    final long firstUs;
    final int frames;
    final float[] stereo;
    private static final int CAPACITY = 16;
    private final Map<String, AudioBand.Detector> previous = new HashMap<>();
    private final Map<String, Envelope> envelopes = new LinkedHashMap<>(8, .75f, true);

    private record Envelope(AudioBand.Detector meter, float[] values, int count) {}

    BandWindow(int rate, long start, int count) {
        if (rate < 4000 || rate > 384000 || count < 1 || count > rate * 3)
            throw new IllegalArgumentException("PCM window");
        this.rate = rate;
        firstUs = start;
        frames = count;
        stereo = new float[count * 2];
    }

    /**
     * Single decoder owner advances monotonically. A seek or rate change starts a fresh analysis.
     */
    void continueFrom(BandWindow prior) {
        if (prior == null
                || prior.rate != rate
                || Math.abs(firstUs - prior.firstUs - Math.round(prior.frames * 1000000. / rate))
                        > 1) return;
        for (var e : prior.envelopes.entrySet()) previous.put(e.getKey(), e.getValue().meter);
    }

    float value(GraphDocument.Step step, long timeUs) {
        AudioBand band = new AudioBand(step);
        Envelope env = envelopes.get(band.key);
        if (env == null) {
            AudioBand.Detector detector = previous.remove(band.key);
            boolean initial = detector == null;
            if (initial) detector = band.new Detector(rate, false);
            float[] levels = new float[frames * 100 / rate + 3];
            levels[0] = detector.level;
            int n = 1;
            for (int i = 0; i < frames * 2; i += 2) {
                if (detector.feed(stereo[i], stereo[i + 1])) levels[n++] = detector.level;
            }
            if (initial && n > 1) levels[0] = levels[1];
            env = new Envelope(detector, levels, n);
            envelopes.put(band.key, env);
            if (envelopes.size() > CAPACITY) envelopes.remove(envelopes.keySet().iterator().next());
        }
        double p = Math.max(0, Math.min(env.count - 1, (timeUs - firstUs) / 10000d));
        int at = (int) p;
        float a = env.values[at], b = env.values[Math.min(env.count - 1, at + 1)];
        return (float) (a + (b - a) * (p - at)) * step.value(4);
    }

    /** Called on the recorder thread once per audio block, shared by every graph preview. */
    static final class Microphone {
        final int rate;
        private final LinkedHashMap<String, AudioBand.Detector> active =
                new LinkedHashMap<>(8, .75f, true);
        private final Map<String, Long> used = new HashMap<>();
        private long samples;

        Microphone(int rate) {
            this.rate = rate;
        }

        synchronized float level(GraphDocument.Step step) {
            AudioBand band = new AudioBand(step);
            AudioBand.Detector detector = active.get(band.key);
            if (detector == null) {
                if (active.size() >= CAPACITY) {
                    String key = active.keySet().iterator().next();
                    active.remove(key);
                    used.remove(key);
                }
                detector = band.new Detector(rate, true);
                active.put(band.key, detector);
            }
            used.put(band.key, samples);
            return detector.level * step.value(4);
        }

        synchronized void accept(short[] raw, int length) {
            for (var it = active.entrySet().iterator(); it.hasNext(); ) {
                var item = it.next();
                if (samples - used.get(item.getKey()) > rate * 2L) {
                    used.remove(item.getKey());
                    it.remove();
                    continue;
                }
                AudioBand.Detector detector = item.getValue();
                for (int i = 0; i < length; i++) detector.feed(raw[i] / 32768., 0);
            }
            samples += length;
        }
    }

    /**
     * Encode channel energy independently. Folding to mono before analysis cancels inverted stereo.
     */
    static float[] meter(ByteBuffer raw, int channels, int encoding, int rate, int count) {
        double lo0 = 0, lo1 = 0, mid0 = 0, mid1 = 0;
        double energy = 0, peak = 0, bass = 0, mid = 0, treble = 0;
        double c0 = 1 - Math.exp(-2 * Math.PI * 200 / rate),
                c1 = 1 - Math.exp(-2 * Math.PI * 2400 / rate);
        float[] pair = new float[2];
        for (int i = 0; i < count; i++) {
            StereoPcm.readPair(raw, encoding, channels, pair);
            double a = pair[0] / 32768., b = pair[1] / 32768.;
            lo0 += (a - lo0) * c0;
            lo1 += (b - lo1) * c0;
            mid0 += (a - mid0) * c1;
            mid1 += (b - mid1) * c1;
            energy += a * a + b * b;
            peak = Math.max(peak, Math.max(Math.abs(a), Math.abs(b)));
            bass += lo0 * lo0 + lo1 * lo1;
            mid += (mid0 - lo0) * (mid0 - lo0) + (mid1 - lo1) * (mid1 - lo1);
            treble += (a - mid0) * (a - mid0) + (b - mid1) * (b - mid1);
        }
        double n = Math.max(1, count * 2);
        float rms = (float) Math.sqrt(energy / n);
        return new float[] {
            rms,
            rms,
            (float) peak,
            (float) Math.sqrt(bass / n),
            (float) Math.sqrt(mid / n),
            (float) Math.sqrt(treble / n)
        };
    }
}
