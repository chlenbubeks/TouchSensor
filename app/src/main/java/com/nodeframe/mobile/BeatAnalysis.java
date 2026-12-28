package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineAudio.*;

import org.json.JSONObject;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** Offline per-clip rhythm tracker. Times stay on the source sample clock until the last step. */
final class BeatAnalysis {
    enum Mode {
        PULSE,
        ACCENTS,
        QUICK
    }

    record Result(List<Integer> frames, int bpm, int confidence) {}

    private static final int N = 1024, HOP = N / 4;
    // 4 s of decisions per window, with 3 s of context on either side. Long files
    // never need a spectrogram or a full-resolution waveform in memory.
    private static final int PAGE = 690, CONTEXT = 517, WINDOW = PAGE + 2 * CONTEXT;
    private final int fps, sensitivity, spacing;
    private final CutBeats.Band band;
    private final JSONObject clip;
    private final boolean reverse;
    private final Mode mode;
    private final CutOnsets.Hits hits = new CutOnsets.Hits();
    private final float[] flux = new float[WINDOW], level = new float[WINDOW];
    private final int[] edge = new int[WINDOW], click = new int[WINDOW];
    private final float[] slope = new float[WINDOW], texture = new float[WINDOW];
    private final float[] bassFraction = new float[WINDOW];
    private final double[] tempos = new double[201];
    private int lo, hi;
    private double weight, locked;

    private record Peak(int sample, double strength) {}

    private record Pulse(double gap, double phase, int confidence) {}

    private BeatAnalysis(
            JSONObject clip, int fps, CutBeats.Band band, int sensitivity, int gapMs, Mode mode) {
        this.clip = clip;
        this.fps = fps;
        this.band = band;
        this.mode = mode;
        this.sensitivity = Math.max(0, Math.min(100, sensitivity));
        this.spacing = (Math.max(40, Math.min(2000, gapMs)) * fps + 999) / 1000;
        reverse = clip.optBoolean("reverse");
    }

    static Result analyze(
            Sound sound,
            JSONObject clip,
            int fps,
            CutBeats.Band band,
            int sensitivity,
            int gapMs,
            Mode mode,
            BooleanSupplier stop,
            IntConsumer progress)
            throws IOException {
        if (stop.getAsBoolean()) throw new InterruptedIOException();
        if (mode == Mode.QUICK) {
            List<Integer> list = sound.beats(clip, fps, band, sensitivity, gapMs);
            progress.accept(100);
            return new Result(list, 0, 0);
        }
        return new BeatAnalysis(clip, fps, band, sensitivity, gapMs, mode)
                .read(sound, stop, progress);
    }

