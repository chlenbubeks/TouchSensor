package com.nodeframe.mobile;

import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Render the projects included on Home through the app's project readers and renderers. */
public final class Studio16Examples {
    private static DeliveryPlan load(String example) throws Exception {
        String src = Files.readString(Path.of("../../examples/" + example + ".touchsensor.json"));
        return plan(src, example);
    }

    static DeliveryPlan plan(String src, String example) throws Exception {
        if (src.contains("\"TouchSensorProject\"")) {
            TextProject read = TextProject.read(src);
            GraphDocument g = read.document;
            return new DeliveryPlan(
                    DeliveryPlan.Mode.RECOVERABLE,
                    read.name,
                    read.settings,
                    ExportSettings.DEFAULT,
                    null,
                    g.toJson(),
                    g.outputId(),
                    111);
        }
        Timeline t = new Timeline(src);
        return new DeliveryPlan(
                DeliveryPlan.Mode.RECOVERABLE,
                example,
                t.settings(),
                ExportSettings.DEFAULT,
                null,
                t.data.toString(),
                null,
                111);
    }

    static void render(String name, int width, String dest, int[] picks) throws Exception {
        Context ctx = new Context();
        DeliveryPlan scene;
        if (name.equals("gyro-knot")) {
            var portable = KnotExample.load();
            ctx = portable.ctx();
            scene = plan(portable.project(), name);
        } else scene = load(name);
        DeliveryPlan p = DeliveryPlan.read(scene.json());
        int height = width * p.project.height / p.project.width;
        if (p.program != null) ok(p.program.animated, "static graph");
        int fps = p.project.frameRate;
        byte[] frame = new byte[width * height * 3];
        Map<Integer, Integer> hashes = new HashMap<>();
        try (TopProgram.Session graph = new TopProgram.Session(ctx, true, null, true);
                TimelineRenderer cut =
                        new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false);
                OutputStream rgb =
                        dest != null && picks == null
                                ? new BufferedOutputStream(new FileOutputStream(dest))
                                : null) {
            for (int idx = 0; idx < (picks == null ? p.frames : picks.length); idx++) {
                int at = picks == null ? idx : picks[idx];
                Bitmap bmp =
                        p.program == null
                                ? cut.render(p.cut, at, width, height)
                                : graph.render(p.program, width, height, at * 1000L / fps, at, fps);
                int[] pixels = TopRaster.pixels(bmp);
                int hash = Arrays.hashCode(pixels);
                if (hashes.containsKey(at)) ok(hashes.get(at) == hash, "seek " + name + " " + at);
                hashes.put(at, hash);
                if (rgb != null) {
                    int m = 0;
                    for (int px : pixels) {
                        frame[m++] = (byte) (px >> 16);
                        frame[m++] = (byte) (px >> 8);
                        frame[m++] = (byte) px;
                    }
                    rgb.write(frame);
                } else if (dest != null) MotionCheck.save(bmp, dest + "-" + at + ".png");
                if (p.program == null) bmp.recycle();
            }
        }
        if (hashes.size() >= 3)
            ok(new HashSet<>(hashes.values()).size() >= 3, "static output " + name);
        System.out.println(
                "PASS "
                        + name
                        + " · "
                        + width
                        + "x"
                        + height
                        + " · "
                        + hashes.size()
                        + " frames · "
                        + fps
                        + " fps");
    }

    static void overlay() throws Exception {
        var fx = TimelineGraph.make(null, false);
        GraphDocument g = GraphDocument.fromJson(fx.optString("graph"));
        var source = g.find(g.find(g.outputId()).inputId);
        var view = TimelineGraph.tableOverlay(g, source);
        var table = g.add(MATH_TABLE, 0, -174);
        table.text = "Label,Height\nNORTH,1300\nRIDGE,1450\n";
        table.setValue(1, 5);
        var clock = g.add(MATH_TIMELINE, 0, -348);
        ok(g.connect(table.id, view.id), "share a table");
        ok(g.setBinding(view.id, 13, "0.18 + " + clock.name() + ".seconds * 0.1"), "clip clock");
        var blend = g.find(g.find(g.outputId()).inputId);
        ok(
                blend.type == COMPOSITE
                        && view.id.equals(blend.input(0))
                        && source.id.equals(blend.input(1)),
                "correct over order");
        put(fx, "graph", parse(g.toJson()));
        Bitmap input = TimelineRenderer.blank(640, 360);
        input.eraseColor(0xff314129);
        try (var session = new TimelineGraph(new Context(), fx)) {
            Bitmap a = session.render(input, null, 0, 0, 30, null, null);
            Bitmap b = session.render(input, null, 0, 6, 30, null, null);
            ok(a.getPixel(0, 0) == 0xff314129, "video retained");
            ok(!a.sameAs(input) && !b.sameAs(input) && !a.sameAs(b), "column and time");
            ok(
                    a.sameAs(session.render(input, null, 0, 0, 30, null, null)),
                    "seek after row change");
        }
        System.out.println(
                "PASS insert Data View over clip · Composite order, shared CSV, local clock, seek");
    }

    static void punch() throws Exception {
        DeliveryPlan p = load("phase-array");
        GraphDocument g = p.graph;
        var pad = g.find("pad");
        ok(g.canRecordPad(pad), "short-form XY expression");
        int[] bar = PadTake.measure(67, 0, pad.value(2), p.project.frameRate, 0, p.frames);
        ok(Arrays.equals(bar, new int[] {60, 120}), "wrong bar");
        PadTake take = new PadTake(bar[0], bar[1]);
        for (int i = 60; i < 120; i++) take.sample(i, (i - 60) / 60f, 1f - (i - 60) / 60f);
        for (int axis = 0; axis < 2; axis++) {
            var anim = g.boundAnimation(pad, axis);
            AnimationCurve before = anim.curve(), after = take.splice(before, axis, p.frames, true);
            for (int f = 0; f < p.frames; f++) {
                float target =
                        f < 60 || f >= 120
                                ? before.sample(f, 0, 0)
                                : axis == 0 ? (f - 60) / 60f : 1f - (f - 60) / 60f;
                ok(Math.abs(target - after.sample(f, 0, 0)) < .000005, "outside bar " + f);
            }
            anim.setCurve(after);
        }
        GraphDocument copy =
                TextProject.read(TextProject.write("Record", pad.id, g, p.project)).document;
        ok(copy.canRecordPad(copy.find("pad")), "second take");
        g.setBinding(pad.id, 1, "PathX.chan1");
        ok(!g.canRecordPad(pad), "shared axes overwritten");
        g.setBinding(pad.id, 1, "0.25 + PathY.chan1");
        ok(!g.canRecordPad(pad), "expression overwritten");
        g.setBinding(pad.id, 1, "op('PathY')['chan1']");
        ok(g.canRecordPad(pad), "long form");
        pad.setBindingGain(1, 2);
        ok(!g.canRecordPad(pad), "scaled expression overwritten");
    }

    /** Produce an actual straight-alpha export. Reopen every frame independently. */
    private static void sequence(Path file) throws Exception {
        DeliveryPlan base = load("ridge-line");
        DeliveryPlan plan =
                new DeliveryPlan(
                        DeliveryPlan.Mode.PNG,
                        base.title,
                        base.project,
                        base.options,
                        null,
                        base.source,
                        base.target,
                        111);
        Context ctx = new Context();
        try (DeliveryFrames frames =
                        new DeliveryFrames(ctx, plan, 0, new TimelineAudio(ctx), () -> false);
                OutputStream out = Files.newOutputStream(file)) {
            PngSequence.write(
                    out, plan, frames::owned, new ExportProgress(plan.frames), () -> false);
        }
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file.toFile())) {
            ok(zip.size() == plan.frames + 1, "PNG count");
            org.json.JSONObject meta;
            try (InputStream in = zip.getInputStream(zip.getEntry("sequence.json"))) {
                meta =
                        new org.json.JSONObject(
                                new String(
                                        in.readAllBytes(),
                                        java.nio.charset.StandardCharsets.UTF_8));
            }
            ok(
                    meta.getString("alpha").equals("straight")
                            && meta.getInt("fps") == plan.project.frameRate,
                    "alpha and clock");
            int visible = 0;
            for (int i = 1; i <= plan.frames; i++) {
                String name = String.format(Locale.ROOT, meta.getString("pattern"), i);
                try (InputStream in = zip.getInputStream(zip.getEntry(name))) {
                    var image = javax.imageio.ImageIO.read(in);
                    int w = image.getWidth(), h = image.getHeight();
                    ok(image.getColorModel().hasAlpha() && w == 1280 && h == 720, "frame " + i);
                    int edge = 0, solid = 0, clear = 0;
                    for (int px : image.getRGB(0, 0, w, h, null, 0, w)) {
                        int a = px >>> 24;
                        if (a == 0) clear++;
                        else if (a == 255) solid++;
                        else edge++;
                    }
                    ok(clear > w * h * 0.84, "must overlay " + i);
                    if (i == 1 || i == plan.frames) ok(clear == w * h, "must start and end clear");
                    if (i >= 23 && i <= 158) ok(solid > 2400 && edge > 110000, "title frame " + i);
                    if (edge + solid > 0) visible++;
                }
            }
            ok(visible > 165, "short title");
            System.out.println(
                    "PASS RGBA · "
                            + plan.frames
                            + " independently decoded PNGs · "
                            + visible
                            + " visible frames");
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("--png")) {
            sequence(Path.of(args[1]));
            return;
        }
        if (args.length > 0) {
            int[] positions =
                    args.length > 3
                            ? Arrays.stream(args).skip(3).mapToInt(Integer::parseInt).toArray()
                            : null;
            render(args[0], Integer.parseInt(args[1]), args[2], positions);
            return;
        }
        overlay();
        punch();
        render("gyro-knot", 320, null, new int[] {0, 78, 179, 52, 78, 0});
        render("ridge-line", 320, null, new int[] {0, 24, 80, 164, 179, 24, 0});
        render("phase-array", 320, null, new int[] {0, 15, 43, 112, 179, 15, 0});
        render(
                "signal-relay",
                320,
                null,
                new int[] {0, 15, 59, 60, 78, 119, 120, 128, 150, 179, 15, 0, 150, 60});
    }
}
