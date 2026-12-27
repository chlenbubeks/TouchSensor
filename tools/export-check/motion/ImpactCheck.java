package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.util.*;

public final class ImpactCheck {
    static void punches() throws Exception {
        Timeline t = CutEditCheck.project();
        JSONObject c = CutEditCheck.video(t, 12, 100);
        for (CutCue.Shape shape : CutCue.Shape.values()) {
            JSONObject fx = CutCue.make(CutStyle.PUNCH, c, new int[] {20, 21, 28, 47}, 8, shape);
            String key = fx.optString("cutNode") + ".2";
            int offset = c.optInt("timeOffset");
            for (int i = start(c); i < end(c); i++) {
                float level = value(fx, key, 1, local(c, i) + offset, null);
                boolean on = i >= 20 && i < 36 || i >= 47 && i < 55;
                ok(
                        level >= 0 && level <= 1 && (on || level == 0),
                        "envelope bleed " + shape + " " + i);
                if (i == 20 || i == 21 || i == 28 || i == 47)
                    ok(level > 0, "dropped hit " + shape + " " + i);
            }
            ok(CutCue.closest(fx, c, 29) == 28, "nearest pulse");
            JSONObject copy = TimelineLooks.paste(TimelineLooks.capture(fx, c), 94, 199);
            ok(
                    CutCue.clocks(copy)[0] == 110 && copy.optInt("cutFrames") == 15,
                    "preset timing " + copy.optJSONArray("cutHits"));
        }
        System.out.println("PASS Impact timings · adjacent hits, exact silence, rescale on copy");
    }

    static void sample(String out) throws Exception {
        Context ctx = new Context();
        Bitmap chart = TimelineLookCheck.chart();
        Bitmap saved = chart.copy(Bitmap.Config.ARGB_8888, true);
        Timeline t = CutEditCheck.project();
        JSONObject clip = CutEditCheck.video(t, 17, 150);
        Set<Integer> distinct = new HashSet<>();
        for (CutStyle style : CutStyle.ALL) {
            JSONObject fx = CutCue.make(style, clip, new int[] {30, 62}, 15, CutCue.Shape.HIT);
            ok(CutCue.editable(fx) && CutCue.style(fx) == style, "style " + style);
            try (TimelineGraph graph = new TimelineGraph(ctx, parse(fx.toString()))) {
                Bitmap rendered = graph.render(chart, null, 0, 20, 30, null, null);
                ok(!rendered.sameAs(chart), "invisible " + style);
                ok(distinct.add(MotionCheck.hash(rendered)), "duplicate " + style);
                ok(
                        chart.sameAs(graph.render(chart, null, 0, 19, 30, null, null)),
                        "before " + style);
                ok(
                        chart.sameAs(graph.render(chart, null, 0, 35, 30, null, null)),
                        "after " + style);
                ok(
                        rendered.sameAs(graph.render(chart, null, 0, 52, 30, null, null)),
                        "pulse clock " + style);
                ok(
                        rendered.sameAs(graph.render(chart, null, 0, 20, 30, null, null)),
                        "repeat " + style);
                if (out != null)
                    MotionCheck.save(
                            rendered,
                            out
                                    + "/"
                                    + String.format("%02d", style.ordinal())
                                    + "-"
                                    + style
                                    + ".png");
                for (int[] wh : new int[][] {{90, 160}, {64, 64}, {2, 2}, {112, 1}, {1, 96}}) {
                    Bitmap color = TimelineRenderer.blank(wh[0], wh[1]);
                    color.eraseColor(0x7149a7db);
                    Bitmap output = graph.render(color, null, 0, 22, 30, null, null);
                    ok(output.getWidth() == wh[0] && output.getHeight() == wh[1], "bounds");
                    for (int p : TopRaster.pixels(output)) ok(p >>> 24 == 0x71, "alpha " + style);
                }
            }
        }
        ok(chart.sameAs(saved), "mutated input");
        System.out.println(
                "PASS Impact FX · "
                        + distinct.size()
                        + " distinct graphs, alpha, degenerate dimensions, seeks and timing");
    }