    private Result read(Sound sound, BooleanSupplier stop, IntConsumer progress)
            throws IOException {
        if (fps <= 0 || sound.count == 0 || clip.has("freeze")) {
            progress.accept(100);
            return new Result(hits, 0, 0);
        }
        Retime map = Retime.of(clip);
        double a = map == null ? clip.optInt("in") : map.boundary(clip, reverse ? len(clip) : 0);
        double b = map == null ? a + len(clip) : map.boundary(clip, reverse ? 0 : len(clip));
        lo = (int) Math.min(sound.count, Math.max(0, Math.round(a * RATE / fps)));
        hi = (int) Math.min(sound.count, Math.max(0, Math.round(b * RATE / fps)));
        if (hi <= lo) {
            progress.accept(100);
            return new Result(hits, 0, 0);
        }
        int total = 1 + (hi - lo - 1) / HOP, last = -1;
        try (RandomAccessFile raw = new RandomAccessFile(sound.file, "r")) {
            if (raw.length() < (long) hi * STRIDE) throw new EOFException();
            Spectrum s = new Spectrum();
            // Two future blocks center the analysis window on each hop.
            int next = 0, base = 0;
            for (int page = 0; page < total; page += PAGE) {
                int offset = Math.max(0, page - CONTEXT),
                        end = Math.min(total, page + PAGE + CONTEXT);
                if (offset > base) {
                    int n = next - offset;
                    System.arraycopy(flux, offset - base, flux, 0, n);
                    System.arraycopy(level, offset - base, level, 0, n);
                    System.arraycopy(edge, offset - base, edge, 0, n);
                    System.arraycopy(click, offset - base, click, 0, n);
                    System.arraycopy(slope, offset - base, slope, 0, n);
                    System.arraycopy(texture, offset - base, texture, 0, n);
                    System.arraycopy(bassFraction, offset - base, bassFraction, 0, n);
                    base = offset;
                }
                while (next < end) {
                    if ((next & 15) == 0) {
                        if (stop.getAsBoolean()) throw new InterruptedIOException();
                        int percent = (int) (98L * next / total);
                        if (last != percent) progress.accept(last = percent);
                    }
                    int i = next - base;
                    if (next == 0) {
                        s.append(raw, 0);
                        s.append(raw, 1);
                    }
                    level[i] = s.rms[next & 3];
                    edge[i] = s.edgeAt(next);
                    click[i] = s.spikes[next & 3];
                    slope[i] = s.diff[next & 3];
                    texture[i] = s.textureEnergy[next & 3];
                    flux[i] = s.novelty(i);
                    next++;
                    if (next < total) s.append(raw, next + 1);
                }
                decide(page, offset, end, stop);
            }
        }
        if (stop.getAsBoolean()) throw new InterruptedIOException();
        progress.accept(100);
        int bpm = 0;
        for (int k = 1; k < tempos.length; k++) if (tempos[k] > tempos[bpm]) bpm = k;
        return new Result(hits, bpm, weight == 0 ? 0 : (int) Math.round(locked / weight));
    }

    /** Complex packing measures stereo power without cancellation when L and R are opposed. */
    private final class Spectrum {
        private static final int CHUNK = 64 * HOP;
        private final byte[] cache = new byte[CHUNK * STRIDE];
        private int from = -1, until = -1;
        private final float[] left = new float[N],
                right = new float[N],
                window = new float[N],
                re = new float[N],
                im = new float[N],
                sin = new float[N / 2],
                cos = new float[N / 2],
                rms = new float[4];
        private final int[] perm = new int[N], spikes = new int[4];
        private final float[] diff = new float[4], textureEnergy = new float[4];
        private float lastL, lastR;
        private final int[] ends = {
            4, 7, 11, 17, 24, 34, 48, 65, 86, 114, 149, 191, 244, 307, 382, 465
        };
        private final float[] prev = new float[ends.length], older = new float[ends.length];

        Spectrum() {
            for (int i = 0; i < N; i++) {
                window[i] = (float) ((1 - Math.cos(2 * Math.PI * i / N)) / N);
                perm[i] = Integer.reverse(i) >>> 22;
                if (i < N / 2) {
                    sin[i] = (float) Math.sin(-2 * Math.PI * i / N);
                    cos[i] = (float) Math.cos(-2 * Math.PI * i / N);
                }
            }
        }

        void append(RandomAccessFile file, int block) throws IOException {
            System.arraycopy(left, HOP, left, 0, N - HOP);
            System.arraycopy(right, HOP, right, 0, N - HOP);
            int start = (int) Math.min((long) block * HOP, hi - lo);
            int count = Math.max(0, Math.min(HOP, hi - lo - start));
            int sample = reverse ? hi - start - count : lo + start;
            if (count > 0 && (sample < from || sample + count > until)) {
                from = reverse ? Math.max(lo, sample + count - CHUNK) : sample;
                until = (int) Math.min(hi, (long) from + CHUNK);
                file.seek((long) from * STRIDE);
                file.readFully(cache, 0, (until - from) * STRIDE);
            }
            int where = (sample - from + (reverse ? count - 1 : 0)) * STRIDE;
            int steepest = 0;
            float energy = 0, steep = 0, rough = 0;
            for (int i = 0; i < HOP; i++, where += reverse ? -STRIDE : STRIDE) {
                float l = 0, r = 0;
                if (i < count) {
                    l = ((cache[where] & 255) | (cache[where + 1] << 8)) / 32768f;
                    r = ((cache[where + 2] & 255) | (cache[where + 3] << 8)) / 32768f;
                    float derivative = Math.max(Math.abs(l - lastL), Math.abs(r - lastR));
                    lastL = l;
                    lastR = r;
                    rough += derivative * derivative;
                    if (derivative > steep) {
                        steep = derivative;
                        steepest = i;
                    }
                }
                left[N - HOP + i] = l;
                right[N - HOP + i] = r;
                energy += l * l + r * r;
            }
            textureEnergy[block & 3] = (rough - steep * steep) / HOP;
            diff[block & 3] = steep;
            spikes[block & 3] = steepest;
            rms[block & 3] = (float) Math.sqrt(energy / (2 * HOP));
        }

