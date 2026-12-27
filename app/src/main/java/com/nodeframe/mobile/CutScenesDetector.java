package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** One streaming pass over the raw source. Scores remain available to refine the selection. */
final class CutScenesDetector {
    enum Kind {
        SCENE,
        SEPARATOR,
        STILL
    }

    record Point(int frame, Kind kind, int strength) {}

    interface Reader {
        void read(int sample, Picture target) throws IOException;
    }

    private static final int WIDTH = 20, HEIGHT = 14, N = WIDTH * HEIGHT;

    /** A spatial grid plus three interpolated, per-channel histograms. */
    static final class Picture {
        final int[] rgb = new int[N * 3];
        final int[] hist = new int[3 * 17];
        int flat;
        int first, unique;
        double deviation;
        float change;

        void set(int[] pixels, int w, int h) {
            java.util.Arrays.fill(hist, 0);
            int dark = 0, bright = 0, sum = 0, sum2 = 0;
            for (int i = 0; i < N; i++) {
                int x = i % WIDTH * 4, row = i / WIDTH * 4;
                int x1 = (x + 1) * w / (4 * WIDTH), x2 = (x + 3) * w / (4 * WIDTH);
                int y1 = (row + 1) * h / (4 * HEIGHT) * w, y2 = (row + 3) * h / (4 * HEIGHT) * w;
                int a = pixels[y1 + x1],
                        b = pixels[y1 + x2],
                        c = pixels[y2 + x1],
                        d = pixels[y2 + x2];
                int base = 3 * i;
                for (int channel = 0; channel < 3; channel++) {
                    int shift = channel * 8;
                    int v =
                            (((a >> shift) & 255)
                                            + ((b >> shift) & 255)
                                            + ((c >> shift) & 255)
                                            + ((d >> shift) & 255)
                                            + 2)
                                    >> 2;
                    rgb[base + channel] = v;
                    int bin = channel * 17 + (v >> 4);
                    hist[bin] += 16 - (v & 15);
                    hist[bin + 1] += v & 15;
                }
                int light = (rgb[base] + rgb[base + 1] * 5 + rgb[base + 2] * 2) >> 3;
                if (light < 19) dark++;
                if (light > 235) bright++;
                sum += light;
                sum2 += light * light;
            }
            deviation = Math.sqrt(Math.max(0, sum2 / (double) N - Math.pow(sum / (double) N, 2)));
            flat =
                    deviation < 14 && dark >= N * .96
                            ? -1
                            : deviation < 14 && bright >= N * .96 ? 1 : 0;
        }
    }

    private final int first, length, fps;
    private final boolean reverse;
    private final ArrayList<Point> events = new ArrayList<>();
    private Picture before, left, now, next = new Picture();
    private final int[] buffer;

    private CutScenesDetector(JSONObject clip, int fps) {
        first = start(clip);
        length = len(clip);
        reverse = clip.optBoolean("reverse");
        this.fps = fps;
        buffer = new int[3];
    }

    // Traverse source time forward even on reverse edits, without rounding a retime inverse.
    static CutScenesDetector scan(
            JSONObject clip, int fps, Reader read, BooleanSupplier stop, IntConsumer progress)
            throws IOException {
        CutScenesDetector pass = new CutScenesDetector(clip, fps);
        int prev = -1, done = 0;
        for (int i = 0; i < pass.length; i++) {
            if (stop.getAsBoolean()) throw new CancellationException();
            int at = pass.reverse ? end(clip) - i - 1 : pass.first + i;
            int sample = source(clip, at);
            if (i == 0 || sample != prev) {
                read.read(sample, pass.next);
                if (stop.getAsBoolean()) throw new CancellationException();
                pass.push(i);
                prev = sample;
            }
            if (i + 1 == pass.length || i - done >= Math.max(1, pass.length / 140)) {
                progress.accept(i + 1);
                done = i;
            }
        }
        pass.finish(null, pass.length);
        return pass;
    }

    private static float difference(Picture a, Picture b) {
        int sum = 0;
        for (int i = 0; i < N * 3; i++) sum += Math.abs(a.rgb[i] - b.rgb[i]);
        return sum / (3f * N);
    }

    /** A pan of the same scene often gives a large raw difference, but preserves shifted pixels. */
    private static boolean pan(Picture a, Picture b, float raw) {
        for (int n = 1; n <= 7; n++)
            for (int dir = 0; dir < 8; dir++) {
                int dx = n * ((dir == 1 || dir == 5) ? 0 : dir > 1 && dir < 5 ? -1 : 1);
                int dy = n * ((dir == 3 || dir == 7) ? 0 : dir < 3 ? 1 : -1);
                if (Math.abs(dy) > 5) continue;
                int l = Math.max(0, -dx), r = Math.min(WIDTH, WIDTH - dx);
                int t = Math.max(0, -dy), d = Math.min(HEIGHT, HEIGHT - dy);
                int limit = (int) ((r - l) * (d - t) * 3 * raw * .43f);
                int cost = 0;
                for (int y = t; y < d && cost < limit; y++) {
                    int ai = 3 * (y * WIDTH + l), end = ai + (r - l) * 3;
                    int bi = ai + 3 * (dx + dy * WIDTH);
                    while (ai < end) cost += Math.abs(a.rgb[ai++] - b.rgb[bi++]);
                }
                if (cost < limit) return true;
            }
        return false;
    }

