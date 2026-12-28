package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineAudio.*;

import org.json.*;

import java.io.*;
import java.util.*;

/** Timeline track sends. Ducking is sampled on the absolute PCM clock so seeks repeat exactly. */
final class MixBus {
    static final int VOICE = 1, MUSIC = 2;

    static int group(JSONObject root, JSONObject c) {
        JSONObject sends = root == null ? null : root.optJSONObject("tracks");
        return sends == null ? 0 : Math.max(0, Math.min(3, sends.optInt("" + track(c))));
    }

    static JSONObject bus(JSONObject root, int index) {
        return root == null ? null : root.optJSONObject("" + index);
    }

    static float gain(JSONObject root, int index) {
        if (root == null) return 1;
        JSONObject bus = bus(root, index);
        int solo = root.optInt("solo", -1);
        if ((solo >= 0 && solo != index) || (bus != null && bus.optBoolean("mute"))) return 0;
        return Math.max(0, Math.min(4, f(bus, "gain", 1)));
    }

    static final class Duck {
        final Timeline project;
        final TimelineAudio audio;
        final ArrayList<JSONObject> voices = new ArrayList<>();
        final float amount, threshold;
        final int attack, release;
        final JSONObject root;
        final LinkedHashMap<Long, Float> voiceCache =
                new LinkedHashMap<Long, Float>(512, .75f, true) {
                    protected boolean removeEldestEntry(Map.Entry<Long, Float> e) {
                        return size() > 640;
                    }
                };
        long current = Long.MIN_VALUE;
        float one, two;

        Duck(TimelineAudio audio, Timeline t, List<JSONObject> clips) {
            this.audio = audio;
            project = t;
            root = t.data.optJSONObject("mixer");
            amount = clamp(f(root, "duck", 0));
            threshold = Math.max(.0001f, clamp(f(root, "threshold", .055f)));
            attack = Math.min(50, Math.max(1, Math.round(f(root, "attack", 30) / 10)));
            release = Math.min(500, Math.max(1, Math.round(f(root, "release", 320) / 10)));
            if (amount > 0 && gain(root, VOICE) > 0)
                for (JSONObject c : clips) if (group(root, c) == VOICE) voices.add(c);
        }

        float voice(long bin) {
            if (bin < 0) return 0;
            Float cached = voiceCache.get(bin);
            if (cached != null) return cached;
            float max = 0;
            long sample = bin * STEP;
            for (JSONObject c : voices) {
                long first = (long) start(c) * RATE / project.fps;
                if (sample < first || sample >= (long) end(c) * RATE / project.fps) continue;
                TimelineAudio.Sound s = audio.get(c);
                if (s == null) continue;
                double t = (sample - first) * (double) project.fps / RATE;
                Retime r = Retime.of(c);
                double boundary =
                        r != null
                                ? r.boundary(c, t)
                                : c.optInt("in") + (c.optBoolean("reverse") ? len(c) - t : t);
                long cursor =
                        (long) Math.floor(boundary * RATE / project.fps)
                                - (c.optBoolean("reverse") ? 1 : 0);
                if (cursor >= 0 && cursor < s.count)
                    max = Math.max(max, s.levels[0][(int) (cursor / STEP)] * f(c, "gain", 1));
            }
            float value = clamp((max * gain(root, VOICE) - threshold) * 4 / threshold);
            voiceCache.put(bin, value);
            return value;
        }

        float envelope(long bin) {
            float v = voice(bin);
            // Look ahead by the attack interval and let the last loud syllable fade smoothly.
            for (int i = 1; i <= attack && v < 1; i++)
                v = Math.max(v, voice(bin + i) * (1 - i / (float) attack));
            for (int i = 1; i <= release && v < 1; i++)
                v = Math.max(v, voice(bin - i) * (1 - smooth(i / (float) release)));
            return 1 - v * amount;
        }

        static float smooth(float x) {
            return x * x * (3 - 2 * x);
        }

