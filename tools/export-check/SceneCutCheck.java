package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import java.util.function.IntBinaryOperator;

/** Exercise the streaming detector on RGB grids without a device or platform decoder. */
public final class SceneCutCheck {
    private static int[] positions(
            CutScenesDetector scan, int gap, boolean separators, boolean stills) {
        return scan.choose(50, gap, separators, stills).stream()
                .mapToInt(CutScenesDetector.Point::frame)
                .toArray();
    }

    private static void same(int[] actual, int... expected) {
        ok(
                Arrays.equals(actual, expected),
                Arrays.toString(actual) + " vs. " + Arrays.toString(expected));
    }

    private static CutScenesDetector frames(int n, IntBinaryOperator rgb) throws IOException {
        Timeline t = new Timeline("Test", 1920, 1080, 30);
        JSONObject c = t.add("video", "A", "content://test", 0, 0, n);
        int[] buf = new int[20 * 14];
        return CutScenesDetector.scan(
                c,
                t.fps,
                (sample, out) -> {
                    for (int i = 0; i < buf.length; i++) buf[i] = rgb.applyAsInt(sample, i);
                    out.set(buf, 20, 14);
                },
                () -> false,
                i -> {});
    }

    private static int scene(int sample) {
        if (sample < 30) return 0xc25227;
        if (sample < 69) return 0x135c8e;
        return 0xe4de96;
    }

    private static void clocks() throws IOException {
        for (boolean reverse : new boolean[] {true, false})
            for (CutVelocity ramp : CutVelocity.values()) {
                Timeline t = new Timeline("Reel", 1080, 1920, 60);
                JSONObject c = t.add("video", "Shots", "content://source", 0, 19, 85);
                t.add("audio", "Music", "content://audio", -1, 0, 170);
                put(c, "sourceFrames", 140);
                put(c, "in", 10);
                put(c, "reverse", reverse);
                ramp.apply(c, .79f);
                trim(c, start(c) + 4, end(c) - 5);
                int from = start(c), until = end(c);
                String before = t.data.toString();
                ArrayList<Integer> points = new ArrayList<>();
                int[] old = new int[until - from], prev = {-1}, pixels = new int[12];
                for (int f = from; f < until; f++) {
                    old[f - from] = source(c, f);
                    if (f > from && scene(old[f - from]) != scene(old[f - from - 1])) points.add(f);
                }
                int[] counter = {0};
                CutScenesDetector scan =
                        CutScenesDetector.scan(
                                c,
                                t.fps,
                                (sample, out) -> {
                                    ok(
                                            sample > prev[0],
                                            "decoder moved backwards or repeated a picture");
                                    prev[0] = sample;
                                    Arrays.fill(pixels, scene(sample));
                                    out.set(pixels, 3, 4);
                                },
                                () -> false,
                                n -> {
                                    ok(n > counter[0] && n <= len(c), "invalid progress");
                                    counter[0] = n;
                                });
                ok(
                        counter[0] == len(c) && before.equals(t.data.toString()),
                        "scan mutated clip or did not finish");
                int[] found = positions(scan, 1, false, false);
                same(found, points.stream().mapToInt(Integer::intValue).toArray());
                CutOps.slice(t, c, found, from);
                Timeline copy = new Timeline(t.data.toString());
                for (int f = from; f < until; f++) {
                    ok(
                            source(CutOps.under(copy, 0, f), f) == old[f - from],
                            "sample changed at scene boundary");
                    ok(len(CutOps.under(copy, -1, f)) == 170, "music edited");
                }
            }
    }

    public static void main(String[] args) throws IOException {
        clocks();
        // No split on a single white or colored impact, a smooth fade, or an unbroken hold.
        same(
                positions(
                        frames(90, (f, p) -> f == 20 ? 0xffffff : f == 57 ? 0x67a1b0 : 0xb43172),
                        2,
                        true,
                        false));
        same(positions(frames(90, (f, p) -> (32 + f * 2) * 0x010101), 2, false, false));
        same(positions(frames(40, (f, p) -> 0x517283), 2, true, true));
        // The same stripes slide across the frame by three cells during a whip.
        same(
                positions(
                        frames(
                                80,
                                (f, p) ->
                                        ((p % 20 + (f >= 40 ? 3 : 0)) % 20) % 2 == 1
                                                ? 0xaa227d
                                                : 0x249418),
                        3,
                        false,
                        false));
        CutScenesDetector padded = frames(60, (f, p) -> f < 25 ? 0xea962d : f < 31 ? 0 : 0x5a81ff);
        same(positions(padded, 4, false, false), 31);
        same(positions(padded, 4, true, false), 25, 31);
        CutScenesDetector hold =
                frames(60, (f, p) -> 0x333333 + (f < 20 ? f : f < 36 ? 20 : f - 15) * 0x030303);
        same(positions(hold, 5, false, true), 20, 36);
        same(positions(hold, 5, false, false));
        JSONObject c = obj("start", 0, "frames", 150, "sourceFrames", 150);
        int[] reads = {0};
        try {
            CutScenesDetector.scan(
                    c,
                    30,
                    (sample, out) -> {
                        reads[0]++;
                        out.set(new int[] {0}, 1, 1);
                    },
                    () -> reads[0] >= 7,
                    n -> {});
            throw new AssertionError("cancel ignored");
        } catch (CancellationException expected) {
            ok(reads[0] == 7, "read after cancellation");
        }
        System.out.println(
                "PASS Twixtor scene cuts · 20 retime/trim/reverse cases, source order,"
                        + " split/reload, flash, whip, fades, separators, holds and cancel");
    }
}
