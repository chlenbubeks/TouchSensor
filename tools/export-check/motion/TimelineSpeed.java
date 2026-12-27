package com.nodeframe.mobile;

import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Random;

/**
 * Host only. Compare the short path with ordinary graph evaluation and the original curve sampler.
 */
public final class TimelineSpeed {
    private static final Context context = new Context();

    private static TimelineRenderer renderer() {
        return new TimelineRenderer(context, new TimelineAudio(context), true, () -> false);
    }

    private static int[] hits(int count) {
        int[] at = new int[count];
        for (int i = 0; i < count; i++) at[i] = i * 30 + 3;
        return at;
    }

    private static Timeline stack(int count, int n, float mix) {
        Timeline t = CutEditCheck.project();
        JSONObject c = t.add("solid", "Impact", "", 0, 0, n * 30);
        int[] strikes = hits(n);
        for (int i = 0; i < count; i++) {
            CutStyle style = CutStyle.ALL[(i * 7 + 3) % CutStyle.ALL.length];
            JSONObject fx = CutCue.make(style, c, strikes, 8, CutCue.Shape.HIT);
            put(fx, "mix", mix);
            c.optJSONArray("fx").put(fx);
        }
        return t;
    }

    /** Full graph path with the linear reference sampler, including non-default common settings. */
    private static Bitmap reference(JSONObject fx, Bitmap input, int at, float[] bands)
            throws Exception {
        String id = fx.optString("cutNode");
        JSONObject flat = parse(fx.toString());
        flat.remove("curves");
        flat.remove("bands");
        flat.remove("xyRoutes");
        GraphDocument graph = GraphDocument.fromJson(flat.optString("graph"));
        for (GraphDocument.Node node : graph.nodes()) {
            if (!node.id.equals(id)) continue;
            GraphDocument.Step step = new GraphDocument.Step(node);
            for (int i = 0; i < step.valueCount(); i++) {
                String key = id + "." + i;
                put(flat, key, value(fx, key, step.value(i), at, bands));
            }
        }
        try (TimelineGraph ordinary = new TimelineGraph(context, flat)) {
            Bitmap rendered = ordinary.render(input, null, 0, at, 30, bands, null);
            return MontagePixels.blend(
                    input,
                    rendered,
                    Montage.Transition.DISSOLVE,
                    clamp(value(fx, "mix", 1, at, bands)),
                    0);
        }
    }

    private static void compare() throws Exception {
        Bitmap chart = TimelineLookCheck.chart();
        Bitmap original = chart.copy(Bitmap.Config.ARGB_8888, true);
        float[] levels = {.64f, .47f, .36f};
        int comparisons = 0;
        try (TimelineRenderer r = renderer()) {
            for (int i = 0; i < CutStyle.ALL.length; i++) {
                Timeline t = stack(0, 7, .55f);
                JSONObject clip = t.clips.optJSONObject(0);
                JSONObject fx =
                        CutCue.make(
                                CutStyle.ALL[i], clip, hits(7), 13, CutCue.Shape.values()[i % 4]);
                String env = fx.optString("cutNode") + ".2";
                JSONArray curve = fx.optJSONObject("curves").optJSONArray(env);
                switch (i % 7) {
                    case 0 -> { // Manual, non-monotonic and duplicate keys use Timeline.around.
                        curve.put(obj("frame", 6, "shape", "Hold", "value", .05f));
                        curve.put(obj("frame", 6, "shape", "Smooth", "value", .625f));
                    }
                    case 1 -> put(child(fx, "bands"), env, obj("band", 1, "gain", .77f));
                    case 2 -> {
                        GraphDocument g = GraphDocument.fromJson(fx.optString("graph"));
                        for (GraphDocument.Node n : g.nodes())
                            if (n.type == OUTPUT) n.setCommon(5, .5f);
                        put(fx, "graph", parse(g.toJson()));
                    }
                    case 3 -> {
                        GraphDocument g = GraphDocument.fromJson(fx.optString("graph"));
                        for (GraphDocument.Node n : g.nodes())
                            if (n.type == TOP_IMPACT) n.setCommon(0, 1);
                        put(fx, "graph", parse(g.toJson()));
                    }
                    case 4 -> {
                        put(curve.optJSONObject(1), "shape", "Bezier");
                        put(curve.optJSONObject(1), "out", .2f);
                    }
                    case 5 -> put(fx, fx.optString("cutNode") + ".1", 0);
                    case 6 -> put(fx, "mix", .42f);
                }
                clip.optJSONArray("fx").put(fx);
                r.beginPicture(t);
                for (int at : new int[] {5, 32, 33, 173, 8, 3, 6, 0, 188, 7}) {
                    Bitmap expected = reference(fx, chart, at, levels);
                    Bitmap actual = r.frameStack(t, clip, chart, chart, at, levels, 1);
                    ok(expected.sameAs(actual), "FX mismatch at " + at + " for " + CutStyle.ALL[i]);
                    comparisons++;
                }
            }
        }
        ok(chart.sameAs(original), "mutated source");
        System.out.println(
                "PASS Impact fast path · "
                        + comparisons
                        + " reference comparisons, seeks, custom curves, bindings, bypass, opacity"
                        + " and mix");
    }

