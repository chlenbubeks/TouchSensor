package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.nio.file.*;
import java.util.*;

/** Regression fixtures for the 1.2 tools. No device, Android UI or encoder is involved. */
public final class TimelineEditCheck {
    static final Context context = new Context();
    static final Bitmap chart = TimelineLookCheck.chart();

    static Bitmap eval(JSONObject fx, Bitmap in, int frame, float[] bands) throws Exception {
        try (TimelineGraph graph = new TimelineGraph(context, fx)) {
            return graph.render(in, null, 0, frame, 30, bands, null);
        }
    }

    static void spatial() throws Exception {
        Bitmap input = chart.copy(Bitmap.Config.ARGB_8888, true);
        Bitmap vertical = Bitmap.createScaledBitmap(chart, 53, 97, true);
        Bitmap square = Bitmap.createScaledBitmap(chart, 63, 63, true);
        Bitmap dot = TimelineRenderer.blank(1, 1);
        dot.eraseColor(0x9f42a54e);
        Set<String> names = new HashSet<>(), ru = new HashSet<>();
        for (int i = 0; i < TimelineLooks.EN.length; i++) {
            ok(
                    names.add(TimelineLooks.EN[i]) && ru.add(TimelineLooks.RU[i]),
                    "duplicate label " + i);
            ok(!TimelineLooks.terms(i).isEmpty() && TimelineLooks.group(i) < 11, "category " + i);
        }
        try (TimelineRenderer r =
                new TimelineRenderer(context, new TimelineAudio(context), false, () -> false)) {
            for (int id = 48; id < 84; id++) {
                JSONObject fx = TimelineLooks.make(id, 6, 40);
                Bitmap a = eval(fx, chart, 19, null);
                Bitmap b = eval(parse(fx.toString()), chart, 19, null);
                ok(a.sameAs(b) && input.sameAs(chart), "serialization or input mutation " + id);
                for (Bitmap src : new Bitmap[] {vertical, square, dot}) {
                    Bitmap out = eval(fx, src, 6, null);
                    ok(
                            out.getWidth() == src.getWidth() && out.getHeight() == src.getHeight(),
                            "shape " + id);
                }
                put(fx, "off", true);
                ok(r.effect(fx, chart, null, 0, 19, 30, null) == chart, "off " + id);
                put(fx, "off", false);
                put(fx, "mix", 0);
                ok(r.effect(fx, chart, null, 0, 19, 30, null) == chart, "zero mix " + id);
                put(fx, "mix", .5);
                Bitmap mid = r.effect(fx, chart, null, 0, 19, 30, null);
                ok(!mid.sameAs(chart) && !mid.sameAs(a), "mix " + id);
            }
            Bitmap flat = TimelineRenderer.blank(90, 160);
            flat.eraseColor(0xff9a5c21);
            Bitmap fitted = r.fit(flat, 160, 90, true);
            ok(fitted.getPixel(0, 0) == 0, "fit");
            Bitmap fill = eval(TimelineLooks.make(73, 0, 30), fitted, 0, null);
            ok(
                    (fill.getPixel(0, 0) >>> 24) == 255 && fill.getPixel(80, 45) == 0xff9a5c21,
                    "portrait backdrop");
            Timeline video = new Timeline("Portrait", 160, 90, 30);
            JSONObject clip = video.add("video", "Vertical", "content://vertical", 0, 0, 10);
            JSONObject card = TimelineLooks.make(73, 0, 10);
            list(clip, "fx").put(put(card, "mix", .5));
            Bitmap cover = r.fit(flat, 160, 90, false);
            Bitmap mixed = r.frameStack(video, clip, flat, cover, 0, null, 1);
            ok(
                    mixed.sameAs(
                            MontagePixels.blend(cover, fill, Montage.Transition.DISSOLVE, .5f, 0)),
                    "mixed card vs original fill");
            Bitmap pip = eval(TimelineLooks.make(76, 0, 30), fitted, 0, null);
            ok(
                    pip.getPixel(0, 0) == 0 && (pip.getPixel(140, 67) >>> 24) > 0,
                    "inset retains transparency");
        }
        for (int id : new int[] {48, 49, 50, 52, 54}) {
            Bitmap region = eval(TimelineLooks.make(id, 0, 30), chart, 1, null);
            ok(region.getPixel(2, 2) == chart.getPixel(2, 2), "region leaks " + id);
            if (id == 50) ok(region.getPixel(72, 42) == 0xff000000, "solid cover");
        }
        Bitmap alpha = TimelineRenderer.blank(39, 37);
        alpha.eraseColor(0x939922bb);
        for (int i = 56; i <= 68; i++)
            ok(
                    (eval(TimelineLooks.make(i, 0, 9), alpha, 1, null).getPixel(8, 8) >>> 24)
                            == 0x93,
                    "alpha " + i);
        Bitmap shade = eval(TimelineLooks.make(78, 0, 30), chart, 1, null);
        ok(
                shade.getPixel(70, 0) == chart.getPixel(70, 0)
                        && shade.getPixel(70, 83) != chart.getPixel(70, 83),
                "caption shade");
        Bitmap noisy = TimelineRenderer.blank(20, 20);
        noisy.eraseColor(0xff7c7c7c);
        noisy.setPixel(10, 10, 0xff898989);
        int clean = eval(TimelineLooks.make(64, 0, 30), noisy, 0, null).getPixel(10, 10) & 255;
        ok(clean >= 124 && clean < 137, "luma denoise");
    }