        // A lossy codec can add a faint pre-echo to a sharp attack. Use the
        // level of this hop and the following one, both already in the FFT window.
        int edgeAt(int block) {
            float current = rms[block & 3];
            if (current <= .0004f) return -1;
            float threshold = Math.max(.0003f, .12f * Math.max(current, rms[(block + 1) & 3]));
            int start = N - 2 * HOP;
            for (int i = 0; i < HOP; i++) {
                if (Math.max(Math.abs(left[start + i]), Math.abs(right[start + i])) > threshold)
                    return i;
            }
            return -1;
        }

        float novelty(int hop) {
            for (int i = 0; i < N; i++) {
                int j = perm[i];
                re[j] = left[i] * window[i];
                im[j] = right[i] * window[i];
            }
            for (int half = 1; half < N; half *= 2) {
                int step = N / (2 * half);
                for (int b = 0; b < N; b += half * 2) {
                    for (int i = b, k = 0; i < b + half; i++, k += step) {
                        int j = i + half;
                        float x = cos[k] * re[j] - sin[k] * im[j],
                                y = sin[k] * re[j] + cos[k] * im[j];
                        re[j] = re[i] - x;
                        im[j] = im[i] - y;
                        re[i] += x;
                        im[i] += y;
                    }
                }
            }
            float bass = 0, mid = 0, top = 0, bottomLevel = 0, topLevel = 0, midLevel = 0;
            float low = 0, total = 0;
            for (int b = 0, k = 1; b < ends.length; b++) {
                float power = 0;
                for (; k < ends[b]; k++)
                    power +=
                            re[k] * re[k]
                                    + im[k] * im[k]
                                    + re[N - k] * re[N - k]
                                    + im[N - k] * im[N - k];
                if (b < 2) low += power;
                total += power;
                float v = (float) Math.sqrt(power);
                // Compare against the upper envelope, to ignore vibrato and level flutter.
                float rise = Math.max(0, v - 1.045f * Math.max(prev[b], older[b]));
                float attack = rise / (float) Math.sqrt(.016f + v);
                older[b] = prev[b];
                prev[b] = v;
                if (b < 2) {
                    bass += attack * (b == 0 ? 1 : .32f);
                    bottomLevel += v;
                } else if (b < 7) {
                    mid += attack;
                    midLevel += v;
                } else {
                    top += attack;
                    topLevel += v;
                }
            }
            bassFraction[hop] = low / Math.max(1e-12f, total);
            return switch (band) {
                case BASS -> bottomLevel < .12f * (midLevel + topLevel) ? 0 : bass;
                case HIGH -> topLevel < .10f * (midLevel + bottomLevel) ? 0 : top;
                case FULL -> bass * 2.1f + mid * .55f + top * .41f;
            };
        }
    }