        float at(long sample) {
            if (voices.isEmpty()) return 1;
            long bin = sample / STEP;
            if (bin != current) {
                one = bin == current + 1 ? two : envelope(bin);
                two = envelope(bin + 1);
                current = bin;
            }
            return one + (two - one) * ((sample % STEP) / (float) STEP);
        }
    }

    /**
     * Sliding PCM page and band-limited interpolation for rate curves. Page seeks are per block,
     * never per sample. Both channels always use the same fractional position.
     */
    static final class Page {
        final RandomAccessFile file;
        final int count;
        final byte[] bytes = new byte[16384 * STRIDE];
        int first = -1, limit;
        // Rates such as 2x and 0.5x revisit the same fractional sample and cutoff many
        // thousands of times. No phase quantization: even a one-bit difference is a miss.
        private static final class Kernel {
            double phase, cutoff, sum;
            int radius;
            final double[] taps = new double[72];
        }
        private final Kernel[] kernels = new Kernel[32];

        private Kernel coefficients(double phase, double cutoff, int radius) {
            int hash = Double.hashCode(phase) * 31 + Double.hashCode(cutoff);
            int bucket = (hash ^ (hash >>> 16) ^ (hash >>> 8)) & (kernels.length - 1);
            Kernel k = kernels[bucket];
            if (k == null) k = kernels[bucket] = new Kernel();
            if (k.phase == phase && k.cutoff == cutoff && k.radius == radius) return k;
            k.phase = phase;
            k.cutoff = cutoff;
            k.radius = radius;
            k.sum = 0;
            for (int j=0;j<2*radius;j++) {
                double d = Math.PI * (j - radius + 1 - phase), x = d * cutoff;
                k.taps[j] = (Math.abs(x) < 1.e-8 ? 1 : Math.sin(x) / x)
                        * (.5 + .5 * Math.cos(d / radius));
                k.sum += k.taps[j];
            }
            return k;
        }

        Page(RandomAccessFile file, int count) {
            this.file = file;
            this.count = count;
        }

        void read(double raw, double rate, float[] dest, int index, float left, float right)
                throws IOException {
            if (raw < -.5 || raw >= count) return;
            int center = (int) Math.floor(Math.max(0, raw));
            int size = Math.min(36, Math.max(6, (int) Math.ceil(Math.abs(rate) * 5)));
            int start = Math.max(0, center - size + 1), end = Math.min(count - 1, center + size);
            if (start < first || end >= limit || first < 0) {
                first = Math.max(0, center - 8192);
                limit = (int) Math.min((long) count, first + 16384L);
                file.seek((long) first * STRIDE);
                file.readFully(bytes, 0, (limit - first) * STRIDE);
            }
            double cutoff = 1 / Math.max(1, Math.abs(rate)), accLeft = 0, accRight = 0, sum = 0;
            if (cutoff == 1 && Math.abs(raw - Math.rint(raw)) < 1e-6) {
                int p = ((int) Math.max(0, Math.min(count - 1, Math.round(raw))) - first) * 4;
                dest[index] += left * ((bytes[p] & 255) | (bytes[p + 1] << 8));
                dest[index + 1] += right * ((bytes[p + 2] & 255) | (bytes[p + 3] << 8));
                return;
            }
            Kernel kernel = coefficients(raw-center, cutoff, size);
            boolean complete = end-start+1 == 2*size;
            if (complete) sum = kernel.sum;
            for (int i = start; i <= end; i++) {
                double weight = kernel.taps[i-center+size-1];
                int k = (i - first) * 4;
                accLeft += weight * ((bytes[k] & 255) | (bytes[k + 1] << 8));
                accRight += weight * ((bytes[k + 2] & 255) | (bytes[k + 3] << 8));
                if (!complete) sum += weight;
            }
            if (Math.abs(sum) > 1e-8) {
                dest[index] += (float) (left * accLeft / sum);
                dest[index + 1] += (float) (right * accRight / sum);
            }
        }
    }
}
