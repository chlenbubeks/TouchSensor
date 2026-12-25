package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import org.json.*;

import java.util.*;

public final class EnvelopeCheck {
    static void near(double got, double expected, double tolerance) {
        ok(Math.abs(got - expected) < tolerance, "response " + got + " vs " + expected);
    }

    static void take() {
        PadTake recording = new PadTake(360, 550);
        recording.sample(360, 0, 1);
        recording.sample(410, 1, 0);
        recording.sample(561, .5f, .5f);
        for (AnimationCurve.Shape shape : AnimationCurve.Shape.values()) {
            for (int edge : new int[] {50, 359, 360, 425, 549, 550, 641}) {
                AnimationCurve base =
                        AnimationCurve.single(0, 0, shape)
                                .put(new AnimationCurve.Key(edge, .7f, shape))
                                .put(new AnimationCurve.Key(700, .92f, shape))
                                .put(new AnimationCurve.Key(900, 0, shape));
                AnimationCurve after = recording.splice(base, 0, 901, true);
                for (int i = 0; i <= 900; i++)
                    if (i < 360 || i >= 550)
                        near(after.sample(i, 0, 0), base.sample(i, 0, 0), .000005);
            }
        }
        for (String shape : MotionEase.KEYS) {
            JSONArray base =
                    new JSONArray()
                            .put(
                                    obj(
                                            "frame", 0, "value", 1, "shape", shape, "outTime", .32,
                                            "out", .2))
                            .put(obj("frame", 780, "value", .22, "inTime", .61, "in", .84));
            JSONArray after = recording.splice(base, .5f, 0, 800, true);
            for (int i = 0; i <= 800; i++)
                if (i < 360 || i >= 550) near(curve(after, i, 0), curve(base, i, 0), .000005);
        }
        PadTake longTake = new PadTake(0, 40000);
        for (int i = 0; i < 40000; i++) longTake.sample(i, .5f, i / 40000f);
        var flat = longTake.splice(new JSONArray(), .5f, 0, 40000, false);
        var line = longTake.splice(new JSONArray(), .5f, 1, 40000, false);
        ok(
                flat.length() == 2 && line.length() < 5,
                "linear reduction " + flat.length() + " " + line.length());
        for (int i = 0; i < 40000; i += 5) near(curve(line, i, 0), i / 40000f, .000002);
    }

    static void rates() {
        Timeline t = new Timeline("Ramp", 1920, 1080, 60);
        JSONObject c = t.add("video", "Camera", "content://input", 0, 0, 1500);
        put(c, "sourceFrames", 8000);
        JSONObject m = Retime.create(c),
                head = Retime.childKeys(m).optJSONObject(0),
                tail = Retime.childKeys(m).optJSONObject(1);
        put(head, "value", .25);
        put(tail, "value", 3.5);
        for (String shape : MotionEase.KEYS) {
            put(head, "shape", shape);
            Retime.dirty(c);
            Retime r = Retime.of(c);
            double reference = 0;
            for (int i = 0; i < 1500; i++) {
                near(r.offset(c, r.boundary(c, i)), i, 1.e-6);
                near(r.boundary(c, i), reference, .03);
                for (int s = 0; s < 64; s++)
                    reference +=
                            Retime.safe(curve(Retime.childKeys(m), i + (s + .5f) / 64f, 1)) / 64.;
            }
            int[] positions = new int[1500];
            for (int i = 0; i < 1500; i++) positions[i] = source(c, i);
            Retime.align(c, 111, 588);
            ok(source(c, 111) == 588, "anchor " + shape);
            Retime.reverse(c);
            Retime.align(c, 111, 3200);
            ok(source(c, 111) == 3200, "reverse anchor");
            Retime.reverse(c);
            put(m, "base", 0);
            Retime.dirty(c);
        }
        Timeline beat = new Timeline("Time", 1080, 1080, 30);
        BeatGrid.set(beat, 0, 120);
        BeatGrid.set(beat, 38, 170);
        BeatGrid grid = new BeatGrid(beat);
        ok(grid.nearest(37) == 38 && grid.nearest(33) == 30, "true nearest at early tempo change");
    }

    // Independent midpoint quadrature in parameter space. Include stalled X
    // tangents and both playback limits so clipped segments cannot drift.
    static void stress() {
        Random rand = new Random(7741);
        for (String shape : new String[] {"Bezier", "Elastic", "BackIn", "BackOut", "BackInOut"}) {
            for (int j = 0; j < 20; j++) {
                double p = j == 0 ? 1 : j == 1 ? 0 : rand.nextFloat();
                double q = j == 0 ? 0 : j == 1 ? 0 : 1. - rand.nextFloat();
                double a = (j & 1) == 0 ? 16 : .05f, b = (j & 1) == 0 ? .05f : 16;
                double left = (rand.nextFloat() - .5f) * 180f,
                        right = (rand.nextFloat() - .5f) * 180f;
                BoundedRate section =
                        new BoundedRate(
                                obj("outTime", p, "out", left),
                                obj("inTime", 1 - q, "in", right),
                                a,
                                b - a,
                                shape);
                double last = 0, sum = 0;
                int count = 32768;
                for (int i = 1; i <= count; i++) {
                    double mid = (i - .5) / count, u = i / (double) count, s = 1 - mid;
                    double val = a + (b - a) * ease(shape, (float) mid), x = u;
                    if (shape.equals("Bezier")) {
                        val =
                                s * s * s * a
                                        + 3 * s * s * mid * left
                                        + 3 * s * mid * mid * right
                                        + mid * mid * mid * b;
                        x = 3 * u * (1 - u) * (1 - u) * p + 3 * u * u * (1 - u) * q + u * u * u;
                    }
                    sum += Math.max(.05f, Math.min(16, val)) * (x - last);
                    if (i % 128 == 0) near(section.area(x), sum, .0000004);
                    last = x;
                }
            }
        }
        // A 16k-key synthetic scene used to reserve over 512 MiB of lookups.
        Timeline t = new Timeline("Dense speed", 1080, 1080, 60);
        JSONObject c = t.add("video", "Camera", "content://input", 0, 0, 500000000);
        JSONObject m = Retime.create(c);
        JSONArray keys = new JSONArray();
        for (int i = 0; i < Retime.MAX_KEYS; i++)
            keys.put(
                    obj("frame", 30000 * i, "value", (i & 1) == 0 ? .5f : 1.5f, "shape", "Bezier"));
        put(child(m, "curves"), "rate", keys);
        Retime r = Retime.of(c);
        int tail = 30000 * (Retime.MAX_KEYS - 1);
        near(r.boundary(c, tail), tail, .00001);
        near(r.offset(c, r.boundary(c, tail - 5234.5)), tail - 5234.5, .00001);
        System.out.println(
                "PASS clipped speed · 100 overshoots, weighted and stationary handles, 16384 keys");
    }

    public static void main(String[] args) {
        take();
        rates();
        stress();
        System.out.println(
                "PASS gesture punch · 6 graph and 26 timeline shapes, sparse 40k frames · 26 retime"
                    + " shapes and source anchors");
    }
}