    // Inspect the waveform around a spectral peak. Hard starts from silence get
    // a sample anchor. Over a bed, find the largest short-term rise instead.
    private int onset(int i, int n, int base) {
        int best = i;
        float delta = 0;
        int first = Math.max(i - 2, 0), last = Math.min(i + 2, n - 1);
        float peak = 0;
        for (int j = first; j <= last; j++) peak = Math.max(peak, level[j]);
        for (int j = first; j <= last; j++) {
            float prev = j == 0 ? 0 : level[j - 1];
            if (edge[j] >= 0 && level[j] >= .035f * peak
                    && prev < Math.max(.0003f, level[j] * .05f))
                return (base + j) * HOP + edge[j];
            float rise = level[j] - prev;
            if (rise > delta) {
                delta = rise;
                best = j;
            }
        }
        if (delta < level[best] * .15f) best = i;
        // A weak attack may precede the spectral maximum by a few hops. A
        // sharp increase in slew relative to the local background locates it.
        float merit = 0;
        int exact = -1;
        for (int j = Math.max(1, i - 12); j <= Math.min(i + 1, n - 1); j++) {
            float background = slope[j - 1];
            for (int k = Math.max(0, j - 4); k < j - 1; k++)
                background = Math.max(background, slope[k]);
            float candidate = (slope[j] - background * 2.15f) / (1 + Math.abs(i - j) * .12f);
            if (candidate > merit && slope[j] > .004f) {
                exact = (base + j) * HOP + click[j];
                merit = candidate;
            }
        }
        return exact >= 0 ? exact : (base + best) * HOP;
    }

    private void decide(int page, int base, int end, BooleanSupplier stop) throws IOException {
        int n = end - base;
        ArrayList<Peak> peaks = new ArrayList<>();
        double strict = 1 - sensitivity / 100d;
        for (int i = 0; i < n; i++) {
            float x = flux[i];
            if (x < .0015f) continue;
            boolean maximal = true;
            for (int j = Math.max(i - 4, 0); j <= Math.min(i + 4, n - 1); j++)
                if (flux[j] > x || j < i && flux[j] == x) {
                    maximal = false;
                    break;
                }
            if (!maximal) continue;
            int left = Math.max(0, i - 78), right = Math.min(n, i + 79);
            double mean = 0;
            float peak = 0;
            for (int j = left; j < right; j++) {
                if (Math.abs(j - i) > 3)
                    mean += Math.min(flux[j], mode == Mode.ACCENTS ? .42f * x : 1.5f * x);
                if (j + base > 1 || i + base < 3) peak = Math.max(peak, flux[j]);
            }
            mean /= Math.max(1, right - left - 7);
            double floor = .002 + .048 * strict * strict;
            double local =
                    mode == Mode.ACCENTS
                            ? .006 + .094 * strict * strict
                            : .022 + .36 * strict * strict;
            double gate = floor + mean * (1.6 + strict * 5.0) + peak * local;
            if (x <= gate) continue;
            double strength =
                    Math.min(1.6, x / (.017 + peak * .62 + mean * 3))
                            * Math.min(1.0, x / (gate * 1.6));
            int sample = onset(i, n, base);
            if (sample >= hi - lo) continue;
            // Zero padding at EOF spreads steady energy into previously quiet
            // bins. Require a real rise for a peak touching the last two hops.
            if (sample >= hi - lo - 2 * HOP
                    && i >= 3
                    && Math.max(level[i], level[i - 1])
                            < 1.35f * Math.max(.00015f, (level[i - 2] + level[i - 3]) * .5f))
                continue;
            // A single edge on a square kick leaks into the upper FFT bins.
            // Estimate sustained high-frequency content without the largest
            // derivative in each hop, and reject cuts into silence.
            int at = sample / HOP - base;
            float body = 0, air = 0;
            for (int j = at; j < Math.min(n, at + 4); j++) {
                body += level[j] * level[j];
                air += texture[j];
            }
            if (band == CutBeats.Band.HIGH && air < body * .04f) continue;
            // Sharp attacks leak into low bins at the leading edge of a window.
            // Check for actual bass in the body of the sound. A low-bitrate
            // codec can suppress the treble of a snare without adding any bass.
            if (band == CutBeats.Band.BASS && at + 2 < n) {
                float bass = bassFraction[at + 2];
                if (at + 3 < n) bass = Math.max(bass, bassFraction[at + 3]);
                if (bass < .04f) continue;
            }
            if (at >= 2 && body < .025f * level[at - 2] * level[at - 2]) continue;
            if (!peaks.isEmpty()) {
                int last = peaks.size() - 1;
                Peak p = peaks.get(last);
                if (sample - p.sample < .034 * RATE) {
                    if (strength > p.strength) peaks.set(last, new Peak(p.sample, strength));
                    continue;
                }
            }
            peaks.add(new Peak(sample, strength));
        }
        Pulse pulse = mode == Mode.PULSE ? tempo(peaks, stop) : null;

        for (Peak p : peaks) {
            int index = p.sample / HOP;
            if (index < page || index >= page + PAGE) continue;
            double clock = p.sample / (double) RATE;

            if (pulse != null) {
                double cycles = (clock - pulse.phase) / pulse.gap;
                double error = Math.abs(cycles - Math.rint(cycles)) * pulse.gap;
                double tolerance = Math.min(.072, pulse.gap * (.09 + sensitivity * .001));
                if (error > tolerance) continue;
                locked += pulse.confidence;
                tempos[(int) Math.round(60 / pulse.gap)] += p.strength;
            }
            weight++;
            double point = (reverse ? hi - p.sample - .5 : lo + p.sample + .5) * fps / RATE;
            int off = CutBeats.offset(clip, point);
            if (off >= 0 && off < len(clip))
                hits.offer(start(clip) + off, point, index, (float) p.strength, spacing);
        }
    }

