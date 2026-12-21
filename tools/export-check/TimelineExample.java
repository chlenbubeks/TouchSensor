package com.nodeframe.mobile;

import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Builds the bundled self-contained example. Optional second argument receives raw RGB for QA. */
public final class TimelineExample {
    static JSONObject keys(double a, double b, double c) {
        return obj("start", a, "mid", b, "end", c);
    }

    static JSONArray tween(int duration, double a, double b, double c) {
        return new JSONArray()
                .put(obj("frame", 0, "value", a, "shape", "Smooth"))
                .put(obj("frame", duration / 2, "value", b, "shape", "Smooth"))
                .put(obj("frame", duration - 1, "value", c));
    }

    static JSONObject scene(int i, int duration) {
        GraphDocument graph = new GraphDocument();
        GraphDocument.Node source = graph.add(IMAGE, 0, 260);
        source.uri = "clip:A";
        graph.renameNode(source.id, "ClipA");
        GraphDocument.Node ramp = graph.add(RAMP, 0, -80),
                flow = graph.add(NOISE, 0, 90),
                warp = graph.add(DISPLACE, 250, 0);
        GraphDocument.Node out = graph.add(OUTPUT, 760, 20), over = graph.add(COMPOSITE, 500, 30);
        graph.connect(ramp.id, warp.id, 0);
        graph.connect(flow.id, warp.id, 1);
        graph.connect(warp.id, over.id, 0);
        graph.connect(source.id, over.id, 1);
        graph.connect(over.id, out.id);
        graph.setOutput(out.id);
        graph.setPreview(out.id);
        int from = i == 0 ? 0x080d36 : i == 1 ? 0x2b0b40 : 0x041631;
        int to = i == 0 ? 0x3ff2ce : i == 1 ? 0xff984b : 0x93a9ff;
        ramp.setValue(0, i == 0 ? 0 : i == 1 ? 3 : 1);
        ramp.setValue(1, -52);
        ramp.setValue(2, i == 0 ? 5.4f : 4);
        ramp.setValue(4, 2);
        ramp.setValue(15, 1);
        for (int n = 0; n < 3; n++) {
            ramp.setValue(7 + n, (from >> (16 - 8 * n) & 255) / 255f);
            ramp.setValue(10 + n, (to >> (16 - 8 * n) & 255) / 255f);
        }
        flow.setValue(0, 2.45f);
        flow.setValue(2, .38f);
        flow.setValue(3, 3);
        flow.setValue(5, 1);
        flow.setValue(9, 1);
        flow.setValue(10, .31f);
        flow.setValue(12, 1);
        warp.setValue(3, 1);
        warp.setValue(0, .17f);
        warp.setValue(1, .32f);
        return obj(
                "name",
                "Flow",
                "graph",
                parse(graph.toJson()),
                "curves",
                obj(
                        ramp.id + ".3", tween(duration, 0, i == 1 ? -1.3 : .46, i == 2 ? 1.6 : -.3),
                        ramp.id + ".2", tween(duration, i == 0 ? 6 : 3, i == 1 ? 6 : 3.2, 5.5),
                        warp.id + ".1", tween(duration, .12, i == 1 ? .08 : .51, .18)));
    }

    public static Timeline sample() {
        Timeline t = new Timeline("Tidal Shift", 1280, 720, 30);
        for (int i = 0; i < 3; i++) {
            JSONObject c =
                    t.add("solid", new String[] {"Jade", "Ember", "Orbit"}[i], "", 0, i * 60, 60);
            put(c, "color", 0xff0e1115);
            put(c, "nodes", scene(i, 60));
            if (i > 0) {
                JSONObject tx = TimelineGraph.make(null, true);
                put(tx, "frames", i == 1 ? 18 : 24);
                put(c, "transition", tx);
            }
        }
        JSONObject adjust = t.add("adjust", "Contrast", "", 1, 20, 140);
        JSONObject level = TimelineGraph.make(LEVEL, false);
        put(level, "curves", obj("mix", tween(140, 0, 1, 0)));
        list(adjust, "fx").put(level);
        t.marker(60, "Ember", 0xffffa862);
        t.marker(120, "Orbit", 0xffafa2ff);
        return t;
    }