    private int score(Picture a, Picture b, float adjacent) {
        float raw = b.change;
        if (raw < 9f) return 0;
        int changed = 0, distance = 0;
        java.util.Arrays.fill(buffer, 0);
        for (int i = 0; i < N * 3; i += 3) {
            int sum = 0;
            for (int j = 0; j < 3; j++) {
                int component = b.rgb[i + j] - a.rgb[i + j];
                buffer[j] += component;
                sum += Math.abs(component);
            }
            if (sum >= 60) changed++;
        }
        if (changed < N / 7) return 0;
        for (int i = 0; i < a.hist.length; i++) distance += Math.abs(b.hist[i] - a.hist[i]);
        float hist = distance / (16f * 6 * N);
        float coverage = changed / (float) N;
        // Ignore uniform exposure pulses on detailed material.
        if (a.deviation > 10 && b.deviation > 10) {
            float spatial = 0;
            for (int j = 0; j < 3; j++) {
                float delta = buffer[j] / (float) N;
                for (int i = j; i < N * 3; i += 3) spatial += Math.abs(b.rgb[i] - a.rgb[i] - delta);
            }
            if (spatial < raw * 3 * N * .16f) return 0;
        }
        if (raw < adjacent * 1.35f && hist < .5f) return 0;
        if (hist < .56f && pan(a, b, raw)) return 0;
        // Similar palettes in the same anime episode often hide a very sharp local change.
        float spike = Math.min(25, Math.max(0, (raw - 1.65f * adjacent - 4) * 2.7f));
        return Math.min(
                100, Math.round(raw * .82f + hist * 28 + coverage * 16 + spike - adjacent * 1.25f));
    }

    private void push(int i) {
        next.first = i;
        next.unique = 1;
        next.change = now == null ? 0 : difference(now, next);
        if (now != null && now.flat == next.flat && (now.flat != 0 || next.change < 1.5f)) {
            now.unique++;
            return;
        }
        finish(next, i);
        Picture free = before;
        before = left;
        left = now;
        now = next;
        next = free == null ? new Picture() : free;
    }

    private void event(int i, Kind kind, int strength) {
        if (i <= 0 || i >= length) return;
        events.add(new Point(first + (reverse ? length - i : i), kind, strength));
    }

    private void finish(Picture after, int until) {
        if (now == null) return;
        int span = until - now.first;
        if (now.flat != 0) {
            if (span >= Math.max(2, fps / 18)) {
                event(now.first, Kind.SEPARATOR, 100);
                event(until, Kind.SEPARATOR, 100);
            }
            return;
        }
        if (now.unique >= 4 && span >= Math.max(5, fps / 3)) {
            event(now.first, Kind.STILL, 100);
            event(until, Kind.STILL, 100);
        }
        if (left == null) return;
        if (left.flat != 0) {
            // White flash followed by the same shot is not a cut. If the shot changes, prefer
            // the first picture of the new scene over the flash itself.
            if (before == null || before.flat != 0) return;
            float distance = difference(before, now);
            if (distance > 13)
                event(
                        reverse ? left.first : now.first,
                        Kind.SCENE,
                        Math.min(100, Math.round(distance * 1.55f)));
            return;
        }
        if (now.change < 9) return;
        int shortRun = Math.max(2, fps / 12);
        if (before != null
                && now.first - left.first <= shortRun
                && difference(before, now) < now.change * .38f) return;
        if (after != null && span <= shortRun && difference(left, after) < now.change * .38f)
            return;
        float prior =
                before == null || left.flat != before.flat
                        ? 0
                        : left.change / Math.min(4, now.first - left.first);
        float following = after == null || after.flat != 0 ? 0 : after.change / Math.min(4, span);
        int rank = score(left, now, (prior + following) * .5f);
        if (rank >= 17) event(now.first, Kind.SCENE, rank);
    }

    /** Gap applies to hard cuts. Pairs delimiting a short spacer stay together. */
    List<Point> choose(int sensitivity, int gap, boolean separators, boolean holds) {
        int threshold = 65 - Math.max(0, Math.min(100, sensitivity)) * 48 / 100;
        int spacing = Math.max(1, gap);
        TreeMap<Integer, Point> found = new TreeMap<>();
        for (Point p : events) {
            if (p.kind == Kind.STILL && holds || p.kind == Kind.SEPARATOR && separators)
                found.put(p.frame, p);
        }
        ArrayList<Point> candidates = new ArrayList<>();
        for (Point p : events)
            if (p.kind == Kind.SCENE
                    && p.strength >= threshold
                    && p.frame >= first + spacing
                    && p.frame <= first + length - spacing) candidates.add(p);
        candidates.sort((a, b) -> Integer.compare(b.strength, a.strength));
        for (Point p : candidates) {
            Integer neighbor = found.ceilingKey(p.frame - spacing + 1);
            if (neighbor == null || neighbor >= p.frame + spacing) found.put(p.frame, p);
        }
        return new ArrayList<>(found.values());
    }
}