    /** Fit local tempo and phase to the actual attacks. Missing beats are never synthesized. */
    private static Pulse tempo(List<Peak> peaks, BooleanSupplier stop) throws IOException {
        if (peaks.size() < 4) return null;
        double best = 0, period = 0, origin = 0;
        double[] bins = new double[96], shift = new double[96];
        for (int bpm = 62; bpm <= 190; bpm++) {
            if ((bpm & 15) == 0 && stop.getAsBoolean()) throw new InterruptedIOException();
            Arrays.fill(bins, 0);
            Arrays.fill(shift, 0);
            double gap = 60d / bpm;
            double sigma = Math.min(.029, gap * .064);
            int spread = (int) Math.ceil(2.6 * sigma / gap * bins.length);
            for (Peak p : peaks) {
                double f = p.sample / (RATE * gap);
                double center = (f - Math.floor(f)) * bins.length;
                int idx = (int) Math.round(center);
                for (int j = idx - spread; j <= idx + spread; j++) {
                    int k = (j + bins.length) % bins.length;
                    double dx = (center - j) * gap / bins.length;
                    double w = p.strength * Math.max(0, 1 - dx * dx / (sigma * sigma * 5));
                    bins[k] += w;
                    shift[k] += dx * w;
                }
            }
            int max = 0;
            for (int i = 1; i < bins.length; i++) if (bins[i] > bins[max]) max = i;
            if (bins[max] == 0) continue;
            double phase = max * gap / bins.length + shift[max] / bins[max];
            // Normalize by expected pulse density so that doubling tempo just to include
            // quiet offbeats does not win over a consistent and stronger main pulse.
            double ratio = Math.log(bpm / 118d);
            double score = bins[max] * Math.pow(gap, .72) * Math.exp(-.55 * ratio * ratio);
            if (score > best) {
                best = score;
                period = gap;
                origin = phase;
            }
        }
        if (best == 0) return null;
        int good = 0;
        double first = -1, last = 0, sum = 0, aligned = 0;
        for (Peak p : peaks) {
            double seconds = p.sample / (double) RATE;
            double f = (seconds - origin) / period;
            sum += p.strength;
            if (Math.abs(f - Math.rint(f)) < .112) {
                if (first < 0) first = seconds;
                last = seconds;
                good++;
                aligned += p.strength;
            }
        }
        if (good < 4 || aligned < sum * .36 || last - first < period * 2.65) return null;
        double coverage = Math.min(1, good / (1 + (last - first) / period));
        if (coverage < .51) return null;
        return new Pulse(period, origin, (int) Math.round(100 * coverage));
    }
}