    public static Timeline signalBloom() {
        Timeline t = new Timeline("Signal Bloom", 1280, 720, 30);
        int[] looks = {13, 26, 18, 33, 24, 30, 31, 37, 15};
        int[] cuts = {7, 5, 2, 3, 0, 1, 6, 4};
        int length = 54;
        for (int i = 0; i < looks.length; i++) {
            int look = looks[i];
            JSONObject c = t.add("solid", TimelineLooks.EN[look], "", 0, i * length, length);
            put(c, "nodes", scene(i % 3, length));
            put(c, "color", 0xff090920);
            JSONObject fx = TimelineLooks.make(look, 0, length);
            if (i != 5) put(child(fx, "curves"), "mix", tween(length, .68, 1, .86));
            list(c, "fx").put(fx);
            if (i > 0) {
                int cut = cuts[i - 1];
                put(c, "transition", TimelineLooks.transition(cut, 17));
                t.marker(
                        i * length,
                        TimelineLooks.TRANS_EN[cut],
                        i % 2 == 0 ? 0xffffab7e : 0xff91cdff);
            }
        }
        return t;
    }

    // Each chapter is an independent stack that can also be saved as user presets.
    public static Timeline focusLab() {
        int n = 48;
        int[][] looks = {{53, 52}, {82, 51, 54}, {81, 70}, {68, 73}, {79, 72}, {61, 80, 77}};
        Timeline t = new Timeline("Focus Lab", 1280, 720, 30);
        String[] chapter = {"Magnifier", "Focus box", "Push in", "Recolor", "Handheld", "Impact"};
        for (int i = 0; i < looks.length; i++) {
            JSONObject clip = t.add("solid", chapter[i], "", 0, n * i, n);
            put(clip, "color", 0xff101222);
            put(clip, "nodes", scene(new int[] {0, 1, 1, 2, 0, 1}[i], n));
            for (int id : looks[i]) {
                JSONObject fx = TimelineLooks.make(id, 0, n);
                GraphDocument doc = GraphDocument.fromJson(fx.optString("graph"));
                GraphDocument.Node node =
                        doc.nodes().stream()
                                .filter(k -> k.type != IMAGE && k.type != OUTPUT)
                                .findFirst()
                                .get();
                String key = node.id + ".";
                JSONObject curves = child(fx, "curves");
                if (node.type == TOP_REGION) {
                    put(curves, key + 1, tween(n, .26, .56, .73));
                    put(curves, key + 2, tween(n, .47, .56, .36));
                    put(fx, key + 3, i == 0 ? .33 : .38);
                    put(fx, key + 4, i == 0 ? .585 : .39);
                    put(fx, key + 5, i == 0 ? 1 : .13);
                    if (id == 53) put(fx, key + 7, .36);
                    if (id == 54) put(fx, key + 7, .2);
                }
                if (id == 70) put(curves, key + 1, tween(n, .93, 0, .24));
                if (id == 68) put(curves, key + 3, tween(n, -136, 0, 106));
                if (id == 73) put(curves, key + 1, tween(n, .57, .74, .92));
                if (id == 72) put(curves, key + 4, tween(n, .06, .42, .89));
                list(clip, "fx").put(fx);
            }
            t.marker(i * n, chapter[i], i % 2 == 0 ? 0xff94dffd : 0xffff9a70);
        }
        return t;
    }

    public static void main(String[] args) throws Exception {
        Timeline t =
                args.length > 2 && "focus".equals(args[2])
                        ? focusLab()
                        : args.length > 2 && "signal".equals(args[2]) ? signalBloom() : sample();
        Files.writeString(Path.of(args[0]), t.data.toString(2));
        if (args.length < 2) return;
        Context ctx = new Context();
        try (TimelineRenderer r =
                        new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false);
                OutputStream out = new BufferedOutputStream(new FileOutputStream(args[1]))) {
            int w = 640, h = 360;
            int[] pix = new int[w * h];
            byte[] bytes = new byte[3 * w * h];
            for (int frame = 0; frame < t.duration(); frame++) {
                Bitmap image = r.render(t, frame, w, h);
                image.getPixels(pix, 0, w, 0, 0, w, h);
                for (int k = 0; k < pix.length; k++) {
                    bytes[k * 3] = (byte) (pix[k] >> 16);
                    bytes[k * 3 + 1] = (byte) (pix[k] >> 8);
                    bytes[k * 3 + 2] = (byte) pix[k];
                }
                out.write(bytes);
            }
        }
    }
}