    static void frames() throws Exception {
        Context ctx = new Context();
        Timeline t = CutEditCheck.project();
        JSONObject c = t.add("solid", "Surface", "", 0, 0, 42);
        put(c, "color", 0xff22437f);
        c.optJSONArray("fx")
                .put(CutCue.make(CutStyle.LIGHT, c, new int[] {8, 27}, 9, CutCue.Shape.HIT));
        int[] hashes = new int[t.duration()];
        try (TimelineRenderer r =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false)) {
            for (int i = 0; i < hashes.length; i++)
                hashes[i] = MotionCheck.hash(r.render(t, i, 180, 320));
        }
        ok(hashes[0] != hashes[8] && hashes[8] == hashes[27], "monitor hits");
        CutOps.slice(t, c, new int[] {10, 20, 30}, 14);
        Timeline split = new Timeline(t.data.toString());
        try (TimelineRenderer export =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false)) {
            for (int i = hashes.length - 1; i >= 0; i--)
                ok(
                        hashes[i] == MotionCheck.hash(export.render(split, i, 180, 320)),
                        "export split frame " + i);
        }
        System.out.println("PASS Cut Edit preview/export equality across 3 cuts in a live effect");
    }

    static void crop() throws Exception {
        Context ctx = new Context();
        Bitmap chart = TimelineRenderer.blank(120, 40);
        int[] pixels = new int[120 * 40];
        for (int i = 0; i < pixels.length; i++)
            pixels[i] = new int[] {0xffa52f40, 0xff38aa71, 0xff367aca}[(i % 120) / 40];
        chart.setPixels(pixels, 0, 120, 0, 0, 120, 40);
        Timeline t = CutEditCheck.project();
        JSONObject c = CutEditCheck.video(t, 11, 45);
        int offset = c.optInt("timeOffset");
        for (int j = 0; j <= 2; j++) writeValue(c, "cropX", offset + j * 16, j * .5f, true);
        int[] expected = new int[45];
        try (TimelineRenderer r =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false)) {
            for (int i = 0; i < 45; i++) {
                Bitmap shot = r.frameFit(c, chart, 40, 40, offset + i, null);
                if (i % 16 == 0)
                    ok(shot.getPixel(20, 20) == pixels[20 + 40 * i / 16], "crop anchor " + i);
                int[] rgb = TopRaster.pixels(shot);
                for (int p : rgb) ok((p >>> 24) == 255, "frame border");
                expected[i] = Arrays.hashCode(rgb);
            }
            ok(
                    r.fit(chart, 40, 40, true, .25f, .37f).sameAs(r.fit(chart, 40, 40, true)),
                    "fit shifted");
            ok(
                    !r.fit(chart, 40, 40, false, 0, .5f)
                            .sameAs(r.fit(chart, 40, 40, false, 1, .5f)),
                    "fill unresponsive");
        }
        CutOps.slice(t, c, new int[] {20, 26, 43}, 36);
        Timeline save = new Timeline(t.data.toString());
        try (TimelineRenderer r =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false)) {
            for (int i = 44; i >= 0; i--) {
                JSONObject part = CutOps.under(save, 0, 11 + i);
                Bitmap result = r.frameFit(part, chart, 40, 40, CutCue.clock(part, 11 + i), null);
                ok(
                        Arrays.hashCode(TopRaster.pixels(result)) == expected[i],
                        "crop after split " + i);
            }
        }
        System.out.println(
                "PASS Animated Fill · left, center and right, opaque borders, 45 frames across"
                        + " cuts");
    }

    static void paste() {
        Timeline t = CutEditCheck.project();
        JSONObject shot = CutEditCheck.video(t, 0, 30);
        JSONObject effect = CutCue.make(CutStyle.LIGHT, shot, new int[] {9}, 1, CutCue.Shape.HIT);
        String env = effect.optString("cutNode") + ".2";
        JSONObject shortCopy = TimelineLooks.paste(TimelineLooks.capture(effect, shot), 0, 5);
        for (int f = 0; f < 5; f++)
            ok(
                    value(shortCopy, env, 0, f, null) == (f == 1 ? 1 : 0),
                    "one-frame attack lost in paste");
        writeValue(effect, env, shot.optInt("timeOffset") + 15, .35f, true);
        JSONObject longCopy = TimelineLooks.paste(TimelineLooks.capture(effect, shot), 0, 59);
        ok(
                Math.abs(value(longCopy, env, 0, 30, null) - .35f) < .0001f,
                "manual curve was replaced");
        System.out.println("PASS Paste · compressed one-frame impacts and manual timing edits");
    }

    static void combos() throws Exception {
        Context ctx = new Context();
        Bitmap chart = TimelineLookCheck.chart();
        Set<Integer> hashes = new HashSet<>();
        for (CutCombo combo : CutCombo.ALL) {
            Timeline t = CutEditCheck.project();
            JSONObject c = CutEditCheck.video(t, 0, 60);
            JSONArray all = combo.build(c, new int[] {10, 43}, 30);
            CutCombo.attach(c, all);
            Timeline snapshot = new Timeline(t.data.toString());
            JSONObject clip = snapshot.clips.optJSONObject(0);
            try (TimelineRenderer r =
                    new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false)) {
                for (int at : new int[] {10, 43, 0, 42}) {
                    Bitmap result =
                            r.frameStack(
                                    snapshot,
                                    clip,
                                    chart,
                                    chart,
                                    CutCue.clock(clip, at),
                                    null,
                                    all.length());
                    if (at == 10)
                        ok(
                                hashes.add(MotionCheck.hash(result)) && !result.sameAs(chart),
                                "invisible combo " + combo);
                    if (at == 43)
                        ok(hashes.contains(MotionCheck.hash(result)), "lost combo " + combo);
                    if (at == 0 || at == 42) ok(chart.sameAs(result), "tail bleed " + combo);
                }
            }
        }
        Timeline t = CutEditCheck.project();
        JSONObject a = t.add("solid", "Warm", "", 0, 0, 30);
        JSONObject b = t.add("solid", "Cool", "", 0, 30, 30);
        put(a, "color", 0xff994616);
        put(b, "color", 0xff336699);
        String original = t.clips.toString();
        JSONObject span = obj("start", 12, "frames", 34);
        JSONArray layers = CutCombo.SHUTTER.build(span, new int[] {15, 40}, 30);
        JSONObject fx = CutCombo.overlay(t, 12, 46, layers);
        ok(track(fx) == 1 && t.duration() == 60 && t.video() == 2, "adjustment scope");
        ok(original.equals(new JSONArray().put(a).put(b).toString()), "altered shots");
        put(t.data, "videoTracks", 3);
        JSONObject above = t.add("solid", "Upper", "", 2, 12, 34);
        put(above, "color", 0xff00bb11);
        Timeline snapshot = new Timeline(t.data.toString());
        JSONObject active = snapshot.byId(fx.optString("id"));
        try (TimelineRenderer r =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false)) {
            for (int frame : new int[] {15, 40, 13}) {
                Bitmap lower = r.effectInput(snapshot, active, frame, -1, 180, 320);
                Bitmap stage = r.effectInput(snapshot, active, frame, 1, 180, 320);
                Bitmap full = r.render(snapshot, frame, 180, 320);
                ok(
                        lower.getPixel(90, 160) == (frame < 30 ? 0xff994616 : 0xff336699),
                        "adjustment input");
                ok((!stage.sameAs(lower)) == (frame != 13), "intermediate effect");
                ok(full.getPixel(90, 160) == 0xff00bb11, "overlapping layer changed");
            }
        }
        System.out.println(
                "PASS "
                        + hashes.size()
                        + " distinct Cut Edit combos, isolated FX stack and A–B adjustment layer");
    }

    private static Bitmap run(GraphDocument.Node effect, Bitmap input) {
        return TopEdit.apply(input, new GraphDocument.Step(effect), 0);
    }

    private static void responds(
            GraphDocument.Node effect,
            Bitmap source,
            Bitmap base,
            int index,
            float test,
            CutStyle style) {
        float old = effect.value(index);
        effect.setValue(index, test);
        ok(!base.sameAs(run(effect, source)), "inert slider " + style + "/" + index);
        effect.setValue(index, old);
    }

    static void controls() {
        ok(
                CutStyle.BARS.ordinal() == 23
                        && CutStyle.KICK.ordinal() == 24
                        && CutStyle.DRAG.ordinal() == 30
                        && CutStyle.SORT.ordinal() == 36,
                "serialized Impact FX indices");
        ok(CutStyle.ALL.length == 42 && CutCombo.ALL.length == 19, "Cut Edit catalog");
        Bitmap chart = TimelineLookCheck.chart();
        Bitmap matte = chart.copy(Bitmap.Config.ARGB_8888, true);
        Bitmap hidden = chart.copy(Bitmap.Config.ARGB_8888, true);
        for (int x = 33; x < 82; x++) {
            for (int y = 8; y < 72; y++) {
                matte.setPixel(x, y, 0x00000000);
                hidden.setPixel(x, y, 0x00ffffff);
            }
        }
        for (CutStyle style : CutStyle.ALL) {
            if (style.ordinal() < 24) continue;
            GraphDocument.Node fx = new GraphDocument().add(GraphDocument.Type.TOP_IMPACT, 0, 0);
            fx.setValue(0, style.ordinal());
            fx.setValue(1, style.strength);
            fx.setValue(6, style.angle);
            Bitmap first = run(fx, chart);
            ok(!chart.sameAs(first), "invisible attack " + style);
            fx.setValue(3, .19f);
            ok(!first.sameAs(run(fx, chart)), "static phase " + style);
            // Axis-aligned bands respond only to the perpendicular coordinate.
            if (style == CutStyle.SLITS || style == CutStyle.SCAN) fx.setValue(6, 43);
            Bitmap mid = run(fx, chart);
            responds(fx, chart, mid, 7, 2.67f, style);
            if (style.directed()) responds(fx, chart, mid, 6, -61, style);
            if (style.hasCenter()) {
                responds(fx, chart, mid, 4, .11f, style);
                responds(fx, chart, mid, 5, .82f, style);
            }
            if (style.seeded()) responds(fx, chart, mid, 8, 217, style);
            if (style.tinted()) responds(fx, chart, mid, 9, .18f, style);
            int[] a = TopRaster.pixels(run(fx, matte)), b = TopRaster.pixels(run(fx, hidden));
            for (int i = 0; i < a.length; i++) {
                if (a[i] != b[i] && ((a[i] | b[i]) >>> 24) != 0)
                    throw new AssertionError(style + " hidden RGB at " + i);
            }
            fx.setValue(1, 0);
            ok(chart.sameAs(run(fx, chart)), "zero strength " + style);
        }
        System.out.println(
                "PASS Shake, Jerk & Drag and Digital · 18 first-frame hits, phase, sliders and"
                    + " transparent edges");
    }

    static void dragDirections() {
        GraphDocument.Node fx = new GraphDocument().add(GraphDocument.Type.TOP_IMPACT, 0, 0);
        fx.setValue(0, CutStyle.DRAG.ordinal());
        fx.setValue(1, 1);
        fx.setValue(7, 3);
        for (int w : new int[] {37, 61}) {
            int h = 98 - w;
            Bitmap matte = TimelineRenderer.blank(w, h);
            matte.setPixel(w / 2, h / 2, 0xffff8855);
            for (int angle = -180; angle < 180; angle += 5) {
                fx.setValue(6, angle);
                int[] data = TopRaster.pixels(run(fx, matte));
                double rad = Math.toRadians(angle);
                double dx = Math.cos(rad), dy = Math.sin(rad);
                int count = 0;
                for (int i = 0; i < data.length; i++) {
                    if ((data[i] >>> 24) == 0) continue;
                    int x = i % w - w / 2, y = i / w - h / 2;
                    ok(
                            x * dx + y * dy >= -.001 && Math.abs(x * dy - y * dx) <= 1.01,
                            "drag angle " + angle);
                    ok((data[i] & 0xffffff) == 0xff8855, "color leak " + angle);
                    count++;
                }
                ok(count > 9, "short drag " + angle);
            }
        }
        System.out.println(
                "PASS Drag blur · 144 angles and aspect ratios, direction, alpha-weighted smear");
    }

    public static void main(String[] args) throws Exception {
        controls();
        dragDirections();
        paste();
        combos();
        crop();
        punches();
        sample(args.length == 0 ? null : args[0]);
        frames();
    }
}