    private static void ownership() throws Exception {
        Timeline t = stack(0, 2, 1);
        JSONObject c = t.clips.optJSONObject(0);
        put(c, "color", 0xff683829);
        JSONObject overlay = obj("start", 0, "frames", 60);
        JSONArray layers = CutCombo.JUGG.build(overlay, new int[] {3, 33}, 30);
        CutCombo.overlay(t, 0, 60, layers);
        try (TimelineRenderer r = renderer()) {
            Bitmap active = r.render(t, 3, 120, 192);
            Bitmap original = active.copy(Bitmap.Config.ARGB_8888, true);
            active.eraseColor(0x12345678);
            ok(r.render(t, 3, 120, 192).sameAs(original), "leaked mutable output");
            Bitmap idle = r.render(t, 28, 120, 192);
            ok(idle.getPixel(15, 15) == 0xff683829, "dark fill regression");
            ok(!idle.hasAlpha(), "incorrect SDR alpha mode");
        }
        System.out.println(
                "PASS Timeline output ownership · adjustment layer, reuse after mutation and SDR"
                    + " fill");
    }

    /** Optional CPU benchmark. Run identically on the previous and current class path. */
    private static void benchmark(int size, int n, float mix, int w, int h, int count)
            throws Exception {
        Timeline t = stack(size, n, mix);
        JSONObject c = t.clips.optJSONObject(0);
        Bitmap src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        src.eraseColor(0xff6b23ce);
        int hash = 0;
        Random random = new Random(1);
        long[] elapsed = new long[count];
        try (TimelineRenderer r = renderer()) {
            r.beginPicture(t);
            for (int i = -12; i < count; i++) {
                int frame = 30 * random.nextInt(n) + 23;
                if (i == 0) Bitmap.reset();
                long now = System.nanoTime();
                Bitmap out = r.frameStack(t, c, src, src, frame, null, size);
                if (i >= 0) elapsed[i] = System.nanoTime() - now;
                hash += out.getPixel(0, 0);
            }
        }
        Arrays.sort(elapsed);
        System.out.printf(
                java.util.Locale.ROOT,
                "%d cards × %d beats, mix %.2f, %dx%d, %d idle frames, median %.4f ms, total %.3f"
                    + " ms, allocated %.1f MiB, hash %d%n",
                size,
                n,
                mix,
                w,
                h,
                count,
                elapsed[count / 2] / 1e6,
                Arrays.stream(elapsed).sum() / 1e6,
                Bitmap.allocBytes / 1048576.,
                hash);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 0 && args[0].equals("--bench")) {
            benchmark(6, 512, 1, 720, 1280, 120);
            benchmark(6, 128, .5f, 720, 1280, 40);
            benchmark(18, 128, 1, 720, 1280, 22);
            return;
        }
        compare();
        ownership();
    }
}