    static void animation() throws Exception {
        JSONObject bass = TimelineLooks.make(83, 0, 60);
        ok(
                !eval(bass, chart, 0, new float[] {1, 0, 0})
                        .sameAs(eval(bass, chart, 0, new float[] {0, 1, 1})),
                "bass input");
        for (int id = 79; id <= 82; id++) {
            JSONObject spec = TimelineLooks.make(id, 13, 44);
            try (TimelineGraph graph = new TimelineGraph(context, spec)) {
                Bitmap a = graph.render(chart, null, 0, 13, 30, null, null);
                Bitmap b = graph.render(chart, null, 0, 48, 30, null, null);
                ok(
                        !a.sameAs(b) && a.sameAs(graph.render(chart, null, 0, 13, 30, null, null)),
                        "seek " + id);
                for (int pixel : TopRaster.pixels(b)) ok((pixel >>> 24) == 255, "black edge " + id);
            }
        }
        JSONObject owner = obj();
        writeValue(owner, "node.1", 2, .2f, true);
        writeValue(owner, "node.1", 8, .9f, true);
        writeValue(owner, "node.1", 2, .45f, false);
        ok(value(owner, "node.1", 0, 2, null) == .45f, "slider overwrites key");
        JSONArray path = new JSONArray();
        for (int i = 3; i < 7; i++)
            path.put(obj("frame", i, "points", new JSONArray().put(.1 * i).put(.7)));
        TimelineTracker.applyRegion(owner, "node", path);
        ok(
                value(owner, "node.1", 0, 2, null) == .45f
                        && value(owner, "node.1", 0, 8, null) == .9f,
                "merge keeps surrounding keys");
        ok(
                value(owner, "node.1", 0, 5, null) == .5f
                        && value(owner, "node.2", 0, 5, null) == .7f,
                "track coordinates");
        JSONObject original = TimelineLooks.make(81, 30, 41);
        JSONObject preset = TimelineLooks.capture(original, obj("timeOffset", 40, "frames", 21));
        JSONObject pasted = TimelineLooks.paste(preset, 8, 90);
        ok(
                eval(original, chart, 40, null).sameAs(eval(pasted, chart, 8, null)),
                "trimmed preset start");
        ok(
                eval(original, chart, 60, null).sameAs(eval(pasted, chart, 97, null)),
                "trimmed preset end");
        ok(
                eval(original, chart, 40, null)
                        .sameAs(eval(TimelineLooks.paste(preset, 15, 1), chart, 15, null)),
                "still preset");
        Timeline t = new Timeline("stack", 100, 100, 30);
        JSONObject c = t.add("solid", "A", "", 0, 0, 50);
        JSONObject card = TimelineLooks.make(73, 0, 50);
        list(c, "fx").put(card);
        ok(TimelineRenderer.contain(c, 0, null), "fit request");
        put(card, "off", true);
        ok(!TimelineRenderer.contain(c, 0, null) && !c.optBoolean("fit"), "restore fit mode");
        put(c, "nodes", TimelineExample.scene(0, 50));
        list(c, "fx").put(TimelineLooks.make(82, 0, 50));
        try (TimelineRenderer r =
                new TimelineRenderer(context, new TimelineAudio(context), false, () -> false)) {
            Bitmap a = r.render(t, 31, 96, 54);
            t.split(c, 22);
            Bitmap b = r.render(new Timeline(t.data.toString()), 31, 96, 54);
            ok(a.sameAs(b), "pan phase after split and reload");
        }
    }

    public static void main(String[] args) throws Exception {
        spatial();
        animation();
        Timeline sample =
                new Timeline(
                        Files.readString(Path.of("../../examples/focus-lab.touchsensor.json")));
        ok(sample.duration() == 288 && sample.clips.length() == 6, "demo");
        TimelineCheck.exportFrames(sample);
        Timeline task = new Timeline("Edit library", 96, 54, 30);
        for (int i = 0; i < 36; i++) {
            JSONObject c = task.add("solid", "Check " + i, "", 0, i * 3, 3);
            put(c, "nodes", TimelineExample.scene(i % 3, 3));
            list(c, "fx").put(TimelineLooks.make(i + 48, 0, 3));
        }
        TimelineCheck.exportFrames(task);
        System.out.println(
                "PASS Editing · 36 effects, alpha, fit/crop, split, tracking keys, seeks, bass and"
                    + " mix");
    }
}
